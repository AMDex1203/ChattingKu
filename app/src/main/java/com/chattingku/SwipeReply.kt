package com.chattingku

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

// Pesan teman digeser ke kanan, pesan sendiri ke kiri, untuk membalas
@Composable
fun Modifier.swipeReply(mine: Boolean, enabled: Boolean, onReply: () -> Unit): Modifier {
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val reply by rememberUpdatedState(onReply)
    if (!enabled) return this
    // geser di dekat tepi layar tidak dianggap gestur "Kembali" oleh Android
    return systemGestureExclusion().pointerInput(mine) {
        val trigger = 64.dp.toPx()
        val limit = 90.dp.toPx()
        var drag = 0f
        fun back() {
            scope.launch { offset.animateTo(0f, spring(dampingRatio = 0.6f)) }
        }
        detectHorizontalDragGestures(
            onDragStart = { drag = 0f },
            onDragEnd = {
                if (abs(drag) >= trigger) reply()
                back()
            },
            onDragCancel = { back() }
        ) { change, amount ->
            change.consume()
            val old = abs(drag)
            drag = if (mine) (drag + amount).coerceIn(-limit, 0f) else (drag + amount).coerceIn(0f, limit)
            if (old < trigger && abs(drag) >= trigger) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            scope.launch { offset.snapTo(drag) }
        }
    }.drawBehind {
        // panah balas muncul di sisi yang ditinggalkan gelembung
        val shown = (abs(offset.value) / 64.dp.toPx()).coerceAtMost(1f)
        if (shown > 0f) {
            val r = 16.dp.toPx() * shown
            val c = Offset(if (mine) size.width - 24.dp.toPx() else 24.dp.toPx(), size.height / 2)
            drawCircle(Color(0xFF0072FF).copy(alpha = shown), r, c)
            fun line(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(
                Color.White, c + Offset(x1 * r, y1 * r), c + Offset(x2 * r, y2 * r), r * 0.14f, StrokeCap.Round
            )
            line(-0.5f, -0.1f, -0.1f, -0.45f)
            line(-0.5f, -0.1f, -0.1f, 0.25f)
            line(-0.5f, -0.1f, 0.2f, -0.1f)
            line(0.2f, -0.1f, 0.5f, 0.4f)
        }
    }.offset { IntOffset(offset.value.roundToInt(), 0) }
}
