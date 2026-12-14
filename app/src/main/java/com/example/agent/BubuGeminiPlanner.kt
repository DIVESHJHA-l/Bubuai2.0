package com.example.agent

import android.util.Log
import com.example.data.AgentStepTrace
import com.example.data.BubuSettings
import com.example.data.ScreenSnapshot
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "BubuGeminiPlanner"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class AgentPlanStep(
    val toolName: String,
    val appName: String? = null,
    val nodeId: String? = null,
    val fallbackText: String? = null,
    val textToType: String? = null,
    val direction: String? = null,
    val query: String? = null,
    val delayMs: Long? = null,
    val spokenResponse: String,
    val confirmationSummary: String? = null,
    val pendingConfirmTool: String? = null,
    val pendingConfirmNodeId: String? = null,
    val pendingConfirmText: String? = null
)

class BubuGeminiPlanner {

    private val toolNames = listOf(
        "open_app",
        "read_screen",
        "tap_accessibility_node",
        "type_text",
        "scroll_screen",
        "swipe_screen",
        "press_back",
        "press_home",
        "find_visible_text",
        "extract_screen_content",
        "summarize_screen",
        "ask_owner",
        "confirm_action",
        "wait_for_ui",
        "verify_action",
        "finish_task"
    )

    private val agentPlanSchema = Schema.obj(
        properties = mapOf(
            "toolName" to Schema.enumeration(
                values = toolNames,
                description = "The single next structured tool to execute."
            ),
            "appName" to Schema.string(
                description = "Target app name or package for open_app.",
                nullable = true
            ),
            "nodeId" to Schema.string(
                description = "Accessibility element ID such as N1, N12 from UI_ELEMENTS.",
                nullable = true
            ),
            "fallbackText" to Schema.string(
                description = "Visible label/button text to locate node if nodeId is absent or refreshed.",
                nullable = true
            ),
            "textToType" to Schema.string(
                description = "Exact text to type into an editable field for type_text.",
                nullable = true
            ),
            "direction" to Schema.string(
                description = "Direction for scroll_screen or swipe_screen: up, down, left, right.",
                nullable = true
            ),
            "query" to Schema.string(
                description = "Query string for find_visible_text or summarize_screen.",
                nullable = true
            ),
            "delayMs" to Schema.integer(
                description = "Wait duration in milliseconds for wait_for_ui (500..3000).",
                nullable = true
            ),
            "spokenResponse" to Schema.string(
                description = "Concise, natural spoken response in the owner's language (English or Hinglish) without markdown."
            ),
            "confirmationSummary" to Schema.string(
                description = "Question to ask the owner before executing an irreversible action (used with confirm_action).",
                nullable = true
            ),
            "pendingConfirmTool" to Schema.string(
                description = "Tool to execute if owner confirms (e.g. tap_accessibility_node).",
                nullable = true
            ),
            "pendingConfirmNodeId" to Schema.string(
                description = "Target nodeId for the pending confirmation tool.",
                nullable = true
            ),
            "pendingConfirmText" to Schema.string(
                description = "Fallback button text (e.g. Send) for the pending confirmation tool.",
                nullable = true
            )
        ),
        optionalProperties = listOf(
            "appName",
            "nodeId",
            "fallbackText",
            "textToType",
            "direction",
            "query",
            "delayMs",
            "confirmationSummary",
            "pendingConfirmTool",
            "pendingConfirmNodeId",
            "pendingConfirmText"
        )
    )

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = agentPlanSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun buildSystemInstruction(ownerName: String): Content = content("system") {
        text(
            """
            You are BUBU, a real-time JARVIS-style continuous voice and Android screen-aware AI agent assisting $ownerName.
            Capabilities & Rules:
            1. You can understand English, Hindi, and Hinglish seamlessly. Match the owner's natural language/tone, keep spokenResponse concise, warm, crisp, and free of markdown formatting.
            2. You MUST NOT claim an action succeeded unless an earlier tool result in EXECUTION_HISTORY explicitly verified it.
            3. Use structured tools one step at a time:
               - open_app: launches an app by name (e.g., YouTube, WhatsApp, Chrome, Instagram, Messages, Settings).
               - read_screen / extract_screen_content / summarize_screen / find_visible_text: inspect what is currently visible on screen.
               - tap_accessibility_node: taps a UI element using nodeId (from UI_ELEMENTS) and/or fallbackText.
               - type_text: enters text into an editable field (does NOT press Send automatically).
               - scroll_screen / swipe_screen / press_back / press_home / wait_for_ui / verify_action: navigate and verify UI state.
               - confirm_action: ALWAYS use confirm_action before pressing Send on a message/email, placing a call, deleting data, or submitting a payment/form! Example: after typing a WhatsApp reply, call confirm_action with spokenResponse="I've prepared the reply. Shall I send it?" and pendingConfirmTool="tap_accessibility_node", pendingConfirmText="Send".
               - ask_owner: ask a clarifying question and wait for the owner's reply.
               - finish_task: return final verified spokenResponse to the owner.
            4. If accessibility is blocked or a permission is missing, explain the exact Android limitation honestly and call finish_task.
            5. Never loop endlessly. If a step fails twice, try scrolling or recovering once; if still blocked, explain honestly via finish_task.
            """.trimIndent()
        )
    }

