package com.chattingku

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.delay
import java.io.ByteArrayOutputStream

fun DocumentSnapshot.toUser() = User(
    id, getString("name") ?: "Tanpa nama", getString("about") ?: "",
    getString("photo") ?: "",
    getTimestamp("lastSeen", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time ?: 0L
)

// Kirim tanda "online" selama aplikasi tampil di layar
@Composable
fun Presence(me: String) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(me) {
        val doc = FirebaseFirestore.getInstance().collection("users").document(me)
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            try {
                while (true) {
                    doc.set(mapOf("lastSeen" to FieldValue.serverTimestamp()), SetOptions.merge())
                    delay(60_000)
                }
            } finally {
                doc.set(mapOf("lastSeen" to null), SetOptions.merge())
            }
        }
    }
}

@Composable
fun rememberOnline(user: User): Boolean {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(user.lastSeen) {
        while (true) {
            now = System.currentTimeMillis()
            delay(15_000)
        }
    }
    return now - user.lastSeen < 150_000
}

@Composable
fun Avatar(user: User, size: Int) {
    val photo = remember(user.photo) {
        runCatching {
            val bytes = Base64.decode(user.photo, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull()
    }
    val gradient = Brush.linearGradient(listOf(Color(0xFF00B4FF), Color(0xFF0072FF), Color(0xFF6A5BFF)))
    Box(Modifier.size(size.dp).clip(CircleShape).background(gradient), contentAlignment = Alignment.Center) {
        if (photo != null) Image(photo, null, Modifier.fillMaxSize())
        else Text(user.name.take(1).uppercase(), color = Color.White, fontSize = (size / 2.5).sp,
            fontWeight = FontWeight.Bold)
    }
}

// Foto dipotong persegi dan diperkecil agar muat di Firestore (tanpa Storage)
fun encodePhoto(context: Context, uri: Uri): String? = runCatching {
    fun open() = context.contentResolver.openInputStream(uri)!!
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    open().use { BitmapFactory.decodeStream(it, null, bounds) }
    val options = BitmapFactory.Options().apply {
        inSampleSize = (minOf(bounds.outWidth, bounds.outHeight) / 320).coerceAtLeast(1)
    }
    val source = open().use { BitmapFactory.decodeStream(it, null, options)!! }
    val side = minOf(source.width, source.height)
    val square = Bitmap.createBitmap(source, (source.width - side) / 2, (source.height - side) / 2, side, side)
    val out = ByteArrayOutputStream()
    Bitmap.createScaledBitmap(square, 192, 192, true).compress(Bitmap.CompressFormat.JPEG, 75, out)
    Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
}.getOrNull()

// Centang biru: hanya admin yang bisa memberi, lewat koleksi "verified" di Firebase Console
@Composable
fun VerifiedBadge(uid: String, tint: Color = Color(0xFF1D9BF0)) {
    var verified by remember(uid) { mutableStateOf(false) }
    DisposableEffect(uid) {
        val reg = FirebaseFirestore.getInstance().collection("verified").document(uid)
            .addSnapshotListener { snap, _ -> verified = snap?.exists() == true }
        onDispose { reg.remove() }
    }
    if (verified) Icon(Icons.Filled.CheckCircle, "Terverifikasi",
        Modifier.padding(start = 4.dp).size(18.dp), tint)
}
