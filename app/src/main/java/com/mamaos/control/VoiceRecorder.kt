package com.mamaos.control

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import java.io.File

/** Graba un mensaje de voz corto (AAC, máx. 60 s) para enviarlo cifrado. */
class VoiceRecorder(private val ctx: Context) {
    private var rec: MediaRecorder? = null
    private val file = File(ctx.cacheDir, "voice_out.m4a")

    fun start() {
        file.delete()
        rec = (if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else @Suppress("DEPRECATION") MediaRecorder()).apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setAudioEncodingBitRate(32_000)
            setAudioSamplingRate(22_050)
            setMaxDuration(60_000)
            setOutputFile(file.absolutePath)
            prepare(); start()
        }
    }

    /** Detiene y devuelve el audio, o null si falló. */
    fun stop(): ByteArray? {
        val r = rec ?: return null
        rec = null
        return runCatching { r.stop(); r.release(); file.readBytes() }.getOrNull()
    }
}
