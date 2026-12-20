package com.auraeyes.model

import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.flow.StateFlow

enum class PetState {
    SLEEPING,
    WAKING,
    IDLE,
    CURIOUS,
    FACE_TRACK,
    HAND_TRACK,
    HAPPY,
    BOOPED,
    FLINCH,
    PEEKING,
    STARTLED,
    SLEEPY,
    LOW_LIGHT_SLEEPY,
    DIZZY,
    WINK,
    PEEKABOO_DARK,
    PEEKABOO_REVEAL,
    COVERED
}

enum class EyeTheme(
    val displayName: String,
    val primaryColor: Color,
    val coreHighlight: Color,
    val hex: String
) {
    CYAN_GLOW(
        displayName = "Cyan Glow",
        primaryColor = Color(0xFF38E8FF),
        coreHighlight = Color(0xFFD9FBFF),
        hex = "#38E8FF"
    ),
    SOFT_MINT(
        displayName = "Soft Mint",
        primaryColor = Color(0xFF4DFFB8),
        coreHighlight = Color(0xFFE0FFF3),
        hex = "#4DFFB8"
    ),
    WARM_AMBER(
        displayName = "Warm Amber",
        primaryColor = Color(0xFFFFB84D),
        coreHighlight = Color(0xFFFFF0D4),
        hex = "#FFB84D"
    ),
    BLOSSOM_PINK(
        displayName = "Blossom Pink",
        primaryColor = Color(0xFFFF78B7),
        coreHighlight = Color(0xFFFFE2F0),
        hex = "#FF78B7"
    ),
    PURE_WHITE(
        displayName = "Pure White",
        primaryColor = Color(0xFFF5F8FF),
        coreHighlight = Color(0xFFFFFFFF),
        hex = "#F5F8FF"
    )
}

/**
 * Decoupled sensor contract shared across CameraX/MediaPipe and Lab Simulator.
 * Producers emit immutable snapshots without coupling to UI or physics code.
 */
data class VisionSignal(
    val faceDetected: Boolean = false,
    val faceX: Float = 0f,           // -1f (left) to +1f (right), mirrored for physical room view
    val faceY: Float = 0f,           // -1f (top) to +1f (bottom)
    val faceScale: Float = 0f,       // 0f..1f closeness estimate
    val handDetected: Boolean = false,
    val handX: Float = 0f,           // -1f..1f
    val handY: Float = 0f,           // -1f..1f
    val handScale: Float = 0f,       // 0f..1f
    val handGrowthRate: Float = 0f,  // positive = rushing closer, negative = pulling back
    val dizzyWaveDetected: Boolean = false,
    val ambientBrightness: Float = 1f, // 0f (pitch dark) to 1f (bright)
    val isLensCovered: Boolean = false,
    val isLowLight: Boolean = false,
    val timestampMs: Long = 0L
)

/**
 * Sensor interface implemented by AuraVisionEngine (CameraX + MediaPipe).
 */
interface VisionSensorProvider {
    val signals: StateFlow<VisionSignal>
    fun start() {}
    fun stop() {}
}

enum class LidContour {
    NEUTRAL,
    HAPPY_ARC,       // ^ ^ upward happy curve
    STARTLED_SQUEEZE // > < startled inward squeeze
}

data class EyeTargetPose(
    val gazeX: Float = 0f,
    val gazeY: Float = 0f,
    val convergence: Float = 0f,          // 0f..1f pulls eyes gently inward
    val leftWidthScale: Float = 1f,
    val rightWidthScale: Float = 1f,
    val leftHeightScale: Float = 1f,
    val rightHeightScale: Float = 1f,
    val cornerRadiusFactor: Float = 0.42f,
    val leftUpperLid: Float = 0f,         // 0f open .. 1f fully closed
    val rightUpperLid: Float = 0f,
    val leftLowerLid: Float = 0f,
    val rightLowerLid: Float = 0f,
    val leftUpperLidTilt: Float = 0f,     // degrees (-25..25)
    val rightUpperLidTilt: Float = 0f,
    val bounceOffsetY: Float = 0f,        // normalized fraction of eye unit
    val headShakeOffsetX: Float = 0f,     // normalized fraction of eye unit
    val glowIntensity: Float = 1f,
    val highlightVisible: Float = 1f,
    val contour: LidContour = LidContour.NEUTRAL,
    val springStiffness: Float = 175f,
    val springDamping: Float = 16.5f
)

data class PetSettings(
    val theme: EyeTheme = EyeTheme.CYAN_GLOW,
    val soundEnabled: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val cameraTrackingEnabled: Boolean = true,
    val idleSleepTimeoutSec: Int = 60, // 25, 60, 180, or 0 for Off
    val trackingSensitivity: Float = 0.6f,
    val flinchSensitivity: Float = 0.6f,
    val sleepClockEnabled: Boolean = true,
    val batterySaverAutoThrottle: Boolean = true,
    val useGpuDelegate: Boolean = false,
    val showDebugOverlay: Boolean = false,
    val onboardingCompleted: Boolean = false,
    val showGlossyHighlight: Boolean = true
)

enum class LabInteractionMode {
    PET_TOUCH,
    SIMULATE_TRACKING
}

enum class LabTargetMode {
    FACE,
    HAND
}

enum class PetSoundEvent {
    WAKE_CHIRP,
    FOUND_YOU,
    BLINK_SOFT,
    BOOP_SQUEAK,
    HAPPY_GIGGLE,
    STARTLED_GASP,
    CURIOUS_PING,
    SLEEPY_YAWN,
    PURR_SOFT,
    DIZZY_WOBBLE,
    PEEKABOO
}

enum class PetHapticEvent {
    SOFT_TAP,
    BOOP,
    HAPPY_DOUBLE,
    STARTLED_PULSE,
    WAKE_GENTLE,
    PURR_TICK
}

data class BrainSnapshot(
    val state: PetState,
    val hasAwakened: Boolean,
    val targetPose: EyeTargetPose
)
