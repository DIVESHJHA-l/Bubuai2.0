package com.example.core

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.accessibility.BubuAccessibilityService
import com.example.agent.AgentLoopOutcome
import com.example.agent.BubuAgentExecutor
import com.example.agent.BubuGeminiPlanner
import com.example.data.AgentStepTrace
import com.example.data.AssistantMode
import com.example.data.BubuSettings
import com.example.data.BubuSettingsRepository
import com.example.data.ConversationEntry
import com.example.data.ConversationRole
import com.example.data.PendingConfirmation
import com.example.data.ScreenSnapshot
import com.example.data.SystemReadiness
import com.example.screen.ScreenCaptureManager
import com.example.screen.ScreenReaderEngine
import com.example.service.BubuForegroundService
import com.example.system.InstalledAppLauncher
import com.example.voice.BubuSpeechEngine
import com.example.voice.WakeWordMatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.UUID

private const val TAG = "BubuCoordinator"

/**
 * Application-scoped singleton orchestrator connecting the Background Foreground Service,
 * Silent Wake-Word + Continuous Voice Engine, Screen Reader (Accessibility + OCR + MediaProjection),
 * and the Gemini Screen-Aware AI Agent Loop.
 */
class BubuSessionCoordinator private constructor(private val appContext: Context) {

