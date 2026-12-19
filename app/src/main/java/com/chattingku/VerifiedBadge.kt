package com.chattingku

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.google.firebase.firestore.FirebaseFirestore
import kotlin.math.*

// nilai + waktu disimpan. Centang disimpan 12 jam; "tidak terverifikasi" hanya 1 jam supaya akun yang baru
// diberi centang di Firebase Console tidak tertahan lama oleh hasil lama.
private val verifiedCache = mutableMapOf<String, Pair<Boolean, Long>>()
private const val VERIFIED_TTL = 12 * 3_600_000L
private const val NOT_VERIFIED_TTL = 3_600_000L
private fun fresh(value: Boolean, time: Long) =
    time != 0L && System.currentTimeMillis() - time < (if (value) VERIFIED_TTL else NOT_VERIFIED_TTL)

object VerifiedCache {
    // Dipanggil saat login baru: hasil lama dibuang agar status terbaru dibaca dari server
    fun clear(context: android.content.Context) {
        verifiedCache.clear()
        context.applicationContext.getSharedPreferences("verified_cache", android.content.Context.MODE_PRIVATE)
            .edit().clear().apply()
    }
}

// Centang biru: hanya admin yang bisa memberi, lewat koleksi "verified" di Firebase Console
@Composable
fun VerifiedBadge(uid: String, tint: Color = Color(0xFF1D9BF0)) {
    val prefs = androidx.compose.ui.platform.LocalContext.current
        .getSharedPreferences("verified_cache", android.content.Context.MODE_PRIVATE)
    // hasil terakhir disimpan di memori dan di HP, jadi tidak dibaca ulang tiap aplikasi dibuka
    fun cached(): Boolean? {
        verifiedCache[uid]?.let { if (fresh(it.first, it.second)) return it.first }
        val time = prefs.getLong("t_$uid", 0L)
        val value = prefs.getBoolean("v_$uid", false)
        return if (fresh(value, time)) { verifiedCache[uid] = value to time; value } else null
    }
    var verified by remember(uid) { mutableStateOf(cached() ?: false) }
    LaunchedEffect(uid) {
        cached()?.let { verified = it; return@LaunchedEffect }
        FirebaseFirestore.getInstance().collection("verified").document(uid).getL("Lencana/cek-verifikasi")
            .addOnSuccessListener {
                val now = System.currentTimeMillis()
                verifiedCache[uid] = it.exists() to now
                verified = it.exists()
                prefs.edit().putBoolean("v_$uid", it.exists()).putLong("t_$uid", now).apply()
            }
    }
    if (verified) AnimatedSeal(tint)
}

@Composable
private fun AnimatedSeal(tint: Color) {
    val pop = remember { Animatable(0f) }
    val draw = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 300f))
        draw.animateTo(1f, tween(350))
    }
    // kilau melintas tiap 2,6 detik
    val shine by rememberInfiniteTransition(label = "seal").animateFloat(
        0f, 1f,
        infiniteRepeatable(keyframes { durationMillis = 2600; 0f at 1700; 1f at 2500 }),
        label = "shine"
    )
    Canvas(Modifier.padding(start = 4.dp).size(18.dp).semantics { contentDescription = "Terverifikasi" }) {
        val w = size.width
        val s = pop.value
        val seal = Path()
        for (i in 0..96) {
            val a = i / 96f * 2f * PI.toFloat()
            val r = w / 2f * s * (0.92f + 0.08f * cos(a * 8))
            val x = w / 2 + r * cos(a)
            val y = w / 2 + r * sin(a)
            if (i == 0) seal.moveTo(x, y) else seal.lineTo(x, y)
        }
        seal.close()
        drawPath(seal, tint)
        val check = Path().apply {
            moveTo(w * 0.29f, w * 0.52f); lineTo(w * 0.44f, w * 0.66f); lineTo(w * 0.72f, w * 0.36f)
        }
        val part = Path()
        PathMeasure().apply { setPath(check, false); getSegment(0f, length * draw.value, part, true) }
        if (draw.value > 0f) drawPath(part, if (tint == Color.White) Color(0xFF1D9BF0) else Color.White,
            style = Stroke(w * 0.12f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        if (shine > 0f && shine < 1f) clipPath(seal) {
            val x = -w + shine * w * 2.5f
            drawLine(Color.White.copy(alpha = 0.55f), Offset(x, w), Offset(x + w * 0.6f, 0f), w * 0.18f)
        }
    }
}
