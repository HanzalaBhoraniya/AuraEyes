package com.auraeyes.vision

/**
 * Live diagnostic telemetry emitted by AuraVisionEngine for the Lab tab
 * and optional unobtrusive top-left telemetry pill.
 */
data class VisionDiagnostics(
    val cameraActive: Boolean = false,
    val analysisFps: Float = 0f,
    val brightness: Float = 1f,
    val faceDetected: Boolean = false,
    val faceCoords: Pair<Float, Float> = 0f to 0f,
    val handDetected: Boolean = false,
    val handCoords: Pair<Float, Float> = 0f to 0f,
    val handScale: Float = 0f,
    val handGrowthRate: Float = 0f,
    val delegateInUse: String = "CPU",
    val thermalLevel: String = "NONE",
    val batteryPct: Int = 100,
    val lastError: String? = null
)
