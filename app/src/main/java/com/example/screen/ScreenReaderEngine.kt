package com.example.screen

import android.graphics.Bitmap
import com.example.accessibility.BubuAccessibilityService
import com.example.data.ScreenSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Unified 4-layer screen understanding engine:
 * 1. Android AccessibilityService UI hierarchy extraction
 * 2. MediaProjection on-demand frame capture (explicit consent)
 * 3. AccessibilityService.takeScreenshot fallback (Android 11+)
 * 4. ML Kit on-device OCR + vision-ready downscaled Bitmap
 */
class ScreenReaderEngine(
    val screenCaptureManager: ScreenCaptureManager,
    private val ocrAnalyzer: OcrScreenAnalyzer = OcrScreenAnalyzer()
) {
    private val _latestSnapshot = MutableStateFlow(ScreenSnapshot())
    val latestSnapshot: StateFlow<ScreenSnapshot> = _latestSnapshot.asStateFlow()

    suspend fun inspectCurrentScreen(includeVisualCapture: Boolean = true): ScreenSnapshot {
        val accService = BubuAccessibilityService.instance
        val hierarchyResult = accService?.captureUiHierarchy()
        var baseSnapshot = hierarchyResult?.snapshot ?: ScreenSnapshot(
            accessibilityBlocked = true,
            visualCaptureSource = "Accessibility Disabled",
            limitationNote = "BUBU Accessibility Service is not enabled in Android Settings."
        )

        var capturedBitmap: Bitmap? = null
        var captureSource = baseSnapshot.visualCaptureSource
        var limitationNote = baseSnapshot.limitationNote

        if (includeVisualCapture) {
            if (screenCaptureManager.isActive.value) {
                capturedBitmap = screenCaptureManager.captureSingleFrame()
                if (capturedBitmap != null) {
                    captureSource = buildSourceLabel(accService != null, "MediaProjection")
                }
            }

            if (capturedBitmap == null && accService != null) {
                val (accBitmap, screenshotError) = accService.takeAccessibilityScreenshot()
                if (accBitmap != null) {
                    capturedBitmap = accBitmap
                    captureSource = buildSourceLabel(true, "Accessibility Screenshot")
                } else if (!screenshotError.isNullOrBlank()) {
                    limitationNote = listOfNotNull(limitationNote, screenshotError).distinct().joinToString(" ")
                }
            }
        }

        var ocrText = ""
        var visionBitmap: Bitmap? = null
        if (capturedBitmap != null) {
            val ocrResult = ocrAnalyzer.recognizeText(capturedBitmap)
            ocrText = ocrResult.fullText
            visionBitmap = ocrAnalyzer.downscaleForVision(capturedBitmap, maxEdge = 1280)
            if (visionBitmap !== capturedBitmap) {
                capturedBitmap.recycle()
            }
        }

        val finalSnapshot = baseSnapshot.copy(
            timestampMs = System.currentTimeMillis(),
            ocrText = ocrText,
            screenshotBitmap = visionBitmap,
            visualCaptureSource = captureSource,
            limitationNote = limitationNote
        )
        _latestSnapshot.value = finalSnapshot
        return finalSnapshot
    }

    private fun buildSourceLabel(hasAccessibility: Boolean, visualMethod: String): String {
        return if (hasAccessibility) "Accessibility + $visualMethod + ML Kit OCR" else "$visualMethod + ML Kit OCR"
    }

    fun release() {
        ocrAnalyzer.close()
    }
}
