package com.example.voice

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.example.data.BubuSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

private const val TAG = "BubuSpeechEngine"

object WakeWordMatcher {
    data class WakeMatchResult(
        val matched: Boolean,
        val trailingCommand: String
    )

    fun match(transcript: String, configuredPhrasesCsv: String): WakeMatchResult {
        val clean = transcript.trim()
        if (clean.isBlank()) return WakeMatchResult(false, "")
        val lower = clean.lowercase(Locale.ROOT)

        val phrases = configuredPhrasesCsv
            .split(",")
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotEmpty() }
            .ifEmpty { listOf("hey bubu", "bubu", "ok bubu") }

        // Common STT phonetic variants of "bubu"
        val expandedPhrases = (phrases + listOf("hey bubu", "hey boo boo", "ok bubu", "bubu", "boo boo"))
            .distinct()
            .sortedByDescending { it.length }

        for (phrase in expandedPhrases) {
            val idx = lower.indexOf(phrase)
            if (idx >= 0) {
                val after = clean.substring(idx + phrase.length)
                    .trimStart(',', ' ', '.', '!', '?', ':')
                    .trim()
                return WakeMatchResult(true, after)
            }
        }
        return WakeMatchResult(false, "")
    }

    fun isSleepCommand(transcript: String): Boolean {
        val lower = transcript.trim().lowercase(Locale.ROOT)
        return lower in setOf(
            "stop listening",
            "go to sleep",
            "sleep bubu",
            "bye bubu",
            "goodbye bubu",
            "standby",
            "bas karo",
            "chup ho jao",
            "stop bubu"
        )
    }

    fun isPositiveConfirmation(transcript: String): Boolean {
        val lower = transcript.trim().lowercase(Locale.ROOT)
        val positives = listOf("yes", "haan", "ha", "hanji", "yeah", "yep", "sure", "ok", "okay", "send it", "bhej do", "kar do", "confirm", "do it", "go ahead")
        return positives.any { lower == it || lower.startsWith("$it ") || lower.endsWith(" $it") }
    }

    fun isNegativeConfirmation(transcript: String): Boolean {
        val lower = transcript.trim().lowercase(Locale.ROOT)
        val negatives = listOf("no", "nahi", "na", "cancel", "stop", "mat bhejo", "mat karo", "don't", "abort", "ruko")
        return negatives.any { lower == it || lower.startsWith("$it ") || lower.endsWith(" $it") }
    }
}

/**
 * Coordinates silent AudioRecord standby VAD, SpeechRecognizer wake verification / continuous
 * conversation turns, and TextToSpeech with hardware-AEC smart voice interruption.
 */
