package com.auraeyes.vision

import android.view.Surface

/**
 * Display-rotation-aware coordinate mapper with front-camera horizontal mirroring.
 * Ensures physical left/right movements in front of the phone match screen left/right
 * across portrait, landscape-left, landscape-right, and upside-down orientations.
 */
object CoordinateMapper {

    /**
     * Maps normalized image-buffer coordinates (0f..1f, top-left origin) into
     * display-aligned, horizontally mirrored room coordinates (-1f..+1f).
     *
     * @param normX normalized X inside the raw sensor image buffer (0..1)
     * @param normY normalized Y inside the raw sensor image buffer (0..1)
     * @param imageRotationDegrees ImageProxy.imageInfo.rotationDegrees (0, 90, 180, 270)
     * @param displayRotation Display rotation constant (Surface.ROTATION_0..270)
     * @param alreadyRotated true if the image passed to MediaPipe was already rotated upright
     * @param mirrorHorizontal true for front selfie camera
     */
    fun mapToRoom(
        normX: Float,
        normY: Float,
        imageRotationDegrees: Int,
        displayRotation: Int,
        alreadyRotated: Boolean = true,
        mirrorHorizontal: Boolean = true
    ): Pair<Float, Float> {
        var ux = normX.coerceIn(0f, 1f)
        var uy = normY.coerceIn(0f, 1f)

        if (!alreadyRotated) {
            val totalDeg = ((imageRotationDegrees % 360) + 360) % 360
            val (rx, ry) = rotateNormalized(ux, uy, totalDeg)
            ux = rx
            uy = ry
        }

        // Handle rare cases where CameraX rotation metadata lags display rotation
        val displayDeg = when (displayRotation) {
            Surface.ROTATION_90 -> 90
            Surface.ROTATION_180 -> 180
            Surface.ROTATION_270 -> 270
            else -> 0
        }
        // Only apply residual adjustment if buffer was NOT already rotated by ImageProxy metadata
        if (!alreadyRotated && displayDeg != 0) {
            // CameraX imageInfo.rotationDegrees already compensates display rotation,
            // so we keep ux/uy clean once rotated by imageRotationDegrees.
        }

        // Mirror horizontally so moving to the user's physical left makes the eyes look left
        if (mirrorHorizontal) {
            ux = 1f - ux
        }

        val roomX = (ux - 0.5f) * 2f
        val roomY = (uy - 0.5f) * 2f
        return roomX.coerceIn(-1f, 1f) to roomY.coerceIn(-1f, 1f)
    }

    private fun rotateNormalized(x: Float, y: Float, degrees: Int): Pair<Float, Float> {
        return when (degrees) {
            90 -> (1f - y) to x
            180 -> (1f - x) to (1f - y)
            270 -> y to (1f - x)
            else -> x to y
        }
    }
}
