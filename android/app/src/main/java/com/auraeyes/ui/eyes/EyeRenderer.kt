package com.auraeyes.ui.eyes

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import com.auraeyes.engine.EyeRenderState
import com.auraeyes.model.EyeTheme
import com.auraeyes.model.LidContour
import com.auraeyes.model.PetState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Fullscreen 60 FPS OLED eye renderer drawn directly on Compose Canvas.
 * Uses layered low-alpha rounded shapes for ambient glow halos (zero offscreen blurs)
 * plus subtle ambient lower glow pulse, floating Z sleep glyphs, and dizzy star orbits.
 */
@Composable
fun EyeRenderer(
    pose: EyeRenderState,
    theme: EyeTheme,
    petState: PetState,
    showGlossyHighlight: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        val w = size.width
        val h = size.height
        val aspect = w / h.coerceAtLeast(1f)
        val unit = min(w, h)

        // Subtle ambient lower glow pulse reacting gently to breathing speed
        val lowerGlowAlpha = (0.045f + 0.035f * pose.breathingPulse) * pose.glowIntensity.coerceAtMost(1.1f)
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    theme.primaryColor.copy(alpha = lowerGlowAlpha.coerceIn(0f, 0.11f)),
                    Color.Transparent
                ),
                center = Offset(w * 0.5f, h * 0.94f),
                radius = unit * 0.85f
            )
        )

        // Responsive sizing balanced across portrait and landscape
        val baseEyeW = if (aspect > 1.15f) unit * 0.255f else unit * 0.295f
        val baseEyeH = baseEyeW * 1.16f
        val gap = baseEyeW * (if (aspect > 1.15f) 0.52f else 0.42f)

        val maxGazeX = if (aspect > 1.15f) w * 0.145f else w * 0.125f
        val maxGazeY = if (aspect > 1.15f) h * 0.12f else h * 0.085f
        val centerPull = 0.08f * baseEyeW * pose.convergence

        val groupCenterX = w * 0.5f + pose.gazeX * maxGazeX + pose.headShakeOffsetX * baseEyeW
        val groupCenterY =
            h * 0.5f + pose.gazeY * maxGazeY + (pose.bounceOffsetY + pose.breathingOffsetY) * baseEyeH

        val leftEyeCenter = Offset(
            x = groupCenterX - (baseEyeW * 0.5f + gap * 0.5f) + centerPull,
            y = groupCenterY
        )
        val rightEyeCenter = Offset(
            x = groupCenterX + (baseEyeW * 0.5f + gap * 0.5f) - centerPull,
            y = groupCenterY
        )

        drawSingleEye(
            center = leftEyeCenter,
            width = baseEyeW * pose.leftWidthScale * pose.breathingScale,
            height = baseEyeH * pose.leftHeightScale * pose.breathingScale,
            cornerFactor = pose.cornerRadiusFactor,
            upperLid = pose.leftUpperLid,
            lowerLid = pose.leftLowerLid,
            upperTiltDeg = pose.leftUpperLidTilt,
            contour = pose.contour,
            isLeft = true,
            gazeX = pose.gazeX,
            gazeY = pose.gazeY,
            glowIntensity = pose.glowIntensity,
            highlightAlpha = if (showGlossyHighlight) pose.highlightVisible else 0f,
            theme = theme
        )

        drawSingleEye(
            center = rightEyeCenter,
            width = baseEyeW * pose.rightWidthScale * pose.breathingScale,
            height = baseEyeH * pose.rightHeightScale * pose.breathingScale,
            cornerFactor = pose.cornerRadiusFactor,
            upperLid = pose.rightUpperLid,
            lowerLid = pose.rightLowerLid,
            upperTiltDeg = pose.rightUpperLidTilt,
            contour = pose.contour,
            isLeft = false,
            gazeX = pose.gazeX,
            gazeY = pose.gazeY,
            glowIntensity = pose.glowIntensity,
            highlightAlpha = if (showGlossyHighlight) pose.highlightVisible else 0f,
            theme = theme
        )

        // Gentle floating Z / z glyphs rising softly while SLEEPING
        if (petState == PetState.SLEEPING) {
            drawFloatingSleepZs(
                origin = Offset(rightEyeCenter.x + baseEyeW * 0.25f, rightEyeCenter.y - baseEyeH * 0.35f),
                unit = baseEyeW,
                phase = pose.ambientPhase,
                theme = theme
            )
        }

        // Playful star / sparkle orbit circling above eyes during DIZZY
        if (petState == PetState.DIZZY) {
            drawDizzyOrbitSparkles(
                center = Offset(groupCenterX, groupCenterY - baseEyeH * 0.72f),
                radiusX = baseEyeW * 1.1f,
                radiusY = baseEyeH * 0.24f,
                phase = pose.ambientPhase,
                theme = theme
            )
        }
    }
}

