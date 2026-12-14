package com.example.agent

import com.example.accessibility.ActionExecutionResult
import com.example.accessibility.BubuAccessibilityService
import com.example.data.AgentStepTrace
import com.example.data.BubuSettings
import com.example.data.PendingConfirmation
import com.example.data.ScreenSnapshot
import com.example.screen.ScreenReaderEngine
import com.example.system.InstalledAppLauncher
import kotlinx.coroutines.delay
import org.json.JSONObject

private const val MAX_AGENT_STEPS = 8

sealed interface AgentLoopOutcome {
    data class Completed(
        val spokenReply: String,
        val traces: List<AgentStepTrace>,
        val latestSnapshot: ScreenSnapshot
    ) : AgentLoopOutcome

    data class NeedsOwnerInput(
        val question: String,
        val traces: List<AgentStepTrace>,
        val latestSnapshot: ScreenSnapshot
    ) : AgentLoopOutcome

    data class NeedsConfirmation(
        val confirmation: PendingConfirmation,
        val traces: List<AgentStepTrace>,
        val latestSnapshot: ScreenSnapshot
    ) : AgentLoopOutcome
}

class BubuAgentExecutor(
    private val planner: BubuGeminiPlanner,
    private val screenReader: ScreenReaderEngine,
    private val appLauncher: InstalledAppLauncher
) {
    suspend fun executeCommand(
        ownerCommand: String,
        settings: BubuSettings,
        conversationContext: List<Pair<String, String>>,
        onProgressStatus: (statusLabel: String, trace: AgentStepTrace?) -> Unit
    ): AgentLoopOutcome {
        val traces = mutableListOf<AgentStepTrace>()
        var snapshot = screenReader.inspectCurrentScreen(includeVisualCapture = settings.cloudVisionEnabled)

        for (stepIdx in 1..MAX_AGENT_STEPS) {
            onProgressStatus("Planning step $stepIdx...", null)
            val plan = planner.planNextStep(
                ownerCommand = ownerCommand,
                settings = settings,
                conversationContext = conversationContext,
                currentScreen = snapshot,
                executionHistory = traces,
                stepIndex = stepIdx
            )

            when (plan.toolName) {
                "finish_task" -> {
                    val trace = AgentStepTrace(
                        stepNumber = stepIdx,
                        toolName = "finish_task",
                        argumentsSummary = "",
                        resultSummary = plan.spokenResponse,
                        succeeded = true,
                        verified = true
                    )
                    traces.add(trace)
                    onProgressStatus("Verified", trace)
                    return AgentLoopOutcome.Completed(plan.spokenResponse, traces, snapshot)
                }

                "ask_owner" -> {
                    val trace = AgentStepTrace(
                        stepNumber = stepIdx,
                        toolName = "ask_owner",
                        argumentsSummary = plan.spokenResponse,
                        resultSummary = "Waiting for owner reply",
                        succeeded = true,
                        verified = true
                    )
                    traces.add(trace)
                    onProgressStatus("Awaiting reply", trace)
                    return AgentLoopOutcome.NeedsOwnerInput(plan.spokenResponse, traces, snapshot)
                }

                "confirm_action" -> {
                    val pendingTool = plan.pendingConfirmTool ?: "tap_accessibility_node"
                    val argsObj = JSONObject().apply {
                        put("nodeId", plan.pendingConfirmNodeId ?: "")
                        put("fallbackText", plan.pendingConfirmText ?: "Send")
                    }
                    val promptText = plan.confirmationSummary ?: plan.spokenResponse
                    val trace = AgentStepTrace(
                        stepNumber = stepIdx,
                        toolName = "confirm_action",
                        argumentsSummary = "$pendingTool(${plan.pendingConfirmText ?: plan.pendingConfirmNodeId.orEmpty()})",
                        resultSummary = "Paused for explicit owner confirmation",
                        succeeded = true,
                        verified = true
                    )
                    traces.add(trace)
                    onProgressStatus("Awaiting confirmation", trace)
                    return AgentLoopOutcome.NeedsConfirmation(
                        confirmation = PendingConfirmation(
                            summary = promptText,
                            toolName = pendingTool,
                            argsJson = argsObj.toString()
                        ),
                        traces = traces,
                        latestSnapshot = snapshot
                    )
                }

                "summarize_screen" -> {
                    val trace = AgentStepTrace(
                        stepNumber = stepIdx,
                        toolName = "summarize_screen",
                        argumentsSummary = plan.query.orEmpty(),
                        resultSummary = plan.spokenResponse,
                        succeeded = true,
                        verified = !snapshot.accessibilityBlocked || snapshot.ocrText.isNotBlank() || snapshot.screenshotBitmap != null
                    )
                    traces.add(trace)
                    onProgressStatus("Screen analyzed", trace)
                    return AgentLoopOutcome.Completed(plan.spokenResponse, traces, snapshot)
                }

                else -> {
                    val (execResult, updatedSnapshot) = runSingleTool(plan, settings, snapshot)
                    snapshot = updatedSnapshot
                    val trace = AgentStepTrace(
                        stepNumber = stepIdx,
                        toolName = plan.toolName,
                        argumentsSummary = formatArgs(plan),
                        resultSummary = execResult.message,
                        succeeded = execResult.succeeded,
                        verified = execResult.verified
                    )
                    traces.add(trace)
                    onProgressStatus("${plan.toolName}: ${if (execResult.succeeded) "OK" else "Failed"}", trace)
                }
            }
        }

        val fallbackReply = traces.lastOrNull()?.resultSummary
            ?: "I reached the maximum action steps and stopped safely."
        return AgentLoopOutcome.Completed(fallbackReply, traces, snapshot)
    }

    suspend fun executeConfirmedTool(
        pending: PendingConfirmation,
        settings: BubuSettings
    ): Pair<ActionExecutionResult, ScreenSnapshot> {
        val args = JSONObject(pending.argsJson)
        val plan = AgentPlanStep(
            toolName = pending.toolName,
            nodeId = args.optString("nodeId", "").ifBlank { null },
            fallbackText = args.optString("fallbackText", "").ifBlank { null },
            spokenResponse = ""
        )
        val current = screenReader.inspectCurrentScreen(includeVisualCapture = settings.cloudVisionEnabled)
        return runSingleTool(plan, settings, current)
    }

    private suspend fun runSingleTool(
        plan: AgentPlanStep,
        settings: BubuSettings,
        currentSnapshot: ScreenSnapshot
    ): Pair<ActionExecutionResult, ScreenSnapshot> {
        val acc = BubuAccessibilityService.instance
        var updatedSnapshot = currentSnapshot

        val result = when (plan.toolName) {
            "open_app" -> {
                val target = plan.appName ?: plan.fallbackText.orEmpty()
                val launchRes = appLauncher.openApp(target)
                if (launchRes.succeeded) {
                    delay(850L)
                    updatedSnapshot = screenReader.inspectCurrentScreen(includeVisualCapture = settings.cloudVisionEnabled)
                    val verifiedPkg = updatedSnapshot.packageName
                    if (verifiedPkg.isNotBlank()) {
                        launchRes.copy(
                            message = "${launchRes.message} Verified active window: ${updatedSnapshot.appLabel.ifBlank { verifiedPkg }}.",
                            verified = true
                        )
                    } else launchRes
                } else launchRes
            }

            "read_screen", "extract_screen_content", "verify_action" -> {
                updatedSnapshot = screenReader.inspectCurrentScreen(includeVisualCapture = settings.cloudVisionEnabled)
                val hasData = updatedSnapshot.nodes.isNotEmpty() ||
                    updatedSnapshot.ocrText.isNotBlank() ||
                    updatedSnapshot.screenshotBitmap != null
                ActionExecutionResult(
                    succeeded = hasData,
                    message = if (hasData) {
                        "Captured ${updatedSnapshot.nodes.size} UI nodes and ${updatedSnapshot.ocrText.length} OCR chars from ${updatedSnapshot.appLabel.ifBlank { "screen" }}."
                    } else {
                        updatedSnapshot.limitationNote ?: "No readable content exposed on current screen."
                    },
                    verified = hasData
                )
            }

            "find_visible_text" -> {
                updatedSnapshot = screenReader.inspectCurrentScreen(includeVisualCapture = settings.cloudVisionEnabled)
                val q = (plan.query ?: plan.fallbackText).orEmpty().trim().lowercase()
                val matchedNodes = updatedSnapshot.nodes.filter {
                    it.text.lowercase().contains(q) || it.contentDescription.lowercase().contains(q)
                }
                val ocrHas = updatedSnapshot.ocrText.lowercase().contains(q)
                if (matchedNodes.isNotEmpty() || ocrHas) {
                    val summary = matchedNodes.take(5).joinToString("; ") { "${it.id}:${it.displayLabel()}" }
                    ActionExecutionResult(
                        succeeded = true,
                        message = "Found '$q': $summary${if (ocrHas) " (also visible in OCR)" else ""}",
                        verified = true
                    )
                } else {
                    ActionExecutionResult(false, "Text '$q' not found on the current screen.")
                }
            }

            "tap_accessibility_node" -> {
                if (acc == null) {
                    ActionExecutionResult(false, "Accessibility Service is disabled. Enable BUBU in Android Accessibility Settings to tap controls.")
                } else {
                    val res = acc.clickNode(plan.nodeId, plan.fallbackText)
                    if (res.succeeded) {
                        delay(600L)
                        updatedSnapshot = screenReader.inspectCurrentScreen(includeVisualCapture = settings.cloudVisionEnabled)
                    }
                    res
                }
            }

            "type_text" -> {
                if (acc == null) {
                    ActionExecutionResult(false, "Accessibility Service is disabled. Enable BUBU in Android Accessibility Settings to type text.")
                } else {
                    val res = acc.typeIntoNode(plan.nodeId, plan.textToType.orEmpty())
                    if (res.succeeded) {
                        delay(450L)
                        updatedSnapshot = screenReader.inspectCurrentScreen(includeVisualCapture = settings.cloudVisionEnabled)
                    }
                    res
                }
            }

            "scroll_screen" -> {
                if (acc == null) {
                    ActionExecutionResult(false, "Accessibility Service is disabled. Enable BUBU in Android Accessibility Settings to scroll.")
                } else {
                    val res = acc.scroll(plan.direction ?: "down")
                    if (res.succeeded) {
                        delay(550L)
                        updatedSnapshot = screenReader.inspectCurrentScreen(includeVisualCapture = settings.cloudVisionEnabled)
                    }
                    res
                }
            }

            "swipe_screen" -> {
                if (acc == null) {
                    ActionExecutionResult(false, "Accessibility Service is disabled. Enable BUBU in Android Accessibility Settings to swipe.")
                } else {
                    val res = acc.swipe(plan.direction ?: "down")
                    if (res.succeeded) {
                        delay(550L)
                        updatedSnapshot = screenReader.inspectCurrentScreen(includeVisualCapture = settings.cloudVisionEnabled)
                    }
                    res
                }
            }

            "press_back" -> {
                if (acc == null) {
                    ActionExecutionResult(false, "Accessibility Service is disabled.")
                } else {
                    val res = acc.performBack()
                    if (res.succeeded) {
                        delay(550L)
                        updatedSnapshot = screenReader.inspectCurrentScreen(includeVisualCapture = settings.cloudVisionEnabled)
                    }
                    res
                }
            }

            "press_home" -> {
                if (acc == null) {
                    ActionExecutionResult(false, "Accessibility Service is disabled.")
                } else {
                    val res = acc.performHome()
                    if (res.succeeded) {
                        delay(600L)
                        updatedSnapshot = screenReader.inspectCurrentScreen(includeVisualCapture = settings.cloudVisionEnabled)
                    }
                    res
                }
            }

            "wait_for_ui" -> {
                val waitMs = (plan.delayMs ?: 900L).coerceIn(300L, 3000L)
                delay(waitMs)
                updatedSnapshot = screenReader.inspectCurrentScreen(includeVisualCapture = settings.cloudVisionEnabled)
                ActionExecutionResult(true, "Waited ${waitMs}ms and refreshed screen state.", verified = true)
            }

            else -> ActionExecutionResult(false, "Unsupported tool '${plan.toolName}'.")
        }

        return result to updatedSnapshot
    }

    private fun formatArgs(plan: AgentPlanStep): String {
        return listOfNotNull(
            plan.appName?.let { "app=$it" },
            plan.nodeId?.let { "node=$it" },
            plan.fallbackText?.let { "text=$it" },
            plan.textToType?.let { "input=\"${it.take(32)}\"" },
            plan.direction?.let { "dir=$it" },
            plan.query?.let { "query=$it" }
        ).joinToString(", ")
    }
}
