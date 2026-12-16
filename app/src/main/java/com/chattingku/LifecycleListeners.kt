package com.chattingku

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.google.firebase.firestore.ListenerRegistration

// Membuka listener hanya saat aplikasi tampil (ON_START) dan langsung mencabutnya saat
// aplikasi ke latar (ON_STOP). Pencabutan dilakukan langsung oleh observer lifecycle,
// bukan lewat recompose, karena Compose tidak recompose saat aplikasi di latar.
@Composable
fun OnlyWhenStarted(vararg keys: Any?, open: () -> List<ListenerRegistration?>) {
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, *keys) {
        var regs: List<ListenerRegistration?> = emptyList()
        var running = false
        fun start() {
            if (running) return
            running = true
            regs = open()
        }
        fun stop() {
            if (!running) return
            running = false
            regs.forEach { it?.remove() }
            regs = emptyList()
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) start()
            else if (event == Lifecycle.Event.ON_STOP) stop()
        }
        if (owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) start()
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            stop()
        }
    }
}
