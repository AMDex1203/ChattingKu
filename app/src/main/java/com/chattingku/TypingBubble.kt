package com.chattingku

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

// Gelembung "sedang mengetik" yang muncul memantul dari kiri bawah
@Composable
fun TypingBubble(visible: Boolean) {
    val corner = TransformOrigin(0f, 1f)
    AnimatedVisibility(
        visible,
        enter = scaleIn(spring(dampingRatio = 0.5f, stiffness = 350f), 0.3f, corner) + fadeIn() + expandVertically(),
        exit = scaleOut(tween(150), 0.3f, corner) + fadeOut(tween(150)) + shrinkVertically()
    ) {
        val wave = rememberInfiniteTransition(label = "typing")
        Row(
            Modifier.padding(vertical = 6.dp)
                .shadow(2.dp, RoundedCornerShape(20.dp, 20.dp, 20.dp, 4.dp))
                .background(Color.White)
                .padding(horizontal = 18.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            repeat(3) { i ->
                // tiap titik melompat bergantian
                val jump by wave.animateFloat(
                    0f, 0f,
                    infiniteRepeatable(
                        keyframes { durationMillis = 1000; 0f at 0; 1f at 200; 0f at 400; 0f at 1000 },
                        initialStartOffset = StartOffset(i * 160)
                    ),
                    label = "dot$i"
                )
                Box(
                    Modifier.size(9.dp)
                        .graphicsLayer {
                            translationY = -6.dp.toPx() * jump
                            alpha = 0.45f + 0.55f * jump
                        }
                        .background(Color(0xFF0072FF), CircleShape)
                )
            }
        }
    }
}
