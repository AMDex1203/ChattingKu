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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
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

private fun parseVoice(text: String): Pair<Int, String>? {
    if (!text.startsWith(VN)) return null
    val parts = text.removePrefix(VN).split("|", limit = 2)
    val seconds = parts[0].toIntOrNull() ?: return null
    return parts.getOrNull(1)?.takeIf { it.startsWith("$PUSH_URL/media/") }?.let { seconds to it }
}

fun isVoice(text: String) = parseVoice(text) != null

private fun clock(seconds: Int) = "%d:%02d".format(seconds / 60, seconds % 60)

fun voiceLabel(text: String) = parseVoice(text)?.let { "🎤 Pesan suara (${clock(it.first)})" } ?: text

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
    var error by mutableStateOf("")
        private set
    private var recorder: MediaRecorder? = null
    private val file get() = File(voiceFolder(context, true), "recording.m4a")

    @Suppress("DEPRECATION")
    fun start() {
        VoicePlayer.stop()
        error = ""
        seconds = 0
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
        runCatching {
            val url = withContext(Dispatchers.IO) { uploadVoice(file) }
            file.renameTo(File(voiceFolder(context, true), "VN_" + url.substringAfterLast('/') + ".m4a"))
            val message = FirebaseFirestore.getInstance()
                .collection("chats").document(chatId).collection("messages").document()
            message.set(mapOf(
                "senderId" to me, "text" to "$VN$seconds|$url", "time" to FieldValue.serverTimestamp(),
                "expiresAt" to Timestamp(Date(System.currentTimeMillis() + 30L * 86_400_000))
            )).addOnSuccessListener { sendPush(chatId, message.id) }
        }.onSuccess { active = false }
            .onFailure { error = "Gagal mengirim, coba lagi" }
        busy = false
    }
}

private fun uploadVoice(file: File): String {
    val user = FirebaseAuth.getInstance().currentUser ?: error("Belum masuk")
    val token = Tasks.await(user.getIdToken(false)).token
    val conn = URL("$PUSH_URL/media").openConnection() as HttpURLConnection
    conn.requestMethod = "POST"
    conn.doOutput = true
    conn.connectTimeout = 15000
    conn.setRequestProperty("Authorization", "Bearer $token")
    conn.setRequestProperty("Content-Type", "audio/mp4")
    conn.outputStream.use { out -> file.inputStream().use { it.copyTo(out) } }
    check(conn.responseCode == 200) { "Upload ${conn.responseCode}" }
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
fun MicIcon(color: Color) {
    Canvas(Modifier.size(24.dp)) {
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
        while (recorder.recording) {
            delay(1000)
            if (recorder.recording) recorder.seconds++
            if (recorder.seconds >= 120) scope.launch { recorder.send() }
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
            }
            current = path
        }.onFailure { stop() }
    }

    fun update() {
        player?.let { if (it.duration > 0) progress = it.currentPosition.toFloat() / it.duration }
    }

    fun stop() {
        player?.release()
        player = null
        current = ""
        progress = 0f
    }
}

@Composable
fun VoiceBubble(text: String, mine: Boolean, color: Color) {
    val (seconds, url) = parseVoice(text) ?: return
    val context = LocalContext.current
    // kalau sudah pernah diunduh, langsung siap tanpa tulisan "Mengunduh"
    var file by remember(url) {
        mutableStateOf<File?>(
            File(voiceFolder(context, mine), "VN_" + url.substringAfterLast('/') + ".m4a").takeIf { it.exists() }
        )
    }
    var status by remember(url) { mutableStateOf("Mengunduh…") }
    var attempt by remember(url) { mutableIntStateOf(0) }
    LaunchedEffect(url, attempt) {
        withContext(Dispatchers.IO) {
            runCatching {
                val target = File(voiceFolder(context, mine), "VN_" + url.substringAfterLast('/') + ".m4a")
                if (!target.exists()) {
                    val conn = URL(url).openConnection() as HttpURLConnection
                    if (conn.responseCode == 404) error("Pesan suara kedaluwarsa")
                    val part = File(target.path + ".part")
                    conn.inputStream.use { input -> part.outputStream().use { input.copyTo(it) } }
                    part.renameTo(target)
                }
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
    Row(Modifier.width(220.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(40.dp).clip(CircleShape).background(color.copy(alpha = 0.15f)).clickable {
                if (ready != null) VoicePlayer.toggle(ready.path)
                else { status = "Mengunduh…"; attempt++ }
            },
            contentAlignment = Alignment.Center
        ) {
            if (playing) Canvas(Modifier.size(16.dp)) {
                val w = size.width
                drawRect(color, Offset(w * 0.15f, 0f), Size(w * 0.25f, w))
                drawRect(color, Offset(w * 0.6f, 0f), Size(w * 0.25f, w))
            } else Icon(Icons.Filled.PlayArrow, "Putar", tint = color)
        }
        Column(Modifier.padding(start = 10.dp)) {
            LinearProgressIndicator(
                { if (playing) VoicePlayer.progress else 0f }, Modifier.fillMaxWidth(),
                color = color, trackColor = color.copy(alpha = 0.3f),
                gapSize = 0.dp, drawStopIndicator = {}
            )
            Text(if (ready == null) status else clock(seconds), color = color.copy(alpha = 0.8f), fontSize = 11.sp)
        }
    }
}
