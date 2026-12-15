package com.chattingku

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

// Mencatat pesan mana yang baru, agar animasi hanya diputar sekali
class PopTracker {
    private var baseline: Long? = null
    private val opened = android.os.SystemClock.elapsedRealtime()
    private val played = mutableSetOf<String>()

    fun start(messages: List<Message>) {
        if (baseline == null) baseline = messages.firstOrNull()?.time?.time
    }

    fun isNew(message: Message) =
        // pesan yang termuat saat chat baru dibuka tidak dianimasikan
        android.os.SystemClock.elapsedRealtime() - opened > 1500 &&
            baseline?.let { message.time.time > it && message.id !in played } == true

    fun done(id: String) {
        played += id
    }
}

// Gelembung muncul memantul dari sudut pengirim
@Composable
fun Modifier.popIn(message: Message, mine: Boolean, tracker: PopTracker): Modifier {
    val fresh = remember(message.id) { tracker.isNew(message) }
    val progress = remember(message.id) { Animatable(if (fresh) 0f else 1f) }
    LaunchedEffect(message.id) {
        tracker.done(message.id)
        if (fresh) progress.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow))
    }
    return graphicsLayer {
        val p = progress.value
        transformOrigin = TransformOrigin(if (mine) 1f else 0f, 1f)
        scaleX = 0.3f + 0.7f * p
        scaleY = 0.3f + 0.7f * p
        translationY = (1f - p) * 48.dp.toPx()
        alpha = p.coerceIn(0f, 1f)
    }
}
