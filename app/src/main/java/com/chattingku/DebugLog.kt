package com.chattingku

import android.content.Context
import android.os.Build
import android.os.SystemClock
import com.google.android.gms.tasks.Task
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.EventListener
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.WriteBatch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

// Perekam akses Firestore (baca, tulis, listener) untuk memeriksa pemakaian.
// Hasilnya disimpan di: Android/media/com.chattingku/Files/.Debug/log_TANGGAL.txt
// Hanya nama bidang yang dicatat, isi pesan atau data pribadi tidak ikut tersimpan.
object DebugLog {
    // Saklar dari Gradle (ENABLE_LOG_DEBUG). Bila false, tidak ada file, folder, atau pencatatan sama sekali.
    val enabled: Boolean = BuildConfig.ENABLE_LOG_DEBUG

    private const val MAX_BYTES = 2L * 1024 * 1024
    private const val KEEP_DAYS = 7L

    private val executor = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "DebugLog").apply { isDaemon = true }
    }
    private val timeFormat = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue() = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
    }
    private val dayFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private val pending = ConcurrentLinkedQueue<String>()
    private val ids = AtomicInteger()
    private val listenerIds = AtomicInteger()
    @Volatile private var ready = false
    @Volatile private var dir: File? = null

    // ---- hitungan total ----
    private val readCalls = AtomicInteger()
    private val readBilledDocs = AtomicLong()
    private val readCacheDocs = AtomicLong()
    private val listenStarted = AtomicInteger()
    private val listenStopped = AtomicInteger()
    private val eventCount = AtomicLong()
    private val eventBilled = AtomicLong()
    private val writeCount = AtomicLong()
    private val deleteCount = AtomicLong()
    private val failCount = AtomicInteger()
    private var lastSummaryTotal = -1L

    private class Stat { var reads = 0L; var events = 0L; var writes = 0L }
    private val stats = HashMap<String, Stat>()
    private class Listen(val tag: String, val path: String, val startMs: Long) {
        @Volatile var events = 0L
        @Volatile var billed = 0L
    }
    private val active = ConcurrentHashMap<Int, Listen>()

    fun init(context: Context) {
        if (!enabled || ready) return
        synchronized(this) {
            if (ready) return
            val app = context.applicationContext
            val base = app.externalMediaDirs.firstOrNull { it != null }
                ?: app.getExternalFilesDir(null) ?: app.filesDir
            var folder = File(base, "Files/.Debug")
            runCatching { folder.mkdirs() }
            if (!folder.isDirectory) folder = File(app.filesDir, ".Debug").also { it.mkdirs() }
            dir = folder
            val version = runCatching { app.packageManager.getPackageInfo(app.packageName, 0).versionName }.getOrNull()
            executor.execute {
                prune(folder)
                write("")
                write("==================== SESI BARU ====================")
                write("${timeFormat.get()!!.format(Date())} | versi=$version | ${Build.MODEL} | Android ${Build.VERSION.SDK_INT}")
                write("Folder log: ${folder.absolutePath}")
            }
            ready = true
            executor.execute { while (true) write(pending.poll() ?: break) }
            executor.scheduleWithFixedDelay({ autoSummary() }, 5, 5, TimeUnit.MINUTES)
        }
    }

    // ---- penulisan ----
    private fun prune(folder: File) {
        val limit = System.currentTimeMillis() - KEEP_DAYS * 86_400_000
        folder.listFiles()?.forEach { if (it.name.startsWith("log_") && it.lastModified() < limit) it.delete() }
    }

    private fun write(text: String) {
        val folder = dir ?: return
        runCatching {
            val file = File(folder, "log_${dayFormat.format(Date())}.txt")
            if (file.length() > MAX_BYTES) file.renameTo(File(folder, "log_${dayFormat.format(Date())}_lama.txt"))
            file.appendText(text + "\n")
        }
    }

    private fun line(type: String, text: String) {
        if (!enabled) return
        val l = "${timeFormat.get()!!.format(Date())} | ${type.padEnd(8)} | $text"
        if (ready) executor.execute { write(l) }
        else {
            pending.add(l)
            while (pending.size > 1000) pending.poll()
        }
    }

    private fun stat(tag: String, block: Stat.() -> Unit) = synchronized(stats) { stats.getOrPut(tag) { Stat() }.block() }

    // ---- aksi pengguna / siklus aplikasi ----
    fun aksi(text: String) = line("AKSI", text)

    // ---- operasi baca dan tulis ----
    fun opStart(type: String, tag: String, path: String, info: String): Int {
        if (!enabled) return 0
        val id = ids.incrementAndGet()
        when (type) {
            "TULIS" -> { writeCount.incrementAndGet(); stat(tag) { writes++ } }
            "HAPUS" -> { deleteCount.incrementAndGet(); stat(tag) { writes++ } }
        }
        line(type, "#$id $tag | $path | $info")
        return id
    }

    fun batchStart(tag: String, sets: Int, deletes: Int): Int {
        if (!enabled) return 0
        val id = ids.incrementAndGet()
        writeCount.addAndGet(sets.toLong())
        deleteCount.addAndGet(deletes.toLong())
        stat(tag) { writes += sets + deletes }
        line("BATCH", "#$id $tag | tulis=$sets hapus=$deletes")
        return id
    }

    fun readDone(id: Int, tag: String, source: String, docs: Int, billed: Int, ms: Long) {
        if (!enabled) return
        readCalls.incrementAndGet()
        readBilledDocs.addAndGet(billed.toLong())
        if (billed == 0) readCacheDocs.addAndGet(docs.toLong())
        stat(tag) { reads += billed }
        line("SELESAI", "#$id BACA OK | sumber=$source dokumen=$docs tagihan=$billed | ${ms}ms")
    }

    fun done(id: Int, type: String, ms: Long) = line("SELESAI", "#$id $type OK | ${ms}ms")

    fun fail(id: Int, type: String, error: Throwable?, ms: Long) {
        if (!enabled) return
        failCount.incrementAndGet()
        line("GAGAL", "#$id $type | ${error?.message ?: "tidak diketahui"} | ${ms}ms")
    }

    // ---- listener ----
    fun listenStart(tag: String, path: String): Int {
        if (!enabled) return 0
        val id = listenerIds.incrementAndGet()
        listenStarted.incrementAndGet()
        active[id] = Listen(tag, path, SystemClock.elapsedRealtime())
        line("LISTEN+", "L$id $tag | $path | aktif sekarang: ${active.size}")
        return id
    }

    fun listenEvent(id: Int, info: String, billed: Int) {
        if (!enabled) return
        val l = active[id]
        l?.let { it.events++; it.billed += billed }
        eventCount.incrementAndGet()
        eventBilled.addAndGet(billed.toLong())
        stat(l?.tag ?: "?") { events++; reads += billed }
        line("EVENT", "L$id ${l?.tag ?: ""} | $info | tagihan=$billed")
    }

    fun listenError(id: Int, message: String?) {
        if (!enabled) return
        failCount.incrementAndGet()
        line("GAGAL", "L$id ${active[id]?.tag ?: ""} | listener error: ${message ?: "?"}")
    }

    fun listenStop(id: Int) {
        if (!enabled) return
        val l = active.remove(id) ?: return
        listenStopped.incrementAndGet()
        val secs = (SystemClock.elapsedRealtime() - l.startMs) / 1000
        line("LISTEN-", "L$id ${l.tag} | hidup ${secs}d | event=${l.events} tagihan=${l.billed} | aktif sekarang: ${active.size}")
    }

    // ---- ringkasan ----
    private fun autoSummary() {
        val total = readCalls.get() + eventCount.get() + writeCount.get() + deleteCount.get()
        if (total != lastSummaryTotal) summary("berkala 5 menit")
    }

    fun summary(reason: String) {
        if (!enabled) return
        lastSummaryTotal = readCalls.get() + eventCount.get() + writeCount.get() + deleteCount.get()
        val reads = readBilledDocs.get() + eventBilled.get()
        line("RINGKAS", "---------- $reason ----------")
        line("RINGKAS", "Baca sekali  : ${readCalls.get()} panggilan | dokumen dari server=${readBilledDocs.get()} | dari cache=${readCacheDocs.get()}")
        line("RINGKAS", "Listener     : dimulai=${listenStarted.get()} dihentikan=${listenStopped.get()} AKTIF=${active.size}")
        line("RINGKAS", "Event listener: ${eventCount.get()} kali | perkiraan tagihan baca=${eventBilled.get()}")
        line("RINGKAS", "Tulis=${writeCount.get()} Hapus=${deleteCount.get()} Gagal=${failCount.get()}")
        line("RINGKAS", "TOTAL perkiraan dokumen dibaca (tagihan)=$reads | operasi tulis/hapus=${writeCount.get() + deleteCount.get()}")
        val now = SystemClock.elapsedRealtime()
        active.entries.sortedBy { it.key }.forEach { (id, l) ->
            line("RINGKAS", "  aktif L$id ${l.tag} | ${l.path} | ${(now - l.startMs) / 1000}d | event=${l.events} tagihan=${l.billed}")
        }
        synchronized(stats) {
            stats.entries.sortedByDescending { it.value.reads + it.value.writes }.take(12).forEach { (tag, s) ->
                line("RINGKAS", "  $tag -> baca=${s.reads} event=${s.events} tulis/hapus=${s.writes}")
            }
        }
    }
}

