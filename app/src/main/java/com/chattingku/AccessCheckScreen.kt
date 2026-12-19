package com.chattingku

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.sin

// Layar pemeriksaan akses (mode debug): sedang memeriksa, atau gagal memeriksa karena koneksi.
// Tampilannya senada dengan layar login.
@Composable
fun AccessCheckScreen(failed: Boolean, onRetry: () -> Unit, onExit: () -> Unit) {
    val blue = listOf(Color(0xFF00C6FF), Color(0xFF0072FF), Color(0xFF6A5BFF))
    val anim = rememberInfiniteTransition(label = "access-bg")
    val shift by anim.animateFloat(0f, 1500f,
        infiniteRepeatable(tween(6000, easing = LinearEasing), RepeatMode.Reverse), label = "shift")
    val phase by anim.animateFloat(0f, (2 * PI).toFloat(),
        infiniteRepeatable(tween(8000, easing = LinearEasing)), label = "phase")
    val entrance = remember { MutableTransitionState(false).apply { targetState = true } }

    Box(
        Modifier.fillMaxSize().background(
            Brush.linearGradient(blue + Color(0xFF00E5D0), Offset(shift, 0f),
                Offset(shift + 900f, 1800f), TileMode.Mirror)
        ),
        contentAlignment = Alignment.Center
    ) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            fun bubble(x: Float, y: Float, r: Float, offset: Float) = drawCircle(
                Color.White.copy(alpha = 0.14f), r.dp.toPx(),
                Offset(size.width * x, size.height * y + sin(phase + offset) * 24.dp.toPx())
            )
            bubble(0.1f, 0.12f, 70f, 0f)
            bubble(0.92f, 0.22f, 45f, 2f)
            bubble(0.85f, 0.88f, 90f, 4f)
            bubble(0.12f, 0.8f, 35f, 1f)
        }
        AnimatedVisibility(
            visibleState = entrance,
            enter = fadeIn(tween(600)) + slideInVertically(tween(600)) { it / 4 }
        ) {
            Column(
                Modifier.safeDrawingPadding().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                androidx.compose.foundation.Image(
                    painterResource(R.drawable.logo), contentDescription = null,
                    modifier = Modifier.size(84.dp).offset(y = (sin(phase * 2) * 6).dp)
                )
                Spacer(Modifier.height(8.dp))
                Text("ChattingKu", fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                Spacer(Modifier.height(24.dp))
                Card(
                    shape = RoundedCornerShape(28.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.96f)),
                    elevation = CardDefaults.cardElevation(12.dp),
                    modifier = Modifier.fillMaxWidth().widthIn(max = 420.dp)
                ) {
                    Column(
                        Modifier.fillMaxWidth().padding(24.dp).animateContentSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (failed) {
                            Box(
                                Modifier.size(64.dp).clip(CircleShape).background(Color(0xFFFFEDD5)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Filled.Warning, null, Modifier.size(32.dp), tint = Color(0xFFF59E0B))
                            }
                            Text("Gagal memeriksa akses", fontSize = 20.sp, fontWeight = FontWeight.Bold,
                                color = Color(0xFF1F2937), textAlign = TextAlign.Center)
                            Text("Periksa koneksi internet Anda, lalu coba lagi.",
                                color = Color(0xFF6B7280), textAlign = TextAlign.Center)
                            Spacer(Modifier.height(4.dp))
                            Box(
                                Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(16.dp))
                                    .background(Brush.horizontalGradient(blue))
                                    .clickable(onClick = onRetry),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Filled.Refresh, null, Modifier.size(20.dp), tint = Color.White)
                                    Text("COBA LAGI", color = Color.White, fontWeight = FontWeight.Bold)
                                }
                            }
                            TextButton(onExit, Modifier.fillMaxWidth()) {
                                Text("Keluar dari akun", color = Color(0xFF6B7280))
                            }
                        } else {
                            CircularProgressIndicator(Modifier.size(44.dp), color = Color(0xFF0072FF), strokeWidth = 4.dp)
                            Text("Memeriksa akses…", fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF1F2937), textAlign = TextAlign.Center)
                            Text("Mohon tunggu sebentar.", color = Color(0xFF6B7280), textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
}
