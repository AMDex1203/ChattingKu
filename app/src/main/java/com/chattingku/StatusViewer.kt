package com.chattingku

import android.content.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.shape.RoundedCornerShape
import android.widget.FrameLayout
import android.view.Gravity
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import android.widget.VideoView
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Path
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Date

@Composable
internal fun StatusViewer(
    user: User, me: String, friends: List<User>, status: Status,
    onClose: () -> Unit, onDelete: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = FirebaseFirestore.getInstance()
    val mine = user.id == me
    var file by remember(status.media) { mutableStateOf<File?>(null) }
    var menu by remember { mutableStateOf(false) }
    var panel by remember { mutableStateOf("") } // reply, viewers, profile, report
    var reply by remember { mutableStateOf("") }
    var progress by remember { mutableStateOf(0f) }
    var player by remember { mutableStateOf<VideoView?>(null) }
    var viewers by remember { mutableStateOf(listOf<String>()) }
    val paused = menu || panel.isNotEmpty()
    DebugPanel("STATUS VIEWER", "status milik ${user.name} | mine=$mine")
    val stopped by rememberUpdatedState(paused)
    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    LaunchedEffect(status.media) {
        if (status.media.isNotEmpty()) withContext(Dispatchers.IO) {
            runCatching { downloadStatus(context, status.media) }
        }.onSuccess { file = it }.onFailure { toast("Status tidak bisa dimuat") }
    }
    // teman: catat sudah dilihat. pemilik: ambil daftar yang melihat
    LaunchedEffect(user.id, status.time.time) {
        // mencatat sudah dilihat cukup sekali, tidak diulang saat kembali dari latar
        if (!mine) db.collection("statuses").document(user.id).collection("views").document(me)
            .setL(mapOf("statusTime" to status.time.time, "time" to FieldValue.serverTimestamp()), "Status/catat-dilihat")
    }
    OnlyWhenStarted(user.id, status.time.time, mine) {
        if (!mine) emptyList()
        else listOf(
            db.collection("statuses").document(user.id).collection("views")
                .whereEqualTo("statusTime", status.time.time)
                .listenL("Status/daftar-penonton") { snap, _ -> viewers = snap?.documents?.map { it.id } ?: emptyList() }
        )
    }
    // video diputar otomatis; foto dan teks tampil 5 detik
    LaunchedEffect(paused, file, player) {
        val video = player
        if (paused) { video?.pause(); return@LaunchedEffect }
        if (status.media.isNotEmpty() && file == null) return@LaunchedEffect
        if (status.video) {
            video?.start()
            while (video != null) {
                if (video.duration > 0) progress = video.currentPosition.toFloat() / video.duration
                delay(50)
            }
        } else {
            while (progress < 1f) { delay(50); progress += 0.01f }
            onClose()
        }
    }

    fun shareFile(): File? = file?.let { source ->
        val target = File(context.cacheDir, "share/status." + if (status.video) "mp4" else "jpg")
        target.parentFile?.mkdirs()
        source.copyTo(target, overwrite = true)
    }
    val type = if (status.video) "video/mp4" else "image/jpeg"

    fun forward() {
        val send = Intent(Intent.ACTION_SEND)
        if (status.media.isEmpty()) send.setType("text/plain").putExtra(Intent.EXTRA_TEXT, status.text)
        else {
            val copy = shareFile() ?: run { toast("Tunggu media selesai dimuat"); return }
            send.setType(type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).putExtra(Intent.EXTRA_STREAM,
                FileProvider.getUriForFile(context, context.packageName + ".files", copy))
        }
        context.startActivity(Intent.createChooser(send, "Teruskan status"))
    }

    fun save() {
        if (status.media.isEmpty()) {
            context.getSystemService(ClipboardManager::class.java)
                .setPrimaryClip(ClipData.newPlainText("status", status.text))
            toast("Teks status disalin")
            return
        }
        val source = file
        if (source == null) { toast("Tunggu media selesai dimuat"); return }
        if (Build.VERSION.SDK_INT < 29) { toast("Simpan butuh Android 10 ke atas"); return }
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, "ChattingKu_${System.currentTimeMillis()}")
                        put(MediaStore.MediaColumns.MIME_TYPE, type)
                        put(MediaStore.MediaColumns.RELATIVE_PATH,
                            (if (status.video) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES) + "/ChattingKu")
                    }
                    val base = if (status.video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                        else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    val uri = context.contentResolver.insert(base, values)!!
                    context.contentResolver.openOutputStream(uri)!!.use { out -> source.inputStream().use { it.copyTo(out) } }
                }.isSuccess
            }
            toast(if (ok) "Tersimpan di galeri" else "Gagal menyimpan")
        }
    }

    fun sendReply() {
        val chatId = listOf(me, user.id).sorted().joinToString("_")
        val label = status.text.ifEmpty { if (status.video) "Video" else "Foto" }.take(80)
        val message = db.collection("chats").document(chatId).collection("messages").document()
        message.setL(mapOf(
            "senderId" to me, "text" to "↪ Status: $label\n${reply.trim()}".take(1000),
            "time" to FieldValue.serverTimestamp(),
            "expiresAt" to com.google.firebase.Timestamp(Date(System.currentTimeMillis() + 30L * 86_400_000))
        ), "Status/balas-status").addOnSuccessListener { sendPush(chatId, message.id) }
            .addOnFailureListener { toast("Gagal mengirim balasan") }
        reply = ""
        panel = ""
        toast("Balasan terkirim")
    }

    fun report(reason: String) {
        db.collection("reports").addL(mapOf(
            "from" to me, "about" to user.id, "reason" to reason, "text" to status.text,
            "media" to status.media, "time" to FieldValue.serverTimestamp()
        ), "Status/laporkan").addOnSuccessListener { toast("Laporan terkirim") }.addOnFailureListener { toast("Gagal melapor") }
        panel = ""
    }

    // diukur di jendela utama, karena di dalam dialog nilainya bisa nol
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        FullScreenDialog()
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val ready = file
                if (status.media.isEmpty()) Text(status.text, Modifier.padding(24.dp),
                    color = Color.White, fontSize = 24.sp, textAlign = TextAlign.Center)
                else if (ready == null) CircularProgressIndicator()
                else if (status.video) AndroidView({ ctx ->
                    val video = FillVideoView(ctx).apply {
                        setVideoPath(ready.path)
                        setOnPreparedListener {
                            setVideoSize(it.videoWidth, it.videoHeight)
                            if (!stopped) start()
                        }
                        setOnCompletionListener { onClose() }
                        player = this
                    }
                    FrameLayout(ctx).apply {
                        addView(video, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
                    }
                }, Modifier.fillMaxSize())
                else {
                    val image = remember(ready) { BitmapFactory.decodeFile(ready.path)?.asImageBitmap() }
                    if (image != null) Image(image, null, Modifier.fillMaxSize(),
                        contentScale = if (image.height > image.width) ContentScale.Crop else ContentScale.Fit)
                }
            }
            // geser ke atas untuk membalas, ke bawah untuk menutup
            Box(Modifier.fillMaxSize().pointerInput(mine) {
                var drag = 0f
                detectVerticalDragGestures(
                    onDragStart = { drag = 0f },
                    onDragEnd = {
                        if (drag < -100f && !mine) panel = "reply" else if (drag > 200f) onClose()
                    }
                ) { _, amount -> drag += amount }
            }.clickable(enabled = panel == "reply") { panel = "" })

            Column(Modifier.fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.6f), Color.Transparent)))
                .padding(start = 12.dp, end = 12.dp, top = top + 8.dp, bottom = 24.dp)) {
                LinearProgressIndicator({ progress }, Modifier.fillMaxWidth().height(3.dp),
                    color = Color.White, trackColor = Color.White.copy(alpha = 0.3f),
                    gapSize = 0.dp, drawStopIndicator = {})
                Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(user, 40)
                    Text(user.name, Modifier.weight(1f).padding(start = 10.dp),
                        color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Box {
                        IconButton({ menu = true }) { Icon(Icons.Filled.MoreVert, "Menu", tint = Color.White) }
                        DropdownMenu(menu, { menu = false }) {
                            fun close(action: () -> Unit): () -> Unit = { menu = false; action() }
                            if (mine) {
                                DropdownMenuItem({ Text("Hapus") }, close(onDelete))
                                DropdownMenuItem({ Text("Simpan") }, close { save() })
                                DropdownMenuItem({ Text("Teruskan") }, close { forward() })
                            } else {
                                DropdownMenuItem({ Text("Teruskan") }, close { forward() })
                                DropdownMenuItem({ Text("Lihat teman") }, close { panel = "profile" })
                                DropdownMenuItem({ Text("Laporkan") }, close { panel = "report" })
                            }
                        }
                    }
                }
            }

            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f))))
                .then(if (panel == "reply") Modifier.imePadding() else Modifier.padding(bottom = bottom))
                .padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                if (panel != "reply" && status.media.isNotEmpty() && status.text.isNotEmpty())
                    Text(status.text, color = Color.White, textAlign = TextAlign.Center)
                if (mine) Row(Modifier.fillMaxWidth().clickable { panel = "viewers" }.padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    EyeIcon()
                    Text("  ${viewers.size}", color = Color.White, fontSize = 16.sp)
                } else if (panel == "reply") Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(reply, { reply = it.take(800) }, Modifier.weight(1f),
                        placeholder = { Text("Balas…") }, maxLines = 4,
                        shape = RoundedCornerShape(26.dp), colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = Color.Black.copy(alpha = 0.7f),
                            unfocusedContainerColor = Color.Black.copy(alpha = 0.7f),
                            focusedPlaceholderColor = Color.LightGray,
                            unfocusedPlaceholderColor = Color.LightGray,
                            focusedTextColor = Color.White, unfocusedTextColor = Color.White))
                    IconButton({ sendReply() }, enabled = reply.isNotBlank()) {
                        Icon(Icons.Filled.Send, "Kirim", tint = Color.White)
                    }
                } else Text("︿\nBalas", Modifier.clickable { panel = "reply" }.padding(8.dp),
                    color = Color.White, textAlign = TextAlign.Center)
            }
        }

        if (panel == "viewers") AlertDialog({ panel = "" }, confirmButton = {},
            title = { Text("Dilihat oleh ${viewers.size}") },
            text = {
                Column {
                    if (viewers.isEmpty()) Text("Belum ada yang melihat.")
                    friends.filter { it.id in viewers }.forEach {
                        Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Avatar(it, 36); Text("  ${it.name}")
                        }
                    }
                }
            })
        if (panel == "profile") AlertDialog({ panel = "" }, confirmButton = {},
            title = { Text(user.name) },
            text = {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Avatar(user, 96)
                    Text(user.about.ifBlank { DEFAULT_ABOUT }, Modifier.padding(top = 12.dp))
                }
            })
        if (panel == "report") AlertDialog({ panel = "" }, confirmButton = {},
            title = { Text("Laporkan status") },
            text = {
                Column {
                    listOf("Spam", "Konten tidak pantas", "Pelecehan", "Penipuan").forEach {
                        TextButton({ report(it) }) { Text(it) }
                    }
                }
            })
    }
}

@Composable
private fun EyeIcon() {
    Canvas(Modifier.size(24.dp).semantics { contentDescription = "Dilihat" }) {
        val w = size.width
        val h = size.height
        val line = Stroke(w * 0.08f, cap = StrokeCap.Round)
        val outline = Path().apply {
            moveTo(w * 0.05f, h / 2)
            quadraticBezierTo(w / 2, h * 0.05f, w * 0.95f, h / 2)
            quadraticBezierTo(w / 2, h * 0.95f, w * 0.05f, h / 2)
            close()
        }
        drawPath(outline, Color.White, style = line)
        drawCircle(Color.White, w * 0.13f)
    }
}
