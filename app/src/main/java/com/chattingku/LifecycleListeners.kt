package com.chattingku

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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

// true selama aplikasi tampil di layar (STARTED). Dipakai agar unduhan hanya berjalan saat aplikasi dibuka,
// tidak saat berada di latar.
@Composable
fun rememberStarted(): State<Boolean> {
    val owner = LocalLifecycleOwner.current
    val started = remember(owner) { mutableStateOf(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) started.value = true
            else if (event == Lifecycle.Event.ON_STOP) started.value = false
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return started
}
