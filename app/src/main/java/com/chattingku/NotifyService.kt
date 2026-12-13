package com.chattingku

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationCompat
import com.google.firebase.firestore.*

object NotifyService {
    var appVisible = false
    var openChatWith: String? = null
}

// Notifikasi langsung selama aplikasi masih berjalan, tanpa layanan latar belakang
@Composable
fun MessageNotifier(me: String) {
    val context = LocalContext.current.applicationContext
    DisposableEffect(me) {
        if (Build.VERSION.SDK_INT >= 26) {
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel("messages", "Pesan baru", NotificationManager.IMPORTANCE_HIGH))
        }
        val chats = mutableMapOf<String, ListenerRegistration>()
        val friends = FirebaseFirestore.getInstance().collection("users").document(me)
            .collection("friends").addSnapshotListener { snap, _ ->
                snap?.documents?.forEach { if (it.id !in chats) chats[it.id] = watch(context, me, it.id) }
            }
        onDispose {
            friends.remove()
            chats.values.forEach { it.remove() }
        }
    }
}

private fun watch(context: Context, me: String, friend: String): ListenerRegistration {
    var baseline: Long? = null
    var delivered = 0L
    val chatId = listOf(me, friend).sorted().joinToString("_")
    return FirebaseFirestore.getInstance().collection("chats").document(chatId)
        .collection("messages").orderBy("time", Query.Direction.DESCENDING).limit(1)
        .addSnapshotListener(MetadataChanges.INCLUDE) { snap, _ ->
            if (snap == null) return@addSnapshotListener
            val doc = snap.documents.firstOrNull()
            val time = doc?.getTimestamp("time")?.toDate()?.time ?: 0L
            if (doc != null && !snap.metadata.isFromCache && doc.getString("senderId") == friend && time > delivered) {
                delivered = time
                FirebaseFirestore.getInstance().collection("chats").document(chatId)
                    .collection("state").document(me)
                    .set(mapOf("deliveredAt" to doc.getTimestamp("time")), SetOptions.merge())
            }
            val last = baseline
            if (last == null) {
                if (!snap.metadata.isFromCache) baseline = time
                return@addSnapshotListener
            }
            if (doc == null || time <= last) return@addSnapshotListener
            baseline = time
            val watching = NotifyService.appVisible && NotifyService.openChatWith == friend
            if (doc.getString("senderId") == friend && !watching && doc.getBoolean("deleted") != true) {
                show(context, friend, doc.getString("text") ?: "")
            }
        }
}

private fun show(context: Context, friend: String, text: String) {
    FirebaseFirestore.getInstance().collection("users").document(friend).get()
        .addOnSuccessListener { user ->
            val open = PendingIntent.getActivity(
                context, 0,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(context, "messages")
                .setSmallIcon(android.R.drawable.stat_notify_chat)
                .setContentTitle(user.getString("name") ?: "Pesan baru")
                .setContentText(text)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            context.getSystemService(NotificationManager::class.java).notify(friend.hashCode(), notification)
        }
}
