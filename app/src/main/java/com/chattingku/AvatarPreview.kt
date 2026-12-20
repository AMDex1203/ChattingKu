package com.chattingku

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private val openEasing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
private val closeEasing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)

// Pratinjau foto profil ala WhatsApp: kartu tumbuh dari foto yang diketuk (bentuk lingkaran berubah menjadi
// kartu persegi), latar meredup, nama muncul di atas dan dua tombol aksi di bawah. Ditutup dengan animasi kebalikan.
@Composable
fun AvatarPreview(user: User, origin: Rect, onMessage: () -> Unit, onInfo: () -> Unit, onDismiss: () -> Unit) {
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()

    fun close(after: () -> Unit = {}) {
        scope.launch {
            progress.animateTo(0f, tween(230, easing = closeEasing))
            onDismiss()
            after()
        }
    }

    Dialog(
        onDismissRequest = { close() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        FullScreenDialog()
        BackHandler { close() }
        LaunchedEffect(Unit) {
            withFrameNanos { }
            progress.animateTo(1f, tween(300, easing = openEasing))
        }
        val density = LocalDensity.current
        val photo = remember(user.photo) {
            runCatching {
                val bytes = Base64.decode(user.photo, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }.getOrNull()
        }

        BoxWithConstraints(Modifier.fillMaxSize()) {
            val p = progress.value
            val w = constraints.maxWidth.toFloat()
            val h = constraints.maxHeight.toFloat()
            val margin = with(density) { 16.dp.toPx() }
            val barH = with(density) { 52.dp.toPx() }
            val cardW = minOf(w * 0.66f, with(density) { 320.dp.toPx() })
            val cardH = cardW + barH
            val topLimit = WindowInsets.statusBars.getTop(density) + margin
            val bottomLimit = h - WindowInsets.navigationBars.getBottom(density) - margin
            // kartu berdiri di dekat foto asal dan selalu berada di dalam layar
            val tLeft = origin.left.coerceIn(margin, (w - cardW - margin).coerceAtLeast(margin))
            val tTop = (origin.center.y - cardH / 2).coerceIn(topLimit, (bottomLimit - cardH).coerceAtLeast(topLimit))

            // latar meredup; ketuk di luar kartu untuk menutup
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f * p))
                    .pointerInput(Unit) { detectTapGestures { close() } }
            )

            val left = lerp(origin.left, tLeft, p)
            val top = lerp(origin.top, tTop, p)
            val width = lerp(origin.width, cardW, p)
            val height = lerp(origin.height, cardH, p)
            val radius = lerp(origin.width / 2f, with(density) { 18.dp.toPx() }, p)
            val bar = barH * p
            val detailAlpha = ((p - 0.35f) / 0.65f).coerceIn(0f, 1f)

            Box(
                Modifier.offset { IntOffset(left.roundToInt(), top.roundToInt()) }
                    .size(with(density) { width.toDp() }, with(density) { height.toDp() })
                    .shadow(10.dp * p, RoundedCornerShape(with(density) { radius.toDp() }))
                    .clip(RoundedCornerShape(with(density) { radius.toDp() }))
                    .background(Color.White)
                    .pointerInput(Unit) { detectTapGestures { } }
            ) {
                // foto mengisi bagian atas; tinggi bar bawah ikut tumbuh bersama kartu
                Box(Modifier.fillMaxWidth().height(with(density) { (height - bar).toDp() })) {
                    if (photo != null) Image(photo, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    else Box(
                        Modifier.fillMaxSize().background(
                            Brush.linearGradient(listOf(Color(0xFF00B4FF), Color(0xFF0072FF), Color(0xFF6A5BFF)))
                        ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(user.name.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold,
                            fontSize = with(density) { (width / 3f).toSp() })
                    }
                    Row(
                        Modifier.fillMaxWidth().alpha(detailAlpha)
                            .background(Brush.verticalGradient(listOf(Color(0x99000000), Color.Transparent)))
                            .padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(user.name, Modifier.weight(1f, fill = false), color = Color.White, fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        VerifiedBadge(user.id)
                    }
                }
                Row(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(with(density) { barH.toDp() })
                        .alpha(detailAlpha).background(Color.White),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton({ close(onMessage) }) {
                        Icon(ChatBubbleIcon, "Kirim pesan", Modifier.size(24.dp), tint = Color(0xFF0072FF))
                    }
                    IconButton({ close(onInfo) }) {
                        Icon(Icons.Filled.Info, "Info", Modifier.size(24.dp), tint = Color(0xFF0072FF))
                    }
                }
            }
        }
    }
}
