package com.chattingku

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import java.util.concurrent.TimeUnit
import androidx.compose.runtime.*
import androidx.core.app.NotificationCompat
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

// GANTI dengan alamat Worker Anda
const val PUSH_URL = "https://lively-mud-1bc8.ahmadjaeee1203.workers.dev"

object NotifyService {
    var appVisible = false
    var openChatWith: String? = null
    // chat yang diminta dibuka dari ketukan notifikasi: (pengirim, akun penerima)
    var pending by mutableStateOf<Pair<String, String>?>(null)

    fun openFrom(intent: Intent?) {
        val from = intent?.getStringExtra("chat_from") ?: return
        val to = intent.getStringExtra("chat_to") ?: return
        // dibuka ulang dari daftar aplikasi terbaru: jangan lompat ke chat lagi
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) pending = from to to
        intent.removeExtra("chat_from")
    }

    fun clear(context: Context, from: String) =
        context.getSystemService(NotificationManager::class.java).cancel(from.hashCode())
}

private fun saveToken(uid: String, token: String) {
    FirebaseFirestore.getInstance().collection("tokens").document(uid).setL(mapOf("token" to token), "Notif/simpan-token")
        .addOnFailureListener { toast("Token notifikasi gagal disimpan: ${it.message}") }
}

private fun toast(text: String) {
    Handler(Looper.getMainLooper()).post {
        Toast.makeText(FirebaseApp.getInstance().applicationContext, text, Toast.LENGTH_LONG).show()
    }
}

const val MESSAGE_CHANNEL = "chat_messages_v2"
// dipakai selama aplikasi sedang dibuka: banner tetap muncul, tanpa suara dan getar
private const val SILENT_CHANNEL = "chat_messages_silent"

