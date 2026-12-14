package com.example.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.sqrt

private const val TAG = "SilentVadEngine"

/**
 * Real-time silent AudioRecord Voice Activity Detection (VAD) engine.
 * - Zero system beeps, zero cloud audio streaming while waiting in standby.
 * - Uses adaptive ambient noise floor + Zero Crossing Rate (ZCR) to detect genuine human speech onset.
 * - Supports hardware AcousticEchoCanceler (AEC) during TTS playback for real smart barge-in interruption.
 */
class SilentWakeWordAndVadEngine(
    private val context: Context,
    private val scope: CoroutineScope
) {
    enum class MonitorMode {
        STOPPED,
        STANDBY_WAKE,
        SPEAKING_BARGE_IN
    }

    private val _amplitude = MutableStateFlow(0f)
    val amplitude: StateFlow<Float> = _amplitude.asStateFlow()

    private val _mode = MutableStateFlow(MonitorMode.STOPPED)
    val mode: StateFlow<MonitorMode> = _mode.asStateFlow()

    private var monitorJob: Job? = null
    private var audioRecord: AudioRecord? = null
    private var aec: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null

    @Volatile
    private var bargeInSensitivity: Float = 0.65f

    fun updateBargeInSensitivity(sensitivity: Float) {
        bargeInSensitivity = sensitivity.coerceIn(0.2f, 0.95f)
    }

    fun startStandbyMonitoring(onSpeechOnset: () -> Unit) {
        startInternal(MonitorMode.STANDBY_WAKE, onTrigger = onSpeechOnset)
    }

    fun startBargeInMonitoring(onUserInterrupt: () -> Unit) {
        startInternal(MonitorMode.SPEAKING_BARGE_IN, onTrigger = onUserInterrupt)
    }

    fun stopMonitoring() {
        _mode.value = MonitorMode.STOPPED
        monitorJob?.cancel()
        monitorJob = null
        releaseAudioRecord()
        _amplitude.value = 0f
    }

    private fun startInternal(targetMode: MonitorMode, onTrigger: () -> Unit) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "RECORD_AUDIO permission missing; cannot start silent VAD.")
            return
        }

        stopMonitoring()
        _mode.value = targetMode

        monitorJob = scope.launch(Dispatchers.IO) {
            val sampleRate = 16000
            val frameSize = 512 // 32ms per frame
            val minBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(frameSize * 4)

            val audioSource = if (targetMode == MonitorMode.SPEAKING_BARGE_IN) {
                MediaRecorder.AudioSource.VOICE_COMMUNICATION
            } else {
                MediaRecorder.AudioSource.VOICE_RECOGNITION
            }

            val recorder = try {
                AudioRecord(
                    audioSource,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf
                )
            } catch (e: SecurityException) {
                Log.e(TAG, "SecurityException creating AudioRecord", e)
                return@launch
            }

            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                Log.e(TAG, "AudioRecord failed to initialize for source=$audioSource")
                recorder.release()
                return@launch
            }

            audioRecord = recorder
            attachAudioEffects(recorder.audioSessionId, enableAec = targetMode == MonitorMode.SPEAKING_BARGE_IN)

            try {
                recorder.startRecording()
            } catch (e: IllegalStateException) {
                Log.e(TAG, "AudioRecord startRecording failed", e)
                releaseAudioRecord()
                return@launch
            }

            val buffer = ShortArray(frameSize)
            var noiseFloor = 0.015f
            var consecutiveSpeechFrames = 0
            // Ignore first 280ms of TTS playback in barge-in mode to avoid initial speaker transient
            val warmupFrames = if (targetMode == MonitorMode.SPEAKING_BARGE_IN) 9 else 4
            var frameCounter = 0

            while (isActive && _mode.value == targetMode) {
                val read = recorder.read(buffer, 0, frameSize)
                if (read <= 0) {
                    delay(16L)
                    continue
                }
                frameCounter++

                val stats = analyzeFrame(buffer, read)
                val normalized = (stats.rms * 5.5f).coerceIn(0f, 1f)
                _amplitude.value = normalized

                if (frameCounter <= warmupFrames) {
                    noiseFloor = (noiseFloor * 0.8f) + (stats.rms * 0.2f)
                    continue
                }

                // Speech typically exhibits moderate ZCR (0.04..0.38) vs pure DC hum or static hiss
                val isSpeechLikeZcr = stats.zcr in 0.03f..0.42f

                val threshold = if (targetMode == MonitorMode.SPEAKING_BARGE_IN) {
                    val sensitivityFactor = 1.35f - bargeInSensitivity // Higher sensitivity -> lower threshold
                    maxOf(0.042f * sensitivityFactor, noiseFloor * (2.6f * sensitivityFactor))
                } else {
                    maxOf(0.022f, noiseFloor * 2.4f)
                }

                if (stats.rms > threshold && isSpeechLikeZcr) {
                    consecutiveSpeechFrames++
                    val requiredFrames = if (targetMode == MonitorMode.SPEAKING_BARGE_IN) 4 else 3
                    if (consecutiveSpeechFrames >= requiredFrames) {
                        Log.d(TAG, "VAD triggered in mode=$targetMode rms=${stats.rms} floor=$noiseFloor")
                        // Release AudioRecord BEFORE invoking SpeechRecognizer so mic ownership transfers cleanly
                        releaseAudioRecord()
                        _mode.value = MonitorMode.STOPPED
                        onTrigger()
                        break
                    }
                } else {
                    consecutiveSpeechFrames = (consecutiveSpeechFrames - 1).coerceAtLeast(0)
                    // Slowly adapt ambient noise floor when room is quiet
                    noiseFloor = (noiseFloor * 0.96f) + (stats.rms.coerceAtMost(0.06f) * 0.04f)
                }
            }
        }
    }

    private fun attachAudioEffects(sessionId: Int, enableAec: Boolean) {
        try {
            if (enableAec && AcousticEchoCanceler.isAvailable()) {
                aec = AcousticEchoCanceler.create(sessionId)?.apply { enabled = true }
            }
            if (NoiseSuppressor.isAvailable()) {
                noiseSuppressor = NoiseSuppressor.create(sessionId)?.apply { enabled = true }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Audio effect attachment skipped: ${e.message}")
        }
    }

    private fun releaseAudioRecord() {
        try {
            aec?.release()
        } catch (_: Exception) {
        }
        aec = null
        try {
            noiseSuppressor?.release()
        } catch (_: Exception) {
        }
        noiseSuppressor = null
        try {
            audioRecord?.let { rec ->
                if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    rec.stop()
                }
                rec.release()
            }
        } catch (_: Exception) {
        }
        audioRecord = null
    }

    private data class FrameStats(val rms: Float, val zcr: Float)

    private fun analyzeFrame(samples: ShortArray, count: Int): FrameStats {
        var sumSq = 0.0
        var zeroCrossings = 0
        var prev = samples[0].toInt()
        for (i in 0 until count) {
            val s = samples[i].toInt()
            val norm = s / 32768.0
            sumSq += norm * norm
            if ((s >= 0 && prev < 0) || (s < 0 && prev >= 0)) {
                zeroCrossings++
            }
            prev = s
        }
        val rms = sqrt(sumSq / count).toFloat()
        val zcr = zeroCrossings.toFloat() / count.toFloat()
        return FrameStats(rms, zcr)
    }
}
