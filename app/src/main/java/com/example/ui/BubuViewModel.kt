package com.example.ui

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.BubuSessionCoordinator
import com.example.data.AgentStepTrace
import com.example.data.AssistantMode
import com.example.data.BubuSettings
import com.example.data.ConversationEntry
import com.example.data.PendingConfirmation
import com.example.data.ScreenSnapshot
import com.example.data.SystemReadiness
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class BubuViewModel(application: Application) : AndroidViewModel(application) {

    private val coordinator = BubuSessionCoordinator.getInstance(application)

    val settings: StateFlow<BubuSettings> = coordinator.settings
    val mode: StateFlow<AssistantMode> = coordinator.mode
    val statusDetail: StateFlow<String> = coordinator.statusDetail
    val conversation: StateFlow<List<ConversationEntry>> = coordinator.conversation
    val pendingConfirmation: StateFlow<PendingConfirmation?> = coordinator.pendingConfirmation
    val liveTraces: StateFlow<List<AgentStepTrace>> = coordinator.liveTraces
    val readiness: StateFlow<SystemReadiness> = coordinator.readiness
    val errorBanner: StateFlow<String?> = coordinator.errorBanner
    val partialTranscript: StateFlow<String> = coordinator.partialTranscript
    val micAmplitude: StateFlow<Float> = coordinator.micAmplitude
    val latestSnapshot: StateFlow<ScreenSnapshot> = coordinator.latestSnapshot

    fun createMediaProjectionIntent(): Intent =
        coordinator.screenCaptureManager.createCaptureIntent()

    fun refreshReadiness() = coordinator.refreshReadiness()
    fun startBackgroundAssistant() = coordinator.startBackgroundAssistant()
    fun stopBackgroundAssistant() = coordinator.stopBackgroundAssistant()
    fun startManualSession() = coordinator.startManualConversationSession()
    fun endConversationToStandby() = coordinator.endConversationToStandby()
    fun interruptCurrentSpeech() = coordinator.interruptCurrentSpeech()
    fun submitTextCommand(command: String) = coordinator.submitTextCommand(command)
    fun respondToConfirmation(approved: Boolean) = coordinator.respondToConfirmation(approved)
    fun inspectScreenNow() = coordinator.inspectScreenNow()
    fun onMediaProjectionGranted(resultCode: Int, data: Intent) =
        coordinator.onMediaProjectionGranted(resultCode, data)
    fun stopMediaProjection() = coordinator.stopMediaProjection()
    fun clearError() = coordinator.clearError()

    fun updateOwnerName(name: String) = viewModelScope.launch {
        coordinator.settingsRepository.updateOwnerName(name)
    }

    fun updateWakePhrases(phrases: String) = viewModelScope.launch {
        coordinator.settingsRepository.updateWakePhrases(phrases)
    }

    fun setActivationSoundEnabled(enabled: Boolean) = viewModelScope.launch {
        coordinator.settingsRepository.setActivationSoundEnabled(enabled)
    }

    fun setBackgroundListeningEnabled(enabled: Boolean) = viewModelScope.launch {
        coordinator.settingsRepository.setBackgroundListeningEnabled(enabled)
        if (!enabled && coordinator.readiness.value.foregroundServiceRunning) {
            coordinator.stopBackgroundAssistant()
        }
    }

    fun setEndOfSpeechSilenceMs(ms: Long) = viewModelScope.launch {
        coordinator.settingsRepository.setEndOfSpeechSilenceMs(ms)
    }

    fun setSessionIdleTimeoutSec(sec: Int) = viewModelScope.launch {
        coordinator.settingsRepository.setSessionIdleTimeoutSec(sec)
    }

    fun setBargeInEnabled(enabled: Boolean) = viewModelScope.launch {
        coordinator.settingsRepository.setBargeInEnabled(enabled)
    }

    fun setBargeInSensitivity(value: Float) = viewModelScope.launch {
        coordinator.settingsRepository.setBargeInSensitivity(value)
    }

    fun setSpeechLocale(locale: String) = viewModelScope.launch {
        coordinator.settingsRepository.setSpeechLocale(locale)
    }

    fun setCloudVisionEnabled(enabled: Boolean) = viewModelScope.launch {
        coordinator.settingsRepository.setCloudVisionEnabled(enabled)
    }

    fun setTtsSpeechRate(rate: Float) = viewModelScope.launch {
        coordinator.settingsRepository.setTtsSpeechRate(rate)
    }
}
