package com.auraeyes.engine

import com.auraeyes.model.EyeTargetPose
import com.auraeyes.model.LidContour
import kotlin.math.PI
import kotlin.math.sin

private class SpringChannel(initial: Float) {
    var value: Float = initial
    var velocity: Float = 0f

    fun step(target: Float, stiffness: Float, damping: Float, dt: Float) {
        val displacement = value - target
        val acceleration = -stiffness * displacement - damping * velocity
        velocity += acceleration * dt
        value += velocity * dt
    }
}

data class EyeRenderState(
    val gazeX: Float,
    val gazeY: Float,
    val convergence: Float,
    val leftWidthScale: Float,
    val rightWidthScale: Float,
    val leftHeightScale: Float,
    val rightHeightScale: Float,
    val cornerRadiusFactor: Float,
    val leftUpperLid: Float,
    val rightUpperLid: Float,
    val leftLowerLid: Float,
    val rightLowerLid: Float,
    val leftUpperLidTilt: Float,
    val rightUpperLidTilt: Float,
    val bounceOffsetY: Float,
    val headShakeOffsetX: Float,
    val breathingOffsetY: Float,
    val breathingScale: Float,
    val breathingPulse: Float,
    val ambientPhase: Float,
    val glowIntensity: Float,
    val highlightVisible: Float,
    val contour: LidContour
)

/**
 * Critically / lightly damped spring physics interpolator for expressive organic motion.
 * All geometry transitions flow through spring channels instead of linear snaps.
 */
class EyePhysics(initial: EyeTargetPose = EyeTargetPose()) {
    private val gazeX = SpringChannel(initial.gazeX)
    private val gazeY = SpringChannel(initial.gazeY)
    private val convergence = SpringChannel(initial.convergence)
    private val leftW = SpringChannel(initial.leftWidthScale)
    private val rightW = SpringChannel(initial.rightWidthScale)
    private val leftH = SpringChannel(initial.leftHeightScale)
    private val rightH = SpringChannel(initial.rightHeightScale)
    private val cornerRadius = SpringChannel(initial.cornerRadiusFactor)
    private val leftUpperLid = SpringChannel(initial.leftUpperLid)
    private val rightUpperLid = SpringChannel(initial.rightUpperLid)
    private val leftLowerLid = SpringChannel(initial.leftLowerLid)
    private val rightLowerLid = SpringChannel(initial.rightLowerLid)
    private val leftTilt = SpringChannel(initial.leftUpperLidTilt)
    private val rightTilt = SpringChannel(initial.rightUpperLidTilt)
    private val bounceY = SpringChannel(initial.bounceOffsetY)
    private val shakeX = SpringChannel(initial.headShakeOffsetX)
    private val glow = SpringChannel(initial.glowIntensity)
    private val highlight = SpringChannel(initial.highlightVisible)

    private var elapsedSeconds = 0f

    fun update(target: EyeTargetPose, rawDt: Float, isSleeping: Boolean): EyeRenderState {
        val dt = rawDt.coerceIn(0.001f, 0.05f)
        elapsedSeconds += dt

        val k = target.springStiffness
        val d = target.springDamping
        val lidK = (k * 1.45f).coerceAtLeast(220f)
        val lidD = (d * 1.15f).coerceAtLeast(20f)

        gazeX.step(target.gazeX, k * 0.9f, d * 0.92f, dt)
        gazeY.step(target.gazeY, k * 0.9f, d * 0.92f, dt)
        convergence.step(target.convergence, k * 1.05f, d * 0.95f, dt)

        leftW.step(target.leftWidthScale, k, d, dt)
        rightW.step(target.rightWidthScale, k, d, dt)
        leftH.step(target.leftHeightScale, k, d, dt)
        rightH.step(target.rightHeightScale, k, d, dt)
        cornerRadius.step(target.cornerRadiusFactor, k * 0.85f, d, dt)

        leftUpperLid.step(target.leftUpperLid, lidK, lidD, dt)
        rightUpperLid.step(target.rightUpperLid, lidK, lidD, dt)
        leftLowerLid.step(target.leftLowerLid, lidK, lidD, dt)
        rightLowerLid.step(target.rightLowerLid, lidK, lidD, dt)
        leftTilt.step(target.leftUpperLidTilt, k, d, dt)
        rightTilt.step(target.rightUpperLidTilt, k, d, dt)

        bounceY.step(target.bounceOffsetY, 210f, 12.5f, dt)
        shakeX.step(target.headShakeOffsetX, 280f, 14f, dt)
        glow.step(target.glowIntensity, 120f, 18f, dt)
        highlight.step(target.highlightVisible, 160f, 20f, dt)

        val breathSpeed = if (isSleeping) 0.40f else 0.72f
        val breathWave = sin(elapsedSeconds * breathSpeed * 2f * PI.toFloat())
        val breathingOffsetY = breathWave * (if (isSleeping) 0.032f else 0.016f)
        val breathingScale = 1f + breathWave * (if (isSleeping) 0.025f else 0.012f)
        val breathingPulse = 0.5f + 0.5f * breathWave

        return EyeRenderState(
            gazeX = gazeX.value.coerceIn(-1.2f, 1.2f),
            gazeY = gazeY.value.coerceIn(-1.2f, 1.2f),
            convergence = convergence.value.coerceIn(0f, 1.15f),
            leftWidthScale = leftW.value.coerceIn(0.45f, 1.35f),
            rightWidthScale = rightW.value.coerceIn(0.45f, 1.35f),
            leftHeightScale = leftH.value.coerceIn(0.08f, 1.35f),
            rightHeightScale = rightH.value.coerceIn(0.08f, 1.35f),
            cornerRadiusFactor = cornerRadius.value.coerceIn(0.18f, 0.5f),
            leftUpperLid = leftUpperLid.value.coerceIn(0f, 1.05f),
            rightUpperLid = rightUpperLid.value.coerceIn(0f, 1.05f),
            leftLowerLid = leftLowerLid.value.coerceIn(0f, 1.05f),
            rightLowerLid = rightLowerLid.value.coerceIn(0f, 1.05f),
            leftUpperLidTilt = leftTilt.value,
            rightUpperLidTilt = rightTilt.value,
            bounceOffsetY = bounceY.value,
            headShakeOffsetX = shakeX.value,
            breathingOffsetY = breathingOffsetY,
            breathingScale = breathingScale,
            breathingPulse = breathingPulse,
            ambientPhase = elapsedSeconds,
            glowIntensity = glow.value.coerceIn(0.25f, 1.45f),
            highlightVisible = highlight.value.coerceIn(0f, 1f),
            contour = target.contour
        )
    }
}