// ---------- pembungkus Firestore: sama seperti fungsi aslinya, tetapi dicatat ke log ----------

private fun dbNow() = SystemClock.elapsedRealtime()

private fun fieldsOf(data: Any?): String =
    (data as? Map<*, *>)?.keys?.joinToString(",") ?: "objek"

private fun sourceLabel(fromCache: Boolean, pending: Boolean) = when {
    pending -> "lokal"
    fromCache -> "cache"
    else -> "server"
}

private fun <T> Task<T>.logWrite(id: Int, type: String): Task<T> {
    val t0 = dbNow()
    addOnCompleteListener { r ->
        if (r.isSuccessful) DebugLog.done(id, type, dbNow() - t0) else DebugLog.fail(id, type, r.exception, dbNow() - t0)
    }
    return this
}

fun DocumentReference.getL(tag: String, source: Source = Source.DEFAULT): Task<DocumentSnapshot> {
    if (!DebugLog.enabled) return get(source)
    val id = DebugLog.opStart("BACA", tag, path, "dokumen | sumber=${source.name.lowercase()}")
    val t0 = dbNow()
    return get(source).also { task ->
        task.addOnCompleteListener { r ->
            if (r.isSuccessful) {
                val s = r.result
                val cache = s.metadata.isFromCache
                DebugLog.readDone(id, tag, sourceLabel(cache, false), if (s.exists()) 1 else 0, if (cache) 0 else 1, dbNow() - t0)
            } else DebugLog.fail(id, "BACA", r.exception, dbNow() - t0)
        }
    }
}

