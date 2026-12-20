package com.auraeyes.vision

import com.auraeyes.model.VisionSignal
import kotlin.math.abs

/**
 * Temporal filter providing:
 * - Configurable EMA smoothing + deadband jitter suppression
 * - Lost-target grace timer (~450 ms) to prevent snap-back on missed frames
 * - Hand growth velocity tracker (handGrowthRate)
 * - Rapid left-right wave direction-reversal detector (>= 4 reversals in 1.2 s)
 */
class SignalSmoother {

    private var hasFace = false
    private var faceX = 0f
    private var faceY = 0f
    private var faceScale = 0f
    private var lastFaceSeenMs = 0L

    private var hasHand = false
    private var handX = 0f
    private var handY = 0f
    private var handScale = 0f
    private var prevHandScale = 0f
    private var prevHandX = 0f
    private var handGrowthRate = 0f
    private var lastHandSeenMs = 0L
    private var lastHandTimestampMs = 0L

    // Rapid wave reversal window
    private var lastMoveDir = 0
    private val reversalTimestamps = ArrayDeque<Long>()
    private var dizzyCooldownUntilMs = 0L

    fun update(
        timestampMs: Long,
        rawFaceDetected: Boolean,
        rawFaceX: Float,
        rawFaceY: Float,
        rawFaceScale: Float,
        rawHandDetected: Boolean,
        rawHandX: Float,
        rawHandY: Float,
        rawHandScale: Float,
        ambientBrightness: Float,
        isLensCovered: Boolean,
        isLowLight: Boolean,
        trackingSensitivity: Float
    ): VisionSignal {
        // Higher sensitivity => faster EMA alpha (0.20 .. 0.62)
        val alpha = (0.20f + trackingSensitivity.coerceIn(0.2f, 1.0f) * 0.42f)

        // Face smoothing + grace period
        if (rawFaceDetected) {
            if (!hasFace) {
                faceX = rawFaceX
                faceY = rawFaceY
                faceScale = rawFaceScale
                hasFace = true
            } else {
                faceX = smoothAxis(faceX, rawFaceX, alpha)
                faceY = smoothAxis(faceY, rawFaceY, alpha)
                faceScale += (rawFaceScale - faceScale) * alpha
            }
            lastFaceSeenMs = timestampMs
        } else if (hasFace && (timestampMs - lastFaceSeenMs) > LOST_TARGET_GRACE_MS) {
            hasFace = false
        }

        // Hand smoothing + growth velocity + wave reversal detection
        var dizzyWave = false
        if (rawHandDetected) {
            if (!hasHand) {
                handX = rawHandX
                handY = rawHandY
                handScale = rawHandScale
                prevHandScale = rawHandScale
                prevHandX = rawHandX
                handGrowthRate = 0f
                lastHandTimestampMs = timestampMs
                lastMoveDir = 0
                hasHand = true
            } else {
                val dtSec = ((timestampMs - lastHandTimestampMs).coerceAtLeast(16L)) / 1000f
                lastHandTimestampMs = timestampMs

                handX = smoothAxis(handX, rawHandX, alpha * 1.15f)
                handY = smoothAxis(handY, rawHandY, alpha * 1.15f)
                handScale += (rawHandScale - handScale) * (alpha * 1.1f).coerceAtMost(0.85f)

                val instantGrowth = (handScale - prevHandScale) / dtSec
                handGrowthRate += (instantGrowth - handGrowthRate) * 0.45f
                prevHandScale = handScale

                // Horizontal wave direction-reversal detector
                val vx = (handX - prevHandX) / dtSec
                prevHandX = handX
                val dir = when {
                    vx > WAVE_MIN_VELOCITY -> 1
                    vx < -WAVE_MIN_VELOCITY -> -1
                    else -> 0
                }
                if (dir != 0 && lastMoveDir != 0 && dir != lastMoveDir) {
                    reversalTimestamps.addLast(timestampMs)
                }
                if (dir != 0) {
                    lastMoveDir = dir
                }

                // Prune reversals older than window
                while (reversalTimestamps.isNotEmpty() &&
                    (timestampMs - reversalTimestamps.first()) > WAVE_WINDOW_MS
                ) {
                    reversalTimestamps.removeFirst()
                }

                if (reversalTimestamps.size >= WAVE_REVERSAL_THRESHOLD &&
                    timestampMs >= dizzyCooldownUntilMs
                ) {
                    dizzyWave = true
                    reversalTimestamps.clear()
                    dizzyCooldownUntilMs = timestampMs + DIZZY_COOLDOWN_MS
                }
            }
            lastHandSeenMs = timestampMs
        } else if (hasHand) {
            handGrowthRate *= 0.6f
            if ((timestampMs - lastHandSeenMs) > LOST_TARGET_GRACE_MS) {
                hasHand = false
                handGrowthRate = 0f
                lastMoveDir = 0
                reversalTimestamps.clear()
            }
        }

        return VisionSignal(
            faceDetected = hasFace,
            faceX = faceX.coerceIn(-1f, 1f),
            faceY = faceY.coerceIn(-1f, 1f),
            faceScale = faceScale.coerceIn(0f, 1f),
            handDetected = hasHand,
            handX = handX.coerceIn(-1f, 1f),
            handY = handY.coerceIn(-1f, 1f),
            handScale = handScale.coerceIn(0f, 1f),
            handGrowthRate = handGrowthRate.coerceIn(-3f, 3f),
            dizzyWaveDetected = dizzyWave,
            ambientBrightness = ambientBrightness.coerceIn(0f, 1f),
            isLensCovered = isLensCovered,
            isLowLight = isLowLight,
            timestampMs = timestampMs
        )
    }

    fun reset() {
        hasFace = false
        hasHand = false
        handGrowthRate = 0f
        lastMoveDir = 0
        reversalTimestamps.clear()
        dizzyCooldownUntilMs = 0L
    }

    private fun smoothAxis(current: Float, target: Float, alpha: Float): Float {
        val delta = target - current
        if (abs(delta) < DEADBAND) return current
        return current + delta * alpha.coerceIn(0.08f, 0.9f)
    }

    companion object {
        private const val DEADBAND = 0.015f
        private const val LOST_TARGET_GRACE_MS = 450L
        private const val WAVE_MIN_VELOCITY = 0.95f
        private const val WAVE_WINDOW_MS = 1200L
        private const val WAVE_REVERSAL_THRESHOLD = 4
        private const val DIZZY_COOLDOWN_MS = 4000L
    }
}
