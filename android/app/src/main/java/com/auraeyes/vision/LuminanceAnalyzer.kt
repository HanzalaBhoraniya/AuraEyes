package com.auraeyes.vision

import android.graphics.ImageFormat
import androidx.camera.core.ImageProxy
import kotlin.math.max

/**
 * Allocation-free luminance analyzer with hysteresis for lens-cover peekaboo
 * and sustained low-light sleepy detection.
 */
class LuminanceAnalyzer {

    data class Result(
        val brightness: Float,
        val isLensCovered: Boolean,
        val isLowLight: Boolean
    )

    private var smoothedBrightness = 0.65f
    private var ambientBaseline = 0.65f
    private var initialized = false

    private var coverHoldMs = 0L
    private var isCovered = false

    private var lowLightHoldMs = 0L
    private var isLowLight = false

    /**
     * Reads average normalized luminance (0f..1f) directly from ImageProxy buffers
     * with coarse stride sampling and zero heap allocations.
     */
    fun analyze(imageProxy: ImageProxy, dtMs: Long): Result {
        val raw = computeRawBrightness(imageProxy)
        if (!initialized) {
            initialized = true
            smoothedBrightness = raw
            ambientBaseline = raw.coerceAtLeast(0.25f)
        } else {
            smoothedBrightness += (raw - smoothedBrightness) * 0.35f
        }

        val clampedDt = dtMs.coerceIn(0L, 1000L)

        // Check sudden sharp drop relative to rolling baseline OR near-black reading
        val dropFraction = if (ambientBaseline > 0.05f) {
            (ambientBaseline - smoothedBrightness) / ambientBaseline
        } else {
            0f
        }
        val coverCandidate = smoothedBrightness < COVER_HARD_THRESHOLD ||
            (dropFraction > COVER_DROP_RATIO && smoothedBrightness < COVER_SOFT_THRESHOLD)

        if (!isCovered) {
            if (coverCandidate) {
                coverHoldMs += clampedDt
                if (coverHoldMs >= COVER_DEBOUNCE_MS) {
                    isCovered = true
                    coverHoldMs = 0L
                }
            } else {
                coverHoldMs = 0L
                // Slowly update rolling ambient baseline only while clearly uncovered
                ambientBaseline += (smoothedBrightness - ambientBaseline) * 0.04f
            }
        } else {
            // Hysteresis release prevents flicker right near the cover boundary
            if (smoothedBrightness >= COVER_RELEASE_THRESHOLD) {
                isCovered = false
                coverHoldMs = 0L
                ambientBaseline = max(ambientBaseline, smoothedBrightness)
            }
        }

        // Sustained low light without sudden cover occlusion -> LOW_LIGHT_SLEEPY
        if (!isCovered && smoothedBrightness < LOW_LIGHT_THRESHOLD) {
            lowLightHoldMs += clampedDt
            if (lowLightHoldMs >= LOW_LIGHT_DEBOUNCE_MS) {
                isLowLight = true
            }
        } else {
            lowLightHoldMs = 0L
            if (smoothedBrightness >= LOW_LIGHT_RELEASE_THRESHOLD || isCovered) {
                isLowLight = false
            }
        }

        return Result(
            brightness = smoothedBrightness.coerceIn(0f, 1f),
            isLensCovered = isCovered,
            isLowLight = isLowLight
        )
    }

    fun reset() {
        initialized = false
        coverHoldMs = 0L
        lowLightHoldMs = 0L
        isCovered = false
        isLowLight = false
    }

    private fun computeRawBrightness(imageProxy: ImageProxy): Float {
        val width = imageProxy.width
        val height = imageProxy.height
        if (width <= 0 || height <= 0) return 0.5f

        val format = imageProxy.format
        val planes = imageProxy.planes
        if (planes.isEmpty()) return 0.5f

        val step = 6
        var sum = 0L
        var count = 0L

        if (format == ImageFormat.YUV_420_888) {
            val yPlane = planes[0]
            val buffer = yPlane.buffer
            val rowStride = yPlane.rowStride
            val pixelStride = yPlane.pixelStride
            val limit = buffer.limit()

            var y = 0
            while (y < height) {
                val rowOffset = y * rowStride
                var x = 0
                while (x < width) {
                    val idx = rowOffset + x * pixelStride
                    if (idx in 0 until limit) {
                        sum += (buffer.get(idx).toInt() and 0xFF)
                        count++
                    }
                    x += step
                }
                y += step
            }
        } else {
            // RGBA_8888 fallback using integer Rec.601 luma weights
            val plane = planes[0]
            val buffer = plane.buffer
            val rowStride = plane.rowStride
            val pixelStride = plane.pixelStride.coerceAtLeast(4)
            val limit = buffer.limit()

            var y = 0
            while (y < height) {
                val rowOffset = y * rowStride
                var x = 0
                while (x < width) {
                    val idx = rowOffset + x * pixelStride
                    if (idx >= 0 && idx + 2 < limit) {
                        val r = buffer.get(idx).toInt() and 0xFF
                        val g = buffer.get(idx + 1).toInt() and 0xFF
                        val b = buffer.get(idx + 2).toInt() and 0xFF
                        sum += (77 * r + 150 * g + 29 * b) shr 8
                        count++
                    }
                    x += step
                }
                y += step
            }
        }

        if (count == 0L) return 0.5f
        return (sum.toFloat() / count.toFloat() / 255f).coerceIn(0f, 1f)
    }

    companion object {
        private const val COVER_HARD_THRESHOLD = 0.08f
        private const val COVER_SOFT_THRESHOLD = 0.14f
        private const val COVER_DROP_RATIO = 0.65f
        private const val COVER_RELEASE_THRESHOLD = 0.18f
        private const val COVER_DEBOUNCE_MS = 150L

        private const val LOW_LIGHT_THRESHOLD = 0.16f
        private const val LOW_LIGHT_RELEASE_THRESHOLD = 0.23f
        private const val LOW_LIGHT_DEBOUNCE_MS = 4000L
    }
}
