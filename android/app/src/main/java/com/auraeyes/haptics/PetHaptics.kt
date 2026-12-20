package com.auraeyes.haptics

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.auraeyes.model.PetHapticEvent

/**
 * Safe VibrationEffect wrapper checking hardware availability across API 26+.
 */
class PetHaptics(context: Context) {
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        context.getSystemService(VibratorManager::class.java)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    var enabled: Boolean = true

    private val hasHardware: Boolean
        get() = vibrator?.hasVibrator() == true

    fun trigger(event: PetHapticEvent) {
        if (!enabled || !hasHardware) return
        val vib = vibrator ?: return

        val effect = when (event) {
            PetHapticEvent.SOFT_TAP ->
                VibrationEffect.createOneShot(18L, 65)
            PetHapticEvent.BOOP ->
                VibrationEffect.createOneShot(32L, 145)
            PetHapticEvent.WAKE_GENTLE ->
                VibrationEffect.createWaveform(longArrayOf(0L, 28L, 55L, 22L), intArrayOf(0, 80, 0, 110), -1)
            PetHapticEvent.HAPPY_DOUBLE ->
                VibrationEffect.createWaveform(longArrayOf(0L, 24L, 48L, 28L), intArrayOf(0, 130, 0, 160), -1)
            PetHapticEvent.STARTLED_PULSE ->
                VibrationEffect.createWaveform(longArrayOf(0L, 45L, 35L, 45L), intArrayOf(0, 210, 0, 180), -1)
            PetHapticEvent.PURR_TICK ->
                VibrationEffect.createOneShot(22L, 50)
        }

        runCatching { vib.vibrate(effect) }
    }
}
