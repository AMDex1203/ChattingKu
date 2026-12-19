package com.chattingku

import android.content.Context
import android.os.Build
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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

// Perekam akses Firestore dan HTTP (baca, tulis, listener) untuk memeriksa pemakaian.
// Hasilnya disimpan di: Android/media/com.chattingku/Files/.Debug/log_TANGGAL.txt
// Hanya nama bidang yang dicatat, isi pesan atau data pribadi tidak ikut tersimpan.
//
// Cara membaca log:
//   =========== NAMA PANEL OPENED ===========   panel/layar dibuka, semua akses sesudahnya dicatat milik panel itu
//   =========== NAMA PANEL CLOSED ===========   ringkasan panel: baca, event, tulis, listener, peringatan
//   PERINGATAN [JENIS] ...                      kebiasaan yang boros atau mencurigakan (lihat daftar di summary)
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
    private val httpCalls = AtomicInteger()
    private val httpFail = AtomicInteger()
    private val httpBytes = AtomicLong()
    private var lastSummaryTotal = -1L

    private class Stat { var reads = 0L; var events = 0L; var writes = 0L }
    private val stats = HashMap<String, Stat>()
    private val warnCounts = HashMap<String, Int>()

    // ---- panel (layar) yang sedang terbuka ----
    private class Panel(val name: String, val detail: String, val id: Int) {
        val startMs = SystemClock.elapsedRealtime()
        val ops = AtomicInteger()
        val reads = AtomicLong()
        val cacheDocs = AtomicLong()
        val events = AtomicLong()
        val eventBilled = AtomicLong()
        val writes = AtomicLong()
        val warns = AtomicInteger()
        val http = AtomicInteger()
        val tags = ConcurrentHashMap<String, AtomicInteger>()
        val listeners: MutableSet<Int> = ConcurrentHashMap.newKeySet()
        @Volatile var closed = false
    }
    private class PanelTotal { var opens = 0; var reads = 0L; var events = 0L; var writes = 0L; var warns = 0; var secs = 0L }
    private val panels = ArrayList<Panel>()
    private val totals = HashMap<String, PanelTotal>()
    private val panelSeq = AtomicInteger()

    private fun top(): Panel? = synchronized(panels) { panels.lastOrNull() }
    private fun whereNow(): String = top()?.name ?: if (NotifyService.appVisible) "TANPA PANEL" else "LATAR"
    private fun threadName(): String = Thread.currentThread().name.let { if (it == "main") "main" else it.take(14) }

    // lokasi pemanggil di kode aplikasi (file:baris) agar sumber akses mudah dicari
    private fun caller(): String {
        val frame = Throwable().stackTrace.firstOrNull {
            it.className.startsWith("com.chattingku") && it.fileName != "DebugLog.kt" && it.fileName != "Hemat.kt"
        }
        return frame?.let { "${it.fileName}:${it.lineNumber}" } ?: "?"
    }

    private class Op(val tag: String, val path: String, val panel: Panel?, val place: String)
    private val ops = ConcurrentHashMap<Int, Op>()

    private class Listen(val tag: String, val path: String, val startMs: Long, val panel: Panel?, val place: String) {
        @Volatile var events = 0L
        @Volatile var billed = 0L
        @Volatile var metaOnly = 0L
        var winStart = 0L
        var winCount = 0
    }
    private val active = ConcurrentHashMap<Int, Listen>()

    private class Rep { var windowStart = 0L; var count = 0; var lastHash = 0; var lastAt = 0L }
    private val repeats = HashMap<String, Rep>()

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

    private fun emit(l: String) {
        if (ready) executor.execute { write(l) }
        else {
            pending.add(l)
            while (pending.size > 1000) pending.poll()
        }
    }

    private fun line(type: String, text: String) {
        if (!enabled) return
        emit("${timeFormat.get()!!.format(Date())} | ${type.padEnd(10)} | $text")
    }

    private fun stat(tag: String, block: Stat.() -> Unit) = synchronized(stats) { stats.getOrPut(tag) { Stat() }.block() }

    private fun countTag(panel: Panel?, tag: String) {
        panel?.tags?.getOrPut(tag) { AtomicInteger() }?.incrementAndGet()
    }

    // ---- aksi pengguna / siklus aplikasi ----
    fun aksi(text: String) = line("AKSI", text)

    // Spanduk pemisah bagian log, mis. APP FOREGROUND / PUSH DITERIMA
    fun banner(text: String) {
        if (!enabled) return
        emit("")
        line("PANEL", "=========== $text ===========")
    }

    // ---- panel: tiap layar punya sesi sendiri agar akses mudah dikaitkan ke layar yang membuatnya ----
    fun panelOpen(name: String, detail: String = "") {
        if (!enabled) return
        val p = Panel(name, detail, panelSeq.incrementAndGet())
        val open = synchronized(panels) { panels.add(p); panels.joinToString(" > ") { it.name } }
        emit("")
        line("PANEL", "=========== $name OPENED ===========")
        if (detail.isNotEmpty()) line("PANEL", "  $detail")
        line("PANEL", "  sesi panel #${p.id} | susunan panel: $open | listener aktif: ${active.size}")
    }

    fun panelClose(name: String) {
        if (!enabled) return
        val p = synchronized(panels) {
            val i = panels.indexOfLast { it.name == name }
            if (i >= 0) panels.removeAt(i) else null
        } ?: return
        p.closed = true
        val secs = (SystemClock.elapsedRealtime() - p.startMs) / 1000
        synchronized(totals) {
            val t = totals.getOrPut(name) { PanelTotal() }
            t.opens++; t.secs += secs
            t.reads += p.reads.get() + p.eventBilled.get()
            t.events += p.events.get(); t.writes += p.writes.get(); t.warns += p.warns.get()
        }
        emit("")
        line("PANEL", "=========== $name CLOSED ===========")
        line("PANEL", "  durasi=${secs}d | operasi=${p.ops.get()} | baca server=${p.reads.get()} (dari cache=${p.cacheDocs.get()}) | event listener=${p.events.get()} (tagihan=${p.eventBilled.get()}) | tulis/hapus=${p.writes.get()} | HTTP=${p.http.get()} | peringatan=${p.warns.get()}")
        val hot = p.tags.entries.sortedByDescending { it.value.get() }.take(4)
        if (hot.isNotEmpty()) line("PANEL", "  akses terbanyak: " + hot.joinToString(", ") { "${it.key} x${it.value.get()}" })
        // listener bisa baru dilepas beberapa saat setelah panel ditutup, jadi dicek sesudah jeda singkat
        executor.schedule({ checkLeaks(p) }, 1500, TimeUnit.MILLISECONDS)
    }

    private fun checkLeaks(p: Panel) {
        val leaked = p.listeners.mapNotNull { id -> active[id]?.let { id to it } }
        if (leaked.isEmpty()) {
            line("PANEL", "  [OK] ${p.name}: ${p.listeners.size} listener dari panel ini sudah dihentikan semua")
            return
        }
        val now = SystemClock.elapsedRealtime()
        leaked.forEach { (id, l) ->
            warnTo("BOCOR?", "L$id ${l.tag} | ${l.path} masih aktif ${(now - l.startMs) / 1000}d, padahal panel ${p.name} sudah ditutup | dipasang di ${l.place}", p)
        }
    }

    // ---- peringatan: pola akses yang boros atau mencurigakan ----
    fun warn(kind: String, text: String) = warnTo(kind, text, top())

    private fun warnTo(kind: String, text: String, panel: Panel?) {
        if (!enabled) return
        panel?.warns?.incrementAndGet()
        synchronized(warnCounts) { warnCounts[kind] = (warnCounts[kind] ?: 0) + 1 }
        line("PERINGATAN", "[$kind] $text | panel=${panel?.name ?: whereNow()}")
    }

    // Tulisan yang memuat FieldValue (serverTimestamp, dll.) selalu membawa nilai baru di server,
    // jadi tidak dibandingkan isinya. Hanya isi literal yang sama persis yang dianggap tulis sia-sia.
    fun fingerprintOf(data: Any): Int =
        if (data is Map<*, *> && data.values.any { it is com.google.firebase.firestore.FieldValue }) 0 else data.toString().hashCode()

    private fun checkWrite(tag: String, path: String, hash: Int) {
        val now = SystemClock.elapsedRealtime()
        var sameAgo = -1L
        var burst = 0
        synchronized(repeats) {
            if (repeats.size > 500) repeats.clear()
            val r = repeats.getOrPut("W|$tag|$path") { Rep() }
            if (hash != 0 && r.lastAt != 0L && r.lastHash == hash && now - r.lastAt < 120_000) sameAgo = (now - r.lastAt) / 1000
            if (now - r.windowStart > 60_000) { r.windowStart = now; r.count = 0 }
            r.count++
            burst = r.count
            r.lastHash = hash
            r.lastAt = now
        }
        if (sameAgo >= 0) warn("TULIS SAMA", "$tag menulis isi yang sama persis ke $path (sebelumnya ${sameAgo}d lalu), kemungkinan tulis sia-sia")
        // dihitung per fitur (tag) dan per dokumen, karena beberapa fitur menulis ke dokumen state yang sama
        if (burst == 8) warn("TULIS SERING", "$tag: 8 kali tulis ke $path dalam 1 menit")
    }

    private fun checkRead(tag: String, path: String, docs: Int) {
        val now = SystemClock.elapsedRealtime()
        var count = 0
        var gap = 0L
        synchronized(repeats) {
            if (repeats.size > 500) repeats.clear()
            val r = repeats.getOrPut("R|$tag|$path") { Rep() }
            gap = (now - r.lastAt) / 1000
            if (r.lastAt == 0L || now - r.lastAt > 30_000) { r.windowStart = now; r.count = 0 }
            r.count++
            count = r.count
            r.lastAt = now
        }
        if (count == 2 || count == 5 || count == 10)
            warn("BACA BERULANG", "$tag membaca $path dari server $count kali dalam 30 detik ($docs dokumen, jarak ${gap}d)")
    }

    // ---- operasi baca dan tulis ----
    fun opStart(type: String, tag: String, path: String, info: String, fingerprint: Int = 0): Int {
        if (!enabled) return 0
        val id = ids.incrementAndGet()
        val panel = top()
        val place = caller()
        ops[id] = Op(tag, path, panel, place)
        if (ops.size > 2000) ops.clear()
        panel?.ops?.incrementAndGet()
        countTag(panel, tag)
        when (type) {
            "TULIS" -> { writeCount.incrementAndGet(); stat(tag) { writes++ }; panel?.writes?.incrementAndGet() }
            "HAPUS" -> { deleteCount.incrementAndGet(); stat(tag) { writes++ }; panel?.writes?.incrementAndGet() }
        }
        line(type, "#$id $tag | $path | $info | $place [${threadName()}] | panel=${whereNow()}")
        if (type == "TULIS") checkWrite(tag, path, fingerprint)
        if (!NotifyService.appVisible) warn("AKSES LATAR", "$type $tag $path dijalankan saat aplikasi di latar")
        return id
    }

    fun batchStart(tag: String, sets: Int, deletes: Int): Int {
        if (!enabled) return 0
        val id = ids.incrementAndGet()
        val panel = top()
        panel?.ops?.incrementAndGet()
        panel?.writes?.addAndGet((sets + deletes).toLong())
        countTag(panel, tag)
        writeCount.addAndGet(sets.toLong())
        deleteCount.addAndGet(deletes.toLong())
        stat(tag) { writes += sets + deletes }
        line("BATCH", "#$id $tag | tulis=$sets hapus=$deletes | ${caller()} [${threadName()}] | panel=${whereNow()}")
        return id
    }

    fun readDone(id: Int, tag: String, source: String, docs: Int, billed: Int, ms: Long) {
        if (!enabled) return
        val op = ops.remove(id)
        readCalls.incrementAndGet()
        readBilledDocs.addAndGet(billed.toLong())
        if (billed == 0) readCacheDocs.addAndGet(docs.toLong())
        stat(tag) { reads += billed }
        op?.panel?.let {
            it.reads.addAndGet(billed.toLong())
            if (billed == 0) it.cacheDocs.addAndGet(docs.toLong())
        }
        line("SELESAI", "#$id BACA OK | sumber=$source dokumen=$docs tagihan=$billed | ${ms}ms")
        if (billed > 0 && op != null) checkRead(op.tag, op.path, docs)
        if (billed >= 20) warn("BACA BESAR", "$tag membaca $billed dokumen dari server sekaligus, pertimbangkan limit atau pagination | ${op?.place ?: ""}")
    }

    fun done(id: Int, type: String, ms: Long) {
        ops.remove(id)
        line("SELESAI", "#$id $type OK | ${ms}ms")
    }

    fun fail(id: Int, type: String, error: Throwable?, ms: Long) {
        if (!enabled) return
        val op = ops.remove(id)
        failCount.incrementAndGet()
        val code = (error as? FirebaseFirestoreException)?.code?.name
        line("GAGAL", "#$id $type | ${op?.tag ?: ""} ${op?.path ?: ""} | ${code?.let { "[$it] " } ?: ""}${error?.message ?: "tidak diketahui"} | ${ms}ms")
        if (code == "PERMISSION_DENIED") warn("AKSES DITOLAK", "${op?.tag ?: type} ${op?.path ?: ""} ditolak aturan keamanan Firestore | ${op?.place ?: ""}")
    }

    // ---- HTTP (server sendiri / GitHub), di luar Firestore ----
    fun http(tag: String, method: String, url: String, code: Int, ms: Long, bytes: Long = -1L) {
        if (!enabled) return
        httpCalls.incrementAndGet()
        if (code !in 200..299) httpFail.incrementAndGet()
        if (bytes > 0) httpBytes.addAndGet(bytes)
        val panel = top()
        panel?.http?.incrementAndGet()
        countTag(panel, tag)
        val size = if (bytes >= 0) "${bytes / 1024} KB" else "-"
        line("HTTP", "$tag | $method ${url.substringBefore('?')} | kode=$code | $size | ${ms}ms | ${caller()} [${threadName()}] | panel=${whereNow()}")
        if (code !in 200..299) warn("HTTP GAGAL", "$tag mengembalikan kode $code")
        if (!NotifyService.appVisible) warn("AKSES LATAR", "HTTP $tag dijalankan saat aplikasi di latar")
    }

    // ---- listener ----
    fun listenStart(tag: String, path: String): Int {
        if (!enabled) return 0
        val id = listenerIds.incrementAndGet()
        listenStarted.incrementAndGet()
        val panel = top()
        val place = caller()
        active[id] = Listen(tag, path, SystemClock.elapsedRealtime(), panel, place)
        panel?.listeners?.add(id)
        countTag(panel, tag)
        line("LISTEN+", "L$id $tag | $path | $place [${threadName()}] | panel=${whereNow()} | aktif sekarang: ${active.size}")
        val same = active.values.count { it.tag == tag }
        val dup = active.values.count { it.tag == tag && it.path == path }
        if (dup > 1) warn("LISTENER GANDA", "$tag $path: $dup listener aktif bersamaan untuk target yang sama")
        // listener per baris (mis. status-baca-teman) wajar sebanyak chat yang aktif; baru mencurigakan bila sangat banyak
        if (same == 15 || same == 30 || same == 60) warn("BANYAK LISTENER", "$tag: $same listener sejenis aktif bersamaan")
        if (!NotifyService.appVisible) warn("AKSES LATAR", "listener $tag dipasang saat aplikasi di latar")
        return id
    }

    fun listenEvent(id: Int, info: String, billed: Int) {
        if (!enabled) return
        val l = active[id]
        l?.let { it.events++; it.billed += billed; if (billed == 0) it.metaOnly++ }
        l?.panel?.let { it.events.incrementAndGet(); it.eventBilled.addAndGet(billed.toLong()) }
        eventCount.incrementAndGet()
        eventBilled.addAndGet(billed.toLong())
        stat(l?.tag ?: "?") { events++; reads += billed }
        line("EVENT", "L$id ${l?.tag ?: ""} | $info | tagihan=$billed | event ke-${l?.events ?: 0}")
        if (billed >= 20) warn("EVENT BESAR", "L$id ${l?.tag ?: ""} menerima $billed dokumen dalam satu event | ${l?.place ?: ""}")
        if (l != null) {
            val now = SystemClock.elapsedRealtime()
            var storm = false
            synchronized(l) {
                if (now - l.winStart > 60_000) { l.winStart = now; l.winCount = 0 }
                l.winCount++
                storm = l.winCount == 30
            }
            if (storm) warn("EVENT RAMAI", "L$id ${l.tag} menerima 30 event dalam 1 menit | ${l.place}")
        }
    }

    fun listenError(id: Int, message: String?) {
        if (!enabled) return
        failCount.incrementAndGet()
        line("GAGAL", "L$id ${active[id]?.tag ?: ""} | listener error: ${message ?: "?"}")
        if (message?.contains("PERMISSION_DENIED", true) == true)
            warn("AKSES DITOLAK", "listener ${active[id]?.tag ?: ""} ${active[id]?.path ?: ""} ditolak aturan keamanan Firestore")
    }

    fun listenStop(id: Int) {
        if (!enabled) return
        val l = active.remove(id) ?: return
        listenStopped.incrementAndGet()
        val secs = (SystemClock.elapsedRealtime() - l.startMs) / 1000
        val late = if (l.panel?.closed == true) " | DILEPAS TERLAMBAT (panel ${l.panel?.name} sudah ditutup)" else ""
        line("LISTEN-", "L$id ${l.tag} | hidup ${secs}d | event=${l.events} (hanya metadata=${l.metaOnly}) tagihan=${l.billed} | aktif sekarang: ${active.size}$late")
    }

    // ---- ringkasan ----
    private fun autoSummary() {
        val total = readCalls.get() + eventCount.get() + writeCount.get() + deleteCount.get() + httpCalls.get()
        if (total != lastSummaryTotal) summary("berkala 5 menit")
    }

    fun summary(reason: String) {
        if (!enabled) return
        lastSummaryTotal = readCalls.get() + eventCount.get() + writeCount.get() + deleteCount.get() + httpCalls.get()
        val reads = readBilledDocs.get() + eventBilled.get()
        emit("")
        line("RINGKAS", "---------- $reason ----------")
        line("RINGKAS", "Baca sekali  : ${readCalls.get()} panggilan | dokumen dari server=${readBilledDocs.get()} | dari cache=${readCacheDocs.get()}")
        line("RINGKAS", "Listener     : dimulai=${listenStarted.get()} dihentikan=${listenStopped.get()} AKTIF=${active.size}")
        line("RINGKAS", "Event listener: ${eventCount.get()} kali | perkiraan tagihan baca=${eventBilled.get()}")
        line("RINGKAS", "Tulis=${writeCount.get()} Hapus=${deleteCount.get()} Gagal=${failCount.get()}")
        line("RINGKAS", "HTTP         : ${httpCalls.get()} panggilan | gagal=${httpFail.get()} | data=${httpBytes.get() / 1024} KB")
        line("RINGKAS", "TOTAL perkiraan dokumen dibaca (tagihan)=$reads | operasi tulis/hapus=${writeCount.get() + deleteCount.get()}")
        val now = SystemClock.elapsedRealtime()
        active.entries.sortedBy { it.key }.forEach { (id, l) ->
            val leak = if (l.panel?.closed == true) " | [BOCOR?] panel ${l.panel?.name} sudah ditutup" else ""
            line("RINGKAS", "  aktif L$id ${l.tag} | ${l.path} | ${(now - l.startMs) / 1000}d | event=${l.events} tagihan=${l.billed} | ${l.place}$leak")
        }
        synchronized(stats) {
            stats.entries.sortedByDescending { it.value.reads + it.value.writes }.take(12).forEach { (tag, s) ->
                line("RINGKAS", "  $tag -> baca=${s.reads} event=${s.events} tulis/hapus=${s.writes}")
            }
        }
        synchronized(totals) {
            totals.entries.sortedByDescending { it.value.reads + it.value.events + it.value.writes }.forEach { (name, t) ->
                line("RINGKAS", "  panel $name: dibuka ${t.opens}x | total ${t.secs}d | baca=${t.reads} event=${t.events} tulis/hapus=${t.writes} peringatan=${t.warns}")
            }
        }
        synchronized(panels) {
            panels.forEach { p ->
                line("RINGKAS", "  panel TERBUKA ${p.name} #${p.id}: baca=${p.reads.get() + p.eventBilled.get()} event=${p.events.get()} tulis/hapus=${p.writes.get()} peringatan=${p.warns.get()}")
            }
        }
        synchronized(warnCounts) {
            warnCounts.entries.sortedByDescending { it.value }.forEach { (kind, n) -> line("RINGKAS", "  peringatan [$kind] x$n") }
        }
    }
}

// Tempel di awal sebuah layar: mencatat panel dibuka/ditutup selama layar itu tampil
@Composable
fun DebugPanel(name: String, detail: String = "") {
    if (!DebugLog.enabled) return
    DisposableEffect(name, detail) {
        DebugLog.panelOpen(name, detail)
        onDispose { DebugLog.panelClose(name) }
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
    val id = DebugLog.opStart("TULIS", tag, path, "bidang=${fieldsOf(data)}" + if (options != null) " (merge)" else "", DebugLog.fingerprintOf(data))
    val task = if (options != null) set(data, options) else set(data)
    return task.logWrite(id, "TULIS")
}

fun DocumentReference.updateL(data: Map<String, Any>, tag: String): Task<Void> {
    if (!DebugLog.enabled) return update(data)
    val id = DebugLog.opStart("TULIS", tag, path, "update bidang=${fieldsOf(data)}", DebugLog.fingerprintOf(data))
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
