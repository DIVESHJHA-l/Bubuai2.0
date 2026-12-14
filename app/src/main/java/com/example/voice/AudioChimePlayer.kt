package com.example.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.util.Log
import kotlin.math.PI
import kotlin.math.sin

private const val TAG = "AudioChimePlayer"

/**
 * Handles optional user-enabled subtle activation cues and best-effort suppression of
 * OS SpeechRecognizer chimes so background standby never produces ting-ting beeps.
 */
class AudioChimePlayer(private val context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    /**
     * Plays a soft 100ms sinusoidal wake confirmation tone ONLY if explicitly enabled by owner.
     * Default setting is OFF.
     */
    fun playOptionalActivationChime(enabled: Boolean) {
        if (!enabled) return
        Thread {
            try {
                val sampleRate = 24000
                val durationMs = 110
                val numSamples = (sampleRate * durationMs) / 1000
                val buffer = ShortArray(numSamples)
                val freq = 660.0
                for (i in 0 until numSamples) {
                    val env = sin(PI * i / numSamples) // Smooth fade-in/out envelope, zero click
                    val sample = sin(2.0 * PI * i * freq / sampleRate) * env * 0.22
                    buffer[i] = (sample * Short.MAX_VALUE).toInt().toShort()
                }
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANT)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(buffer.size * 2)
                    .build()
                track.write(buffer, 0, buffer.size)
                track.play()
                Thread.sleep(durationMs.toLong() + 30L)
                track.stop()
                track.release()
            } catch (e: Exception) {
                Log.w(TAG, "Optional activation chime skipped: ${e.message}")
            }
        }.start()
    }

    /**
     * Temporarily suppresses notification/system chime streams around SpeechRecognizer startup
     * when permitted by OS audio policy, then restores immediately.
     */
    fun <T> withSystemBeepSuppressed(block: () -> T): T {
        val suppressedStreams = mutableListOf<Int>()
        try {
            val streams = intArrayOf(AudioManager.STREAM_NOTIFICATION, AudioManager.STREAM_SYSTEM)
            for (stream in streams) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !audioManager.isStreamMute(stream)) {
                    try {
                        audioManager.adjustStreamVolume(stream, AudioManager.ADJUST_MUTE, 0)
                        suppressedStreams.add(stream)
                    } catch (_: SecurityException) {
                        // Do Not Disturb access not granted; skip muting safely.
                    }
                }
            }
            return block()
        } finally {
            if (suppressedStreams.isNotEmpty()) {
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                    for (stream in suppressedStreams) {
                        try {
                            audioManager.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, 0)
                        } catch (_: SecurityException) {
                        }
                    }
                }, 420L)
            }
        }
    }
}