fun Query.getL(tag: String): Task<QuerySnapshot> {
    if (!DebugLog.enabled) return get()
    val id = DebugLog.opStart("BACA", tag, "(query)", "kumpulan")
    val t0 = dbNow()
    return get().also { task ->
        task.addOnCompleteListener { r ->
            if (r.isSuccessful) {
                val s = r.result
                val cache = s.metadata.isFromCache
                DebugLog.readDone(id, tag, sourceLabel(cache, false), s.size(), if (cache) 0 else maxOf(1, s.size()), dbNow() - t0)
            } else DebugLog.fail(id, "BACA", r.exception, dbNow() - t0)
        }
    }
}

fun DocumentReference.setL(data: Any, tag: String, options: SetOptions? = null): Task<Void> {
    if (!DebugLog.enabled) return if (options != null) set(data, options) else set(data)
    val id = DebugLog.opStart("TULIS", tag, path, "bidang=${fieldsOf(data)}" + if (options != null) " (merge)" else "")
    val task = if (options != null) set(data, options) else set(data)
    return task.logWrite(id, "TULIS")
}

fun DocumentReference.updateL(data: Map<String, Any>, tag: String): Task<Void> {
    if (!DebugLog.enabled) return update(data)
    val id = DebugLog.opStart("TULIS", tag, path, "update bidang=${fieldsOf(data)}")
    return update(data).logWrite(id, "TULIS")
}

