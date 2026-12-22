package com.chattingku

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.google.android.gms.tasks.Tasks
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Date

// Foto disimpan sebagai teks: [img]<lebar>x<tinggi>|<url>, sama seperti pesan suara ([vn]<detik>|<url>)
private const val IMG = "[img]"
private const val EXPIRED = "Foto kedaluwarsa"

private class Photo(val width: Int, val height: Int, val url: String)

private fun parsePhoto(text: String): Photo? {
    if (!text.startsWith(IMG)) return null
    val parts = text.removePrefix(IMG).split("|", limit = 2)
    val size = parts[0].split("x")
    val width = size.getOrNull(0)?.toIntOrNull() ?: return null
    val height = size.getOrNull(1)?.toIntOrNull() ?: return null
    val link = parts.getOrNull(1) ?: return null
    if (!link.startsWith("$PUSH_URL/media/")) return null
    return Photo(width.coerceAtLeast(1), height.coerceAtLeast(1), link)
}

fun isImage(text: String) = parsePhoto(text) != null

// Teks pratinjau di daftar chat, balasan, dan notifikasi
fun imageLabel(text: String): String? = if (isImage(text)) "📷 Foto" else null

// Gelembung sementara untuk foto yang sedang diunggah
const val UPLOADING_IMAGE_ID = "image-uploading"
fun uploadingImageText(width: Int, height: Int) = "$IMG${width}x$height|$PUSH_URL/media/uploading"

private fun imageFolder(context: Context, mine: Boolean): File =
    mediaFolder(context, "Files/ChattingKu Images/" + if (mine) "Sent" else "Private")
        .also { File(it, ".nomedia").createNewFile() }

private fun imageFile(context: Context, mine: Boolean, url: String) =
    File(imageFolder(context, mine), "IMG_" + url.substringAfterLast('/') + ".jpg")

// ---------- Mengirim ----------

private class Prepared(val bytes: ByteArray, val width: Int, val height: Int)

