package com.chattingku

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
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
fun VerifiedBadge(uid: String, tint: Color = Color(0xFF29B6FF)) {
    var verified by remember(uid) { mutableStateOf(false) }
    DisposableEffect(uid) {
        val reg = FirebaseFirestore.getInstance().collection("verified").document(uid)
            .addSnapshotListener { snap, _ -> verified = snap?.exists() == true }
        onDispose { reg.remove() }
    }
    if (verified) Seal(tint)
}

// Segel bergerigi: muncul membal, berkilau, dan berdenyut halus
@Composable
private fun Seal(tint: Color) {
    val pop = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        pop.animateTo(1f, spring(Spring.DampingRatioHighBouncy, Spring.StiffnessLow))
    }
    val loop = rememberInfiniteTransition(label = "seal")
    val shine by loop.animateFloat(-1f, 3f,
        infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "shine")
    val glow by loop.animateFloat(0.08f, 0.32f,
        infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "glow")

    Canvas(
        Modifier.padding(start = 5.dp).size(18.dp)
            .graphicsLayer { scaleX = pop.value; scaleY = pop.value }
            .semantics { contentDescription = "Terverifikasi" }
    ) {
        val w = size.width
        val radius = w / 2
        val seal = Path()
        for (i in 0..144) {
            val angle = i / 144f * 2 * PI.toFloat()
            val r = radius * (0.88f + 0.12f * abs(cos(6 * angle)))
            val x = center.x + r * cos(angle)
            val y = center.y + r * sin(angle)
            if (i == 0) seal.moveTo(x, y) else seal.lineTo(x, y)
        }
        seal.close()

        drawCircle(tint.copy(alpha = glow), radius * 1.3f)
        drawPath(seal, Color.White, style = Stroke(2.dp.toPx(), join = StrokeJoin.Round))
        drawPath(seal, Brush.linearGradient(listOf(tint, Color(0xFF0866FF)), Offset.Zero, Offset(w, w)))
        clipPath(seal) {
            drawLine(Color.White.copy(alpha = 0.6f), Offset(shine * w, -w * 0.2f),
                Offset(shine * w - w * 0.6f, w * 1.2f), strokeWidth = w * 0.18f)
        }
        val check = Path().apply {
            moveTo(w * 0.30f, w * 0.52f)
            lineTo(w * 0.44f, w * 0.66f)
            lineTo(w * 0.71f, w * 0.37f)
        }
        drawPath(check, Color.White,
            style = Stroke(w * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
