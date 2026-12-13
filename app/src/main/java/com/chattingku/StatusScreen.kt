package com.chattingku

import android.content.Context
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.filled.Add
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import android.media.MediaMetadataRetriever
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.android.gms.tasks.Tasks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class Status(val text: String, val time: Date, val media: String, val video: Boolean)

private const val DAY = 86_400_000L
private const val MAX_BYTES = 20 * 1024 * 1024

@Composable
fun StatusPage(myself: User, friends: List<User>, onOpen: (User) -> Unit) {
    val db = FirebaseFirestore.getInstance()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var statuses by remember { mutableStateOf(mapOf<String, Status>()) }
    var editing by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<User?>(null) }
    var picked by remember { mutableStateOf<Uri?>(null) }
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val ids = friends.map { it.id } + myself.id
    val doc = db.collection("statuses").document(myself.id)
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { picked = it ?: picked }

    // bersihkan salinan status di HP yang sudah lewat 24 jam
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            context.cacheDir.listFiles()?.filter {
                it.name.startsWith("status_") && System.currentTimeMillis() - it.lastModified() > DAY
            }?.forEach { it.delete() }
        }
    }
    DisposableEffect(ids) {
        val regs = ids.map { id ->
            db.collection("statuses").document(id).addSnapshotListener { snap, _ ->
                val text = snap?.getString("text") ?: ""
                val media = snap?.getString("media") ?: ""
                val time = snap?.getTimestamp("time", com.google.firebase.firestore.DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()
                statuses = if ((text.isNotBlank() || media.isNotEmpty()) && time != null &&
                    System.currentTimeMillis() - time.time < DAY
                ) statuses + (id to Status(text, time, media, snap?.getBoolean("video") == true)) else statuses - id
            }
        }
        onDispose { regs.forEach { it.remove() } }
    }

    val mine = statuses[myself.id]
    val updates = friends.filter { it.id in statuses }.sortedByDescending { statuses[it.id]?.time }

    fun share() {
        val uri = picked
        val old = mine?.media ?: ""
        busy = true
        error = ""
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val data = mutableMapOf<String, Any>("text" to input.trim(), "time" to FieldValue.serverTimestamp())
                    if (uri != null) {
                        val video = context.contentResolver.getType(uri)?.startsWith("video") == true
                        data["media"] = upload(context, uri, video)
                        data["video"] = video
                    }
                    Tasks.await(doc.set(data), 15, java.util.concurrent.TimeUnit.SECONDS)
                    if (old.isNotEmpty()) runCatching { deleteMedia(old) }
                }
            }.onSuccess { editing = false; picked = null }
                .onFailure { error = it.message ?: "Gagal mengunggah" }
            busy = false
        }
    }

    val seenStore = remember { context.getSharedPreferences("status_seen", Context.MODE_PRIVATE) }
    var seen by remember { mutableStateOf(seenStore.all.keys.toSet()) }
    fun view(u: User) {
        statuses[u.id]?.let {
            val key = "${u.id}_${it.time.time}"
            seenStore.edit().putBoolean(key, true).apply()
            seen = seen + key
        }
        viewing = u
    }
    fun create() { input = ""; picked = null; error = ""; editing = true }

    Column(Modifier.fillMaxSize()) {
        Text("Status", Modifier.padding(16.dp, 14.dp, 16.dp, 10.dp), fontSize = 22.sp, fontWeight = FontWeight.Bold)
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                StatusCard(myself, mine, if (mine == null) "Tambah status" else "Status saya",
                    seen = true, onAdd = ::create) { if (mine != null) view(myself) else create() }
            }
            items(updates, key = { it.id }) { u ->
                val status = statuses[u.id] ?: return@items
                StatusCard(u, status, u.name, "${u.id}_${status.time.time}" in seen) { view(u) }
            }
        }
        if (updates.isEmpty()) Text("Belum ada status dari teman.", Modifier.padding(16.dp))
    }

    viewing?.let { u ->
        statuses[u.id]?.let { status ->
        Dialog({ viewing = null }, DialogProperties(usePlatformDefaultWidth = false)) {
            Column(Modifier.fillMaxSize().background(Color.Black).padding(16.dp)) {
                Text(u.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (status.media.isNotEmpty()) StatusMedia(status.media, status.video)
                    else Text(status.text, color = Color.White, fontSize = 24.sp, textAlign = TextAlign.Center)
                }
                if (status.media.isNotEmpty() && status.text.isNotEmpty())
                    Text(status.text, Modifier.fillMaxWidth(), color = Color.White, textAlign = TextAlign.Center)
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    TextButton({ viewing = null }) { Text("Tutup", color = Color.White) }
                    if (u.id != myself.id) Button({ viewing = null; onOpen(u) }) { Text("Balas") }
                    else Button({
                        viewing = null
                        doc.delete()
                        if (status.media.isNotEmpty()) scope.launch(Dispatchers.IO) {
                            runCatching { deleteMedia(status.media) }
                        }
                    }) { Text("Hapus") }
                }
            }
        }
    } }

    if (editing) AlertDialog(
        onDismissRequest = { if (!busy) editing = false },
        title = { Text("Status saya") },
        text = {
            Column {
                OutlinedTextField(input, { input = it.take(200) },
                    placeholder = { Text("Tulis status atau keterangan") }, maxLines = 4)
                OutlinedButton({
                    picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageAndVideo))
                }, enabled = !busy) { Text(if (picked == null) "Pilih foto / video" else "Media dipilih ✓ (ganti)") }
                Text("Terhapus otomatis setelah 24 jam. Video maks. 20 MB.", fontSize = 12.sp)
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                if (error.isNotEmpty()) Text(error, color = Color.Red)
            }
        },
        confirmButton = {
            Button({ share() }, enabled = !busy && (input.isNotBlank() || picked != null)) { Text("Bagikan") }
        },
        dismissButton = { TextButton({ editing = false }, enabled = !busy) { Text("Batal") } }
    )
}