    companion object {
        @Volatile
        private var INSTANCE: BubuSessionCoordinator? = null

        fun getInstance(context: Context): BubuSessionCoordinator {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: BubuSessionCoordinator(context.applicationContext).also { INSTANCE = it }
            }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val settingsRepository = BubuSettingsRepository(appContext)
    val screenCaptureManager = ScreenCaptureManager(appContext)
    val screenReaderEngine = ScreenReaderEngine(screenCaptureManager)
    val appLauncher = InstalledAppLauncher(appContext)
    private val geminiPlanner = BubuGeminiPlanner()
    private val agentExecutor = BubuAgentExecutor(geminiPlanner, screenReaderEngine, appLauncher)

    private val _settings = MutableStateFlow(BubuSettings())
    val settings: StateFlow<BubuSettings> = _settings.asStateFlow()

    private val _mode = MutableStateFlow(AssistantMode.IDLE)
    val mode: StateFlow<AssistantMode> = _mode.asStateFlow()

    private val _statusDetail = MutableStateFlow("Assistant idle")
    val statusDetail: StateFlow<String> = _statusDetail.asStateFlow()

    private val _conversation = MutableStateFlow<List<ConversationEntry>>(emptyList())
    val conversation: StateFlow<List<ConversationEntry>> = _conversation.asStateFlow()

    private val _pendingConfirmation = MutableStateFlow<PendingConfirmation?>(null)
    val pendingConfirmation: StateFlow<PendingConfirmation?> = _pendingConfirmation.asStateFlow()

    private val _liveTraces = MutableStateFlow<List<AgentStepTrace>>(emptyList())
    val liveTraces: StateFlow<List<AgentStepTrace>> = _liveTraces.asStateFlow()

    private val _readiness = MutableStateFlow(SystemReadiness())
    val readiness: StateFlow<SystemReadiness> = _readiness.asStateFlow()

    private val _errorBanner = MutableStateFlow<String?>(null)
    val errorBanner: StateFlow<String?> = _errorBanner.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    val latestSnapshot: StateFlow<ScreenSnapshot> = screenReaderEngine.latestSnapshot

    private val multiTurnContext = mutableListOf<Pair<String, String>>()
    private var activeTaskJob: Job? = null
    private var continueConversationAfterSpeech = false

    val speechEngine: BubuSpeechEngine = BubuSpeechEngine(
        context = appContext,
        scope = scope,
        onWakeWordDetected = { trailingCommand -> handleWakeWord(trailingCommand) },
        onPartialTranscript = { partial -> _partialTranscript.value = partial },
        onCommandCaptured = { command -> handleSpokenCommand(command) },
        onTtsFinished = { handleTtsCompleted() },
        onUserBargeIn = { handleBargeIn() },
        onSessionIdleTimedOut = { handleIdleTimeout() },
        onEngineError = { err ->
            _errorBanner.value = err
            appendEntry(ConversationRole.SYSTEM, err, isError = true)
        }
    )

    val micAmplitude: StateFlow<Float> = speechEngine.vadEngine.amplitude

    init {
        scope.launch {
            settingsRepository.settingsFlow.collectLatest { latest ->
                _settings.value = latest
                speechEngine.updateSettings(latest)
            }
        }
        scope.launch {
            BubuAccessibilityService.isConnected.collectLatest { refreshReadiness() }
        }
        scope.launch {
            screenCaptureManager.isActive.collectLatest { refreshReadiness() }
        }
        refreshReadiness()
    }

    fun refreshReadiness() {
        val micGranted = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        val notifGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else true
        val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as PowerManager
        val batteryIgnored = powerManager.isIgnoringBatteryOptimizations(appContext.packageName)
        val accEnabled = BubuAccessibilityService.isConnected.value

        _readiness.value = SystemReadiness(
            microphoneGranted = micGranted,
            notificationsGranted = notifGranted,
            accessibilityEnabled = accEnabled,
            mediaProjectionActive = screenCaptureManager.isActive.value,
            foregroundServiceRunning = BubuForegroundService.isRunning.value,
            batteryOptimizationIgnored = batteryIgnored,
            onDeviceSpeechAvailable = speechEngine.isOnDeviceSpeechSupported(),
            accessibilityStatusNote = if (accEnabled) {
                "Connected: UI hierarchy + gesture automation ready"
            } else {
                "Disabled: Enable BUBU in Accessibility Settings for cross-app reading & actions"
            }
        )
    }

    fun startBackgroundAssistant() {
        refreshReadiness()
        if (!_readiness.value.microphoneGranted) {
            _errorBanner.value = "Grant Microphone permission to activate silent wake-word standby."
            return
        }
        _errorBanner.value = null
        BubuForegroundService.start(appContext)
        enterSilentStandby()
    }

    fun stopBackgroundAssistant() {
        activeTaskJob?.cancel()
        continueConversationAfterSpeech = false
        _pendingConfirmation.value = null
        speechEngine.stopAll()
        screenCaptureManager.stopProjection()
        BubuForegroundService.stop(appContext)
        _mode.value = AssistantMode.IDLE
        _statusDetail.value = "Assistant stopped"
        refreshReadiness()
    }

    fun startManualConversationSession() {
        refreshReadiness()
        if (!_readiness.value.microphoneGranted) {
            _errorBanner.value = "Grant Microphone permission to start a voice session."
            return
        }
        _errorBanner.value = null
        if (!BubuForegroundService.isRunning.value) {
            BubuForegroundService.start(appContext)
        }
        multiTurnContext.clear()
        val greeting = "I'm listening, ${_settings.value.ownerName}."
        appendEntry(ConversationRole.BUBU, greeting)
        continueConversationAfterSpeech = true
        speakResponse(greeting)
    }

    fun endConversationToStandby() {
        activeTaskJob?.cancel()
        _pendingConfirmation.value = null
        continueConversationAfterSpeech = false
        speechEngine.interruptSpeaking()
        if (BubuForegroundService.isRunning.value) {
            enterSilentStandby()
        } else {
            _mode.value = AssistantMode.IDLE
            _statusDetail.value = "Assistant idle"
        }
    }

    fun interruptCurrentSpeech() {
        if (_mode.value == AssistantMode.SPEAKING) {
            speechEngine.interruptSpeaking()
            handleBargeIn()
        }
    }

    fun submitTextCommand(command: String) {
        val clean = command.trim()
        if (clean.isEmpty()) return
        _errorBanner.value = null
        handleSpokenCommand(clean)
    }

    fun respondToConfirmation(approved: Boolean) {
        val pending = _pendingConfirmation.value ?: return
        _pendingConfirmation.value = null
        appendEntry(ConversationRole.OWNER, if (approved) "Yes, proceed." else "Cancel.")

        if (!approved) {
            val reply = "Cancelled, ${_settings.value.ownerName}. What next?"
            appendEntry(ConversationRole.BUBU, reply)
            continueConversationAfterSpeech = true
            speakResponse(reply)
            return
        }

        activeTaskJob?.cancel()
        activeTaskJob = scope.launch {
            _mode.value = AssistantMode.EXECUTING_ACTION
            _statusDetail.value = "Executing confirmed action..."
            updateForegroundNotification()
            val (result, updatedSnap) = agentExecutor.executeConfirmedTool(pending, _settings.value)
            val trace = AgentStepTrace(
                stepNumber = _liveTraces.value.size + 1,
                toolName = pending.toolName,
                argumentsSummary = "confirmed",
                resultSummary = result.message,
                succeeded = result.succeeded,
                verified = result.verified
            )
            val reply = if (result.succeeded) {
                "Done, ${_settings.value.ownerName}. ${result.message}"
            } else {
                "I couldn't complete that: ${result.message}"
            }
            appendEntry(ConversationRole.BUBU, reply, steps = listOf(trace), isError = !result.succeeded)
            continueConversationAfterSpeech = true
            speakResponse(reply)
        }
    }

    fun inspectScreenNow() {
        scope.launch {
            _statusDetail.value = "Inspecting active screen..."
            val snap = screenReaderEngine.inspectCurrentScreen(includeVisualCapture = _settings.value.cloudVisionEnabled)
            _statusDetail.value = "Captured ${snap.nodes.size} UI nodes • ${snap.appLabel.ifBlank { "Screen" }}"
        }
    }

    fun onMediaProjectionGranted(resultCode: Int, data: Intent) {
        val ok = screenCaptureManager.startProjection(resultCode, data)
        if (ok) {
            BubuForegroundService.upgradeForMediaProjection(appContext)
            inspectScreenNow()
        } else {
            _errorBanner.value = "Could not start MediaProjection visual capture."
        }
        refreshReadiness()
    }

    fun stopMediaProjection() {
        screenCaptureManager.stopProjection()
        refreshReadiness()
    }

    fun clearError() {
        _errorBanner.value = null
    }

    private fun enterSilentStandby() {
        _mode.value = AssistantMode.STANDBY_WAKE_WORD
        _statusDetail.value = "Silent wake-word active (\"Hey Bubu\")"
        _partialTranscript.value = ""
        updateForegroundNotification()
        speechEngine.startSilentStandby()
    }

    private fun handleWakeWord(trailingCommand: String) {
        _errorBanner.value = null
        if (trailingCommand.isNotBlank()) {
            // Owner said e.g. "Hey Bubu, open YouTube" in a single natural utterance
            handleSpokenCommand(trailingCommand)
        } else {
            val reply = "Yes ${_settings.value.ownerName}?"
            appendEntry(ConversationRole.BUBU, reply)
            continueConversationAfterSpeech = true
            speakResponse(reply)
        }
    }

    private fun handleSpokenCommand(command: String) {
        _partialTranscript.value = ""

        // Handle pending confirmation naturally by voice ("Haan", "Yes", "No", "Cancel")
        if (_pendingConfirmation.value != null) {
            if (WakeWordMatcher.isPositiveConfirmation(command)) {
                respondToConfirmation(true)
                return
            } else if (WakeWordMatcher.isNegativeConfirmation(command)) {
                respondToConfirmation(false)
                return
            }
        }

        if (WakeWordMatcher.isSleepCommand(command)) {
            appendEntry(ConversationRole.OWNER, command)
            val reply = "Standing by silently, ${_settings.value.ownerName}."
            appendEntry(ConversationRole.BUBU, reply)
            continueConversationAfterSpeech = false
            speakResponse(reply)
            return
        }

        appendEntry(ConversationRole.OWNER, command)
        multiTurnContext.add("Owner" to command)
        if (multiTurnContext.size > 14) multiTurnContext.removeAt(0)

        activeTaskJob?.cancel()
        activeTaskJob = scope.launch {
            _mode.value = AssistantMode.THINKING_PLANNING
            _statusDetail.value = "Inspecting screen & planning..."
            _liveTraces.value = emptyList()
            updateForegroundNotification()

            try {
                val outcome = agentExecutor.executeCommand(
                    ownerCommand = command,
                    settings = _settings.value,
                    conversationContext = multiTurnContext.toList(),
                    onProgressStatus = { label, trace ->
                        _mode.value = AssistantMode.EXECUTING_ACTION
                        _statusDetail.value = label
                        if (trace != null) {
                            _liveTraces.value = _liveTraces.value + trace
                        }
                        updateForegroundNotification()
                    }
                )

                when (outcome) {
                    is AgentLoopOutcome.Completed -> {
                        multiTurnContext.add("BUBU" to outcome.spokenReply)
                        appendEntry(ConversationRole.BUBU, outcome.spokenReply, steps = outcome.traces)
                        continueConversationAfterSpeech = true
                        speakResponse(outcome.spokenReply)
                    }

                    is AgentLoopOutcome.NeedsOwnerInput -> {
                        multiTurnContext.add("BUBU" to outcome.question)
                        appendEntry(ConversationRole.BUBU, outcome.question, steps = outcome.traces)
                        continueConversationAfterSpeech = true
                        speakResponse(outcome.question)
                    }

                    is AgentLoopOutcome.NeedsConfirmation -> {
                        _pendingConfirmation.value = outcome.confirmation
                        _mode.value = AssistantMode.AWAITING_CONFIRMATION
                        _statusDetail.value = "Waiting for confirmation..."
                        multiTurnContext.add("BUBU" to outcome.confirmation.summary)
                        appendEntry(ConversationRole.BUBU, outcome.confirmation.summary, steps = outcome.traces)
                        continueConversationAfterSpeech = true
                        speakResponse(outcome.confirmation.summary)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Agent execution failed", e)
                val errMsg = "Gemini or execution error: ${e.localizedMessage ?: "Unknown error"}"
                _errorBanner.value = errMsg
                appendEntry(ConversationRole.BUBU, errMsg, isError = true)
                continueConversationAfterSpeech = true
                speakResponse("Sorry ${_settings.value.ownerName}, I hit an error: ${e.localizedMessage ?: "please check diagnostics."}")
            }
        }
    }

    private fun speakResponse(text: String) {
        _mode.value = if (_pendingConfirmation.value != null) {
            AssistantMode.AWAITING_CONFIRMATION
        } else {
            AssistantMode.SPEAKING
        }
        _statusDetail.value = if (_settings.value.bargeInEnabled) {
            "Speaking • Speak anytime to interrupt"
        } else {
            "Speaking..."
        }
        updateForegroundNotification()
        speechEngine.speak(text)
    }

    private fun handleTtsCompleted() {
        if (continueConversationAfterSpeech) {
            _mode.value = if (_pendingConfirmation.value != null) {
                AssistantMode.AWAITING_CONFIRMATION
            } else {
                AssistantMode.LISTENING_COMMAND
            }
            _statusDetail.value = if (_pendingConfirmation.value != null) {
                "Listening for confirmation (Yes / No)..."
            } else {
                "Listening for next command..."
            }
            updateForegroundNotification()
            speechEngine.startActiveConversationTurn()
        } else if (BubuForegroundService.isRunning.value) {
            enterSilentStandby()
        } else {
            _mode.value = AssistantMode.IDLE
            _statusDetail.value = "Assistant idle"
        }
    }

    private fun handleBargeIn() {
        activeTaskJob?.cancel()
        _mode.value = AssistantMode.LISTENING_COMMAND
        _statusDetail.value = "Interrupted • Listening..."
        updateForegroundNotification()
        speechEngine.startActiveConversationTurn()
    }

    private fun handleIdleTimeout() {
        _pendingConfirmation.value = null
        continueConversationAfterSpeech = false
        appendEntry(ConversationRole.SYSTEM, "Conversation idle timeout reached. Returned to silent wake-word standby.")
        if (BubuForegroundService.isRunning.value) {
            enterSilentStandby()
        } else {
            _mode.value = AssistantMode.IDLE
            _statusDetail.value = "Assistant idle"
        }
    }

    private fun appendEntry(
        role: ConversationRole,
        text: String,
        steps: List<AgentStepTrace> = emptyList(),
        isError: Boolean = false
    ) {
        val entry = ConversationEntry(
            id = UUID.randomUUID().toString(),
            role = role,
            text = text,
            steps = steps,
            isError = isError
        )
        _conversation.value = (_conversation.value + entry).takeLast(50)
    }

    private fun updateForegroundNotification() {
        if (BubuForegroundService.isRunning.value) {
            BubuForegroundService.updateStatus(appContext, _statusDetail.value)
        }
    }
}
