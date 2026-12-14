package com.example.data

import android.graphics.Bitmap
import android.graphics.Rect

enum class AssistantMode {
    IDLE,
    STANDBY_WAKE_WORD,
    LISTENING_COMMAND,
    THINKING_PLANNING,
    EXECUTING_ACTION,
    SPEAKING,
    AWAITING_CONFIRMATION
}

enum class ConversationRole {
    OWNER,
    BUBU,
    SYSTEM
}

data class AgentStepTrace(
    val stepNumber: Int,
    val toolName: String,
    val argumentsSummary: String,
    val resultSummary: String,
    val succeeded: Boolean,
    val verified: Boolean,
    val timestampMs: Long = System.currentTimeMillis()
)

data class ConversationEntry(
    val id: String,
    val role: ConversationRole,
    val text: String,
    val timestampMs: Long = System.currentTimeMillis(),
    val steps: List<AgentStepTrace> = emptyList(),
    val isError: Boolean = false
)

data class PendingConfirmation(
    val summary: String,
    val toolName: String,
    val argsJson: String
)

data class ScreenNodeInfo(
    val id: String,
    val className: String,
    val text: String,
    val contentDescription: String,
    val hintText: String,
    val viewIdResourceName: String,
    val isClickable: Boolean,
    val isEditable: Boolean,
    val isScrollable: Boolean,
    val isFocused: Boolean,
    val isPassword: Boolean,
    val bounds: Rect
) {
    fun displayLabel(): String {
        val raw = when {
            isPassword -> "[Protected Input]"
            text.isNotBlank() -> text
            contentDescription.isNotBlank() -> contentDescription
            hintText.isNotBlank() -> "Hint: $hintText"
            else -> className.substringAfterLast('.')
        }
        return raw.replace("\n", " ").take(90)
    }
}

data class ScreenSnapshot(
    val timestampMs: Long = System.currentTimeMillis(),
    val packageName: String = "",
    val appLabel: String = "",
    val nodes: List<ScreenNodeInfo> = emptyList(),
    val ocrText: String = "",
    val screenshotBitmap: Bitmap? = null,
    val accessibilityBlocked: Boolean = false,
    val visualCaptureSource: String = "None",
    val limitationNote: String? = null
) {
    fun toPromptSummary(): String {
        val sb = StringBuilder()
        sb.appendLine("ACTIVE_APP: ${appLabel.ifBlank { "Unknown" }} ($packageName)")
        sb.appendLine("VISUAL_SOURCE: $visualCaptureSource")
        if (accessibilityBlocked) {
            sb.appendLine("ACCESSIBILITY_STATUS: Blocked or unavailable for this window.")
        }
        if (!limitationNote.isNullOrBlank()) {
            sb.appendLine("LIMITATION_NOTE: $limitationNote")
        }
        if (nodes.isNotEmpty()) {
            sb.appendLine("UI_ELEMENTS (${nodes.size}):")
            nodes.take(65).forEach { node ->
                val flags = buildList {
                    if (node.isClickable) add("CLICKABLE")
                    if (node.isEditable) add("EDITABLE")
                    if (node.isScrollable) add("SCROLLABLE")
                    if (node.isFocused) add("FOCUSED")
                }.joinToString(",")
                val flagSuffix = if (flags.isNotEmpty()) " [$flags]" else ""
                val kind = node.className.substringAfterLast('.')
                sb.appendLine("${node.id} ($kind$flagSuffix): ${node.displayLabel()} @(${node.bounds.centerX()},${node.bounds.centerY()})")
            }
        } else {
            sb.appendLine("UI_ELEMENTS: None extracted.")
        }
        if (ocrText.isNotBlank()) {
            sb.appendLine("OCR_VISIBLE_TEXT:")
            sb.appendLine(ocrText.take(2500))
        }
        return sb.toString()
    }
}

data class SystemReadiness(
    val microphoneGranted: Boolean = false,
    val notificationsGranted: Boolean = true,
    val accessibilityEnabled: Boolean = false,
    val mediaProjectionActive: Boolean = false,
    val foregroundServiceRunning: Boolean = false,
    val batteryOptimizationIgnored: Boolean = false,
    val onDeviceSpeechAvailable: Boolean = false,
    val accessibilityStatusNote: String = ""
)