fun createMessageChannel(context: Context) {
    if (Build.VERSION.SDK_INT < 26) return
    val manager = context.getSystemService(NotificationManager::class.java)
    // suara channel tidak bisa diubah setelah dibuat, jadi channel lama diganti
    manager.deleteNotificationChannel("chat_messages")
    val channel = NotificationChannel(MESSAGE_CHANNEL, "Pesan baru", NotificationManager.IMPORTANCE_HIGH)
    channel.setSound(notificationSound(context), AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_NOTIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
    channel.enableVibration(true)
    manager.createNotificationChannel(channel)
    val silent = NotificationChannel(SILENT_CHANNEL, "Pesan baru saat aplikasi dibuka", NotificationManager.IMPORTANCE_HIGH)
    silent.setSound(null, null)
    silent.enableVibration(false)
    manager.createNotificationChannel(silent)
}

// memakai nama berkas, bukan id angka yang bisa berubah antar versi
private fun notificationSound(context: Context) =
    Uri.parse("android.resource://${context.packageName}/raw/notification")

@Composable
fun MessageNotifier(me: String) {
    LaunchedEffect(me) {
        FirebaseMessaging.getInstance().token.addOnSuccessListener { saveToken(me, it) }
    }
}

// Minta Worker mengirim notifikasi untuk pesan yang sudah tersimpan
fun sendPush(chatId: String, messageId: String) {
    FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.addOnSuccessListener { result ->
        thread {
            runCatching {
                val t0 = System.currentTimeMillis()
                val conn = URL(PUSH_URL).openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.connectTimeout = 10000
                conn.readTimeout = 10000
                conn.doOutput = true
                conn.setRequestProperty("Authorization", "Bearer ${result.token}")
                conn.setRequestProperty("Content-Type", "application/json")
                val body = JSONObject().put("chatId", chatId).put("messageId", messageId)
                conn.outputStream.use { it.write(body.toString().toByteArray()) }
                val code = conn.responseCode
                DebugLog.http("Push/kirim-notifikasi", "POST", PUSH_URL, code, System.currentTimeMillis() - t0, body.toString().length.toLong())
                if (code !in 200..299) {
                    val detail = conn.errorStream?.bufferedReader()?.readText() ?: ""
                    val reason = runCatching { JSONObject(detail).getJSONObject("error").getString("message") }
                        .getOrDefault(detail)
                    toast("Notifikasi gagal ($code): ${reason.take(100)}")
                }
                conn.disconnect()
            }.onFailure { toast("Notifikasi gagal: ${it.message}") }
        }
    }
}

class PushService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        DebugLog.init(applicationContext)
        FirebaseAuth.getInstance().currentUser?.let { saveToken(it.uid, token) }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        DebugLog.init(applicationContext)
        DebugLog.banner("PUSH NOTIFICATION DITERIMA")
        // chat pengirim wajib diambil ulang, chat lain tetap memakai hasil tersimpan
        FirebaseAuth.getInstance().currentUser?.uid?.let { uid ->
            message.data["sender"]?.let { ChatRepository.invalidate(listOf(uid, it).sorted().joinToString("_")) }
        }
        HomeRefresh.now(force = true)
        val me = FirebaseAuth.getInstance().currentUser?.uid ?: return
        val data = message.data
        val from = data["sender"] ?: return
        if (data["to"] != me) return // pesan untuk akun lain di HP ini

        val chatId = listOf(me, from).sorted().joinToString("_")
        // Kontak diblokir di HP ini: tanpa notifikasi dan tanpa tanda "sampai"
        if (ChatBlocks.isBlocked(this, chatId)) {
            DebugLog.aksi("Push dilewati: kontak diblokir | chat $chatId")
            return
        }
        // Chat ini sedang terbuka: PM sudah menulis readAt + deliveredAt sendiri untuk tiap pesan masuk
        val inOpenChat = NotifyService.appVisible && NotifyService.openChatWith == from
        // Push yang dikirim ulang atau lebih lama dari yang sudah ditandai sudah tercakup tulisan sebelumnya.
        // Memakai SharedPreferences biasa, aman dipanggil dari thread Firebase-Messaging.
        val marks = getSharedPreferences("delivered", Context.MODE_PRIVATE)
        val markKey = "push_$chatId"
        val sentAt = message.sentTime
        val covered = sentAt > 0L && marks.getLong(markKey, 0L) >= sentAt

        val delivered = if (inOpenChat || covered) {
            DebugLog.aksi("Notif/tandai-sampai dilewati (${if (inOpenChat) "chat sedang terbuka" else "sudah tercakup"}) | chat $chatId")
            null
        } else {
            if (sentAt > 0L) marks.edit().putLong(markKey, sentAt).apply()
            FirebaseFirestore.getInstance().collection("chats").document(chatId)
                .collection("state").document(me)
                .setL(mapOf("deliveredAt" to FieldValue.serverTimestamp()), "Notif/tandai-sampai", SetOptions.merge())
        }

        if (!NotifyService.appVisible || NotifyService.openChatWith != from)
            show(this, from, data["name"] ?: "Pesan baru", voiceLabel(data["text"] ?: ""))

        // Tunggu sampai centang 2 tersimpan sebelum proses ditutup sistem
        delivered?.let { runCatching { Tasks.await(it, 8, TimeUnit.SECONDS) } }
    }

    private fun show(context: Context, from: String, name: String, text: String) {
        val manager = context.getSystemService(NotificationManager::class.java)
        createMessageChannel(context)
        val open = PendingIntent.getActivity(
            context, from.hashCode(),
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra("chat_from", from)
                .putExtra("chat_to", FirebaseAuth.getInstance().currentUser?.uid),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val quiet = NotifyService.appVisible
        val notification = NotificationCompat.Builder(context, if (quiet) SILENT_CHANNEL else MESSAGE_CHANNEL)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle(name)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(open)
            .setSound(if (quiet) null else notificationSound(context)) // Android 7 ke bawah
            .setAutoCancel(true)
            .build()
        manager.notify(from.hashCode(), notification)
    }
}
