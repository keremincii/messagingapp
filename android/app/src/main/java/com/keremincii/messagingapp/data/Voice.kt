package com.keremincii.messagingapp.data

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import java.io.File

// Sesli mesaj kaydı (mikrofon -> m4a dosyası)
class VoiceRecorder(private val context: Context) {
    private val file = File(context.cacheDir, "kayit.m4a")
    private var recorder: MediaRecorder? = null

    fun start() {
        @Suppress("DEPRECATION") // eski Android'lerde tek yol bu
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()
        recorder = r
        r.setAudioSource(MediaRecorder.AudioSource.MIC)
        r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        r.setAudioEncodingBitRate(32_000) // konuşma için yeterli, dosya küçük
        r.setAudioSamplingRate(44_100)
        r.setOutputFile(file.path)
        r.prepare()
        r.start()
    }

    /** Kaydı bitirir ve sesi döndürür. */
    fun stop(): ByteArray = try {
        recorder?.stop()
        file.readBytes()
    } finally {
        cancel()
    }

    fun cancel() {
        recorder?.release()
        recorder = null
        file.delete() // şifresiz ses telefonda kalmasın
    }
}

// Sesli mesajı çalar
class VoicePlayer(cacheDir: File) {
    private val file = File(cacheDir, "calan.m4a")
    private var player: MediaPlayer? = null

    fun play(audio: ByteArray, onEnd: () -> Unit) {
        stop()
        file.writeBytes(audio)
        val p = MediaPlayer()
        player = p
        p.setDataSource(file.path)
        p.setOnCompletionListener {
            stop()
            onEnd()
        }
        p.prepare()
        p.start()
    }

    fun stop() {
        player?.release()
        player = null
        file.delete() // şifresiz ses telefonda kalmasın
    }
}
