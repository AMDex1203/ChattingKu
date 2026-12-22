package com.chattingku

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.google.android.gms.tasks.Tasks
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Date

// Pesan suara disimpan sebagai teks: [vn]<detik>|<url>
private const val VN = "[vn]"

private class Voice(val seconds: Int, val url: String, val levels: String)

private fun parseVoice(text: String): Voice? {
    if (!text.startsWith(VN)) return null
    val parts = text.removePrefix(VN).split("|", limit = 2)
    val seconds = parts[0].toIntOrNull() ?: return null
    val link = parts.getOrNull(1) ?: return null
    if (!link.startsWith("$PUSH_URL/media/")) return null
    return Voice(seconds, link.substringBefore('#'), link.substringAfter('#', ""))
}

fun isVoice(text: String) = parseVoice(text) != null

// Gelembung sementara untuk pesan suara yang sedang diunggah
const val UPLOADING_VOICE_ID = "voice-uploading"
fun uploadingVoiceText(seconds: Int, levels: String) = "$VN$seconds|$PUSH_URL/media/uploading#$levels"

private fun clock(seconds: Int) = "%d:%02d".format(seconds / 60, seconds % 60)

fun voiceLabel(text: String) = parseVoice(text)?.let { "🎤 Pesan suara (${clock(it.seconds)})" } ?: imageLabel(text) ?: text

private fun voiceFolder(context: Context, mine: Boolean): File =
    mediaFolder(context, "Files/ChattingKu Voice Note/" + if (mine) "Sent" else "Private")
        .also { File(it, ".nomedia").createNewFile() }

class VoiceRecorder(private val context: Context, private val me: String, private val chatId: String) {
    var active by mutableStateOf(false)
        private set
    var recording by mutableStateOf(false)
        private set
    var busy by mutableStateOf(false)
        private set
    var seconds by mutableIntStateOf(0)
    // pesan suara yang sedang diunggah ditampilkan sebagai gelembung sementara di daftar chat
    var uploading by mutableStateOf(false)
        private set
    var uploadProgress by mutableFloatStateOf(0f)
        private set
    var uploadSeconds by mutableIntStateOf(0)
        private set
    var uploadLevels by mutableStateOf("")
        private set
    var error by mutableStateOf("")
        private set
    private var recorder: MediaRecorder? = null
    private val samples = mutableListOf<Int>()

    fun sample() {
        samples += runCatching { recorder?.maxAmplitude }.getOrNull() ?: 0
    }

    // 36 batang, nilai 1-9, dipakai untuk gambar gelombang.
    // Batang paling keras selalu bernilai 9 dan sisanya relatif terhadapnya, jadi gelombang tetap bervariasi.
    private fun levels(): String {
        val n = samples.size
        if (n == 0) return ""
        val values = (0 until 36).map { i ->
            if (n >= 36) {
                // rata-rata sampel dalam satu batang (lebih halus daripada puncaknya saja)
                val from = i * n / 36
                val to = maxOf(from + 1, (i + 1) * n / 36).coerceAtMost(n)
                samples.subList(from, to).average()
            } else {
                // sampel sedikit: interpolasi agar batang tidak berundak sama tinggi
                val pos = if (n == 1) 0.0 else i * (n - 1) / 35.0
                val lo = pos.toInt().coerceAtMost(n - 1)
                val hi = (lo + 1).coerceAtMost(n - 1)
                samples[lo] * (1 - (pos - lo)) + samples[hi] * (pos - lo)
            }
        }
        val top = (values.maxOrNull() ?: 0.0).coerceAtLeast(1.0)
        return values.joinToString("") { Math.pow(it / top, 0.8).times(9).toInt().coerceIn(1, 9).toString() }
    }
    private val file get() = File(voiceFolder(context, true), "recording.m4a")

