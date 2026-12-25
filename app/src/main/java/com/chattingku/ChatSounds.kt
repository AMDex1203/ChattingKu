package com.chattingku

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool

enum class ChatSound { SEND, INCOMING, TYPING }

// Efek suara di dalam private chat (file ada di res/raw)
object ChatSounds {
    // 0.5 = setengah dari volume asli file
    private const val VOLUME = 0.15f
    private var pool: SoundPool? = null
    private val ids = mutableMapOf<ChatSound, Int>()
    private val ready = mutableSetOf<Int>()

    fun load(context: Context) {
        if (pool != null) return
        val app = context.applicationContext
        val soundPool = SoundPool.Builder()
            .setMaxStreams(3)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_INSTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            ).build()
        soundPool.setOnLoadCompleteListener { _, id, status -> if (status == 0) ready += id }
        ids[ChatSound.SEND] = soundPool.load(app, R.raw.send_message, 1)
        ids[ChatSound.INCOMING] = soundPool.load(app, R.raw.notification, 1)
        ids[ChatSound.TYPING] = soundPool.load(app, R.raw.typing_message, 1)
        pool = soundPool
    }

    fun play(context: Context, sound: ChatSound) {
        // hanya saat aplikasi terlihat; di latar belakang cukup notifikasi
        if (!NotifyService.appVisible) return
        load(context)
        val id = ids[sound] ?: return
        val volume = if (sound == ChatSound.INCOMING) 0.5f else VOLUME
        if (id in ready) pool?.play(id, volume, volume, 1, 0, 1f)
    }
}
