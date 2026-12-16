package com.chattingku

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableStateMapOf

// Menyimpan status "sampai" dan "dibaca" per chat di memori dan di HP.
// Nilainya hanya boleh naik, jadi centang 2 tidak kembali jadi 1 saat keluar-masuk chat.
object ReceiptCache {
    private var prefs: SharedPreferences? = null
    // state Compose: layar yang membaca nilai ini otomatis ikut diperbarui
    private val memory = mutableStateMapOf<String, Long>()

    fun init(context: Context) {
        if (prefs == null) prefs = context.applicationContext.getSharedPreferences("receipts", Context.MODE_PRIVATE)
    }

    private fun get(key: String): Long = memory[key] ?: (prefs?.getLong(key, 0L) ?: 0L)

    private fun raise(key: String, value: Long): Boolean {
        if (value <= get(key)) return false
        memory[key] = value
        prefs?.edit()?.putLong(key, value)?.apply()
        return true
    }

    // Status pesan kita yang diterima lawan chat
    fun delivered(chatId: String) = get("d_$chatId")
    fun read(chatId: String) = get("r_$chatId")

    fun update(chatId: String, delivered: Long, read: Long) {
        raise("d_$chatId", maxOf(delivered, read))
        raise("r_$chatId", read)
    }

    // Tanda dibaca milik kita yang tersimpan di HP ini (0 = belum diketahui)
    fun myRead(chatId: String) = get("w_$chatId")

    // Dipakai sekali bila HP ini belum punya catatan: isi dari server
    fun restoreMyRead(chatId: String, serverReadAt: Long) { raise("w_$chatId", maxOf(serverReadAt, 1L)) }

    private val askedOwnRead = mutableSetOf<String>()
    fun askOwnReadOnce(chatId: String) = askedOwnRead.add(chatId)

    // Tanda dibaca milik kita: true hanya jika pesan lawan ini lebih baru dari yang sudah pernah ditulis,
    // sehingga masuk lagi ke chat yang sama tidak menulis ulang ke Firestore
    fun shouldWriteRead(chatId: String, messageTime: Long) = raise("w_$chatId", messageTime)
}