    @Suppress("DEPRECATION")
    fun start() {
        VoicePlayer.stop()
        error = ""
        seconds = 0
        samples.clear()
        runCatching {
            recorder = (if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()).apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(32_000)
                setAudioSamplingRate(44_100)
                setOutputFile(file.path)
                prepare()
                start()
            }
            active = true
            recording = true
        }.onFailure { release() }
    }

    // false = rekaman terlalu pendek atau rusak
    private fun stop(): Boolean {
        if (!recording) return true
        recording = false
        val ok = runCatching { recorder?.stop() }.isSuccess
        release()
        return ok && seconds >= 1
    }

    fun release() {
        recorder?.release()
        recorder = null
    }

    fun cancel() {
        if (busy) return // sedang mengirim: biarkan selesai
        stop()
        release()
        file.delete()
        active = false
    }

    suspend fun send() {
        if (busy) return
        if (!stop()) return cancel()
        busy = true
        error = ""
        // kolom pesan langsung kembali normal; proses mengirim tampil di lingkaran Play pada gelembung
        uploadSeconds = seconds
        uploadLevels = levels()
        uploadProgress = 0f
        uploading = true
        active = false
        // Baris rekaman hilang dari layar begitu active = false, dan cakupan coroutine tombol kirim ikut dibatalkan.
        // NonCancellable menjaga proses kirim tetap berjalan sampai selesai, bukan berhenti di tengah dan dianggap gagal.
        withContext(NonCancellable) {
            runCatching {
                val url = withContext(Dispatchers.IO) { uploadVoice(file) { uploadProgress = it } }
                file.renameTo(File(voiceFolder(context, true), "VN_" + url.substringAfterLast('/') + ".m4a"))
                val message = FirebaseFirestore.getInstance()
                    .collection("chats").document(chatId).collection("messages").document()
                message.setL(mapOf(
                    "senderId" to me, "text" to "$VN$seconds|$url#${levels()}", "time" to FieldValue.serverTimestamp(),
                    "expiresAt" to Timestamp(Date(System.currentTimeMillis() + 30L * 86_400_000))
                ), "PM/kirim-voice-note").addOnSuccessListener { sendPush(chatId, message.id) }
            }.onSuccess {
                ChatSounds.play(context, ChatSound.SEND)
            }.onFailure {
                // kembali ke bar rekaman agar bisa dicoba lagi
                DebugLog.aksi("Kirim pesan suara gagal: ${it::class.simpleName}: ${it.message}")
                error = "Gagal mengirim, coba lagi"
                active = true
            }
            uploading = false
            busy = false
        }
    }
}

private fun uploadVoice(file: File, onProgress: (Float) -> Unit): String {
    val user = FirebaseAuth.getInstance().currentUser ?: error("Belum masuk")
    val token = Tasks.await(user.getIdToken(false)).token
    val t0 = System.currentTimeMillis()
    val conn = URL("$PUSH_URL/media").openConnection() as HttpURLConnection
    conn.requestMethod = "POST"
    conn.doOutput = true
    conn.connectTimeout = 15000
    conn.setRequestProperty("Authorization", "Bearer $token")
    conn.setRequestProperty("Content-Type", "audio/mp4")
    // ditulis per bagian agar kemajuan unggah bisa ditampilkan di lingkaran Play
    conn.setFixedLengthStreamingMode(file.length())
    conn.outputStream.use { out ->
        file.inputStream().use { input ->
            val buffer = ByteArray(8 * 1024)
            val total = file.length().coerceAtLeast(1L)
            var sent = 0L
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                sent += n
                onProgress(sent.toFloat() / total)
            }
        }
    }
    val code = conn.responseCode
    DebugLog.http("PM/unggah-voice-note", "POST", "$PUSH_URL/media", code, System.currentTimeMillis() - t0, file.length())
    check(code == 200) { "Upload $code" }
    return JSONObject(conn.inputStream.bufferedReader().readText()).getString("url")
}

@Composable
fun rememberVoiceRecorder(me: String, chatId: String): Pair<VoiceRecorder, () -> Unit> {
    val context = LocalContext.current
    val recorder = remember(chatId) { VoiceRecorder(context.applicationContext, me, chatId) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) recorder.start()
    }
    DisposableEffect(chatId) {
        onDispose {
            recorder.cancel()
            VoicePlayer.stop()
        }
    }
    return recorder to {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        ) recorder.start() else ask.launch(Manifest.permission.RECORD_AUDIO)
    }
}

