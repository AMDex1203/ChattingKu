package com.chattingku

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.*
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.ListenerRegistration

// Beranda memuat ulang sekali saat aplikasi dibuka atau ada notifikasi
object HomeRefresh {
    var tick by mutableIntStateOf(0)
        private set

    private var lastTickAt = 0L

    // force = true untuk notifikasi masuk; buka aplikasi berulang dalam 60 detik tidak memuat ulang
    fun now(force: Boolean = false) {
        Handler(Looper.getMainLooper()).post {
            val time = System.currentTimeMillis()
            if (!force && time - lastTickAt < 60_000) return@post
            lastTickAt = time
            tick++
            DebugLog.aksi("Beranda dimuat ulang (tick $tick)")
        }
    }
}

// live = dipantau terus; selain itu cukup dibaca sekali
fun watch(
    ref: DocumentReference, live: Boolean, tag: String = "Status/${ref.id}", onSnap: (DocumentSnapshot?) -> Unit
): ListenerRegistration? {
    if (live) return ref.listenL(tag) { snap, _ -> onSnap(snap) }
    ref.getL(tag).addOnSuccessListener { onSnap(it) }
    return null
}
