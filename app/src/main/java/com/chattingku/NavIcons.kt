package com.chattingku

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

// Ikon menu bawah: 0 chat, 1 tambah teman, 2 status. Aktif = isi penuh, tidak aktif = garis.
@Composable
fun NavIcon(kind: Int, color: Color, active: Boolean, iconSize: androidx.compose.ui.unit.Dp = 26.dp) {
    Canvas(Modifier.size(iconSize)) {
        val w = size.width
        val line = Stroke(w * 0.09f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val style = if (active) Fill else line
        when (kind) {
            0 -> {
                // gelembung chat dengan ekor
                val bubble = Path().apply {
                    addRoundRect(androidx.compose.ui.geometry.RoundRect(
                        w * 0.1f, w * 0.12f, w * 0.9f, w * 0.72f, CornerRadius(w * 0.22f)))
                    moveTo(w * 0.24f, w * 0.68f)
                    lineTo(w * 0.2f, w * 0.9f)
                    lineTo(w * 0.46f, w * 0.7f)
                    close()
                }
                drawPath(bubble, color, style = style)
                if (!active) listOf(0.3f, 0.5f, 0.7f).forEach { drawCircle(color, w * 0.055f, Offset(w * it, w * 0.42f)) }
            }
            1 -> {
                // orang dengan tanda tambah
                val shoulders = Path().apply {
                    moveTo(w * 0.08f, w * 0.88f)
                    cubicTo(w * 0.08f, w * 0.56f, w * 0.62f, w * 0.56f, w * 0.62f, w * 0.88f)
                    close()
                }
                drawCircle(color, w * 0.19f, Offset(w * 0.35f, w * 0.3f), style = style)
                drawPath(shoulders, color, style = style)
                drawLine(color, Offset(w * 0.78f, w * 0.14f), Offset(w * 0.78f, w * 0.5f), w * 0.09f, StrokeCap.Round)
                drawLine(color, Offset(w * 0.6f, w * 0.32f), Offset(w * 0.96f, w * 0.32f), w * 0.09f, StrokeCap.Round)
            }
            else -> {
                // cincin putus-putus seperti status, titik di tengah
                val gap = 14f
                val sweep = 360f / 8 - gap
                repeat(8) {
                    drawArc(color, it * 45f + gap / 2, sweep, false, Offset(w * 0.08f, w * 0.08f),
                        Size(w * 0.84f, w * 0.84f), style = Stroke(w * 0.11f, cap = StrokeCap.Round))
                }
                drawCircle(color, w * 0.2f, Offset(w / 2, w / 2))
            }
        }
    }
}
