package com.auraeyes.engine

import com.auraeyes.model.BrainSnapshot
import com.auraeyes.model.EyeTargetPose
import com.auraeyes.model.LidContour
import com.auraeyes.model.PetHapticEvent
import com.auraeyes.model.PetSoundEvent
import com.auraeyes.model.PetState
import com.auraeyes.model.VisionSignal
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/**
 * Pure state machine with strict Phase 2/3 priority arbitration:
 *   TOUCH_FLINCH / BOOP / PETTING
 *   > PEEKABOO_DARK (lens covered)
 *   > DIZZY
 *   > HAND_TRACK (including lunge FLINCH -> PEEKING & gentle approach curiosity)
 *   > FACE_TRACK (with natural saccade micro-glances & found-you chirp)
 *   > LOW_LIGHT_SLEEPY
 *   > IDLE / SLEEPY / SLEEPING
 */
class PetBrain(
    private val onSound: (PetSoundEvent) -> Unit = {},
    private val onHaptic: (PetHapticEvent) -> Unit = {}
) {
    private var hasAwakened = false
    private var state = PetState.SLEEPING
    private var manualOverrideState: PetState? = null
    private var manualOverrideTimer = 0f

    private var stateTimer = 0f
    private var autoStateDuration = 0f
    private var pendingFollowUpState: PetState? = null
    private var pendingFollowUpDuration = 0f

    private var inactivityTimer = 0f
    private var totalTime = 0f

    // Personality cooldowns
    private var flinchCooldown = 0f
    private var dizzyCooldown = 0f
    private var foundYouCooldown = 0f
    private var wasTrackingFace = false

    // Blink scheduler
    private var nextBlinkIn = 2.8f
    private var blinkTimer = 0f
    private var pendingDoubleBlink = false

    // Idle look-around & subtle tracking micro-saccades
    private var nextSaccadeIn = 2.2f
    private var idleGazeX = 0f
    private var idleGazeY = 0f
    private var nextMicroSaccadeIn = 1.4f
    private var microSaccadeX = 0f
    private var microSaccadeY = 0f

    // Active touch tracking
    private var isTouchActive = false
    private var touchX = 0f
    private var touchY = 0f
    private var rubEnergy = 0f
    private var lastTouchX = 0f
    private var touchHoldTimer = 0f
    private var holdPurrCooldown = 0f

    // Latest sensor input & settings
    private var vision = VisionSignal()
    private var idleSleepTimeoutSec = 60 // 0 means Off (never auto-sleep)
    private var flinchSensitivity = 0.6f

    fun updateSettings(
        idleSleepTimeoutSec: Int,
        flinchSensitivity: Float = this.flinchSensitivity
    ) {
        this.idleSleepTimeoutSec = idleSleepTimeoutSec.coerceAtLeast(0)
        this.flinchSensitivity = flinchSensitivity.coerceIn(0.2f, 1.0f)
    }

    fun onVisionSignal(signal: VisionSignal) {
        val prevCovered = vision.isLensCovered
        val prevFace = vision.faceDetected
        vision = signal

        if (!hasAwakened) {
            wasTrackingFace = signal.faceDetected
            return
        }

        // Priority: Lens cover peekaboo dark -> reveal
        if (signal.isLensCovered && !prevCovered) {
            manualOverrideState = null
            pendingFollowUpState = null
            setState(PetState.PEEKABOO_DARK, duration = 0f)
            onSound(PetSoundEvent.PEEKABOO)
            onHaptic(PetHapticEvent.SOFT_TAP)
            return
        } else if (!signal.isLensCovered && prevCovered &&
            (state == PetState.PEEKABOO_DARK || state == PetState.COVERED)
        ) {
            manualOverrideState = null
            setState(PetState.PEEKABOO_REVEAL, duration = 1.35f)
            onSound(PetSoundEvent.HAPPY_GIGGLE)
            onHaptic(PetHapticEvent.HAPPY_DOUBLE)
            return
        }

        // Rapid wave -> Dizzy (4s cooldown)
        if (signal.dizzyWaveDetected && dizzyCooldown <= 0f && !signal.isLensCovered) {
            manualOverrideState = null
            pendingFollowUpState = null
            dizzyCooldown = 4.0f
            setState(PetState.DIZZY, duration = 2.2f)
            onSound(PetSoundEvent.DIZZY_WOBBLE)
            onHaptic(PetHapticEvent.STARTLED_PULSE)
            return
        }

        // Fast hand lunge -> FLINCH -> PEEKING (threshold scaled by flinchSensitivity, 1.8s cooldown)
        val lungeThreshold = 1.15f - flinchSensitivity * 0.72f // 0.43..1.00
        val rushDetected = signal.handDetected && signal.handGrowthRate > lungeThreshold
        if (rushDetected && flinchCooldown <= 0f && !signal.isLensCovered && state != PetState.FLINCH) {
            manualOverrideState = null
            flinchCooldown = 1.8f
            pendingFollowUpState = PetState.PEEKING
            pendingFollowUpDuration = 1.05f
            setState(PetState.FLINCH, duration = 0.78f)
            onSound(PetSoundEvent.STARTLED_GASP)
            onHaptic(PetHapticEvent.STARTLED_PULSE)
            return
        }

        // Happy "found you!" chirp + short blink when spotting a face after idling or sleeping
        if (signal.faceDetected && !prevFace && !wasTrackingFace && foundYouCooldown <= 0f &&
            state in setOf(PetState.IDLE, PetState.SLEEPY, PetState.LOW_LIGHT_SLEEPY, PetState.SLEEPING)
        ) {
            foundYouCooldown = 5.0f
            blinkTimer = 0.12f
            onSound(PetSoundEvent.FOUND_YOU)
            onHaptic(PetHapticEvent.SOFT_TAP)
        }
        wasTrackingFace = signal.faceDetected
    }

    fun triggerLungeReflex() {
        if (!hasAwakened) hasAwakened = true
        inactivityTimer = 0f
        manualOverrideState = null
        flinchCooldown = 1.8f
        pendingFollowUpState = PetState.PEEKING
        pendingFollowUpDuration = 1.05f
        setState(PetState.FLINCH, duration = 0.78f)
        onSound(PetSoundEvent.STARTLED_GASP)
        onHaptic(PetHapticEvent.STARTLED_PULSE)
    }

    fun wakeUp() {
        if (hasAwakened && state !in setOf(PetState.SLEEPING, PetState.SLEEPY, PetState.LOW_LIGHT_SLEEPY)) return
        hasAwakened = true
        inactivityTimer = 0f
        manualOverrideState = null
        pendingFollowUpState = null
        setState(PetState.WAKING, duration = 1.05f)
        onSound(PetSoundEvent.WAKE_CHIRP)
        onHaptic(PetHapticEvent.WAKE_GENTLE)
    }

    fun putToSleep() {
        hasAwakened = true
        manualOverrideState = PetState.SLEEPING
        manualOverrideTimer = 0f
        pendingFollowUpState = null
        inactivityTimer = 0f
        setState(PetState.SLEEPING, duration = 0f)
        onSound(PetSoundEvent.SLEEPY_YAWN)
    }

    fun triggerManualState(target: PetState, durationSeconds: Float = 2.8f) {
        if (!hasAwakened && target != PetState.SLEEPING) {
            hasAwakened = true
        }
        inactivityTimer = 0f
        pendingFollowUpState = null
        manualOverrideState = target
        val persistent = target in setOf(
            PetState.SLEEPING,
            PetState.IDLE,
            PetState.COVERED,
            PetState.PEEKABOO_DARK,
            PetState.LOW_LIGHT_SLEEPY
        )
        manualOverrideTimer = if (persistent) 0f else durationSeconds
        state = target
        stateTimer = 0f

        when (target) {
            PetState.HAPPY, PetState.PEEKABOO_REVEAL -> {
                onSound(PetSoundEvent.HAPPY_GIGGLE)
                onHaptic(PetHapticEvent.HAPPY_DOUBLE)
            }
            PetState.BOOPED -> {
                onSound(PetSoundEvent.BOOP_SQUEAK)
                onHaptic(PetHapticEvent.BOOP)
            }
            PetState.STARTLED, PetState.FLINCH -> {
                if (target == PetState.FLINCH) {
                    pendingFollowUpState = PetState.PEEKING
                    pendingFollowUpDuration = 1.05f
                }
                onSound(PetSoundEvent.STARTLED_GASP)
                onHaptic(PetHapticEvent.STARTLED_PULSE)
            }
            PetState.CURIOUS, PetState.FACE_TRACK, PetState.HAND_TRACK, PetState.PEEKING -> {
                onSound(PetSoundEvent.CURIOUS_PING)
                onHaptic(PetHapticEvent.SOFT_TAP)
            }
            PetState.SLEEPY, PetState.LOW_LIGHT_SLEEPY, PetState.SLEEPING -> {
                onSound(PetSoundEvent.SLEEPY_YAWN)
            }
            PetState.DIZZY -> {
                onSound(PetSoundEvent.DIZZY_WOBBLE)
                onHaptic(PetHapticEvent.STARTLED_PULSE)
            }
            PetState.WINK -> {
                onSound(PetSoundEvent.BLINK_SOFT)
                onHaptic(PetHapticEvent.SOFT_TAP)
            }
            PetState.COVERED, PetState.PEEKABOO_DARK -> {
                onSound(PetSoundEvent.PEEKABOO)
                onHaptic(PetHapticEvent.SOFT_TAP)
            }
            PetState.WAKING -> {
                onSound(PetSoundEvent.WAKE_CHIRP)
                onHaptic(PetHapticEvent.WAKE_GENTLE)
            }
            PetState.IDLE -> Unit
        }
    }

    fun onTap(normX: Float, normY: Float) {
        if (!hasAwakened || state == PetState.SLEEPING) {
            wakeUp()
            return
        }
        inactivityTimer = 0f
        manualOverrideState = null
        pendingFollowUpState = null
        touchX = normX
        touchY = normY

        if (abs(normX) < 0.24f && abs(normY) < 0.28f) {
            setState(PetState.BOOPED, duration = 1.15f)
            onSound(PetSoundEvent.BOOP_SQUEAK)
            onHaptic(PetHapticEvent.BOOP)
        } else if (normX < -0.22f && abs(normY) < 0.34f) {
            setState(PetState.WINK, duration = 1.05f)
            onSound(PetSoundEvent.BLINK_SOFT)
            onHaptic(PetHapticEvent.SOFT_TAP)
        } else {
            idleGazeX = normX.coerceIn(-0.85f, 0.85f)
            idleGazeY = normY.coerceIn(-0.7f, 0.7f)
            setState(PetState.CURIOUS, duration = 1.6f)
            onSound(PetSoundEvent.CURIOUS_PING)
            onHaptic(PetHapticEvent.SOFT_TAP)
        }
    }

    fun onDoubleTap() {
        if (!hasAwakened) {
            wakeUp()
            return
        }
        inactivityTimer = 0f
        manualOverrideState = null
        pendingFollowUpState = null
        setState(PetState.HAPPY, duration = 2.0f)
        onSound(PetSoundEvent.HAPPY_GIGGLE)
        onHaptic(PetHapticEvent.HAPPY_DOUBLE)
    }

    fun onTouchDown(normX: Float, normY: Float) {
        isTouchActive = true
        touchX = normX
        touchY = normY
        lastTouchX = normX
        touchHoldTimer = 0f
        inactivityTimer = 0f
    }

    fun onTouchMove(normX: Float, normY: Float) {
        if (!hasAwakened || state == PetState.SLEEPING) return
        val dx = abs(normX - lastTouchX)
        lastTouchX = normX
        touchX = normX
        touchY = normY
        inactivityTimer = 0f

        rubEnergy = (rubEnergy + dx * 3.2f).coerceAtMost(3.5f)
        if (rubEnergy > 2.4f && state != PetState.DIZZY && dizzyCooldown <= 0f) {
            manualOverrideState = null
            pendingFollowUpState = null
            dizzyCooldown = 2.5f
            setState(PetState.DIZZY, duration = 2.1f)
            onSound(PetSoundEvent.DIZZY_WOBBLE)
            onHaptic(PetHapticEvent.STARTLED_PULSE)
            rubEnergy = 0f
        } else if (rubEnergy > 1.0f && state != PetState.HAPPY && state != PetState.DIZZY) {
            manualOverrideState = null
            setState(PetState.HAPPY, duration = 1.4f)
            onSound(PetSoundEvent.HAPPY_GIGGLE)
            onHaptic(PetHapticEvent.HAPPY_DOUBLE)
        }
    }

    fun onTouchUp() {
        isTouchActive = false
        touchHoldTimer = 0f
    }

    fun step(rawDt: Float): BrainSnapshot {
        val dt = rawDt.coerceIn(0.001f, 0.05f)
        totalTime += dt
        stateTimer += dt
        rubEnergy = (rubEnergy - dt * 1.4f).coerceAtLeast(0f)
        flinchCooldown = (flinchCooldown - dt).coerceAtLeast(0f)
        dizzyCooldown = (dizzyCooldown - dt).coerceAtLeast(0f)
        foundYouCooldown = (foundYouCooldown - dt).coerceAtLeast(0f)

        // Hold interaction triggers cozy purr
        if (isTouchActive && hasAwakened && state != PetState.SLEEPING) {
            touchHoldTimer += dt
            holdPurrCooldown = (holdPurrCooldown - dt).coerceAtLeast(0f)
            if (touchHoldTimer > 0.7f && holdPurrCooldown <= 0f) {
                holdPurrCooldown = 1.25f
                onSound(PetSoundEvent.PURR_SOFT)
                onHaptic(PetHapticEvent.PURR_TICK)
            }
        }

        // Manual override countdown
        val activeOverride = manualOverrideState
        if (activeOverride != null && manualOverrideTimer > 0f) {
            manualOverrideTimer -= dt
            if (manualOverrideTimer <= 0f) {
                manualOverrideState = null
                val next = pendingFollowUpState
                if (next != null) {
                    val dur = pendingFollowUpDuration
                    pendingFollowUpState = null
                    setState(next, duration = dur)
                } else {
                    setState(PetState.IDLE, duration = 0f)
                }
            }
        } else if (activeOverride == null) {
            arbitrateAutomaticState(dt)
        }

        // Natural blink scheduler
        if (state in setOf(
                PetState.IDLE,
                PetState.CURIOUS,
                PetState.FACE_TRACK,
                PetState.HAND_TRACK,
                PetState.SLEEPY,
                PetState.LOW_LIGHT_SLEEPY
            )
        ) {
            if (blinkTimer > 0f) {
                blinkTimer = (blinkTimer - dt).coerceAtLeast(0f)
                if (blinkTimer == 0f && pendingDoubleBlink) {
                    pendingDoubleBlink = false
                    blinkTimer = 0.14f
                }
            } else {
                nextBlinkIn -= dt
                if (nextBlinkIn <= 0f) {
                    blinkTimer = 0.135f
                    pendingDoubleBlink = Random.nextFloat() < 0.24f
                    nextBlinkIn = Random.nextFloat() * 2.8f + 2.4f
                }
            }
        } else {
            blinkTimer = 0f
        }

        // Idle gentle saccades
        nextSaccadeIn -= dt
        if (nextSaccadeIn <= 0f) {
            nextSaccadeIn = Random.nextFloat() * 2.6f + 1.6f
            idleGazeX = (Random.nextFloat() - 0.5f) * 1.1f
            idleGazeY = (Random.nextFloat() - 0.5f) * 0.65f
        }

        // Subtle micro-saccades while staring at a face so eyes feel alive
        nextMicroSaccadeIn -= dt
        if (nextMicroSaccadeIn <= 0f) {
            nextMicroSaccadeIn = Random.nextFloat() * 1.4f + 0.7f
            microSaccadeX = (Random.nextFloat() - 0.5f) * 0.085f
            microSaccadeY = (Random.nextFloat() - 0.5f) * 0.055f
        }

        return BrainSnapshot(
            state = state,
            hasAwakened = hasAwakened,
            targetPose = buildTargetPose()
        )
    }

    private fun setState(next: PetState, duration: Float) {
        state = next
        stateTimer = 0f
        autoStateDuration = duration
    }

    private fun arbitrateAutomaticState(dt: Float) {
        if (!hasAwakened) {
            state = PetState.SLEEPING
            return
        }

        val userPresent = isTouchActive || vision.faceDetected || vision.handDetected
        if (userPresent) {
            inactivityTimer = 0f
        } else if (state !in setOf(PetState.WAKING, PetState.SLEEPING)) {
            inactivityTimer += dt
        }

        // Priority 1: Lens covered -> PEEKABOO_DARK
        if (vision.isLensCovered) {
            state = PetState.PEEKABOO_DARK
            return
        }

        // Priority 2: Temporary high-priority reaction animations (BOOP, FLINCH -> PEEKING, DIZZY, REVEAL, etc.)
        if (autoStateDuration > 0f && stateTimer < autoStateDuration) {
            return
        } else if (autoStateDuration > 0f) {
            autoStateDuration = 0f
            val followUp = pendingFollowUpState
            if (followUp != null) {
                val dur = pendingFollowUpDuration
                pendingFollowUpState = null
                setState(followUp, duration = dur)
                return
            } else {
                setState(PetState.IDLE, duration = 0f)
            }
        }

        // Priority 3: Active touch petting
        if (isTouchActive && state != PetState.SLEEPING) {
            state = if (touchHoldTimer > 0.65f) PetState.HAPPY else PetState.CURIOUS
            return
        }

        // Priority 4: HAND_TRACK > FACE_TRACK
        if (vision.handDetected) {
            if (state == PetState.SLEEPING) {
                wakeUp()
            } else {
                state = PetState.HAND_TRACK
            }
            return
        }
        if (vision.faceDetected) {
            if (state == PetState.SLEEPING) {
                wakeUp()
            } else {
                state = PetState.FACE_TRACK
            }
            return
        }

        // Priority 5: LOW_LIGHT_SLEEPY
        if (vision.isLowLight || vision.ambientBrightness < 0.18f) {
            state = if (idleSleepTimeoutSec > 0 && inactivityTimer >= idleSleepTimeoutSec * 1.45f) {
                PetState.SLEEPING
            } else {
                PetState.LOW_LIGHT_SLEEPY
            }
            return
        }

        // Priority 6: IDLE / SLEEPY / SLEEPING (respect idleSleepTimeoutSec == 0 as Off)
        if (idleSleepTimeoutSec > 0) {
            if (inactivityTimer >= idleSleepTimeoutSec) {
                state = PetState.SLEEPING
                return
            } else if (inactivityTimer >= idleSleepTimeoutSec * 0.7f) {
                state = PetState.SLEEPY
                return
            }
        }

        state = PetState.IDLE
    }

    private fun buildTargetPose(): EyeTargetPose {
        val isBlinking = blinkTimer > 0f
        val blinkLid = if (isBlinking) 0.98f else 0f

        return when (state) {
            PetState.SLEEPING -> EyeTargetPose(
                gazeX = 0f,
                gazeY = 0.08f,
                leftHeightScale = 0.14f,
                rightHeightScale = 0.14f,
                leftWidthScale = 0.94f,
                rightWidthScale = 0.94f,
                cornerRadiusFactor = 0.5f,
                leftUpperLid = 0.42f,
                rightUpperLid = 0.42f,
                glowIntensity = 0.52f,
                highlightVisible = 0f,
                springStiffness = 95f,
                springDamping = 18f
            )

            PetState.WAKING -> {
                val stretch = sin((stateTimer / 1.05f).coerceIn(0f, 1f) * PI.toFloat())
                EyeTargetPose(
                    gazeX = 0f,
                    gazeY = -0.12f * stretch,
                    leftHeightScale = 0.35f + stretch * 0.85f,
                    rightHeightScale = 0.35f + stretch * 0.85f,
                    leftWidthScale = 1.0f + stretch * 0.08f,
                    rightWidthScale = 1.0f + stretch * 0.08f,
                    bounceOffsetY = -0.16f * stretch,
                    glowIntensity = 0.95f + 0.3f * stretch,
                    highlightVisible = stretch,
                    springStiffness = 190f,
                    springDamping = 14f
                )
            }

            PetState.IDLE -> EyeTargetPose(
                gazeX = idleGazeX,
                gazeY = idleGazeY,
                leftUpperLid = blinkLid,
                rightUpperLid = blinkLid,
                glowIntensity = 1.0f,
                highlightVisible = if (isBlinking) 0f else 1f
            )

            PetState.FACE_TRACK -> {
                val gx = (vision.faceX + microSaccadeX).coerceIn(-1f, 1f)
                val gy = (vision.faceY + microSaccadeY).coerceIn(-1f, 1f)
                val closeness = vision.faceScale.coerceIn(0f, 1f)
                EyeTargetPose(
                    gazeX = gx,
                    gazeY = gy,
                    convergence = closeness * 0.36f,
                    leftWidthScale = 1.03f + closeness * 0.05f,
                    rightWidthScale = 1.03f + closeness * 0.05f,
                    leftHeightScale = if (gx > 0.25f) 1.09f else 1.02f,
                    rightHeightScale = if (gx < -0.25f) 1.09f else 1.02f,
                    leftUpperLid = blinkLid,
                    rightUpperLid = blinkLid,
                    leftUpperLidTilt = -gx * 6f,
                    rightUpperLidTilt = -gx * 6f,
                    glowIntensity = 1.12f,
                    highlightVisible = if (isBlinking) 0f else 1f,
                    springStiffness = 215f,
                    springDamping = 17.5f
                )
            }

            PetState.HAND_TRACK -> {
                val gx = vision.handX.coerceIn(-1f, 1f)
                val gy = vision.handY.coerceIn(-1f, 1f)
                val scale = vision.handScale.coerceIn(0f, 1f)
                val gentleClose = scale > 0.35f && vision.handGrowthRate < 0.35f
                val extraWide = if (gentleClose) 0.14f else 0.04f
                val gentleLean = if (gentleClose) -0.055f else 0f
                EyeTargetPose(
                    gazeX = gx,
                    gazeY = gy,
                    convergence = (scale * (if (gentleClose) 0.82f else 0.52f)).coerceIn(0f, 0.9f),
                    leftWidthScale = 1.04f + scale * 0.08f,
                    rightWidthScale = 1.04f + scale * 0.08f,
                    leftHeightScale = (1.02f + extraWide + if (gx > 0.2f) 0.05f else 0f),
                    rightHeightScale = (1.02f + extraWide + if (gx < -0.2f) 0.05f else 0f),
                    bounceOffsetY = gentleLean,
                    leftUpperLid = blinkLid,
                    rightUpperLid = blinkLid,
                    leftUpperLidTilt = if (gentleClose) -5f else -gx * 9f,
                    rightUpperLidTilt = if (gentleClose) 5f else -gx * 9f,
                    glowIntensity = if (gentleClose) 1.24f else 1.15f,
                    highlightVisible = if (isBlinking) 0f else 1f,
                    springStiffness = 240f,
                    springDamping = 16f
                )
            }

            PetState.CURIOUS -> {
                val gx = (if (isTouchActive) touchX else idleGazeX).coerceIn(-1f, 1f)
                val gy = (if (isTouchActive) touchY else idleGazeY).coerceIn(-1f, 1f)
                EyeTargetPose(
                    gazeX = gx,
                    gazeY = gy,
                    convergence = 0.16f,
                    leftWidthScale = 1.05f,
                    rightWidthScale = 1.05f,
                    leftHeightScale = if (gx > 0.2f) 1.12f else 1.02f,
                    rightHeightScale = if (gx < -0.2f) 1.12f else 1.02f,
                    leftUpperLid = blinkLid,
                    rightUpperLid = blinkLid,
                    leftUpperLidTilt = -gx * 9f,
                    rightUpperLidTilt = -gx * 9f,
                    glowIntensity = 1.12f,
                    highlightVisible = if (isBlinking) 0f else 1f,
                    springStiffness = 220f,
                    springDamping = 17f
                )
            }

            PetState.HAPPY -> {
                val hop = abs(sin(totalTime * 7.5f)) * 0.11f
                EyeTargetPose(
                    gazeX = 0f,
                    gazeY = -0.08f,
                    leftWidthScale = 1.14f,
                    rightWidthScale = 1.14f,
                    leftHeightScale = 0.88f,
                    rightHeightScale = 0.88f,
                    cornerRadiusFactor = 0.48f,
                    bounceOffsetY = -hop,
                    glowIntensity = 1.24f,
                    highlightVisible = 0.65f,
                    contour = LidContour.HAPPY_ARC,
                    springStiffness = 220f,
                    springDamping = 13f
                )
            }

            PetState.PEEKABOO_REVEAL -> {
                val pop = abs(sin(totalTime * 10f)) * 0.14f
                EyeTargetPose(
                    gazeX = 0f,
                    gazeY = -0.1f,
                    leftWidthScale = 1.18f,
                    rightWidthScale = 1.18f,
                    leftHeightScale = 1.22f,
                    rightHeightScale = 1.22f,
                    bounceOffsetY = -pop,
                    glowIntensity = 1.38f,
                    highlightVisible = 1f,
                    springStiffness = 280f,
                    springDamping = 12f
                )
            }

            PetState.BOOPED -> {
                val wobble = sin(totalTime * 22f) * 0.04f * (1f - (stateTimer / 1.2f).coerceIn(0f, 1f))
                EyeTargetPose(
                    gazeX = 0f,
                    gazeY = 0.16f,
                    convergence = 0.92f,
                    leftWidthScale = 0.94f,
                    rightWidthScale = 0.94f,
                    leftHeightScale = 1.08f,
                    rightHeightScale = 1.08f,
                    bounceOffsetY = -0.14f,
                    headShakeOffsetX = wobble,
                    leftUpperLidTilt = 8f,
                    rightUpperLidTilt = -8f,
                    glowIntensity = 1.2f,
                    springStiffness = 260f,
                    springDamping = 12f
                )
            }

            PetState.FLINCH, PetState.STARTLED -> {
                val jitter = sin(totalTime * 38f) * 0.075f
                EyeTargetPose(
                    gazeX = 0f,
                    gazeY = 0f,
                    convergence = 0.34f,
                    leftWidthScale = 1.14f,
                    rightWidthScale = 1.14f,
                    leftHeightScale = 0.78f,
                    rightHeightScale = 0.78f,
                    headShakeOffsetX = jitter,
                    bounceOffsetY = -0.11f,
                    glowIntensity = 1.4f,
                    highlightVisible = 0f,
                    contour = LidContour.STARTLED_SQUEEZE,
                    springStiffness = 330f,
                    springDamping = 14f
                )
            }

            PetState.PEEKING -> EyeTargetPose(
                gazeX = vision.handX.coerceIn(-0.4f, 0.4f) * 0.5f,
                gazeY = 0.12f,
                convergence = 0.18f,
                leftWidthScale = 0.98f,
                rightWidthScale = 1.04f,
                leftHeightScale = 0.32f,
                rightHeightScale = 0.88f,
                leftUpperLid = 0.52f,
                rightUpperLid = 0.18f,
                leftUpperLidTilt = 10f,
                rightUpperLidTilt = -6f,
                bounceOffsetY = 0.05f,
                glowIntensity = 1.08f,
                highlightVisible = 0.85f,
                springStiffness = 190f,
                springDamping = 16f
            )

            PetState.SLEEPY, PetState.LOW_LIGHT_SLEEPY -> EyeTargetPose(
                gazeX = idleGazeX * 0.28f,
                gazeY = 0.26f,
                leftHeightScale = 0.74f,
                rightHeightScale = 0.74f,
                leftUpperLid = if (isBlinking) 0.98f else 0.50f,
                rightUpperLid = if (isBlinking) 0.98f else 0.50f,
                leftLowerLid = 0.14f,
                rightLowerLid = 0.14f,
                leftUpperLidTilt = 5f,
                rightUpperLidTilt = -5f,
                glowIntensity = if (state == PetState.LOW_LIGHT_SLEEPY) 0.68f else 0.78f,
                highlightVisible = 0.48f,
                springStiffness = 95f,
                springDamping = 17f
            )

            PetState.DIZZY -> EyeTargetPose(
                gazeX = sin(totalTime * 11f) * 0.72f,
                gazeY = sin(totalTime * 22f) * 0.38f,
                leftHeightScale = 0.72f + sin(totalTime * 13f) * 0.22f,
                rightHeightScale = 0.72f - sin(totalTime * 13f) * 0.22f,
                leftUpperLidTilt = 14f,
                rightUpperLidTilt = -14f,
                headShakeOffsetX = sin(totalTime * 18f) * 0.16f,
                glowIntensity = 1.15f,
                springStiffness = 240f,
                springDamping = 12f
            )

            PetState.WINK -> EyeTargetPose(
                gazeX = -0.18f,
                gazeY = -0.04f,
                leftWidthScale = 1.06f,
                rightWidthScale = 1.04f,
                leftHeightScale = 0.18f,
                rightHeightScale = 1.08f,
                leftUpperLid = 0.85f,
                rightUpperLid = 0f,
                leftUpperLidTilt = -12f,
                rightUpperLidTilt = 6f,
                bounceOffsetY = -0.06f,
                glowIntensity = 1.18f,
                contour = LidContour.NEUTRAL
            )

            PetState.COVERED, PetState.PEEKABOO_DARK -> EyeTargetPose(
                gazeX = 0f,
                gazeY = 0.28f,
                convergence = 0.44f,
                leftHeightScale = 0.42f,
                rightHeightScale = 0.42f,
                leftUpperLid = 0.64f,
                rightUpperLid = 0.64f,
                leftUpperLidTilt = 12f,
                rightUpperLidTilt = -12f,
                bounceOffsetY = 0.12f,
                glowIntensity = 0.42f,
                highlightVisible = 0.15f,
                springStiffness = 140f,
                springDamping = 18f
            )
        }
    }
}