@Composable
private fun StatusCard(
    user: User, status: Status?, label: String, seen: Boolean,
    onAdd: (() -> Unit)? = null, onClick: () -> Unit
) {
    val context = LocalContext.current
    var thumb by remember(status?.media) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(status?.media) {
        val url = status?.media.orEmpty()
        if (url.isNotEmpty()) thumb = withContext(Dispatchers.IO) {
            runCatching {
                val file = download(context, url)
                if (status?.video == true) MediaMetadataRetriever().run {
                    try { setDataSource(file.path); frameAtTime } finally { release() }
                } else BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = 3 })
            }.getOrNull()
        }
    }
    val back = if (status == null) Brush.verticalGradient(listOf(Color.White, Color(0xFFE3ECF7)))
        else Brush.verticalGradient(listOf(Color(0xFF00B4FF), Color(0xFF6A5BFF)))
    Box(Modifier.size(108.dp, 180.dp).clip(RoundedCornerShape(20.dp)).background(back).clickable(onClick = onClick)) {
        thumb?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        if (status != null) {
            if (status.media.isEmpty()) Text(status.text, Modifier.align(Alignment.Center).padding(8.dp),
                color = Color.White, fontSize = 14.sp, textAlign = TextAlign.Center, maxLines = 4)
            Box(Modifier.fillMaxSize().background(
                Brush.verticalGradient(0.6f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.6f))))
        }
        // cincin hijau = belum dilihat, abu-abu = sudah
        Box(Modifier.align(if (status == null) Alignment.Center else Alignment.TopStart).padding(8.dp)) {
            Box(
                if (status == null) Modifier
                else Modifier.border(2.5.dp, if (seen) Color.LightGray else Color(0xFF25D366), CircleShape).padding(4.dp)
            ) { Avatar(user, if (status == null) 56 else 38) }
            if (onAdd != null) Box(
                Modifier.align(Alignment.BottomEnd).size(22.dp).clip(CircleShape)
                    .background(Color(0xFF25D366)).clickable(onClick = onAdd),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Filled.Add, "Tambah status", Modifier.size(18.dp), Color.White) }
        }
        Text(label, Modifier.align(Alignment.BottomStart).padding(10.dp),
            color = if (status == null) Color.Black else Color.White,
            fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
    }
}