    private var cachedOwnerName: String = "Divu"
    private var primaryModelInstance: GenerativeModel? = null
    private var fallbackModelInstance: GenerativeModel? = null

    private fun getModels(ownerName: String): Pair<GenerativeModel, GenerativeModel> {
        if (primaryModelInstance == null || fallbackModelInstance == null || cachedOwnerName != ownerName) {
            cachedOwnerName = ownerName
            val sys = buildSystemInstruction(ownerName)
            primaryModelInstance = Firebase.ai.generativeModel(
                modelName = "gemini-4-hydrogen",
                generationConfig = buildConfig(ThinkingLevel.LOW),
                systemInstruction = sys
            )
            fallbackModelInstance = Firebase.ai.generativeModel(
                modelName = "gemini-3.5-flash-lite",
                generationConfig = buildConfig(ThinkingLevel.MINIMAL),
                systemInstruction = sys
            )
        }
        return primaryModelInstance!! to fallbackModelInstance!!
    }

    suspend fun planNextStep(
        ownerCommand: String,
        settings: BubuSettings,
        conversationContext: List<Pair<String, String>>,
        currentScreen: ScreenSnapshot,
        executionHistory: List<AgentStepTrace>,
        stepIndex: Int
    ): AgentPlanStep {
        val (primary, fallback) = getModels(settings.ownerName)

        val promptText = buildString {
            appendLine("CURRENT_STEP: $stepIndex")
            appendLine("OWNER_COMMAND: $ownerCommand")
            if (conversationContext.isNotEmpty()) {
                appendLine("RECENT_CONVERSATION:")
                conversationContext.takeLast(6).forEach { (role, msg) ->
                    appendLine("- $role: $msg")
                }
            }
            if (executionHistory.isNotEmpty()) {
                appendLine("EXECUTION_HISTORY:")
                executionHistory.forEach { trace ->
                    appendLine(
                        "Step ${trace.stepNumber}: tool=${trace.toolName}(${trace.argumentsSummary}) -> " +
                            "succeeded=${trace.succeeded}, verified=${trace.verified}, result=${trace.resultSummary}"
                    )
                }
            }
            appendLine("CURRENT_SCREEN_STATE:")
            appendLine(currentScreen.toPromptSummary())
        }

        val inputContent = content {
            if (settings.cloudVisionEnabled && currentScreen.screenshotBitmap != null) {
                image(currentScreen.screenshotBitmap)
            }
            text(promptText)
        }

        val jsonText = runWithFallback(primary, fallback) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(inputContent).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        if (jsonText.isBlank()) {
            throw IllegalStateException("Gemini returned an empty planning response.")
        }

        val obj = JSONObject(jsonText)
        return AgentPlanStep(
            toolName = obj.getString("toolName"),
            appName = obj.optNullableString("appName"),
            nodeId = obj.optNullableString("nodeId"),
            fallbackText = obj.optNullableString("fallbackText"),
            textToType = obj.optNullableString("textToType"),
            direction = obj.optNullableString("direction"),
            query = obj.optNullableString("query"),
            delayMs = if (obj.has("delayMs") && !obj.isNull("delayMs")) obj.optLong("delayMs") else null,
            spokenResponse = obj.optString("spokenResponse", "Done."),
            confirmationSummary = obj.optNullableString("confirmationSummary"),
            pendingConfirmTool = obj.optNullableString("pendingConfirmTool"),
            pendingConfirmNodeId = obj.optNullableString("pendingConfirmNodeId"),
            pendingConfirmText = obj.optNullableString("pendingConfirmText")
        )
    }

    private fun JSONObject.optNullableString(key: String): String? {
        if (!has(key) || isNull(key)) return null
        val value = optString(key, "").trim()
        return value.ifEmpty { null }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model transient failure; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }
}
