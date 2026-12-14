package com.example.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.data.ScreenNodeInfo
import com.example.data.ScreenSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

private const val TAG = "BubuAccessibility"

data class ActionExecutionResult(
    val succeeded: Boolean,
    val message: String,
    val verified: Boolean = false
)

data class AccessibilityCaptureResult(
    val snapshot: ScreenSnapshot,
    val blockedReason: String? = null
)

class BubuAccessibilityService : AccessibilityService() {

    private val nodeRegistry = ConcurrentHashMap<String, AccessibilityNodeInfo>()

    companion object {
        @Volatile
        var instance: BubuAccessibilityService? = null
            private set

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _lastScreenEventMs = MutableStateFlow(0L)
        val lastScreenEventMs: StateFlow<Long> = _lastScreenEventMs.asStateFlow()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _isConnected.value = true
        Log.d(TAG, "BubuAccessibilityService connected.")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event != null) {
            _lastScreenEventMs.value = System.currentTimeMillis()
        }
    }

    override fun onInterrupt() {
        Log.w(TAG, "BubuAccessibilityService interrupted.")
    }

    override fun onDestroy() {
        super.onDestroy()
        clearNodeRegistry()
        if (instance === this) {
            instance = null
        }
        _isConnected.value = false
    }

    fun captureUiHierarchy(): AccessibilityCaptureResult {
        clearNodeRegistry()
        val root = rootInActiveWindow
        if (root == null) {
            return AccessibilityCaptureResult(
                snapshot = ScreenSnapshot(
                    accessibilityBlocked = true,
                    limitationNote = "Active window did not expose an accessibility tree (protected screen, system overlay, or transitional window)."
                ),
                blockedReason = "No accessible window root available."
            )
        }

        val packageName = root.packageName?.toString().orEmpty()
        val appLabel = resolveAppLabel(packageName)
        val collected = mutableListOf<ScreenNodeInfo>()
        var counter = 1

        fun traverse(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 22 || collected.size >= 85) return
            if (!node.isVisibleToUser) return

            val text = node.text?.toString().orEmpty().trim()
            val desc = node.contentDescription?.toString().orEmpty().trim()
            val hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                node.hintText?.toString().orEmpty().trim()
            } else ""
            val isImportant = text.isNotEmpty() ||
                desc.isNotEmpty() ||
                hint.isNotEmpty() ||
                node.isClickable ||
                node.isEditable ||
                node.isScrollable ||
                node.isFocused

            if (isImportant) {
                val rect = Rect()
                node.getBoundsInScreen(rect)
                if (rect.width() > 0 && rect.height() > 0) {
                    val id = "N$counter"
                    counter++
                    nodeRegistry[id] = AccessibilityNodeInfo.obtain(node)
                    collected.add(
                        ScreenNodeInfo(
                            id = id,
                            className = node.className?.toString().orEmpty(),
                            text = if (node.isPassword) "" else text,
                            contentDescription = desc,
                            hintText = hint,
                            viewIdResourceName = node.viewIdResourceName.orEmpty(),
                            isClickable = node.isClickable,
                            isEditable = node.isEditable,
                            isScrollable = node.isScrollable,
                            isFocused = node.isFocused,
                            isPassword = node.isPassword,
                            bounds = rect
                        )
                    )
                }
            }

            for (i in 0 until node.childCount) {
                traverse(node.getChild(i), depth + 1)
            }
        }

        traverse(root, 0)

        val blocked = collected.isEmpty()
        return AccessibilityCaptureResult(
            snapshot = ScreenSnapshot(
                packageName = packageName,
                appLabel = appLabel,
                nodes = collected,
                accessibilityBlocked = blocked,
                visualCaptureSource = "Accessibility Hierarchy",
                limitationNote = if (blocked) {
                    "App ($appLabel) rendered no readable accessibility nodes. Visual capture + OCR can read it if enabled."
                } else null
            )
        )
    }

    suspend fun clickNode(nodeId: String?, fallbackText: String?): ActionExecutionResult {
        val targetNode = resolveNode(nodeId, fallbackText)
            ?: return ActionExecutionResult(false, "Target element '$nodeId' / '$fallbackText' not found on current screen.")

        var clickable: AccessibilityNodeInfo? = targetNode
        var depth = 0
        while (clickable != null && !clickable.isClickable && depth < 5) {
            clickable = clickable.parent
            depth++
        }

        val clickedDirect = if (clickable != null && clickable.isClickable) {
            clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        } else false

        if (clickedDirect) {
            return ActionExecutionResult(true, "Tapped '${targetNode.text ?: targetNode.contentDescription ?: nodeId}' via accessibility click.", verified = true)
        }

        // Fallback to real gesture tap at exact screen bounds
        val rect = Rect()
        targetNode.getBoundsInScreen(rect)
        if (rect.isEmpty) {
            return ActionExecutionResult(false, "Element has empty screen bounds and rejected click.")
        }
        val gestureOk = dispatchTapGesture(rect.centerX().toFloat(), rect.centerY().toFloat())
        return if (gestureOk) {
            ActionExecutionResult(true, "Tapped element at (${rect.centerX()}, ${rect.centerY()}) via gesture.", verified = true)
        } else {
            ActionExecutionResult(false, "Tap gesture failed at (${rect.centerX()}, ${rect.centerY()}).")
        }
    }

    fun typeIntoNode(nodeId: String?, text: String): ActionExecutionResult {
        val target = resolveEditableNode(nodeId)
            ?: return ActionExecutionResult(false, "No editable text field found on screen.")

        target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        val ok = target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        return if (ok) {
            ActionExecutionResult(true, "Entered text into field (${target.hintTextOrLabel()}).", verified = true)
        } else {
            ActionExecutionResult(false, "App rejected ACTION_SET_TEXT on target field.")
        }
    }

    suspend fun scroll(direction: String): ActionExecutionResult {
        val lower = direction.lowercase()
        val root = rootInActiveWindow
        val scrollable = root?.let { findScrollableNode(it) }
        if (scrollable != null) {
            val action = when (lower) {
                "up", "backward", "left" -> AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                else -> AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            }
            if (scrollable.performAction(action)) {
                return ActionExecutionResult(true, "Scrolled $lower via accessibility container.", verified = true)
            }
        }
        return swipe(lower)
    }

    suspend fun swipe(direction: String): ActionExecutionResult {
        val metrics = resources.displayMetrics
        val w = metrics.widthPixels.toFloat()
        val h = metrics.heightPixels.toFloat()
        val cx = w * 0.5f
        val cy = h * 0.52f

        val (x1, y1, x2, y2) = when (direction.lowercase()) {
            "up" -> listOf(cx, h * 0.30f, cx, h * 0.75f)
            "left" -> listOf(w * 0.80f, cy, w * 0.20f, cy)
            "right" -> listOf(w * 0.20f, cy, w * 0.80f, cy)
            else -> listOf(cx, h * 0.72f, cx, h * 0.28f) // "down" scrolls content down (finger moves up)
        }

        val path = Path().apply {
            moveTo(x1, y1)
            lineTo(x2, y2)
        }
        val ok = dispatchStrokeGesture(path, 320L)
        return if (ok) {
            ActionExecutionResult(true, "Executed $direction swipe gesture.", verified = true)
        } else {
            ActionExecutionResult(false, "System rejected $direction swipe gesture.")
        }
    }

    fun performBack(): ActionExecutionResult {
        val ok = performGlobalAction(GLOBAL_ACTION_BACK)
        return ActionExecutionResult(ok, if (ok) "Navigated back." else "Back action failed.", verified = ok)
    }

    fun performHome(): ActionExecutionResult {
        val ok = performGlobalAction(GLOBAL_ACTION_HOME)
        return ActionExecutionResult(ok, if (ok) "Returned to Home screen." else "Home action failed.", verified = ok)
    }

    suspend fun takeAccessibilityScreenshot(): Pair<Bitmap?, String?> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return null to "Accessibility screenshots require Android 11+; grant MediaProjection visual capture."
        }
        return suspendCancellableCoroutine { cont ->
            try {
                takeScreenshot(
                    Display.DEFAULT_DISPLAY,
                    mainExecutor,
                    object : TakeScreenshotCallback {
                        override fun onSuccess(screenshot: ScreenshotResult) {
                            try {
                                val hwBitmap = Bitmap.wrapHardwareBuffer(
                                    screenshot.hardwareBuffer,
                                    screenshot.colorSpace
                                )
                                val swBitmap = hwBitmap?.copy(Bitmap.Config.ARGB_8888, false)
                                hwBitmap?.recycle()
                                screenshot.hardwareBuffer.close()
                                if (cont.isActive) cont.resume(swBitmap to null)
                            } catch (e: Exception) {
                                if (cont.isActive) cont.resume(null to "Screenshot decode error: ${e.localizedMessage}")
                            }
                        }

                        override fun onFailure(errorCode: Int) {
                            val reason = when (errorCode) {
                                ERROR_TAKE_SCREENSHOT_SECURE_WINDOW ->
                                    "This screen is protected by FLAG_SECURE (banking/DRM/private screen)."
                                ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT ->
                                    "Screenshot rate-limited briefly by Android; try again in 1 second."
                                else -> "Accessibility screenshot failed (code=$errorCode)."
                            }
                            if (cont.isActive) cont.resume(null to reason)
                        }
                    }
                )
            } catch (e: Exception) {
                if (cont.isActive) cont.resume(null to "Screenshot unavailable: ${e.localizedMessage}")
            }
        }
    }

    private fun resolveNode(nodeId: String?, fallbackText: String?): AccessibilityNodeInfo? {
        if (!nodeId.isNullOrBlank()) {
            nodeRegistry[nodeId]?.let { cached ->
                if (cached.refresh()) return cached
            }
        }
        if (!fallbackText.isNullOrBlank()) {
            val root = rootInActiveWindow ?: return null
            val query = fallbackText.trim().lowercase()
            return findNodeByText(root, query)
        }
        return null
    }

    private fun resolveEditableNode(nodeId: String?): AccessibilityNodeInfo? {
        if (!nodeId.isNullOrBlank()) {
            nodeRegistry[nodeId]?.let { cached ->
                if (cached.refresh() && cached.isEditable) return cached
            }
        }
        val root = rootInActiveWindow ?: return null
        return findFocusedOrFirstEditable(root)
    }

    private fun findNodeByText(node: AccessibilityNodeInfo?, query: String): AccessibilityNodeInfo? {
        if (node == null) return null
        val t = node.text?.toString()?.lowercase().orEmpty()
        val d = node.contentDescription?.toString()?.lowercase().orEmpty()
        if ((t.contains(query) || d.contains(query)) && node.isVisibleToUser) {
            return node
        }
        for (i in 0 until node.childCount) {
            findNodeByText(node.getChild(i), query)?.let { return it }
        }
        return null
    }

    private fun findFocusedOrFirstEditable(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var firstEditable: AccessibilityNodeInfo? = null
        fun walk(node: AccessibilityNodeInfo?) {
            if (node == null) return
            if (node.isEditable && node.isVisibleToUser) {
                if (node.isFocused) {
                    firstEditable = node
                    return
                }
                if (firstEditable == null) firstEditable = node
            }
            for (i in 0 until node.childCount) {
                walk(node.getChild(i))
            }
        }
        walk(root)
        return firstEditable
    }

    private fun findScrollableNode(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isScrollable && node.isVisibleToUser) return node
        for (i in 0 until node.childCount) {
            node.getChild(i)?.let { child ->
                findScrollableNode(child)?.let { return it }
            }
        }
        return null
    }

    private suspend fun dispatchTapGesture(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        return dispatchStrokeGesture(path, 90L)
    }

    private suspend fun dispatchStrokeGesture(path: Path, durationMs: Long): Boolean {
        return suspendCancellableCoroutine { cont ->
            val gesture = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0L, durationMs))
                .build()
            val accepted = dispatchGesture(gesture, object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    if (cont.isActive) cont.resume(true)
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    if (cont.isActive) cont.resume(false)
                }
            }, null)
            if (!accepted && cont.isActive) {
                cont.resume(false)
            }
        }
    }

    private fun AccessibilityNodeInfo.hintTextOrLabel(): String {
        val hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) hintText?.toString() else null
        return hint ?: contentDescription?.toString() ?: className?.toString()?.substringAfterLast('.') ?: "input"
    }

    private fun resolveAppLabel(pkg: String): String {
        if (pkg.isBlank()) return ""
        return try {
            val appInfo = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(appInfo).toString()
        } catch (_: PackageManager.NameNotFoundException) {
            pkg
        }
    }

    private fun clearNodeRegistry() {
        nodeRegistry.values.forEach {
            try {
                @Suppress("DEPRECATION")
                it.recycle()
            } catch (_: Exception) {
            }
        }
        nodeRegistry.clear()
    }
}
