package com.chattingku

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.google.firebase.Timestamp
import com.google.firebase.firestore.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.Date
import java.util.concurrent.Executors

const val PAGE = 30

// Database lokal (model lokal = Message). Data di sini tidak ikut terhapus saat server dibersihkan.
private class MessageStore(context: Context) : SQLiteOpenHelper(context, "chat.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE m(chat TEXT, id TEXT, sender TEXT, body TEXT, time INTEGER, " +
            "reply TEXT, deleted INTEGER, PRIMARY KEY(chat, id))")
        db.execSQL("CREATE INDEX m_time ON m(chat, time)")
    }

    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) = Unit

    fun save(chat: String, list: List<Message>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            list.forEach {
                db.insertWithOnConflict("m", null, ContentValues().apply {
                    put("chat", chat); put("id", it.id); put("sender", it.senderId); put("body", it.text)
                    put("time", it.time.time); put("reply", it.replyId); put("deleted", if (it.deleted) 1 else 0)
                }, SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    // jumlah pesan chat ini di database lokal (yang belum dibersihkan)
    fun count(chat: String, after: Long): Int = readableDatabase.rawQuery(
        "SELECT COUNT(*) FROM m WHERE chat = ? AND time > ?", arrayOf(chat, after.toString())
    ).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    // waktu pesan terakhir tiap chat, untuk mengurutkan daftar chat
    fun lastTimes(): Map<String, Long> = readableDatabase.rawQuery(
        "SELECT chat, MAX(time) FROM m GROUP BY chat", null
    ).use { c ->
        buildMap { while (c.moveToNext()) put(c.getString(0), c.getLong(1)) }
    }

    // waktu pesan tertua yang ada di database lokal
    fun oldest(chat: String, after: Long): Long? = readableDatabase.rawQuery(
        "SELECT MIN(time) FROM m WHERE chat = ? AND time > ?", arrayOf(chat, after.toString())
    ).use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null }

    fun load(chat: String, limit: Int): List<Message> = readableDatabase.rawQuery(
        "SELECT id, sender, body, time, reply, deleted FROM m WHERE chat = ? ORDER BY time DESC LIMIT $limit",
        arrayOf(chat)
    ).use { c ->
        buildList {
            while (c.moveToNext()) add(Message(c.getString(0), c.getString(1), c.getString(2),
                Date(c.getLong(3)), c.getString(4), c.getInt(5) == 1))
        }
    }
}

// hasil baca terakhir per chat, supaya layar tidak sempat kosong
private val lastLoaded = mutableMapOf<String, List<Message>>()

object ChatRepository {
    private var store: MessageStore? = null
    private val io = Executors.newSingleThreadExecutor()
    var version by mutableIntStateOf(0)
        private set

    // id pesan yang belum diterima server (mis. tidak ada koneksi): ditampilkan ikon loading
    val unsent = mutableStateMapOf<String, Boolean>()

    private fun track(docs: List<DocumentSnapshot>) = docs.forEach {
        if (it.metadata.hasPendingWrites()) unsent[it.id] = true else unsent.remove(it.id)
    }

    @Synchronized
    private fun db(context: Context) =
        store ?: MessageStore(context.applicationContext).also { store = it }

    private fun ref(chat: String) = FirebaseFirestore.getInstance()
        .collection("chats").document(chat).collection("messages")

    private fun query(chat: String) =
        ref(chat).orderBy("time", Query.Direction.DESCENDING).limit(PAGE.toLong())

    private fun DocumentSnapshot.toMessage() = Message(
        id, getString("senderId") ?: "", getString("text") ?: "",
        getTimestamp("time", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate() ?: Date(),
        getString("replyId"), getBoolean("deleted") == true
    )

    private fun save(context: Context, chat: String, list: List<Message>) {
        // pesan yang sudah dibersihkan tidak disimpan lagi
        val cleared = ChatPrefs.cleared(context, chat)
        val fresh = list.filter { it.time.time > cleared }
        if (fresh.isEmpty()) return
        val db = db(context)
        io.execute {
            db.save(chat, fresh)
            Handler(Looper.getMainLooper()).post { version++ }
            ChatBackup.backupSoon(context) // file .bak ikut diperbarui saat ada pesan baru
        }
    }

    fun exportRows(context: Context, uid: String): String? {
        val rows = JSONArray()
        db(context).readableDatabase.rawQuery(
            "SELECT chat, id, sender, body, time, reply, deleted FROM m", null
        ).use { c ->
            while (c.moveToNext()) {
                if (uid !in c.getString(0).split("_")) continue
                rows.put(JSONArray().apply {
                    repeat(7) { put(if (c.isNull(it)) JSONObject.NULL else c.getString(it)) }
                })
            }
        }
        return if (rows.length() == 0) null else rows.toString()
    }

    fun importRows(context: Context, text: String) {
        val columns = listOf("chat", "id", "sender", "body", "time", "reply", "deleted")
        val db = db(context).writableDatabase
        val rows = JSONArray(text)
        db.beginTransaction()
        try {
            for (i in 0 until rows.length()) {
                val row = rows.getJSONArray(i)
                db.insertWithOnConflict("m", null, ContentValues().apply {
                    columns.forEachIndexed { n, name -> if (!row.isNull(n)) put(name, row.getString(n)) }
                }, SQLiteDatabase.CONFLICT_IGNORE)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        Handler(Looper.getMainLooper()).post { version++ }
    }

    fun clearChat(context: Context, chat: String) {
        val db = db(context)
        io.execute {
            val newest = db.load(chat, 1).firstOrNull()?.time?.time ?: return@execute
            db.writableDatabase.delete("m", "chat = ?", arrayOf(chat))
            Handler(Looper.getMainLooper()).post {
                ChatPrefs.clear(context, chat, newest)
                version++
            }
        }
    }

    suspend fun lastTimes(context: Context): Map<String, Long> =
        db(context).let { withContext(Dispatchers.IO) { it.lastTimes() } }

    suspend fun load(context: Context, chat: String, limit: Int) =
        db(context).let { withContext(Dispatchers.IO) { it.load(chat, limit) } }

    // SINKRONISASI: ambil pesan baru -> simpan lokal -> UI membaca ulang dari lokal.
    // Penghapusan di server sengaja diabaikan agar salinan lokal tetap ada.
    fun sync(
        context: Context, chat: String,
        onPending: (List<Message>) -> Unit, onError: (String) -> Unit
    ): ListenerRegistration {
        val marks = context.getSharedPreferences("chat_sync", Context.MODE_PRIVATE)
        var first = true
        return query(chat).listenL("PM/sinkron-pesan ($chat)", MetadataChanges.INCLUDE) { snap, e ->
            if (e != null) onError(e.localizedMessage ?: "Gagal memuat")
            if (snap == null) return@listenL
            val (pending, saved) = snap.documents.partition { it.metadata.hasPendingWrites() }
            track(snap.documents)
            // semua hasil snapshot, agar pesan tidak hilang sesaat selagi disimpan
            onPending(snap.documents.map { it.toMessage() })
            save(context, chat, saved.map { it.toMessage() })
            if (first && !snap.metadata.isFromCache && saved.isNotEmpty()) {
                first = false
                val mark = marks.getLong(chat, 0L)
                val newest = saved.first().toMessage().time.time
                // kejar pesan yang terlewat bila lebih dari satu halaman
                fun catchUp(page: List<DocumentSnapshot>) {
                    if (mark == 0L || page.size < PAGE || page.last().toMessage().time.time <= mark) {
                        marks.edit().putLong(chat, newest).apply()
                        return
                    }
                    query(chat).startAfter(page.last()).getL("PM/kejar-pesan-terlewat ($chat)").addOnSuccessListener { next ->
                        save(context, chat, next.documents.map { it.toMessage() })
                        catchUp(next.documents)
                    }
                }
                catchUp(snap.documents)
            }
        }
    }

    // Beranda: sekali baca, hanya pesan yang lebih baru dari salinan lokal
    private const val FETCH_TTL_MS = 30_000L
    private val lastFetchAt = java.util.concurrent.ConcurrentHashMap<String, Long>()

    // Notifikasi masuk untuk chat ini: hasil tersimpan dianggap kedaluwarsa
    fun invalidate(chat: String) {
        lastFetchAt.remove(chat)
    }

    suspend fun fetchNew(context: Context, chat: String) {
        val time = System.currentTimeMillis()
        if (time - (lastFetchAt[chat] ?: 0L) < FETCH_TTL_MS) {
            DebugLog.aksi("Pesan terbaru ($chat): dilewati, hasil terakhir kurang dari 30 detik")
            return
        }
        lastFetchAt[chat] = time
        val newest = load(context, chat, 1).firstOrNull()?.time
        val request = if (newest == null) query(chat) else query(chat).whereGreaterThan("time", Timestamp(newest))
        request.getL("Beranda/pesan-terbaru ($chat)").addOnSuccessListener { snap ->
            track(snap.documents)
            save(context, chat, snap.documents.map { it.toMessage() })
        }
    }

    private var backupTried = false

    // Scroll ke atas: pesan lama dicari berurutan, dan server hanya dipakai bila benar-benar belum ada
    //   1. database lokal (isinya sudah dipulihkan dari file chat_UID.bak)
    //   2. file .bak, dibaca ulang sekali per sesi bila database lokal kurang
    //   3. server, hanya sekali per chat sampai awal percakapan ditemukan
    suspend fun ensureOlder(context: Context, chat: String, needed: Int) {
        val cleared = ChatPrefs.cleared(context, chat)
        val store = db(context)
        val have = withContext(Dispatchers.IO) { store.count(chat, cleared) }
        if (have >= needed) {
            DebugLog.aksi("Pesan lama ($chat): cukup di database lokal ($have pesan), tanpa baca server")
            return
        }
        if (!backupTried) {
            backupTried = true
            val afterBak = withContext(Dispatchers.IO) {
                ChatBackup.importNow(context)
                store.count(chat, cleared)
            }
            DebugLog.aksi("Pesan lama ($chat): file .bak dibaca, pesan lokal $have -> $afterBak")
            if (afterBak >= needed) return
        }
        val marks = context.getSharedPreferences("chat_sync", Context.MODE_PRIVATE)
        if (marks.getBoolean("start_$chat", false)) {
            DebugLog.aksi("Pesan lama ($chat): awal percakapan sudah tercapai, tidak ada yang diambil")
            return
        }
        val oldest = withContext(Dispatchers.IO) { store.oldest(chat, cleared) } ?: return
        query(chat).startAfter(Timestamp(Date(oldest))).getL("PM/pesan-lama ($chat)").addOnSuccessListener { snap ->
            val list = snap.documents.map { it.toMessage() }
            save(context, chat, list)
            // kurang dari satu halaman berarti awal percakapan sudah ketemu, tidak perlu ditanyakan lagi
            if (list.size < PAGE || list.all { it.time.time <= cleared }) {
                marks.edit().putBoolean("start_$chat", true).apply()
            }
        }
    }
}

@Composable
fun rememberMessages(
    chat: String, limit: Int, live: Boolean = true, onError: (String) -> Unit = {}
): List<Message> {
    val context = LocalContext.current
    var local by remember(chat) { mutableStateOf(lastLoaded[chat] ?: emptyList()) }
    var pending by remember(chat) { mutableStateOf(listOf<Message>()) }
    LaunchedEffect(chat, limit, ChatRepository.version) {
        local = ChatRepository.load(context, chat, limit)
        lastLoaded[chat] = local
    }
    if (live) OnlyWhenStarted(chat) {
        listOf(ChatRepository.sync(context, chat, { pending = it }, onError))
    } else LaunchedEffect(chat, HomeRefresh.tick) {
        ChatRepository.fetchNew(context, chat)
    }
    val cleared = ChatPrefs.cleared(context, chat)
    val blockVersion = ChatBlocks.version
    return remember(local, pending, cleared, blockVersion) {
        // pesan kontak yang masuk selama diblokir (di HP ini) ikut disaring
        ChatBlocks.visible(context, chat, (pending + local).filter { it.time.time > cleared })
            .distinctBy { it.id }.sortedByDescending { it.time }
    }
}