fun DocumentReference.deleteL(tag: String): Task<Void> {
    if (!DebugLog.enabled) return delete()
    val id = DebugLog.opStart("HAPUS", tag, path, "dokumen")
    return delete().logWrite(id, "HAPUS")
}

fun CollectionReference.addL(data: Map<String, Any>, tag: String): Task<DocumentReference> {
    if (!DebugLog.enabled) return add(data)
    val id = DebugLog.opStart("TULIS", tag, path, "tambah dokumen baru bidang=${fieldsOf(data)}")
    return add(data).logWrite(id, "TULIS")
}

fun WriteBatch.commitL(tag: String, sets: Int, deletes: Int): Task<Void> {
    if (!DebugLog.enabled) return commit()
    val id = DebugLog.batchStart(tag, sets, deletes)
    return commit().logWrite(id, "BATCH")
}

private class LoggedRegistration(private val id: Int, private val real: ListenerRegistration) : ListenerRegistration {
    private val removed = AtomicBoolean(false)
    override fun remove() {
        if (removed.compareAndSet(false, true)) {
            real.remove()
            DebugLog.listenStop(id)
        }
    }
}

fun DocumentReference.listenL(
    tag: String, listener: (DocumentSnapshot?, FirebaseFirestoreException?) -> Unit
): ListenerRegistration {
    if (!DebugLog.enabled) return addSnapshotListener { snap, e -> listener(snap, e) }
    val id = DebugLog.listenStart(tag, path)
    val reg = addSnapshotListener { snap, e ->
        if (e != null) DebugLog.listenError(id, e.message)
        else if (snap != null) {
            val cache = snap.metadata.isFromCache
            val pending = snap.metadata.hasPendingWrites()
            DebugLog.listenEvent(
                id, "sumber=${sourceLabel(cache, pending)} ada=${snap.exists()}",
                if (!cache && !pending) 1 else 0
            )
        }
        listener(snap, e)
    }
    return LoggedRegistration(id, reg)
}

fun Query.listenL(
    tag: String, meta: MetadataChanges? = null,
    listener: (QuerySnapshot?, FirebaseFirestoreException?) -> Unit
): ListenerRegistration {
    if (!DebugLog.enabled) {
        val plain = EventListener<QuerySnapshot> { snap, e -> listener(snap, e) }
        return if (meta != null) addSnapshotListener(meta, plain) else addSnapshotListener(plain)
    }
    val id = DebugLog.listenStart(tag, "(query)")
    val handler = EventListener<QuerySnapshot> { snap, e ->
        if (e != null) DebugLog.listenError(id, e.message)
        else if (snap != null) {
            val cache = snap.metadata.isFromCache
            val changes = snap.documentChanges
            val billed = if (cache) 0 else changes.count { !it.document.metadata.hasPendingWrites() }
            val note = if (changes.isEmpty()) " (hanya metadata)" else ""
            DebugLog.listenEvent(
                id, "sumber=${sourceLabel(cache, snap.metadata.hasPendingWrites())} dokumen=${snap.size()} perubahan=${changes.size}$note",
                billed
            )
        }
        listener(snap, e)
    }
    val reg = if (meta != null) addSnapshotListener(meta, handler) else addSnapshotListener(handler)
    return LoggedRegistration(id, reg)
}
