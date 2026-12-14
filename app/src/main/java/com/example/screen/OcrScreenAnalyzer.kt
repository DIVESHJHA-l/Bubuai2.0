package com.example.screen

import android.graphics.Bitmap
import android.util.Log
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.roundToInt

private const val TAG = "OcrScreenAnalyzer"

data class OcrBlock(
    val text: String,
    val centerX: Int,
    val centerY: Int
)

data class OcrResult(
    val fullText: String,
    val blocks: List<OcrBlock>
)

class OcrScreenAnalyzer {

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    suspend fun recognizeText(bitmap: Bitmap): OcrResult = suspendCancellableCoroutine { cont ->
        try {
            val inputImage = InputImage.fromBitmap(bitmap, 0)
            recognizer.process(inputImage)
                .addOnSuccessListener { visionText ->
                    val blocks = visionText.textBlocks.mapNotNull { block ->
                        val clean = block.text.trim()
                        val box = block.boundingBox
                        if (clean.isNotEmpty() && box != null) {
                            OcrBlock(
                                text = clean,
                                centerX = box.centerX(),
                                centerY = box.centerY()
                            )
                        } else null
                    }
                    if (cont.isActive) {
                        cont.resume(OcrResult(visionText.text.trim(), blocks))
                    }
                }
                .addOnFailureListener { e ->
                    Log.e(TAG, "ML Kit OCR failed", e)
                    if (cont.isActive) {
                        cont.resume(OcrResult("", emptyList()))
                    }
                }
        } catch (e: Exception) {
            Log.e(TAG, "Error preparing InputImage for OCR", e)
            if (cont.isActive) {
                cont.resume(OcrResult("", emptyList()))
            }
        }
    }

    fun downscaleForVision(source: Bitmap, maxEdge: Int = 1280): Bitmap {
        val width = source.width
        val height = source.height
        val longest = maxOf(width, height)
        if (longest <= maxEdge) return source

        val scale = maxEdge.toFloat() / longest.toFloat()
        val targetW = (width * scale).roundToInt().coerceAtLeast(1)
        val targetH = (height * scale).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, targetW, targetH, true)
    }

    fun close() {
        try {
            recognizer.close()
        } catch (_: Exception) {
        }
    }
}