private fun download(context: Context, url: String): File {
    val target = File(context.cacheDir, "status_" + url.substringAfterLast('/'))
    if (!target.exists()) {
        // file sementara unik agar kartu dan penampil tidak saling menimpa
        val part = File.createTempFile("status_", ".part", context.cacheDir)
        URL(url).openStream().use { input -> part.outputStream().use { input.copyTo(it) } }
        part.renameTo(target)
    }
    return target
}

@Composable
private fun StatusMedia(url: String, video: Boolean) {
    val context = LocalContext.current
    var file by remember(url) { mutableStateOf<File?>(null) }
    var failed by remember(url) { mutableStateOf(false) }
    LaunchedEffect(url) {
        withContext(Dispatchers.IO) {
            runCatching { download(context, url) }
        }.onSuccess { file = it }.onFailure { failed = true }
    }
    val ready = file
    if (failed) Text("Status tidak bisa dimuat", color = Color.White)
    else if (ready == null) CircularProgressIndicator()
    else if (video) AndroidView({ ctx ->
        VideoView(ctx).apply {
            setMediaController(MediaController(ctx).also { it.setAnchorView(this) })
            setVideoPath(ready.path)
            start()
        }
    }, Modifier.fillMaxWidth())
    else {
        val image = remember(ready) { BitmapFactory.decodeFile(ready.path)?.asImageBitmap() }
        if (image != null) Image(image, null, Modifier.fillMaxSize())
    }
}

private fun idToken(): String {
    val user = FirebaseAuth.getInstance().currentUser ?: error("Belum masuk")
    return Tasks.await(user.getIdToken(false)).token ?: error("Sesi tidak valid")
}

private fun upload(context: Context, uri: Uri, video: Boolean): String {
    fun open() = context.contentResolver.openInputStream(uri) ?: error("File tidak bisa dibuka")
    val bytes = if (video) {
        val size = context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: 0L
        if (size > MAX_BYTES) error("Video terlalu besar (maks. 20 MB)")
        open().use { it.readBytes() }
    } else {
        // perkecil foto dan luruskan orientasi kamera
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open().use { BitmapFactory.decodeStream(it, null, bounds) }
        val options = BitmapFactory.Options().apply {
            inSampleSize = (maxOf(bounds.outWidth, bounds.outHeight) / 1280).coerceAtLeast(1)
        }
        val source = open().use { BitmapFactory.decodeStream(it, null, options) } ?: error("Foto rusak")
        val turn = runCatching {
            open().use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }
        }.getOrDefault(1)
        val degrees = when (turn) { 3 -> 180f; 6 -> 90f; 8 -> 270f; else -> 0f }
        val upright = Bitmap.createBitmap(source, 0, 0, source.width, source.height,
            Matrix().apply { postRotate(degrees) }, true)
        ByteArrayOutputStream().also { upright.compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()
    }
    if (bytes.size > MAX_BYTES) error("File terlalu besar (maks. 20 MB)")
    val conn = URL("$PUSH_URL/media").openConnection() as HttpURLConnection
    conn.requestMethod = "POST"
    conn.doOutput = true
    conn.setFixedLengthStreamingMode(bytes.size)
    conn.setRequestProperty("Authorization", "Bearer ${idToken()}")
    conn.setRequestProperty("Content-Type", context.contentResolver.getType(uri) ?: "application/octet-stream")
    conn.outputStream.use { it.write(bytes) }
    if (conn.responseCode != 200) error("Upload gagal (${conn.responseCode})")
    val url = JSONObject(conn.inputStream.bufferedReader().readText()).getString("url")
    conn.disconnect()
    return url
}

private fun deleteMedia(url: String) {
    val conn = URL(url).openConnection() as HttpURLConnection
    conn.requestMethod = "DELETE"
    conn.setRequestProperty("Authorization", "Bearer ${idToken()}")
    conn.responseCode
    conn.disconnect()
}
