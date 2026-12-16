package com.chattingku

import android.content.Context
import android.util.Base64
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import android.os.Handler
import android.os.Looper
import java.io.File
import java.security.SecureRandom
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

// Folder Android/media/<paket>/..., terlihat di File Manager seperti milik WhatsApp
fun mediaFolder(context: Context, name: String): File =
    File(context.externalMediaDirs.firstOrNull { it != null } ?: context.filesDir, name).apply { mkdirs() }

// Cadangan chat terenkripsi di folder Backup. Kuncinya disimpan di akun pengguna (Firestore).
object ChatBackup {
    private val io = Executors.newSingleThreadExecutor()

    fun restore(context: Context) = run(context.applicationContext, save = false)

    fun backup(context: Context) = run(context.applicationContext, save = true)

    private val handler = Handler(Looper.getMainLooper())

    // Perbarui file .bak sebentar lagi; beberapa permintaan beruntun digabung jadi satu penulisan
    fun backupSoon(context: Context, delayMs: Long = 10_000) {
        val app = context.applicationContext
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ backup(app) }, delayMs)
    }

    // Baca isi file .bak ke database lokal tanpa menimpa pesan yang sudah ada. Panggil dari thread IO.
    fun importNow(context: Context) {
        val app = context.applicationContext
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        runCatching {
            val file = File(mediaFolder(app, "Backup"), "chat_$uid.bak")
            if (!file.exists()) return@runCatching
            val bytes = file.readBytes()
            val plain = cipher(Cipher.DECRYPT_MODE, key(app, uid), bytes.copyOf(12))
                .doFinal(bytes, 12, bytes.size - 12)
            ChatRepository.importRows(app, String(plain))
            DebugLog.aksi("File .bak dibaca (${bytes.size / 1024} KB) dan digabung ke database lokal")
        }
    }

    private fun run(context: Context, save: Boolean) {
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        io.execute {
            runCatching {
                val prefs = context.getSharedPreferences("backup", Context.MODE_PRIVATE)
                val file = File(mediaFolder(context, "Backup"), "chat_$uid.bak")
                // pulihkan dulu (sekali), agar cadangan lama tidak tertimpa data kosong
                if (!prefs.getBoolean("restored_$uid", false)) {
                    importNow(context)
                    prefs.edit().putBoolean("restored_$uid", true).apply()
                }
                if (!save) return@runCatching
                val rows = ChatRepository.exportRows(context, uid) ?: return@runCatching
                val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
                val temp = File(file.path + ".tmp")
                temp.writeBytes(iv + cipher(Cipher.ENCRYPT_MODE, key(context, uid), iv).doFinal(rows.toByteArray()))
                temp.renameTo(file)
                DebugLog.aksi("File .bak diperbarui (${file.length() / 1024} KB)")
            }
        }
    }

    private fun cipher(mode: Int, key: ByteArray, iv: ByteArray) = Cipher.getInstance("AES/GCM/NoPadding")
        .apply { init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv)) }

    private fun key(context: Context, uid: String): ByteArray {
        val prefs = context.getSharedPreferences("backup", Context.MODE_PRIVATE)
        prefs.getString("key_$uid", null)?.let { return Base64.decode(it, Base64.NO_WRAP) }
        val doc = FirebaseFirestore.getInstance().collection("backupKeys").document(uid)
        val saved = Tasks.await(doc.getL("Backup/ambil-kunci", Source.SERVER), 15, TimeUnit.SECONDS).getString("key")
        val text = saved ?: Base64.encodeToString(
            ByteArray(32).also { SecureRandom().nextBytes(it) }, Base64.NO_WRAP
        ).also { Tasks.await(doc.setL(mapOf("key" to it), "Backup/simpan-kunci"), 15, TimeUnit.SECONDS) }
        prefs.edit().putString("key_$uid", text).apply()
        return Base64.decode(text, Base64.NO_WRAP)
    }
}
