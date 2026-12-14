package com.chattingku

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.effect.Presentation
import androidx.media3.transformer.*
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

// Kecilkan video ke sekitar 720p / 2 Mbps. Hasil null = pakai file asli.
// Panggil dari thread latar, karena fungsi ini menunggu sampai selesai.
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
fun compressVideo(context: Context, uri: Uri): File? = runCatching {
    val info = MediaMetadataRetriever()
    val height: Int
    try {
        info.setDataSource(context, uri)
        fun read(key: Int) = info.extractMetadata(key)?.toIntOrNull() ?: 0
        var w = read(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
        var h = read(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
        if (read(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) % 180 != 0) w = h.also { h = w }
        // sisi pendek maksimal 720, tidak pernah diperbesar
        val short = minOf(w, h)
        height = if (short > 720) h * 720 / short / 2 * 2 else h
    } finally {
        info.release()
    }
    if (height <= 0) return@runCatching null

    val output = File(context.cacheDir, "upload.mp4").apply { delete() }
    val done = CountDownLatch(1)
    var success = false
    var transformer: Transformer? = null
    val main = Handler(Looper.getMainLooper())
    main.post {
        runCatching {
            val encoder = DefaultEncoderFactory.Builder(context).setRequestedVideoEncoderSettings(
                VideoEncoderSettings.Builder().setBitrate(2_000_000).build()
            ).build()
            val item = EditedMediaItem.Builder(MediaItem.fromUri(uri))
                .setEffects(Effects(emptyList(), listOf(Presentation.createForHeight(height))))
                .build()
            transformer = Transformer.Builder(context)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .setEncoderFactory(encoder)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, result: ExportResult) {
                        success = true
                        done.countDown()
                    }

                    override fun onError(composition: Composition, result: ExportResult, error: ExportException) {
                        done.countDown()
                    }
                })
                .build()
                .also { it.start(item, output.path) }
        }.onFailure { done.countDown() }
    }
    if (!done.await(3, TimeUnit.MINUTES)) main.post { transformer?.cancel() }
    output.takeIf { success && it.length() > 0 }
}.getOrNull()
