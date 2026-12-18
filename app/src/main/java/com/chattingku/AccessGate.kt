package com.chattingku

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source

// Pembatas akses saat mode debug aktif (ENABLE_LOG_DEBUG = true):
// hanya akun yang punya centang biru (dokumen verified/{uid}) yang boleh masuk.
// Pada build biasa (debug nonaktif) pembatas ini tidak melakukan apa-apa.
object AccessGate {
    const val DENIED = "Akses Anda tidak memenuhi kriteria, silakan hubungi admin."
    const val UNREACHABLE = "Gagal memeriksa akses, periksa koneksi lalu coba lagi."

    val required: Boolean get() = DebugLog.enabled

    // pesan yang ditampilkan di form login setelah akun ditolak
    var notice by mutableStateOf("")

    // true = boleh masuk, false = ditolak (bukan centang biru), null = gagal memeriksa
    fun check(uid: String, onResult: (Boolean?) -> Unit) {
        FirebaseFirestore.getInstance().collection("verified").document(uid)
            .getL("Akses/cek-centang-biru", Source.SERVER)
            .addOnSuccessListener { onResult(it.exists()) }
            .addOnFailureListener { onResult(null) }
    }

    fun deny(message: String = DENIED) {
        notice = message
        FirebaseAuth.getInstance().signOut()
    }
}