@Composable
fun MicIcon(color: Color, iconSize: androidx.compose.ui.unit.Dp = 24.dp) {
    Canvas(Modifier.size(iconSize)) {
        val w = size.width
        val line = Stroke(w * 0.09f)
        drawRoundRect(color, Offset(w * 0.36f, w * 0.06f), Size(w * 0.28f, w * 0.52f), CornerRadius(w * 0.14f))
        drawArc(color, 0f, 180f, false, Offset(w * 0.22f, w * 0.18f), Size(w * 0.56f, w * 0.54f), style = line)
        drawLine(color, Offset(w / 2, w * 0.72f), Offset(w / 2, w * 0.92f), w * 0.09f)
    }
}

// Baris saat merekam: buang, waktu, kirim
@Composable
fun RecordingBar(recorder: VoiceRecorder) {
    val scope = rememberCoroutineScope()
    LaunchedEffect(recorder.recording) {
        var ticks = 0
        while (recorder.recording) {
            delay(100)
            if (!recorder.recording) break
            recorder.sample()
            if (++ticks % 10 == 0) {
                recorder.seconds++
                if (recorder.seconds >= 120) scope.launch { recorder.send() }
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).clip(CircleShape).background(Color.White).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton({ recorder.cancel() }, enabled = !recorder.busy) {
                Icon(Icons.Filled.Delete, "Batalkan", tint = Color(0xFFEF4444))
            }
            Text(
                recorder.error.ifEmpty {
                    if (recorder.busy) "Mengirim…" else "● Merekam ${clock(recorder.seconds)}"
                },
                color = Color(0xFF1F2937)
            )
        }
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier.size(52.dp).clip(CircleShape).background(Color(0xFF0072FF))
                .clickable(enabled = !recorder.busy) { scope.launch { recorder.send() } },
            contentAlignment = Alignment.Center
        ) { Icon(Icons.AutoMirrored.Filled.Send, "Kirim", tint = Color.White) }
    }
}

// Satu pemutar untuk seluruh chat
private object VoicePlayer {
    var current by mutableStateOf("")
        private set
    var progress by mutableStateOf(0f)
    var position by mutableIntStateOf(0)
    var speed by mutableStateOf(1f)
    private var player: MediaPlayer? = null

    fun toggle(path: String) {
        if (current == path) return stop()
        stop()
        runCatching {
            player = MediaPlayer().apply {
                setDataSource(path)
                prepare()
                setOnCompletionListener { this@VoicePlayer.stop() }
                start()
                if (speed != 1f) playbackParams = playbackParams.setSpeed(speed)
            }
            current = path
        }.onFailure { stop() }
    }

    fun nextSpeed() {
        speed = when (speed) { 1f -> 1.5f; 1.5f -> 2f; else -> 1f }
        player?.let { runCatching { it.playbackParams = it.playbackParams.setSpeed(speed) } }
    }

    fun seekTo(fraction: Float) {
        player?.let { it.seekTo((it.duration * fraction.coerceIn(0f, 1f)).toInt()) }
        update()
    }

    fun update() {
        player?.let {
            if (it.duration > 0) progress = it.currentPosition.toFloat() / it.duration
            position = it.currentPosition / 1000
        }
    }

    fun stop() {
        player?.release()
        player = null
        current = ""
        progress = 0f
        position = 0
    }
}

private val ownPhotos = mutableMapOf<String, User>()