private fun DrawScope.drawFloatingSleepZs(
    origin: Offset,
    unit: Float,
    phase: Float,
    theme: EyeTheme
) {
    repeat(3) { idx ->
        val progress = ((phase * 0.24f) + idx * 0.33f) % 1f
        val x = origin.x + progress * unit * 0.78f + sin(progress * 2f * PI.toFloat()) * unit * 0.08f
        val y = origin.y - progress * unit * 1.05f
        val glyphSize = unit * (0.14f + progress * 0.14f)
        val alpha = sin(progress * PI.toFloat()) * 0.42f
        val strokeW = (glyphSize * 0.17f).coerceAtLeast(2.2f)

        val path = Path().apply {
            moveTo(x - glyphSize * 0.45f, y - glyphSize * 0.45f)
            lineTo(x + glyphSize * 0.45f, y - glyphSize * 0.45f)
            lineTo(x - glyphSize * 0.45f, y + glyphSize * 0.45f)
            lineTo(x + glyphSize * 0.45f, y + glyphSize * 0.45f)
        }
        drawPath(
            path = path,
            color = theme.primaryColor.copy(alpha = alpha.coerceIn(0f, 0.45f)),
            style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

private fun DrawScope.drawDizzyOrbitSparkles(
    center: Offset,
    radiusX: Float,
    radiusY: Float,
    phase: Float,
    theme: EyeTheme
) {
    val count = 4
    repeat(count) { idx ->
        val angle = phase * 3.8f + idx * (2f * PI.toFloat() / count)
        val x = center.x + cos(angle) * radiusX
        val y = center.y + sin(angle) * radiusY
        val depth = 0.55f + 0.45f * sin(angle)
        val starR = (radiusY * 0.42f) * depth
        val color = if (idx % 2 == 0) theme.primaryColor else theme.coreHighlight
        val alpha = (0.45f + 0.5f * depth).coerceIn(0.2f, 0.95f)

        // Crisp 4-point star glyph
        val path = Path().apply {
            moveTo(x, y - starR)
            lineTo(x + starR * 0.28f, y - starR * 0.28f)
            lineTo(x + starR, y)
            lineTo(x + starR * 0.28f, y + starR * 0.28f)
            lineTo(x, y + starR)
            lineTo(x - starR * 0.28f, y + starR * 0.28f)
            lineTo(x - starR, y)
            lineTo(x - starR * 0.28f, y - starR * 0.28f)
            close()
        }
        drawPath(path = path, color = color.copy(alpha = alpha))
    }
}

private fun DrawScope.drawSingleEye(
    center: Offset,
    width: Float,
    height: Float,
    cornerFactor: Float,
    upperLid: Float,
    lowerLid: Float,
    upperTiltDeg: Float,
    contour: LidContour,
    isLeft: Boolean,
    gazeX: Float,
    gazeY: Float,
    glowIntensity: Float,
    highlightAlpha: Float,
    theme: EyeTheme
) {
    if (contour == LidContour.HAPPY_ARC) {
        drawHappyArcEye(center, width, height, glowIntensity, theme)
        return
    }
    if (contour == LidContour.STARTLED_SQUEEZE) {
        drawStartledChevronEye(center, width, height, isLeft, glowIntensity, theme)
        return
    }

    val safeH = height.coerceAtLeast(8f)
    val radius = min(width, safeH) * cornerFactor
    val left = center.x - width * 0.5f
    val top = center.y - safeH * 0.5f

    // Layered ambient OLED outer glow halos
    val glowLayers = listOf(
        Triple(1.52f, 1.48f, 0.055f),
        Triple(1.30f, 1.28f, 0.11f),
        Triple(1.13f, 1.12f, 0.19f)
    )
    for ((sx, sy, alpha) in glowLayers) {
        val gw = width * sx
        val gh = safeH * sy
        drawRoundRect(
            color = theme.primaryColor.copy(alpha = (alpha * glowIntensity).coerceIn(0f, 0.4f)),
            topLeft = Offset(center.x - gw * 0.5f, center.y - gh * 0.5f),
            size = Size(gw, gh),
            cornerRadius = CornerRadius(min(gw, gh) * cornerFactor, min(gw, gh) * cornerFactor)
        )
    }

    // Bright eye core capsule
    drawRoundRect(
        color = theme.primaryColor,
        topLeft = Offset(left, top),
        size = Size(width, safeH),
        cornerRadius = CornerRadius(radius, radius)
    )

    // Soft center inner luminescence
    val innerW = width * 0.84f
    val innerH = safeH * 0.82f
    drawRoundRect(
        color = theme.coreHighlight.copy(alpha = 0.24f),
        topLeft = Offset(center.x - innerW * 0.5f, center.y - innerH * 0.5f),
        size = Size(innerW, innerH),
        cornerRadius = CornerRadius(min(innerW, innerH) * cornerFactor, min(innerW, innerH) * cornerFactor)
    )

    // Glossy inner highlight dot shifting subtly with gaze
    if (highlightAlpha > 0.04f && safeH > width * 0.35f) {
        val dotRadius = min(width, safeH) * 0.11f
        val dotOffset = Offset(
            x = center.x - width * 0.19f + gazeX * width * 0.08f,
            y = center.y - safeH * 0.22f + gazeY * safeH * 0.08f
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.72f * highlightAlpha),
            radius = dotRadius,
            center = dotOffset
        )
    }

    // Upper eyelid mask (true OLED #000000 cutout with optional tilt)
    if (upperLid > 0.01f) {
        val maskH = safeH * upperLid + 10f
        rotate(degrees = upperTiltDeg, pivot = Offset(center.x, top + maskH * 0.5f)) {
            drawRect(
                color = Color.Black,
                topLeft = Offset(left - width * 0.35f, top - safeH * 0.4f),
                size = Size(width * 1.7f, maskH + safeH * 0.4f)
            )
        }
    }

    // Lower eyelid mask
    if (lowerLid > 0.01f) {
        val maskH = safeH * lowerLid + 10f
        drawRect(
            color = Color.Black,
            topLeft = Offset(left - width * 0.35f, top + safeH - maskH),
            size = Size(width * 1.7f, maskH + safeH * 0.35f)
        )
    }
}

private fun DrawScope.drawHappyArcEye(
    center: Offset,
    width: Float,
    height: Float,
    glowIntensity: Float,
    theme: EyeTheme
) {
    val span = width * 0.92f
    val arcLift = height * 0.42f
    val baseY = center.y + arcLift * 0.35f
    val strokeW = (width * 0.22f).coerceAtLeast(14f)

    val path = Path().apply {
        moveTo(center.x - span * 0.5f, baseY)
        quadraticTo(center.x, baseY - arcLift * 1.45f, center.x + span * 0.5f, baseY)
    }

    drawPath(
        path = path,
        color = theme.primaryColor.copy(alpha = (0.18f * glowIntensity).coerceAtMost(0.35f)),
        style = Stroke(width = strokeW * 2.1f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
    drawPath(
        path = path,
        color = theme.primaryColor.copy(alpha = (0.34f * glowIntensity).coerceAtMost(0.55f)),
        style = Stroke(width = strokeW * 1.45f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
    drawPath(
        path = path,
        color = theme.primaryColor,
        style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
    drawPath(
        path = path,
        color = theme.coreHighlight.copy(alpha = 0.42f),
        style = Stroke(width = strokeW * 0.36f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
}

private fun DrawScope.drawStartledChevronEye(
    center: Offset,
    width: Float,
    height: Float,
    isLeft: Boolean,
    glowIntensity: Float,
    theme: EyeTheme
) {
    val halfW = width * 0.42f
    val halfH = height * 0.36f
    val strokeW = (width * 0.22f).coerceAtLeast(14f)

    val path = Path().apply {
        if (isLeft) {
            moveTo(center.x - halfW, center.y - halfH)
            lineTo(center.x + halfW, center.y)
            lineTo(center.x - halfW, center.y + halfH)
        } else {
            moveTo(center.x + halfW, center.y - halfH)
            lineTo(center.x - halfW, center.y)
            lineTo(center.x + halfW, center.y + halfH)
        }
    }

    drawPath(
        path = path,
        color = theme.primaryColor.copy(alpha = (0.18f * glowIntensity).coerceAtMost(0.35f)),
        style = Stroke(width = strokeW * 2.1f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
    drawPath(
        path = path,
        color = theme.primaryColor,
        style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
    drawPath(
        path = path,
        color = theme.coreHighlight.copy(alpha = 0.42f),
        style = Stroke(width = strokeW * 0.34f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
}
