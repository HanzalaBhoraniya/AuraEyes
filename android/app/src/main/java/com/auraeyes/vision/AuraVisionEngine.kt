package com.auraeyes.vision

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.util.Size
import android.view.Surface
import android.view.WindowManager
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.auraeyes.model.VisionSensorProvider
import com.auraeyes.model.VisionSignal
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facedetector.FaceDetector
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.max

/**
 * Headless front-camera CameraX + MediaPipe Tasks Vision engine.
 *
 * - Runs completely on-device with zero network streaming.
 * - Uses synchronous detect() on a single serialized ExecutorService to avoid races.
 * - Adapts FPS automatically for sleep mode, battery saver, and thermal pressure.
 * - Gracefully handles missing front cameras (e.g., emulators) and denied permissions.
 */
class AuraVisionEngine(
    context: Context,
    private val modelManager: ModelManager,
    private val displayRotationProvider: () -> Int = { Surface.ROTATION_0 }
) : VisionSensorProvider {

    private val appContext = context.applicationContext
    private val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
    private val windowManager = appContext.getSystemService(Context.WINDOW_SERVICE) as? WindowManager

    private val _signals = MutableStateFlow(VisionSignal())
    override val signals: StateFlow<VisionSignal> = _signals.asStateFlow()

    private val _diagnostics = MutableStateFlow(VisionDiagnostics())
    val diagnostics: StateFlow<VisionDiagnostics> = _diagnostics.asStateFlow()

    private val luminanceAnalyzer = LuminanceAnalyzer()
    private val smoother = SignalSmoother()

    private val detectorLock = Any()
    private var faceDetector: FaceDetector? = null
    private var handLandmarker: HandLandmarker? = null
    private var activeDelegateLabel = "CPU"
    private var loadedWithGpu = false

    private val analyzerExecutor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "AuraVisionAnalyzer").apply { isDaemon = true }
    }

    private var cameraProvider: ProcessCameraProvider? = null
    private var boundLifecycleOwner: LifecycleOwner? = null
    private var isBound = false
    private var isShutdown = false

    // Runtime tuning updated from PetScreen / DataStore
    @Volatile var trackingSensitivity: Float = 0.6f
    @Volatile var isSleepingMode: Boolean = false
    @Volatile var batterySaverAutoThrottle: Boolean = true
    @Volatile private var wantGpuDelegate: Boolean = false

    // Frame rate & telemetry tracking (only mutated on analyzerExecutor)
    private var lastFrameMs = 0L
    private var lastDiagEmitMs = 0L
    private var lastBatteryReadMs = 0L
    private var cachedBatteryPct = 100
    private var fpsFrameCounter = 0
    private var fpsWindowStartMs = 0L
    private var measuredFps = 0f
    private var alternateTick = false
    private var lastFaceDetected = false
    private var lastFaceX = 0f
    private var lastFaceY = 0f
    private var lastFaceScale = 0f
    private var lastHandDetected = false
    private var lastHandX = 0f
    private var lastHandY = 0f
    private var lastHandScale = 0f

    @Volatile private var thermalStatusCode = 0
    private var thermalListener: Any? = null

    // Reusable rotation matrix to minimize allocations
    private val rotateMatrix = Matrix()

    init {
        registerThermalListener()
    }

    fun hasCameraPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun setGpuDelegatePreference(useGpu: Boolean) {
        if (useGpu == wantGpuDelegate) return
        wantGpuDelegate = useGpu
        analyzerExecutor.execute {
            if (!isShutdown && modelManager.areModelsReady()) {
                initializeDetectorsLockedSafe(forceRecreate = true)
            }
        }
    }

    /**
     * Ensures MediaPipe detectors are initialized from bundled APK assets or cached MappedByteBuffers.
     * Safe to call repeatedly.
     */
    fun prepareDetectors() {
        analyzerExecutor.execute {
            if (!isShutdown && modelManager.areModelsReady()) {
                initializeDetectorsLockedSafe(forceRecreate = false)
            }
        }
    }

    /**
     * Binds headless front-camera ImageAnalysis to the given LifecycleOwner.
     * Never throws if no front camera exists or permission is missing.
     */
    fun bind(lifecycleOwner: LifecycleOwner) {
        if (isShutdown) return
        boundLifecycleOwner = lifecycleOwner

        if (!hasCameraPermission()) {
            updateDiagnosticsError("Camera permission not granted", cameraActive = false)
            return
        }

        prepareDetectors()

        val providerFuture = ProcessCameraProvider.getInstance(appContext)
        providerFuture.addListener({
            if (isShutdown || boundLifecycleOwner !== lifecycleOwner) return@addListener
            try {
                val provider = providerFuture.get()
                cameraProvider = provider

                if (!provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)) {
                    updateDiagnosticsError("No front camera detected (touch/Lab active)", cameraActive = false)
                    return@addListener
                }

                val resolutionSelector = ResolutionSelector.Builder()
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            Size(320, 240),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                        )
                    )
                    .build()

                val analysis = ImageAnalysis.Builder()
                    .setResolutionSelector(resolutionSelector)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()

                analysis.setAnalyzer(analyzerExecutor) { imageProxy ->
                    processImageProxy(imageProxy)
                }

                provider.unbindAll()
                provider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_FRONT_CAMERA,
                    analysis
                )
                isBound = true
                luminanceAnalyzer.reset()
                smoother.reset()
                _diagnostics.value = _diagnostics.value.copy(
                    cameraActive = true,
                    delegateInUse = activeDelegateLabel,
                    lastError = null
                )
            } catch (e: Exception) {
                isBound = false
                updateDiagnosticsError(
                    "Camera bind failed: ${e.message ?: e.javaClass.simpleName}",
                    cameraActive = false
                )
            }
        }, ContextCompat.getMainExecutor(appContext))
    }

    fun unbind() {
        isBound = false
        boundLifecycleOwner = null
        try {
            cameraProvider?.unbindAll()
        } catch (_: Exception) {
            // Safe teardown
        }
        _diagnostics.value = _diagnostics.value.copy(
            cameraActive = false,
            analysisFps = 0f
        )
    }

    override fun stop() {
        unbind()
    }

    fun shutdown() {
        isShutdown = true
        unbind()
        unregisterThermalListener()

        analyzerExecutor.execute {
            synchronized(detectorLock) {
                closeDetectorsLocked()
            }
        }
        analyzerExecutor.shutdown()
        try {
            analyzerExecutor.awaitTermination(800L, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    private fun processImageProxy(imageProxy: ImageProxy) {
        val nowMs = SystemClock.elapsedRealtime()
        try {
            if (isShutdown) return

            // Periodic battery percentage read (every 15 s)
            if (nowMs - lastBatteryReadMs > 15_000L || lastBatteryReadMs == 0L) {
                lastBatteryReadMs = nowMs
                cachedBatteryPct = readBatteryPercentage()
            }

            // Adaptive FPS / thermal / battery throttling
            val isThrottled = isUnderPressure()
            val targetFps = when {
                isSleepingMode && isThrottled -> 3f
                isSleepingMode -> 5f
                isThrottled -> 8f
                else -> 18f
            }
            val minIntervalMs = (1000f / targetFps).toLong()
            val dtMs = if (lastFrameMs == 0L) minIntervalMs else (nowMs - lastFrameMs)
            if (dtMs < minIntervalMs) {
                return
            }
            lastFrameMs = nowMs

            // Update measured analysis FPS
            if (fpsWindowStartMs == 0L) fpsWindowStartMs = nowMs
            fpsFrameCounter++
            val elapsedWindow = nowMs - fpsWindowStartMs
            if (elapsedWindow >= 1000L) {
                measuredFps = fpsFrameCounter * 1000f / elapsedWindow.toFloat()
                fpsFrameCounter = 0
                fpsWindowStartMs = nowMs
            }

            // 1. Fast allocation-free luminance check directly from Y-plane
            val lumResult = luminanceAnalyzer.analyze(imageProxy, dtMs)

            // 2. Skip expensive MediaPipe inference while lens is completely covered
            var rawFaceDetected = false
            var rawFaceX = lastFaceX
            var rawFaceY = lastFaceY
            var rawFaceScale = lastFaceScale
            var rawHandDetected = false
            var rawHandX = lastHandX
            var rawHandY = lastHandY
            var rawHandScale = lastHandScale

            if (!lumResult.isLensCovered && modelManager.areModelsReady()) {
                synchronized(detectorLock) {
                    if (faceDetector == null || handLandmarker == null) {
                        initializeDetectorsLocked(forceRecreate = false)
                    }
                    val fDet = faceDetector
                    val hDet = handLandmarker

                    if (fDet != null || hDet != null) {
                        val rotated = extractUprightBitmap(imageProxy)
                        if (rotated != null) {
                            val mpImage = BitmapImageBuilder(rotated).build()
                            val displayRotation = currentDisplayRotation()
                            val imageRotation = imageProxy.imageInfo.rotationDegrees

                            // Alternate face/hand ticks when under thermal/battery pressure to stay cool
                            val runFace = fDet != null && (!isThrottled || !alternateTick)
                            val runHand = hDet != null && (!isThrottled || alternateTick)
                            alternateTick = !alternateTick

                            if (runFace && fDet != null) {
                                val faceResult = fDet.detect(mpImage)
                                val bestFace = faceResult.detections().maxByOrNull { det ->
                                    val b = det.boundingBox()
                                    b.width() * b.height()
                                }
                                if (bestFace != null) {
                                    val box = bestFace.boundingBox()
                                    val cx = (box.centerX() / rotated.width.toFloat()).coerceIn(0f, 1f)
                                    val cy = (box.centerY() / rotated.height.toFloat()).coerceIn(0f, 1f)
                                    val (rx, ry) = CoordinateMapper.mapToRoom(
                                        normX = cx,
                                        normY = cy,
                                        imageRotationDegrees = imageRotation,
                                        displayRotation = displayRotation,
                                        alreadyRotated = true,
                                        mirrorHorizontal = true
                                    )
                                    val relSize = (
                                        max(box.width().toFloat(), box.height().toFloat()) /
                                            max(1, rotated.height).toFloat()
                                        ).coerceIn(0f, 1f)
                                    rawFaceDetected = true
                                    rawFaceX = rx
                                    rawFaceY = ry
                                    rawFaceScale = relSize
                                }
                            } else if (isThrottled) {
                                rawFaceDetected = lastFaceDetected
                            }

                            if (runHand && hDet != null) {
                                val handResult = hDet.detect(mpImage)
                                val landmarks = handResult.landmarks().firstOrNull()
                                if (!landmarks.isNullOrEmpty() && landmarks.size >= 18) {
                                    // Palm center from wrist (0) + MCP joints (5, 9, 13, 17)
                                    val palmIndices = intArrayOf(0, 5, 9, 13, 17)
                                    var sumX = 0f
                                    var sumY = 0f
                                    for (idx in palmIndices) {
                                        sumX += landmarks[idx].x()
                                        sumY += landmarks[idx].y()
                                    }
                                    val avgX = sumX / palmIndices.size
                                    val avgY = sumY / palmIndices.size

                                    var minX = 1f
                                    var maxX = 0f
                                    var minY = 1f
                                    var maxY = 0f
                                    for (lm in landmarks) {
                                        if (lm.x() < minX) minX = lm.x()
                                        if (lm.x() > maxX) maxX = lm.x()
                                        if (lm.y() < minY) minY = lm.y()
                                        if (lm.y() > maxY) maxY = lm.y()
                                    }
                                    val scale = max(maxX - minX, maxY - minY).coerceIn(0f, 1f)

                                    val (rx, ry) = CoordinateMapper.mapToRoom(
                                        normX = avgX,
                                        normY = avgY,
                                        imageRotationDegrees = imageRotation,
                                        displayRotation = displayRotation,
                                        alreadyRotated = true,
                                        mirrorHorizontal = true
                                    )
                                    rawHandDetected = true
                                    rawHandX = rx
                                    rawHandY = ry
                                    rawHandScale = scale
                                }
                            } else if (isThrottled) {
                                rawHandDetected = lastHandDetected
                            }
                        }
                    }
                }
            }

            lastFaceDetected = rawFaceDetected
            lastFaceX = rawFaceX
            lastFaceY = rawFaceY
            lastFaceScale = rawFaceScale
            lastHandDetected = rawHandDetected
            lastHandX = rawHandX
            lastHandY = rawHandY
            lastHandScale = rawHandScale

            // 3. Apply EMA smoothing, deadband, grace timer, growth velocity, & wave dizzy detection
            val smoothed = smoother.update(
                timestampMs = nowMs,
                rawFaceDetected = rawFaceDetected,
                rawFaceX = rawFaceX,
                rawFaceY = rawFaceY,
                rawFaceScale = rawFaceScale,
                rawHandDetected = rawHandDetected,
                rawHandX = rawHandX,
                rawHandY = rawHandY,
                rawHandScale = rawHandScale,
                ambientBrightness = lumResult.brightness,
                isLensCovered = lumResult.isLensCovered,
                isLowLight = lumResult.isLowLight,
                trackingSensitivity = trackingSensitivity
            )
            _signals.value = smoothed

            // Emit telemetry at ~6 Hz so UI stays lightweight
            if (nowMs - lastDiagEmitMs > 160L) {
                lastDiagEmitMs = nowMs
                _diagnostics.value = VisionDiagnostics(
                    cameraActive = isBound,
                    analysisFps = measuredFps,
                    brightness = smoothed.ambientBrightness,
                    faceDetected = smoothed.faceDetected,
                    faceCoords = smoothed.faceX to smoothed.faceY,
                    handDetected = smoothed.handDetected,
                    handCoords = smoothed.handX to smoothed.handY,
                    handScale = smoothed.handScale,
                    handGrowthRate = smoothed.handGrowthRate,
                    delegateInUse = activeDelegateLabel,
                    thermalLevel = thermalLabel(thermalStatusCode),
                    batteryPct = cachedBatteryPct,
                    lastError = _diagnostics.value.lastError
                )
            }
        } catch (e: Exception) {
            updateDiagnosticsError(e.message ?: e.javaClass.simpleName, cameraActive = isBound)
        } finally {
            imageProxy.close()
        }
    }

    private fun extractUprightBitmap(imageProxy: ImageProxy): Bitmap? {
        return try {
            val baseBitmap = imageProxy.toBitmap()
            val rotation = imageProxy.imageInfo.rotationDegrees
            if (rotation == 0) {
                baseBitmap
            } else {
                rotateMatrix.reset()
                rotateMatrix.postRotate(rotation.toFloat())
                val rotated = Bitmap.createBitmap(
                    baseBitmap,
                    0,
                    0,
                    baseBitmap.width,
                    baseBitmap.height,
                    rotateMatrix,
                    false
                )
                if (rotated !== baseBitmap) {
                    baseBitmap.recycle()
                }
                rotated
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun initializeDetectorsLockedSafe(forceRecreate: Boolean) {
        synchronized(detectorLock) {
            initializeDetectorsLocked(forceRecreate)
        }
    }

    private fun initializeDetectorsLocked(forceRecreate: Boolean) {
        if (!forceRecreate && faceDetector != null && handLandmarker != null && loadedWithGpu == wantGpuDelegate) {
            return
        }
        closeDetectorsLocked()

        val tryGpu = wantGpuDelegate
        if (tryGpu) {
            val gpuOk = tryCreateDetectorsWithDelegate(Delegate.GPU)
            if (gpuOk) {
                activeDelegateLabel = "GPU"
                loadedWithGpu = true
                _diagnostics.value = _diagnostics.value.copy(
                    delegateInUse = "GPU",
                    lastError = null
                )
                return
            }
        }

        // Default or automatic fallback to CPU delegate
        val cpuOk = tryCreateDetectorsWithDelegate(Delegate.CPU)
        activeDelegateLabel = "CPU"
        loadedWithGpu = false
        if (!cpuOk) {
            updateDiagnosticsError("Failed to initialize MediaPipe models", cameraActive = isBound)
        } else {
            val note = if (tryGpu) "GPU unavailable — fell back to CPU" else null
            _diagnostics.value = _diagnostics.value.copy(
                delegateInUse = "CPU",
                lastError = note
            )
        }
    }

    private fun tryCreateDetectorsWithDelegate(delegate: Delegate): Boolean {
        return try {
            val faceBaseBuilder = BaseOptions.builder().setDelegate(delegate)
            if (modelManager.isFaceModelBundled()) {
                faceBaseBuilder.setModelAssetPath(ModelManager.FACE_MODEL_FILE)
            } else {
                faceBaseBuilder.setModelAssetBuffer(modelManager.loadFaceModelBuffer())
            }
            val faceBase = faceBaseBuilder.build()
            val faceOpts = FaceDetector.FaceDetectorOptions.builder()
                .setBaseOptions(faceBase)
                .setRunningMode(RunningMode.IMAGE)
                .setMinDetectionConfidence(0.5f)
                .build()
            faceDetector = FaceDetector.createFromOptions(appContext, faceOpts)

            val handBaseBuilder = BaseOptions.builder().setDelegate(delegate)
            if (modelManager.isHandModelBundled()) {
                handBaseBuilder.setModelAssetPath(ModelManager.HAND_MODEL_FILE)
            } else {
                handBaseBuilder.setModelAssetBuffer(modelManager.loadHandModelBuffer())
            }
            val handBase = handBaseBuilder.build()
            val handOpts = HandLandmarker.HandLandmarkerOptions.builder()
                .setBaseOptions(handBase)
                .setRunningMode(RunningMode.IMAGE)
                .setNumHands(1)
                .setMinHandDetectionConfidence(0.5f)
                .setMinHandPresenceConfidence(0.5f)
                .setMinTrackingConfidence(0.5f)
                .build()
            handLandmarker = HandLandmarker.createFromOptions(appContext, handOpts)
            true
        } catch (e: Exception) {
            closeDetectorsLocked()
            _diagnostics.value = _diagnostics.value.copy(
                lastError = "${delegate.name} init failed: ${e.message ?: e.javaClass.simpleName}"
            )
            false
        }
    }

    private fun closeDetectorsLocked() {
        try {
            faceDetector?.close()
        } catch (_: Exception) {
        }
        faceDetector = null

        try {
            handLandmarker?.close()
        } catch (_: Exception) {
        }
        handLandmarker = null
    }

    private fun isUnderPressure(): Boolean {
        val hot = thermalStatusCode >= 2 // THERMAL_STATUS_MODERATE or higher
        val lowBattery = batterySaverAutoThrottle && cachedBatteryPct <= 20
        val osPowerSave = batterySaverAutoThrottle && (powerManager?.isPowerSaveMode == true)
        return hot || lowBattery || osPowerSave
    }

    private fun readBatteryPercentage(): Int {
        return try {
            val intent = appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            if (level >= 0 && scale > 0) ((level * 100) / scale).coerceIn(0, 100) else 100
        } catch (_: Exception) {
            100
        }
    }

    @Suppress("DEPRECATION")
    private fun currentDisplayRotation(): Int {
        return try {
            displayRotationProvider()
        } catch (_: Exception) {
            try {
                windowManager?.defaultDisplay?.rotation ?: Surface.ROTATION_0
            } catch (_: Exception) {
                Surface.ROTATION_0
            }
        }
    }

    private fun registerThermalListener() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val pm = powerManager ?: return
            try {
                thermalStatusCode = pm.currentThermalStatus
                val listener = PowerManager.OnThermalStatusChangedListener { status ->
                    thermalStatusCode = status
                }
                pm.addThermalStatusListener(ContextCompat.getMainExecutor(appContext), listener)
                thermalListener = listener
            } catch (_: Exception) {
                // Ignore unsupported OEM thermal services
            }
        }
    }

    private fun unregisterThermalListener() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val listener = thermalListener as? PowerManager.OnThermalStatusChangedListener ?: return
            try {
                powerManager?.removeThermalStatusListener(listener)
            } catch (_: Exception) {
            }
            thermalListener = null
        }
    }

    private fun thermalLabel(status: Int): String = when (status) {
        0 -> "NONE"
        1 -> "LIGHT"
        2 -> "MODERATE"
        3 -> "SEVERE"
        4 -> "CRITICAL"
        else -> "HIGH"
    }

    private fun updateDiagnosticsError(message: String, cameraActive: Boolean) {
        _diagnostics.value = _diagnostics.value.copy(
            cameraActive = cameraActive,
            lastError = message
        )
    }
}
