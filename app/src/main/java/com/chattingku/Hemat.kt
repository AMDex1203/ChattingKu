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

    fun now() {
        Handler(Looper.getMainLooper()).post {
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
