package com.auraeyes.ui

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import android.view.Surface
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.auraeyes.audio.PetAudioEngine
import com.auraeyes.data.PetSettingsStore
import com.auraeyes.engine.EyePhysics
import com.auraeyes.engine.PetBrain
import com.auraeyes.haptics.PetHaptics
import com.auraeyes.model.EyeTargetPose
import com.auraeyes.model.LabInteractionMode
import com.auraeyes.model.LabTargetMode
import com.auraeyes.model.PetSettings
import com.auraeyes.model.PetState
import com.auraeyes.model.VisionSensorProvider
import com.auraeyes.model.VisionSignal
import com.auraeyes.ui.debug.SimulatorDrawer
import com.auraeyes.ui.eyes.EyeRenderer
import com.auraeyes.vision.AuraVisionEngine
import com.auraeyes.vision.ModelManager
import com.auraeyes.vision.ModelStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun PetScreen(
    externalSensorProvider: VisionSensorProvider? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val settingsStore = remember(context) { PetSettingsStore(context.applicationContext) }
    val modelManager = remember(context) { ModelManager(context.applicationContext) }
    val visionEngine = remember(context, modelManager) {
        AuraVisionEngine(
            context = context.applicationContext,
            modelManager = modelManager,
            displayRotationProvider = {
                val activity = context as? Activity
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && activity != null) {
                    activity.display?.rotation ?: Surface.ROTATION_0
                } else {
                    Surface.ROTATION_0
                }
            }
        )
    }

    val persistedSettings by settingsStore.settingsFlow.collectAsState(initial = PetSettings())
    val modelState by modelManager.state.collectAsState()
    val diagnostics by visionEngine.diagnostics.collectAsState()

    val audio = remember { PetAudioEngine() }
    val haptics = remember(context) { PetHaptics(context) }
    val brain = remember {
        PetBrain(
            onSound = { audio.play(it) },
            onHaptic = { haptics.trigger(it) }
        )
    }
    val physics = remember { EyePhysics(EyeTargetPose()) }

    var settings by remember { mutableStateOf(PetSettings()) }
    LaunchedEffect(persistedSettings) {
        settings = persistedSettings
    }

    fun updateSettings(next: PetSettings) {
        settings = next
        scope.launch { settingsStore.save(next) }
    }

    var visionSignal by remember { mutableStateOf(VisionSignal()) }
    var drawerExpanded by remember { mutableStateOf(false) }
    var labInteractionMode by remember { mutableStateOf(LabInteractionMode.PET_TOUCH) }
    var labTargetMode by remember { mutableStateOf(LabTargetMode.FACE) }
    var petState by remember { mutableStateOf(PetState.SLEEPING) }
    var hasAwakened by remember { mutableStateOf(false) }
    var canvasSize by remember { mutableStateOf(IntSize(1080, 1920)) }
    var touchOnlyChosen by remember { mutableStateOf(false) }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        if (granted) {
            if (modelManager.areModelsReady()) {
                if (settings.cameraTrackingEnabled) {
                    visionEngine.bind(lifecycleOwner)
                }
            } else {
                scope.launch {
                    val ok = modelManager.ensureModelsDownloaded()
                    if (ok && settings.cameraTrackingEnabled) {
                        visionEngine.bind(lifecycleOwner)
                    }
                }
            }
        }
    }

    var renderState by remember {
        mutableStateOf(
            physics.update(
                EyeTargetPose(leftHeightScale = 0.14f, rightHeightScale = 0.14f),
                0.016f,
                true
            )
        )
    }

    // Apply settings to audio, haptics, brain, and vision engine
    LaunchedEffect(settings) {
        audio.enabled = settings.soundEnabled
        haptics.enabled = settings.hapticsEnabled
        brain.updateSettings(
            idleSleepTimeoutSec = settings.idleSleepTimeoutSec,
            flinchSensitivity = settings.flinchSensitivity
        )
        visionEngine.trackingSensitivity = settings.trackingSensitivity
        visionEngine.batterySaverAutoThrottle = settings.batterySaverAutoThrottle
        visionEngine.setGpuDelegatePreference(settings.useGpuDelegate)
    }

    // Adaptive sleep throttling signal to CameraX engine
    LaunchedEffect(petState) {
        visionEngine.isSleepingMode =
            petState == PetState.SLEEPING || petState == PetState.LOW_LIGHT_SLEEPY
    }

    // Bind/unbind camera strictly on ON_START / ON_STOP and release on dispose
    DisposableEffect(lifecycleOwner, settings.cameraTrackingEnabled, hasCameraPermission, modelState.allReady) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    if (settings.cameraTrackingEnabled && hasCameraPermission) {
                        visionEngine.bind(lifecycleOwner)
                    }
                }
                Lifecycle.Event.ON_STOP -> {
                    visionEngine.unbind()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            if (settings.cameraTrackingEnabled && hasCameraPermission) {
                visionEngine.bind(lifecycleOwner)
            } else {
                visionEngine.unbind()
            }
        }

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            modelManager.cancel()
            visionEngine.shutdown()
        }
    }

    // Forward live CameraX / MediaPipe signals (or injected test provider) into PetBrain
    val activeProvider = externalSensorProvider ?: visionEngine
    LaunchedEffect(activeProvider, settings.cameraTrackingEnabled) {
        if (!settings.cameraTrackingEnabled && externalSensorProvider == null) return@LaunchedEffect
        activeProvider.signals.collect { signal ->
            visionSignal = signal
            brain.onVisionSignal(signal)
        }
    }

    // Desk-buddy sleep clock minute ticker (ultra-dim OLED burn-in-safe drifting HH:mm)
    var clockText by remember { mutableStateOf("00:00") }
    var minuteCounter by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        val formatter = DateTimeFormatter.ofPattern("HH:mm")
        while (isActive) {
            val now = LocalTime.now()
            clockText = now.format(formatter)
            minuteCounter = now.minute
            delay(15_000L)
        }
    }

    // 60 FPS frame loop
    LaunchedEffect(Unit) {
        var lastFrameNanos = withFrameNanos { it }
        while (isActive) {
            val now = withFrameNanos { it }
            val dt = ((now - lastFrameNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
            lastFrameNanos = now

            val snapshot = brain.step(dt)
            petState = snapshot.state
            hasAwakened = snapshot.hasAwakened
            renderState = physics.update(
                target = snapshot.targetPose,
                rawDt = dt,
                isSleeping = snapshot.state == PetState.SLEEPING
            )
        }
    }

    val pulse = rememberInfiniteTransition(label = "wakePulse")
    val captionAlpha by pulse.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.72f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "wakeAlpha"
    )

    fun toNormalized(x: Float, y: Float): Pair<Float, Float> {
        val nx = ((x / canvasSize.width.coerceAtLeast(1)) - 0.5f) * 2f
        val ny = ((y / canvasSize.height.coerceAtLeast(1)) - 0.5f) * 2f
        return nx.coerceIn(-1f, 1f) to ny.coerceIn(-1f, 1f)
    }

    val showOnboarding = !touchOnlyChosen &&
        (!settings.onboardingCompleted ||
            modelState.status == ModelStatus.DOWNLOADING ||
            (settings.cameraTrackingEnabled && !hasCameraPermission && !modelState.allReady))

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged { canvasSize = it }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { offset ->
                        audio.unlock()
                        val (nx, ny) = toNormalized(offset.x, offset.y)
                        brain.onTap(nx, ny)
                    },
                    onDoubleTap = {
                        audio.unlock()
                        brain.onDoubleTap()
                    }
                )
            }
            .pointerInput(labInteractionMode, labTargetMode) {
                detectDragGestures(
                    onDragStart = { offset ->
                        audio.unlock()
                        val (nx, ny) = toNormalized(offset.x, offset.y)
                        if (labInteractionMode == LabInteractionMode.PET_TOUCH) {
                            brain.onTouchDown(nx, ny)
                        } else {
                            val next = if (labTargetMode == LabTargetMode.FACE) {
                                visionSignal.copy(faceDetected = true, faceX = nx, faceY = ny, faceScale = visionSignal.faceScale.coerceAtLeast(0.35f))
                            } else {
                                visionSignal.copy(handDetected = true, handX = nx, handY = ny, handScale = visionSignal.handScale.coerceAtLeast(0.32f))
                            }
                            visionSignal = next
                            brain.onVisionSignal(next)
                        }
                    },
                    onDrag = { change, _ ->
                        val (nx, ny) = toNormalized(change.position.x, change.position.y)
                        if (labInteractionMode == LabInteractionMode.PET_TOUCH) {
                            brain.onTouchMove(nx, ny)
                        } else {
                            val next = if (labTargetMode == LabTargetMode.FACE) {
                                visionSignal.copy(faceDetected = true, faceX = nx, faceY = ny)
                            } else {
                                visionSignal.copy(handDetected = true, handX = nx, handY = ny)
                            }
                            visionSignal = next
                            brain.onVisionSignal(next)
                        }
                    },
                    onDragEnd = { brain.onTouchUp() },
                    onDragCancel = { brain.onTouchUp() }
                )
            }
    ) {
        EyeRenderer(
            pose = renderState,
            theme = settings.theme,
            petState = petState,
            showGlossyHighlight = settings.showGlossyHighlight
        )

        // Ultra-dim OLED burn-in-safe Desk-Buddy Sleep Clock
        AnimatedVisibility(
            visible = petState == PetState.SLEEPING && settings.sleepClockEnabled,
            enter = fadeIn(tween(900)),
            exit = fadeOut(tween(350)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 86.dp)
                .offset {
                    val driftX = (sin(minuteCounter * 0.45) * 18.0).roundToInt()
                    val driftY = (sin(minuteCounter * 0.27) * 8.0).roundToInt()
                    IntOffset(driftX, driftY)
                }
        ) {
            Text(
                text = clockText,
                color = Color(0xFF2D3540),
                fontSize = 26.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Normal,
                letterSpacing = 2.sp
            )
        }

        // Subtle "Tap to wake" caption when onboarding is dismissed and pet is sleeping
        AnimatedVisibility(
            visible = !hasAwakened && !showOnboarding,
            enter = fadeIn(),
            exit = fadeOut(animationSpec = tween(420)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 44.dp)
        ) {
            Text(
                text = "Tap to wake",
                color = settings.theme.primaryColor,
                fontSize = 15.sp,
                fontWeight = FontWeight.Normal,
                letterSpacing = 1.4.sp,
                modifier = Modifier.alpha(captionAlpha)
            )
        }

        // Minimal translucent OLED first-launch onboarding card
        AnimatedVisibility(
            visible = showOnboarding,
            enter = fadeIn(tween(500)),
            exit = fadeOut(tween(350)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 20.dp, vertical = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 380.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xD90E1218))
                    .border(1.dp, Color(0xFF242D3B), RoundedCornerShape(20.dp))
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "AuraEyes uses your selfie camera 100% locally on-device. No video is ever recorded or sent anywhere.",
                    color = Color(0xFFD5DDEA),
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    textAlign = TextAlign.Center
                )
                if (modelState.status == ModelStatus.DOWNLOADING) {
                    LinearProgressIndicator(
                        progress = { modelState.progress },
                        color = settings.theme.primaryColor,
                        trackColor = Color(0xFF1F2734),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(999.dp))
                    )
                    Text(
                        text = modelState.statusText,
                        color = Color(0xFF9AA6B8),
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
                Button(
                    onClick = {
                        audio.unlock()
                        brain.wakeUp()
                        updateSettings(settings.copy(cameraTrackingEnabled = true, onboardingCompleted = true))
                        if (!hasCameraPermission) {
                            permissionLauncher.launch(Manifest.permission.CAMERA)
                        } else if (modelManager.areModelsReady()) {
                            visionEngine.bind(lifecycleOwner)
                        } else {
                            scope.launch {
                                val ok = modelManager.ensureModelsDownloaded()
                                if (ok) visionEngine.bind(lifecycleOwner)
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = settings.theme.primaryColor,
                        contentColor = Color.Black
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Wake Up & Enable Camera",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                TextButton(
                    onClick = {
                        audio.unlock()
                        touchOnlyChosen = true
                        updateSettings(settings.copy(cameraTrackingEnabled = false, onboardingCompleted = true))
                        brain.wakeUp()
                    }
                ) {
                    Text(
                        text = "Continue in Touch-Only Mode",
                        color = Color(0xFF97A4B8),
                        fontSize = 12.sp
                    )
                }
            }
        }

        // Tiny optional top-left floating telemetry pill
        AnimatedVisibility(
            visible = settings.showDebugOverlay,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0x990D1117))
                    .border(1.dp, Color(0x55293342), RoundedCornerShape(999.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val fh = buildString {
                    append(if (diagnostics.faceDetected || visionSignal.faceDetected) "F" else "-")
                    append("/")
                    append(if (diagnostics.handDetected || visionSignal.handDetected) "H" else "-")
                }
                Text(
                    text = "${petState.name} • ${String.format("%.0f", diagnostics.analysisFps)}fps • L:${String.format("%.2f", visionSignal.ambientBrightness)} • $fh",
                    color = Color(0xCCE0E8F5),
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        }

        // Collapsible corner Pet Settings & Lab Sheet
        SimulatorDrawer(
            expanded = drawerExpanded,
            onToggleExpanded = {
                audio.unlock()
                drawerExpanded = !drawerExpanded
            },
            currentState = petState,
            settings = settings,
            modelState = modelState,
            diagnostics = diagnostics,
            visionSignal = visionSignal,
            labInteractionMode = labInteractionMode,
            labTargetMode = labTargetMode,
            onUpdateSettings = { updateSettings(it) },
            onDownloadModels = {
                scope.launch {
                    val ok = modelManager.ensureModelsDownloaded()
                    if (ok && settings.cameraTrackingEnabled && hasCameraPermission) {
                        visionEngine.bind(lifecycleOwner)
                    }
                }
            },
            onClearModels = { modelManager.deleteModels() },
            onRequestCameraPermission = {
                if (!hasCameraPermission) {
                    permissionLauncher.launch(Manifest.permission.CAMERA)
                } else if (modelManager.areModelsReady()) {
                    visionEngine.bind(lifecycleOwner)
                } else {
                    scope.launch {
                        val ok = modelManager.ensureModelsDownloaded()
                        if (ok) visionEngine.bind(lifecycleOwner)
                    }
                }
            },
            onSetLabInteractionMode = { labInteractionMode = it },
            onSetLabTargetMode = { labTargetMode = it },
            onTriggerState = { state ->
                audio.unlock()
                brain.triggerManualState(state)
            },
            onTriggerLunge = {
                audio.unlock()
                brain.triggerLungeReflex()
            },
            onWakeUp = {
                audio.unlock()
                brain.wakeUp()
            },
            onSleep = {
                audio.unlock()
                brain.putToSleep()
            },
            onUpdateVision = { next ->
                audio.unlock()
                visionSignal = next
                brain.onVisionSignal(next)
            },
            onResetVision = {
                val empty = VisionSignal()
                visionSignal = empty
                brain.onVisionSignal(empty)
            },
            modifier = Modifier.align(Alignment.TopEnd)
        )
    }
}