// Foto dikecilkan (maks. 1280 px), diputar sesuai EXIF, lalu dikompres JPEG
private fun prepare(context: Context, uri: Uri): Prepared {
    fun open() = context.contentResolver.openInputStream(uri) ?: error("Foto tidak bisa dibuka")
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
    val scale = minOf(1f, 1280f / maxOf(upright.width, upright.height))
    val resized = Bitmap.createScaledBitmap(upright,
        (upright.width * scale).toInt().coerceAtLeast(1), (upright.height * scale).toInt().coerceAtLeast(1), true)
    val bytes = ByteArrayOutputStream().also { resized.compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()
    return Prepared(bytes, resized.width, resized.height)
}

private fun uploadImage(bytes: ByteArray, onProgress: (Float) -> Unit): String {
    val user = FirebaseAuth.getInstance().currentUser ?: error("Belum masuk")
    val token = Tasks.await(user.getIdToken(false)).token
    val t0 = System.currentTimeMillis()
    val conn = URL("$PUSH_URL/media").openConnection() as HttpURLConnection
    conn.requestMethod = "POST"
    conn.doOutput = true
    conn.connectTimeout = 15000
    conn.setRequestProperty("Authorization", "Bearer $token")
    conn.setRequestProperty("Content-Type", "image/jpeg")
    // foto chat disimpan 30 hari (status tetap 24 jam); diabaikan bila Worker belum diperbarui
    conn.setRequestProperty("X-Keep-Days", "30")
    conn.setFixedLengthStreamingMode(bytes.size)
    conn.outputStream.use { out ->
        var sent = 0
        while (sent < bytes.size) {
            val n = minOf(8 * 1024, bytes.size - sent)
            out.write(bytes, sent, n)
            sent += n
            onProgress(sent.toFloat() / bytes.size)
        }
    }
    val code = conn.responseCode
    DebugLog.http("PM/unggah-gambar", "POST", "$PUSH_URL/media", code, System.currentTimeMillis() - t0, bytes.size.toLong())
    check(code == 200) { "Upload $code" }
    return JSONObject(conn.inputStream.bufferedReader().readText()).getString("url")
}

class ImageSender(private val context: Context, private val me: String, private val chatId: String) {
    var uploading by mutableStateOf(false)
        private set
    var uploadProgress by mutableFloatStateOf(0f)
        private set
    var width by mutableIntStateOf(1)
        private set
    var height by mutableIntStateOf(1)
        private set
    private var busy = false

    private val preview get() = File(imageFolder(context, true), "uploading.jpg")

    suspend fun send(uri: Uri) {
        if (busy) return
        busy = true
        // sama seperti pesan suara: kirim berjalan sampai selesai walau layar berganti
        withContext(NonCancellable) {
            runCatching {
                val photo = withContext(Dispatchers.IO) {
                    prepare(context, uri).also { preview.writeBytes(it.bytes) }
                }
                width = photo.width
                height = photo.height
                uploadProgress = 0f
                uploading = true
                val url = withContext(Dispatchers.IO) { uploadImage(photo.bytes) { uploadProgress = it } }
                withContext(Dispatchers.IO) { preview.renameTo(imageFile(context, true, url)) }
                val message = FirebaseFirestore.getInstance()
                    .collection("chats").document(chatId).collection("messages").document()
                message.setL(mapOf(
                    "senderId" to me, "text" to "$IMG${photo.width}x${photo.height}|$url",
                    "time" to FieldValue.serverTimestamp(),
                    "expiresAt" to Timestamp(Date(System.currentTimeMillis() + 30L * 86_400_000))
                ), "PM/kirim-gambar").addOnSuccessListener { sendPush(chatId, message.id) }
            }.onSuccess {
                ChatSounds.play(context, ChatSound.SEND)
            }.onFailure {
                DebugLog.aksi("Kirim foto gagal: ${it::class.simpleName}: ${it.message}")
                Toast.makeText(context, "Gagal mengirim foto, coba lagi", Toast.LENGTH_SHORT).show()
            }
            uploading = false
            busy = false
        }
    }
}

@Composable
fun rememberImageSender(me: String, chatId: String): ImageSender {
    val context = LocalContext.current.applicationContext
    return remember(chatId) { ImageSender(context, me, chatId) }
}

// ---------- Mengunduh dan menampilkan ----------

// Hanya dipanggil dari gelembung yang sedang tampil di PM yang terbuka. Tidak ada unduhan di Beranda atau latar.
private fun downloadImage(context: Context, mine: Boolean, url: String): File {
    val target = imageFile(context, mine, url)
    if (target.exists()) return target
    val t0 = System.currentTimeMillis()
    val conn = URL(url).openConnection() as HttpURLConnection
    conn.connectTimeout = 15000
    conn.readTimeout = 30000
    val code = conn.responseCode
    if (code == 404) {
        DebugLog.http("PM/unduh-gambar", "GET", url, code, System.currentTimeMillis() - t0)
        error(EXPIRED)
    }
    check(code == 200) { "Unduh $code" }
    val part = File(target.path + ".part")
    conn.inputStream.use { input -> part.outputStream().use { input.copyTo(it) } }
    DebugLog.http("PM/unduh-gambar", "GET", url, code, System.currentTimeMillis() - t0, part.length())
    part.renameTo(target)
    return target
}

private fun decode(file: File, maxSide: Int): ImageBitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    val options = BitmapFactory.Options().apply {
        inSampleSize = (maxOf(bounds.outWidth, bounds.outHeight) / maxSide).coerceAtLeast(1)
    }
    BitmapFactory.decodeFile(file.path, options)?.asImageBitmap()
}.getOrNull()

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ImageBubble(
    text: String, mine: Boolean, uploadProgress: Float?, onLongClick: () -> Unit,
    meta: @Composable () -> Unit
) {
    val photo = parsePhoto(text) ?: return
    val context = LocalContext.current
    val started = rememberStarted()
    val uploading = uploadProgress != null
    val local = if (uploading) File(imageFolder(context, true), "uploading.jpg") else imageFile(context, mine, photo.url)
    var file by remember(photo.url, uploading) { mutableStateOf(local.takeIf { it.exists() }) }
    var status by remember(photo.url) { mutableStateOf("Mengunduh…") }
    var failed by remember(photo.url) { mutableStateOf(false) }
    var attempt by remember(photo.url) { mutableIntStateOf(0) }
    var open by remember { mutableStateOf(false) }
    // diukur di jendela utama, karena di dalam dialog nilainya bisa nol
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    LaunchedEffect(photo.url, attempt, uploading) {
        if (file != null || uploading) return@LaunchedEffect
        // menunggu aplikasi benar-benar tampil; gelembung ini hanya ada saat PM terbuka
        snapshotFlow { started.value }.first { it }
        failed = false
        status = "Mengunduh…"
        runCatching { withContext(Dispatchers.IO) { downloadImage(context, mine, photo.url) } }
            .onSuccess { file = it }
            .onFailure {
                failed = true
                status = if (it.message == EXPIRED) EXPIRED else "Gagal, ketuk untuk ulangi"
            }
    }

    val bitmap by produceState<ImageBitmap?>(null, file) {
        value = file?.let { withContext(Dispatchers.IO) { decode(it, 1000) } }
    }

    // ukuran mengikuti perbandingan foto agar daftar tidak melompat saat foto selesai diunduh
    val maxWidth = (LocalConfiguration.current.screenWidthDp * 0.8f - 8f).coerceAtMost(280f)
    val ratio = photo.width.toFloat() / photo.height
    val boxHeight = (maxWidth / ratio).coerceIn(maxWidth * 0.6f, maxWidth * 1.3f)

    Box(
        Modifier.width(maxWidth.dp).height(boxHeight.dp).clip(RoundedCornerShape(15.dp))
            .background(Color(0xFFE2E8F0))
            .combinedClickable(
                onClick = {
                    if (file != null) open = true
                    else if (failed && status != EXPIRED) attempt++
                },
                onLongClick = onLongClick
            )
    ) {
        val shown = bitmap
        if (shown != null) {
            Image(shown, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                if (!failed) CircularProgressIndicator(Modifier.size(26.dp), color = Color(0xFF6B7280), strokeWidth = 2.5.dp)
                Text(status, color = Color(0xFF6B7280), fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            }
        }
        if (uploading) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(
                progress = { maxOf(uploadProgress ?: 0f, 0.05f) }, modifier = Modifier.size(42.dp),
                color = Color.White, strokeWidth = 3.dp
            )
        }
        // jam dan centang di sudut kanan bawah, dengan latar gelap tipis agar terbaca di foto terang
        Box(
            Modifier.align(Alignment.BottomEnd).padding(6.dp).clip(RoundedCornerShape(10.dp))
                .background(Color.Black.copy(alpha = 0.4f)).padding(horizontal = 6.dp, vertical = 2.dp)
        ) { meta() }
    }

    if (open) {
        val full by produceState<ImageBitmap?>(null, file) {
            value = file?.let { withContext(Dispatchers.IO) { decode(it, 2048) } }
        }
        Dialog(
            onDismissRequest = { open = false },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) {
            FullScreenDialog()
            var scale by remember { mutableFloatStateOf(1f) }
            var offset by remember { mutableStateOf(Offset.Zero) }
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                full?.let {
                    Image(
                        it, null,
                        Modifier.fillMaxSize()
                            .pointerInput(Unit) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    scale = (scale * zoom).coerceIn(1f, 5f)
                                    offset = if (scale == 1f) Offset.Zero else offset + pan
                                }
                            }
                            .graphicsLayer {
                                scaleX = scale; scaleY = scale
                                translationX = offset.x; translationY = offset.y
                            },
                        contentScale = ContentScale.Fit
                    )
                }
                IconButton({ open = false }, Modifier.align(Alignment.TopStart).padding(top = topInset, start = 4.dp)) {
                    Icon(Icons.Filled.Close, "Tutup", tint = Color.White)
                }
            }
        }
    }
}
