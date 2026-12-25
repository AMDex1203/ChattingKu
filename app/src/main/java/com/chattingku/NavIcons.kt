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
    val icon = when (kind) {
        0 -> if (active) Fa.ChatDots else Fa.ChatDotsLine
        1 -> Fa.AddPerson
        else -> if (active) Fa.Status else Fa.StatusLine
    }
    androidx.compose.material3.Icon(icon, null, Modifier.size(iconSize), color)
}
