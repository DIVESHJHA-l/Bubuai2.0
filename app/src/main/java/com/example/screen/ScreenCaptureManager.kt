package com.example.screen

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

private const val TAG = "ScreenCaptureManager"

/**
 * Manages explicit-consent Android MediaProjection sessions for visual screen capture.
 * Creates VirtualDisplay + ImageReader strictly on-demand per frame capture and tears them
 * down immediately so background power usage remains minimal.
 */
class ScreenCaptureManager(private val context: Context) {

    private val projectionManager =
        context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
    private val windowManager =
        context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var mediaProjection: MediaProjection? = null

    private val _isActive = MutableStateFlow(false)
    val isActive: StateFlow<Boolean> = _isActive.asStateFlow()

    private val _statusNote = MutableStateFlow("Visual capture not granted")
    val statusNote: StateFlow<String> = _statusNote.asStateFlow()

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            Log.d(TAG, "MediaProjection stopped by user chip, screen lock, or system.")
            mediaProjection = null
            _isActive.value = false
            _statusNote.value = "Visual capture stopped (screen locked or chip tapped)"
        }
    }

    fun createCaptureIntent(): Intent {
        return projectionManager.createScreenCaptureIntent()
    }

    fun startProjection(resultCode: Int, data: Intent): Boolean {
        stopProjection()
        return try {
            val projection = projectionManager.getMediaProjection(resultCode, data)
            if (projection == null) {
                _statusNote.value = "System denied MediaProjection session"
                false
            } else {
                projection.registerCallback(projectionCallback, mainHandler)
                mediaProjection = projection
                _isActive.value = true
                _statusNote.value = "MediaProjection active (on-demand frame capture)"
                true
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start MediaProjection", e)
            _statusNote.value = "Visual capture failed: ${e.localizedMessage}"
            _isActive.value = false
            false
        }
    }

    fun stopProjection() {
        try {
            mediaProjection?.unregisterCallback(projectionCallback)
            mediaProjection?.stop()
        } catch (_: Exception) {
        }
        mediaProjection = null
        _isActive.value = false
        _statusNote.value = "Visual capture inactive"
    }

    suspend fun captureSingleFrame(): Bitmap? {
        val projection = mediaProjection ?: return null
        val (width, height, densityDpi) = resolveDisplayBounds()

        return withTimeoutOrNull(1800L) {
            suspendCancellableCoroutine { cont ->
                var imageReader: ImageReader? = null
                var virtualDisplay: VirtualDisplay? = null

                fun cleanup() {
                    try {
                        virtualDisplay?.release()
                    } catch (_: Exception) {
                    }
                    try {
                        imageReader?.close()
                    } catch (_: Exception) {
                    }
                    virtualDisplay = null
                    imageReader = null
                }

                cont.invokeOnCancellation { cleanup() }

                try {
                    val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
                    imageReader = reader
                    var delivered = false

                    reader.setOnImageAvailableListener({ r ->
                        if (delivered) return@setOnImageAvailableListener
                        val image = r.acquireLatestImage() ?: return@setOnImageAvailableListener
                        delivered = true
                        try {
                            val planes = image.planes
                            val buffer = planes[0].buffer
                            val pixelStride = planes[0].pixelStride
                            val rowStride = planes[0].rowStride
                            val rowPadding = rowStride - pixelStride * width
                            val rawBitmap = Bitmap.createBitmap(
                                width + rowPadding / pixelStride,
                                height,
                                Bitmap.Config.ARGB_8888
                            )
                            rawBitmap.copyPixelsFromBuffer(buffer)
                            val cropped = Bitmap.createBitmap(rawBitmap, 0, 0, width, height)
                            if (cropped != rawBitmap) {
                                rawBitmap.recycle()
                            }
                            cleanup()
                            if (cont.isActive) cont.resume(cropped)
                        } catch (e: Exception) {
                            Log.e(TAG, "Failed extracting ImageReader frame", e)
                            cleanup()
                            if (cont.isActive) cont.resume(null)
                        } finally {
                            image.close()
                        }
                    }, mainHandler)

                    virtualDisplay = projection.createVirtualDisplay(
                        "BubuScreenReader",
                        width,
                        height,
                        densityDpi,
                        DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                        reader.surface,
                        null,
                        mainHandler
                    )
                } catch (e: Exception) {
                    Log.e(TAG, "createVirtualDisplay failed", e)
                    cleanup()
                    if (cont.isActive) cont.resume(null)
                }
            }
        }
    }

    private fun resolveDisplayBounds(): Triple<Int, Int, Int> {
        val densityDpi = context.resources.displayMetrics.densityDpi
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.maximumWindowMetrics.bounds
            Triple(bounds.width().coerceAtLeast(1), bounds.height().coerceAtLeast(1), densityDpi)
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(metrics)
            Triple(metrics.widthPixels.coerceAtLeast(1), metrics.heightPixels.coerceAtLeast(1), densityDpi)
        }
    }
}