class BubuSpeechEngine(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onWakeWordDetected: (trailingCommand: String) -> Unit,
    private val onPartialTranscript: (String) -> Unit,
    private val onCommandCaptured: (String) -> Unit,
    private val onTtsFinished: () -> Unit,
    private val onUserBargeIn: () -> Unit,
    private val onSessionIdleTimedOut: () -> Unit,
    private val onEngineError: (String) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val chimePlayer = AudioChimePlayer(context)
    val vadEngine = SilentWakeWordAndVadEngine(context, scope)

    private val _partialText = MutableStateFlow("")
    val partialText: StateFlow<String> = _partialText.asStateFlow()

    private val _isTtsReady = MutableStateFlow(false)
    val isTtsReady: StateFlow<Boolean> = _isTtsReady.asStateFlow()

    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private var activeSettings = BubuSettings()
    private var isExpectingWakeWord = false
    private var isListeningActiveTurn = false
    private var idleTimerJob: Job? = null
    private var currentUtteranceId: String? = null

    init {
        initTextToSpeech()
    }

    fun updateSettings(settings: BubuSettings) {
        activeSettings = settings
        vadEngine.updateBargeInSensitivity(settings.bargeInSensitivity)
        textToSpeech?.setSpeechRate(settings.ttsSpeechRate)
    }

    fun isOnDeviceSpeechSupported(): Boolean {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
    }

    private fun initTextToSpeech() {
        mainHandler.post {
            textToSpeech = TextToSpeech(context.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    val tts = textToSpeech
                    tts?.setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANT)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    tts?.setSpeechRate(activeSettings.ttsSpeechRate)
                    val locale = Locale.forLanguageTag(activeSettings.speechLocale)
                    val langResult = tts?.setLanguage(locale)
                    if (langResult == TextToSpeech.LANG_MISSING_DATA ||
                        langResult == TextToSpeech.LANG_NOT_SUPPORTED
                    ) {
                        tts?.setLanguage(Locale.US)
                    }
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            if (activeSettings.bargeInEnabled) {
                                vadEngine.startBargeInMonitoring {
                                    mainHandler.post {
                                        if (currentUtteranceId == utteranceId) {
                                            Log.d(TAG, "Smart barge-in triggered! Stopping TTS.")
                                            stopSpeakingInternal()
                                            onUserBargeIn()
                                        }
                                    }
                                }
                            }
                        }

                        override fun onDone(utteranceId: String?) {
                            mainHandler.post {
                                if (currentUtteranceId == utteranceId) {
                                    currentUtteranceId = null
                                    vadEngine.stopMonitoring()
                                    onTtsFinished()
                                }
                            }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            mainHandler.post {
                                if (currentUtteranceId == utteranceId) {
                                    currentUtteranceId = null
                                    vadEngine.stopMonitoring()
                                    onTtsFinished()
                                }
                            }
                        }
                    })
                    _isTtsReady.value = true
                } else {
                    Log.e(TAG, "TTS initialization failed with status=$status")
                }
            }
        }
    }

    fun startSilentStandby() {
        cancelIdleTimer()
        isExpectingWakeWord = true
        isListeningActiveTurn = false
        stopRecognizerInternal()
        vadEngine.startStandbyMonitoring {
            // Speech onset detected silently by AudioRecord VAD; verify wake word using SpeechRecognizer
            mainHandler.post {
                if (isExpectingWakeWord) {
                    startRecognizer(forWakeCheck = true)
                }
            }
        }
    }

    fun startActiveConversationTurn() {
        isExpectingWakeWord = false
        isListeningActiveTurn = true
        resetIdleTimer()
        vadEngine.stopMonitoring()
        mainHandler.post {
            startRecognizer(forWakeCheck = false)
        }
    }

    fun playWakeConfirmationIfEnabled() {
        chimePlayer.playOptionalActivationChime(activeSettings.activationSoundEnabled)
    }

    fun speak(text: String) {
        cancelIdleTimer()
        vadEngine.stopMonitoring()
        stopRecognizerInternal()

        val cleanSpeech = sanitizeForSpeech(text)
        if (cleanSpeech.isBlank()) {
            onTtsFinished()
            return
        }

        mainHandler.post {
            val tts = textToSpeech
            if (tts == null || !_isTtsReady.value) {
                onTtsFinished()
                return@post
            }
            val utteranceId = UUID.randomUUID().toString()
            currentUtteranceId = utteranceId
            val params = Bundle().apply {
                putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, utteranceId)
            }
            tts.setSpeechRate(activeSettings.ttsSpeechRate)
            tts.speak(cleanSpeech, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
        }
    }

    fun interruptSpeaking() {
        mainHandler.post {
            stopSpeakingInternal()
        }
    }

    fun stopAll() {
        cancelIdleTimer()
        isExpectingWakeWord = false
        isListeningActiveTurn = false
        vadEngine.stopMonitoring()
        mainHandler.post {
            stopRecognizerInternal()
            stopSpeakingInternal()
        }
    }

    fun release() {
        stopAll()
        mainHandler.post {
            try {
                textToSpeech?.shutdown()
            } catch (_: Exception) {
            }
            textToSpeech = null
        }
    }

    private fun stopSpeakingInternal() {
        currentUtteranceId = null
        vadEngine.stopMonitoring()
        try {
            textToSpeech?.stop()
        } catch (_: Exception) {
        }
    }

    private fun startRecognizer(forWakeCheck: Boolean) {
        stopRecognizerInternal()
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onEngineError("Android Speech Recognition service is unavailable on this device.")
            return
        }

        val recognizer = try {
            if (forWakeCheck && isOnDeviceSpeechSupported()) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            } else {
                SpeechRecognizer.createSpeechRecognizer(context)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Falling back to default SpeechRecognizer: ${e.message}")
            SpeechRecognizer.createSpeechRecognizer(context)
        }

        speechRecognizer = recognizer
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                _partialText.value = ""
            }

            override fun onBeginningOfSpeech() {
                if (!forWakeCheck) resetIdleTimer()
            }

            override fun onRmsChanged(rmsdB: Float) {
                // Smoothly normalize SpeechRecognizer dB (-2..10) into 0..1 when VAD is handed off
                val norm = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                if (!forWakeCheck) {
                    // Emit only via partial/HUD if needed
                }
            }

            override fun onBufferReceived(buffer: ByteArray?) {}

            override fun onEndOfSpeech() {}

            override fun onError(error: Int) {
                _partialText.value = ""
                if (forWakeCheck) {
                    // Quietly return to silent AudioRecord VAD without beeping or complaining
                    if (isExpectingWakeWord) {
                        startSilentStandby()
                    }
                    return
                }
                if (!isListeningActiveTurn) return

                when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH,
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                        // In active conversation mode, re-arm silently while idle timer runs
                        scope.launch {
                            delay(220L)
                            if (isListeningActiveTurn) {
                                mainHandler.post { startRecognizer(forWakeCheck = false) }
                            }
                        }
                    }
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                        onEngineError("Microphone permission is required for voice commands.")
                    }
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                        scope.launch {
                            delay(350L)
                            if (isListeningActiveTurn) {
                                mainHandler.post { startRecognizer(forWakeCheck = false) }
                            }
                        }
                    }
                    else -> {
                        Log.w(TAG, "SpeechRecognizer error=$error in active turn; retrying")
                        scope.launch {
                            delay(450L)
                            if (isListeningActiveTurn) {
                                mainHandler.post { startRecognizer(forWakeCheck = false) }
                            }
                        }
                    }
                }
            }

            override fun onResults(results: Bundle?) {
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                val text = matches.firstOrNull().orEmpty().trim()
                _partialText.value = ""

                if (forWakeCheck) {
                    val match = WakeWordMatcher.match(text, activeSettings.wakePhrases)
                    if (match.matched) {
                        isExpectingWakeWord = false
                        playWakeConfirmationIfEnabled()
                        onWakeWordDetected(match.trailingCommand)
                    } else if (isExpectingWakeWord) {
                        // False alarm speech (room chatter without wake word) -> back to silent VAD
                        startSilentStandby()
                    }
                    return
                }

                if (!isListeningActiveTurn) return
                if (text.isBlank()) {
                    startRecognizer(forWakeCheck = false)
                    return
                }

                cancelIdleTimer()
                isListeningActiveTurn = false
                onCommandCaptured(text)
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    .orEmpty()
                if (partial.isNotBlank()) {
                    _partialText.value = partial
                    if (!forWakeCheck) {
                        resetIdleTimer()
                        onPartialTranscript(partial)
                    } else {
                        // Fast-path wake detection as soon as wake phrase appears in partial transcript
                        val match = WakeWordMatcher.match(partial, activeSettings.wakePhrases)
                        if (match.matched && match.trailingCommand.isBlank()) {
                            // Keep listening briefly for trailing command or let onResults complete
                        }
                    }
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, activeSettings.speechLocale)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            if (forWakeCheck) {
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 900L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 700L)
            } else {
                putExtra(
                    RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS,
                    activeSettings.endOfSpeechSilenceMs
                )
                putExtra(
                    RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS,
                    (activeSettings.endOfSpeechSilenceMs * 0.8f).toLong()
                )
            }
        }

        try {
            chimePlayer.withSystemBeepSuppressed {
                recognizer.startListening(intent)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start SpeechRecognizer", e)
            if (forWakeCheck && isExpectingWakeWord) {
                startSilentStandby()
            } else {
                onEngineError("Could not start speech recognition: ${e.localizedMessage}")
            }
        }
    }

    private fun stopRecognizerInternal() {
        try {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        }
        speechRecognizer = null
    }

    private fun resetIdleTimer() {
        idleTimerJob?.cancel()
        val timeoutMs = activeSettings.sessionIdleTimeoutSec * 1000L
        idleTimerJob = scope.launch {
            delay(timeoutMs)
            if (isListeningActiveTurn) {
                isListeningActiveTurn = false
                mainHandler.post { stopRecognizerInternal() }
                onSessionIdleTimedOut()
            }
        }
    }

    private fun cancelIdleTimer() {
        idleTimerJob?.cancel()
        idleTimerJob = null
    }

    private fun sanitizeForSpeech(input: String): String {
        return input
            .replace(Regex("[*_`#>]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