// Tampilan seperti WhatsApp: foto + ikon mikrofon, tombol putar, gelombang yang bisa digeser, durasi
@Composable
fun VoiceBubble(
    text: String, mine: Boolean, color: Color, partner: User?, uploading: Float? = null,
    meta: @Composable () -> Unit = {}
) {
    val voice = parseVoice(text) ?: return
    val url = voice.url
    val context = LocalContext.current
    var file by remember(url) {
        mutableStateOf<File?>(
            File(voiceFolder(context, mine), "VN_" + url.substringAfterLast('/') + ".m4a").takeIf { it.exists() }
        )
    }
    var status by remember(url) { mutableStateOf("Mengunduh…") }
    var attempt by remember(url) { mutableIntStateOf(0) }
    // foto sendiri dibaca sekali saja
    val me = FirebaseAuth.getInstance().currentUser?.uid ?: ""
    var sender by remember(mine) { mutableStateOf(partner ?: ownPhotos[me] ?: User(me, "")) }
    LaunchedEffect(mine) {
        if (mine && me !in ownPhotos) FirebaseFirestore.getInstance().collection("users").document(me).getL("PM/foto-pengirim")
            .addOnSuccessListener { ownPhotos[me] = it.toUser(); sender = it.toUser() }
    }
    val started = rememberStarted()
    LaunchedEffect(url, attempt) {
        if (file != null || uploading != null) return@LaunchedEffect
        // diunduh hanya saat PM terbuka dan aplikasi tampil, tidak di latar
        snapshotFlow { started.value }.first { it }
        File(voiceFolder(context, mine), "VN_" + url.substringAfterLast('/') + ".m4a").takeIf { it.exists() }
            ?.let { file = it; return@LaunchedEffect }
        withContext(Dispatchers.IO) {
            runCatching {
                val target = File(voiceFolder(context, mine), "VN_" + url.substringAfterLast('/') + ".m4a")
                val t0 = System.currentTimeMillis()
                val conn = URL(url).openConnection() as HttpURLConnection
                val code = conn.responseCode
                if (code == 404) {
                    DebugLog.http("PM/unduh-voice-note", "GET", url, code, System.currentTimeMillis() - t0)
                    error("Pesan suara kedaluwarsa")
                }
                val part = File(target.path + ".part")
                conn.inputStream.use { input -> part.outputStream().use { input.copyTo(it) } }
                DebugLog.http("PM/unduh-voice-note", "GET", url, code, System.currentTimeMillis() - t0, part.length())
                part.renameTo(target)
                target
            }
        }.onSuccess { file = it }.onFailure {
            status = if (it.message == "Pesan suara kedaluwarsa") it.message!! else "Gagal, ketuk untuk ulangi"
        }
    }
    val ready = file
    val playing = ready != null && VoicePlayer.current == ready.path
    LaunchedEffect(playing) {
        while (playing) {
            VoicePlayer.update()
            delay(100)
        }
    }
    val bars = remember(voice.levels, url) {
        val raw = List(36) { i ->
            voice.levels.getOrNull(i)?.digitToIntOrNull()
                ?: (Math.abs((url.hashCode() * (i + 7) * 31) ushr 3) % 8 + 1)
        }
        // pesan lama pun ditarik agar batang terkeras memenuhi tinggi gelombang
        val top = (raw.maxOrNull() ?: 9).coerceAtLeast(1)
        raw.map { it.coerceAtLeast(1) * 9f / top }
    }
    val progress = if (playing) VoicePlayer.progress else 0f
    fun toggle() {
        if (uploading != null) return
        if (ready != null) VoicePlayer.toggle(ready.path) else { status = "Mengunduh…"; attempt++ }
    }

    // Susunan ala WhatsApp: foto besar di kiri (ikon mik menempel di luar foto), lalu tombol Play polos dan gelombang
    // yang sama-sama berpusat dengan foto; durasi tepat di bawah awal gelombang, jam dan centang di kanan bawah.
    Row(Modifier.width(250.dp).height(50.dp), verticalAlignment = Alignment.CenterVertically) {
        // foto pengirim; saat memutar berganti tombol kecepatan
        Box(Modifier.size(50.dp), contentAlignment = Alignment.Center) {
            if (playing) Box(
                Modifier.size(44.dp).clip(CircleShape).background(color.copy(alpha = 0.2f))
                    .clickable { VoicePlayer.nextSpeed() },
                contentAlignment = Alignment.Center
            ) {
                Text(if (VoicePlayer.speed == 1f) "1x" else "${VoicePlayer.speed}x", color = color,
                    fontSize = 14.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
            } else {
                Avatar(sender, 50)
                // ikon mik tanpa lingkaran, sedikit keluar dari tepi foto
                Box(Modifier.align(Alignment.BottomEnd).offset(x = 7.dp, y = 2.dp)) {
                    MicIcon(color.copy(alpha = 0.85f), 20.dp)
                }
            }
        }
        androidx.compose.foundation.layout.Spacer(Modifier.width(12.dp))
        Box(Modifier.weight(1f).fillMaxHeight()) {
            // tombol Play dan gelombang: titik tengahnya sejajar dengan foto
            Row(
                Modifier.fillMaxWidth().height(36.dp).align(Alignment.TopStart).offset(y = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(40.dp).clickable(enabled = uploading == null) { toggle() },
                    contentAlignment = Alignment.Center
                ) {
                    if (uploading != null) {
                        val spin by androidx.compose.animation.core.rememberInfiniteTransition(label = "vn-upload")
                            .animateFloat(
                                0f, 360f,
                                androidx.compose.animation.core.infiniteRepeatable(
                                    androidx.compose.animation.core.tween(1100, easing = androidx.compose.animation.core.LinearEasing)
                                ),
                                label = "vn-spin"
                            )
                        // saat mengunggah, tempat Play menampilkan cincin kemajuan
                        Canvas(Modifier.size(36.dp)) {
                            val stroke = 3.dp.toPx()
                            val topLeft = Offset(stroke / 2, stroke / 2)
                            val arc = Size(size.width - stroke, size.height - stroke)
                            drawArc(color.copy(alpha = 0.25f), 0f, 360f, false, topLeft, arc, style = Stroke(stroke))
                            drawArc(color, -90f + spin, maxOf(uploading, 0.1f) * 360f, false, topLeft, arc,
                                style = Stroke(stroke, cap = StrokeCap.Round))
                        }
                        Icon(Icons.Filled.KeyboardArrowUp, "Mengirim", Modifier.size(22.dp), color)
                    } else if (playing) Canvas(Modifier.size(16.dp)) {
                        val w = size.width
                        drawRect(color, Offset(w * 0.1f, 0f), Size(w * 0.3f, w))
                        drawRect(color, Offset(w * 0.6f, 0f), Size(w * 0.3f, w))
                    } else Icon(Icons.Filled.PlayArrow, "Putar", Modifier.size(40.dp), color.copy(alpha = 0.9f))
                }
                androidx.compose.foundation.layout.Spacer(Modifier.width(4.dp))
                Canvas(
                    Modifier.weight(1f).height(30.dp)
                        .pointerInput(ready?.path) {
                            detectTapGestures { if (VoicePlayer.current == ready?.path) VoicePlayer.seekTo(it.x / size.width) }
                        }
                        .pointerInput(ready?.path) {
                            detectHorizontalDragGestures { change, _ ->
                                change.consume()
                                if (VoicePlayer.current == ready?.path) VoicePlayer.seekTo(change.position.x / size.width)
                            }
                        }
                ) {
                    val thumb = 6.dp.toPx()
                    val start = thumb * 2 + 2.dp.toPx() // batang mulai setelah titik penggeser
                    val gap = (size.width - start) / bars.size
                    val minimum = 4.dp.toPx()
                    val cy = size.height / 2
                    bars.forEachIndexed { i, level ->
                        val h = minimum + level / 9f * (size.height - minimum)
                        val x = start + i * gap + gap / 2
                        drawLine(
                            if (i.toFloat() / bars.size < progress) color else color.copy(alpha = 0.4f),
                            Offset(x, cy - h / 2), Offset(x, cy + h / 2), gap * 0.55f, StrokeCap.Round
                        )
                    }
                    // titik penggeser selalu tampil: di awal saat diam, bergeser saat memutar
                    drawCircle(color, thumb, Offset(thumb + progress * (size.width - thumb * 2), cy))
                }
            }
            // durasi di bawah awal gelombang, jam dan centang di kanan
            Row(
                Modifier.fillMaxWidth().align(Alignment.BottomStart).padding(start = 44.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween
            ) {
                Text(
                    if (ready == null && uploading == null) status else clock(if (playing) VoicePlayer.position else voice.seconds),
                    color = color.copy(alpha = 0.8f), fontSize = 11.sp
                )
                meta()
            }
        }
    }
}
