package com.auraeyes.ui.debug

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.auraeyes.model.EyeTheme
import com.auraeyes.model.LabInteractionMode
import com.auraeyes.model.LabTargetMode
import com.auraeyes.model.PetSettings
import com.auraeyes.model.PetState
import com.auraeyes.model.VisionSignal
import com.auraeyes.vision.ModelDownloadState
import com.auraeyes.vision.ModelManager
import com.auraeyes.vision.ModelStatus
import com.auraeyes.vision.VisionDiagnostics

/**
 * Upgraded 2-tab Pet Settings & Lab Simulator Sheet.
 * Collapsed state stays a tiny low-opacity corner pill so 99% of the screen stays pure glowing eyes.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SimulatorDrawer(
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    currentState: PetState,
    settings: PetSettings,
    modelState: ModelDownloadState,
    diagnostics: VisionDiagnostics,
    visionSignal: VisionSignal,
    labInteractionMode: LabInteractionMode,
    labTargetMode: LabTargetMode,
    onUpdateSettings: (PetSettings) -> Unit,
    onDownloadModels: () -> Unit,
    onClearModels: () -> Unit,
    onRequestCameraPermission: () -> Unit,
    onSetLabInteractionMode: (LabInteractionMode) -> Unit,
    onSetLabTargetMode: (LabTargetMode) -> Unit,
    onTriggerState: (PetState) -> Unit,
    onTriggerLunge: () -> Unit,
    onWakeUp: () -> Unit,
    onSleep: () -> Unit,
    onUpdateVision: (VisionSignal) -> Unit,
    onResetVision: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Pet, 1 = Lab
    val accent = settings.theme.primaryColor

    Box(modifier = modifier, contentAlignment = Alignment.TopEnd) {
        AnimatedVisibility(
            visible = !expanded,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Row(
                modifier = Modifier
                    .padding(14.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0x9910141B))
                    .border(1.dp, Color(0x66293240), RoundedCornerShape(999.dp))
                    .clickable(onClick = onToggleExpanded)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = "Open settings and lab",
                    tint = accent.copy(alpha = 0.85f),
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "Lab",
                    color = Color(0xCCDCE4F0),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        AnimatedVisibility(
            visible = expanded,
            enter = slideInVertically { -it / 3 } + fadeIn(),
            exit = slideOutVertically { -it / 3 } + fadeOut()
        ) {
            Column(
                modifier = Modifier
                    .padding(12.dp)
                    .widthIn(max = 336.dp)
                    .heightIn(max = 600.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xF20D1117))
                    .border(1.dp, Color(0xFF252D3A), RoundedCornerShape(20.dp))
            ) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "AuraEyes",
                            color = Color(0xFFF2F5FA),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = currentState.name,
                            color = accent,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    IconButton(onClick = onToggleExpanded) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close sheet",
                            tint = Color(0xFF9AA5B7)
                        )
                    }
                }

                // 2-Tab Selector: Pet | Lab
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF151A23))
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    TabPill(
                        label = "Pet",
                        selected = selectedTab == 0,
                        accent = accent,
                        modifier = Modifier.weight(1f),
                        onClick = { selectedTab = 0 }
                    )
                    TabPill(
                        label = "Lab",
                        selected = selectedTab == 1,
                        accent = accent,
                        modifier = Modifier.weight(1f),
                        onClick = { selectedTab = 1 }
                    )
                }

                // Tab Body
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (selectedTab == 0) {
                        PetSettingsTab(
                            settings = settings,
                            modelState = modelState,
                            accent = accent,
                            onUpdateSettings = onUpdateSettings,
                            onDownloadModels = onDownloadModels,
                            onClearModels = onClearModels,
                            onRequestCameraPermission = onRequestCameraPermission
                        )
                    } else {
                        LabSimulatorTab(
                            currentState = currentState,
                            accent = accent,
                            diagnostics = diagnostics,
                            visionSignal = visionSignal,
                            labInteractionMode = labInteractionMode,
                            labTargetMode = labTargetMode,
                            onSetLabInteractionMode = onSetLabInteractionMode,
                            onSetLabTargetMode = onSetLabTargetMode,
                            onTriggerState = onTriggerState,
                            onTriggerLunge = onTriggerLunge,
                            onWakeUp = onWakeUp,
                            onSleep = onSleep,
                            onUpdateVision = onUpdateVision,
                            onResetVision = onResetVision
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                }
            }
        }
    }
}

@Composable
private fun TabPill(
    label: String,
    selected: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) accent.copy(alpha = 0.2f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) accent else Color(0xFF96A2B5),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun PetSettingsTab(
    settings: PetSettings,
    modelState: ModelDownloadState,
    accent: Color,
    onUpdateSettings: (PetSettings) -> Unit,
    onDownloadModels: () -> Unit,
    onClearModels: () -> Unit,
    onRequestCameraPermission: () -> Unit
) {
    ToggleRow(
        label = "Camera Tracking",
        checked = settings.cameraTrackingEnabled,
        accent = accent,
        onCheckedChange = { enabled ->
            onUpdateSettings(settings.copy(cameraTrackingEnabled = enabled))
            if (enabled) onRequestCameraPermission()
        }
    )

    // Eye Theme Swatches
    SectionLabel("Eye Theme")
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        EyeTheme.entries.forEach { theme ->
            val selected = theme == settings.theme
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(theme.primaryColor)
                    .border(
                        width = if (selected) 2.5.dp else 1.dp,
                        color = if (selected) Color.White else Color.Transparent,
                        shape = CircleShape
                    )
                    .clickable { onUpdateSettings(settings.copy(theme = theme)) }
            )
        }
    }

    // Sensitivity Sliders
    LabeledSlider(
        label = "Tracking Sensitivity",
        value = settings.trackingSensitivity,
        range = 0.2f..1.0f,
        accent = accent
    ) { onUpdateSettings(settings.copy(trackingSensitivity = it)) }

    LabeledSlider(
        label = "Flinch Sensitivity",
        value = settings.flinchSensitivity,
        range = 0.2f..1.0f,
        accent = accent
    ) { onUpdateSettings(settings.copy(flinchSensitivity = it)) }

    // Sleep Timeout Pills
    SectionLabel("Sleep Timeout")
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        val options = listOf(25 to "25s", 60 to "60s", 180 to "3m", 0 to "Off")
        options.forEach { (sec, label) ->
            val selected = settings.idleSleepTimeoutSec == sec
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (selected) accent else Color(0xFF19202B))
                    .clickable { onUpdateSettings(settings.copy(idleSleepTimeoutSec = sec)) }
                    .padding(vertical = 7.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    color = if (selected) Color.Black else Color(0xFFC8D2E2),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }

    ToggleRow(
        label = "Sound (PCM Synth)",
        checked = settings.soundEnabled,
        accent = accent,
        onCheckedChange = { onUpdateSettings(settings.copy(soundEnabled = it)) }
    )
    ToggleRow(
        label = "Haptics",
        checked = settings.hapticsEnabled,
        accent = accent,
        onCheckedChange = { onUpdateSettings(settings.copy(hapticsEnabled = it)) }
    )
    ToggleRow(
        label = "Desk-Buddy Sleep Clock",
        checked = settings.sleepClockEnabled,
        accent = accent,
        onCheckedChange = { onUpdateSettings(settings.copy(sleepClockEnabled = it)) }
    )
    ToggleRow(
        label = "Battery Saver Throttle",
        checked = settings.batterySaverAutoThrottle,
        accent = accent,
        onCheckedChange = { onUpdateSettings(settings.copy(batterySaverAutoThrottle = it)) }
    )
    ToggleRow(
        label = "Experimental GPU Delegate",
        checked = settings.useGpuDelegate,
        accent = accent,
        onCheckedChange = { onUpdateSettings(settings.copy(useGpuDelegate = it)) }
    )
    ToggleRow(
        label = "Glossy Highlight",
        checked = settings.showGlossyHighlight,
        accent = accent,
        onCheckedChange = { onUpdateSettings(settings.copy(showGlossyHighlight = it)) }
    )
    ToggleRow(
        label = "Show Live Telemetry Pill",
        checked = settings.showDebugOverlay,
        accent = accent,
        onCheckedChange = { onUpdateSettings(settings.copy(showDebugOverlay = it)) }
    )

    // Vision Models Status Card
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF141A24))
            .border(1.dp, Color(0xFF232C3B), RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Vision Models (Offline)",
                color = Color(0xFFE7EDF7),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = if (modelState.isBundled) "READY (Bundled)" else modelState.status.name,
                color = when (modelState.status) {
                    ModelStatus.READY -> Color(0xFF4DFFB8)
                    ModelStatus.DOWNLOADING -> accent
                    ModelStatus.ERROR -> Color(0xFFFF7878)
                    ModelStatus.MISSING -> Color(0xFF9AA6B8)
                },
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace
            )
        }
        Text(
            text = modelState.statusText,
            color = Color(0xFFA0ACC0),
            fontSize = 11.sp
        )
        if (modelState.faceModelBytes > 0L || modelState.handModelBytes > 0L) {
            Text(
                text = "Face: ${ModelManager.formatMb(modelState.faceModelBytes)}  •  Hand: ${ModelManager.formatMb(modelState.handModelBytes)}",
                color = Color(0xFF7D8A9F),
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace
            )
        }
        if (modelState.status == ModelStatus.DOWNLOADING) {
            LinearProgressIndicator(
                progress = { modelState.progress },
                color = accent,
                trackColor = Color(0xFF232B38),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(999.dp))
            )
        }
        modelState.lastError?.let { err ->
            Text(text = err, color = Color(0xFFFF8A8A), fontSize = 10.sp)
        }
        if (modelState.isBundled) {
            Text(
                text = "Built into APK — works 100% offline",
                color = Color(0xFF7D8A9F),
                fontSize = 10.sp
            )
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(accent.copy(alpha = 0.16f))
                        .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                        .clickable(enabled = modelState.status != ModelStatus.DOWNLOADING, onClick = onDownloadModels)
                        .padding(vertical = 7.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Download, null, tint = accent, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.size(4.dp))
                    Text(
                        text = if (modelState.allReady) "Verify" else "Download / Retry",
                        color = accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF1D2430))
                        .clickable(onClick = onClearModels)
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.DeleteOutline, null, tint = Color(0xFFB3BDCE), modifier = Modifier.size(14.dp))
                    Spacer(Modifier.size(4.dp))
                    Text("Clear", color = Color(0xFFB3BDCE), fontSize = 11.sp)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LabSimulatorTab(
    currentState: PetState,
    accent: Color,
    diagnostics: VisionDiagnostics,
    visionSignal: VisionSignal,
    labInteractionMode: LabInteractionMode,
    labTargetMode: LabTargetMode,
    onSetLabInteractionMode: (LabInteractionMode) -> Unit,
    onSetLabTargetMode: (LabTargetMode) -> Unit,
    onTriggerState: (PetState) -> Unit,
    onTriggerLunge: () -> Unit,
    onWakeUp: () -> Unit,
    onSleep: () -> Unit,
    onUpdateVision: (VisionSignal) -> Unit,
    onResetVision: () -> Unit
) {
    // Drag mode selector
    SectionLabel("Canvas Drag Mode")
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        TabPill(
            label = "Pet Touch",
            selected = labInteractionMode == LabInteractionMode.PET_TOUCH,
            accent = accent,
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF151B25)),
            onClick = { onSetLabInteractionMode(LabInteractionMode.PET_TOUCH) }
        )
        TabPill(
            label = "Simulate Track",
            selected = labInteractionMode == LabInteractionMode.SIMULATE_TRACKING,
            accent = accent,
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF151B25)),
            onClick = { onSetLabInteractionMode(LabInteractionMode.SIMULATE_TRACKING) }
        )
    }

    if (labInteractionMode == LabInteractionMode.SIMULATE_TRACKING) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TabPill(
                label = "Face Target",
                selected = labTargetMode == LabTargetMode.FACE,
                accent = accent,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF151B25)),
                onClick = { onSetLabTargetMode(LabTargetMode.FACE) }
            )
            TabPill(
                label = "Hand Target",
                selected = labTargetMode == LabTargetMode.HAND,
                accent = accent,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF151B25)),
                onClick = { onSetLabTargetMode(LabTargetMode.HAND) }
            )
        }
    }

    // Quick Reflex & State Buttons
    SectionLabel("Quick Triggers")
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        LabActionChip("Wake Up", accent, false, onWakeUp)
        LabActionChip("Sleep", accent, currentState == PetState.SLEEPING, onSleep)
        LabActionChip("Lunge", accent, currentState == PetState.FLINCH, onTriggerLunge)
        LabActionChip("Dizzy", accent, currentState == PetState.DIZZY) {
            onTriggerState(PetState.DIZZY)
        }
        LabActionChip("Peekaboo Dark", accent, visionSignal.isLensCovered) {
            onUpdateVision(
                visionSignal.copy(
                    isLensCovered = !visionSignal.isLensCovered,
                    ambientBrightness = if (!visionSignal.isLensCovered) 0.03f else 0.7f
                )
            )
        }
        LabActionChip("Low Light", accent, visionSignal.isLowLight) {
            onUpdateVision(
                visionSignal.copy(
                    isLowLight = !visionSignal.isLowLight,
                    ambientBrightness = if (!visionSignal.isLowLight) 0.11f else 0.7f
                )
            )
        }
        LabActionChip("Happy", accent, currentState == PetState.HAPPY) {
            onTriggerState(PetState.HAPPY)
        }
        LabActionChip("Wink", accent, currentState == PetState.WINK) {
            onTriggerState(PetState.WINK)
        }
        LabActionChip("Boop", accent, currentState == PetState.BOOPED) {
            onTriggerState(PetState.BOOPED)
        }
    }

    // Closeness & Mock Sensor Sliders
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        SectionLabel("Closeness & Signal")
        Text(
            text = "Reset",
            color = accent,
            fontSize = 11.sp,
            modifier = Modifier.clickable(onClick = onResetVision)
        )
    }

    LabeledSlider(
        label = "Face Closeness",
        value = visionSignal.faceScale,
        range = 0f..1f,
        accent = accent
    ) { onUpdateVision(visionSignal.copy(faceDetected = it > 0.05f, faceScale = it)) }

    LabeledSlider(
        label = "Hand Closeness",
        value = visionSignal.handScale,
        range = 0f..1f,
        accent = accent
    ) { onUpdateVision(visionSignal.copy(handDetected = it > 0.05f, handScale = it)) }

    LabeledSlider(
        label = "Ambient Light",
        value = visionSignal.ambientBrightness,
        range = 0f..1f,
        accent = accent
    ) {
        onUpdateVision(
            visionSignal.copy(
                ambientBrightness = it,
                isLowLight = it < 0.18f
            )
        )
    }

    // Live Telemetry Block
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF0A0E14))
            .border(1.dp, Color(0xFF1F2734), RoundedCornerShape(10.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(
            text = "LIVE TELEMETRY",
            color = accent,
            fontSize = 9.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold
        )
        TelemetryLine("State", currentState.name)
        TelemetryLine("Camera", if (diagnostics.cameraActive) "ACTIVE" else "INACTIVE")
        TelemetryLine("Analysis FPS", String.format("%.1f", diagnostics.analysisFps))
        TelemetryLine("Brightness", String.format("%.2f", diagnostics.brightness))
        TelemetryLine(
            "Face",
            if (diagnostics.faceDetected) {
                String.format("(%.2f, %.2f)", diagnostics.faceCoords.first, diagnostics.faceCoords.second)
            } else {
                "none"
            }
        )
        TelemetryLine(
            "Hand",
            if (diagnostics.handDetected) {
                String.format(
                    "(%.2f, %.2f) s=%.2f g=%.2f",
                    diagnostics.handCoords.first,
                    diagnostics.handCoords.second,
                    diagnostics.handScale,
                    diagnostics.handGrowthRate
                )
            } else {
                "none"
            }
        )
        TelemetryLine("Delegate", diagnostics.delegateInUse)
        TelemetryLine("Thermal / Bat", "${diagnostics.thermalLevel} / ${diagnostics.batteryPct}%")
        diagnostics.lastError?.let { err ->
            Text(
                text = "Err: $err",
                color = Color(0xFFFF8A8A),
                fontSize = 9.sp,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

@Composable
private fun LabActionChip(
    label: String,
    accent: Color,
    active: Boolean,
    onClick: () -> Unit
) {
    Text(
        text = label,
        color = if (active) Color.Black else Color(0xFFD6DCE6),
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (active) accent else Color(0xFF1A202B))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    )
}

@Composable
private fun TelemetryLine(key: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = key,
            color = Color(0xFF7B879B),
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace
        )
        Text(
            text = value,
            color = Color(0xFFDDE5F2),
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        color = Color(0xFF8C97AB),
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold,
        fontFamily = FontFamily.Monospace
    )
}

@Composable
private fun ToggleRow(
    label: String,
    checked: Boolean,
    accent: Color,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, color = Color(0xFFD6DCE6), fontSize = 12.sp)
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.Black,
                checkedTrackColor = accent,
                uncheckedTrackColor = Color(0xFF202632)
            )
        )
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    accent: Color,
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = label, color = Color(0xFF9AA4B4), fontSize = 11.sp)
            Text(text = String.format("%.2f", value), color = Color(0xFFD6DCE6), fontSize = 11.sp)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = Color(0xFF202632)
            )
        )
    }
}
