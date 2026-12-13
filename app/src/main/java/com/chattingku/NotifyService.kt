package com.chattingku

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.*

class NotifyService : Service() {
    companion object {
        var appVisible = false
        var openChatWith: String? = null
    }

    private var friends: ListenerRegistration? = null
    private val chats = mutableMapOf<String, ListenerRegistration>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel("service", "Layanan", NotificationManager.IMPORTANCE_MIN))
            manager.createNotificationChannel(
                NotificationChannel("messages", "Pesan baru", NotificationManager.IMPORTANCE_HIGH))
        }
        val ongoing = NotificationCompat.Builder(this, "service")
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle("ChattingKu aktif")
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, ongoing, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else startForeground(1, ongoing)

        val me = FirebaseAuth.getInstance().currentUser?.uid
        if (me == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (friends == null) {
            friends = FirebaseFirestore.getInstance().collection("users").document(me)
                .collection("friends").addSnapshotListener { snap, _ ->
                    snap?.documents?.forEach { if (it.id !in chats) chats[it.id] = watch(me, it.id) }
                }
        }
        return START_STICKY
    }

    private fun watch(me: String, friend: String): ListenerRegistration {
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
                val watching = appVisible && openChatWith == friend
                if (doc.getString("senderId") == friend && !watching && doc.getBoolean("deleted") != true) {
                    show(friend, doc.getString("text") ?: "")
                }
            }
    }

    private fun show(friend: String, text: String) {
        FirebaseFirestore.getInstance().collection("users").document(friend).get()
            .addOnSuccessListener { user ->
                val open = PendingIntent.getActivity(
                    this, 0,
                    Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    PendingIntent.FLAG_IMMUTABLE
                )
                val notification = NotificationCompat.Builder(this, "messages")
                    .setSmallIcon(android.R.drawable.stat_notify_chat)
                    .setContentTitle(user.getString("name") ?: "Pesan baru")
                    .setContentText(text)
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setContentIntent(open)
                    .setAutoCancel(true)
                    .build()
                getSystemService(NotificationManager::class.java).notify(friend.hashCode(), notification)
            }
    }

    override fun onDestroy() {
        friends?.remove()
        chats.values.forEach { it.remove() }
        super.onDestroy()
    }
}
