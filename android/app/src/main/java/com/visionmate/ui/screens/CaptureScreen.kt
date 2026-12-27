package com.visionmate.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.visionmate.R
import com.visionmate.model.*
import com.visionmate.voice.VoicePhase
import com.visionmate.voice.VoiceUiState
import androidx.camera.view.PreviewView
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.LifecycleOwner

@Composable
fun CaptureScreen(
    uiState: VisionMateUiState,
    lifecycleOwner: LifecycleOwner,
    onBindCamera: (LifecycleOwner, PreviewView) -> Unit,
    onRequestCameraPermission: () -> Unit,
    onCaptureReadText: () -> Unit,
    onCaptureDescribeScene: () -> Unit,
    onPickPhoto: () -> Unit,
    onToggleTorch: () -> Unit,
    onToggleLanguage: () -> Unit,
    onOpenSettings: () -> Unit,
    onStopAction: () -> Unit,
    onOpenLastResult: () -> Unit,
    onOverrideQualityGate: () -> Unit,
    onType: () -> Unit = {},
    onVisiOrbTapped: () -> Unit = {},
) {
    val isHindi = uiState.selectedLanguage == AppLanguage.HINDI

    val c = MaterialTheme.colorScheme
    val busy = uiState.isProcessing
    val tapReady = uiState.tapShutterEnabled && uiState.safetyNoticeAcknowledged &&
        uiState.currentScreen == VisionScreen.CAPTURE && uiState.hasCameraPermission &&
        !busy && !uiState.isSpeaking && !uiState.canOverrideQualityGate &&
        uiState.voiceState.phase in setOf(VoicePhase.IDLE, VoicePhase.PAUSED)
    val read = uiState.activeMode == CaptureMode.READ_TEXT
    val modeLabel = if (read) {
        if (isHindi) "टेक्स्ट पढ़ें" else "Read text"
    } else if (isHindi) "दृश्य बताएँ" else "Describe scene"
    val landscapeScroll = rememberScrollState()
    BoxWithConstraints(Modifier.fillMaxSize().background(c.background).safeDrawingPadding()) {
        val height = maxHeight
        val wide = maxWidth >= 600.dp && maxWidth > height
        val compact = height < 560.dp
        val preview: @Composable (Modifier) -> Unit = { area ->
            Column(area) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 10.dp, end = 12.dp).heightIn(min = 62.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.size(54.dp))
                    Text(
                        "VisionMate", style = MaterialTheme.typography.titleLarge,
                        color = c.onBackground, modifier = Modifier.weight(1f).semantics { heading() },
                    )
                    TextButton(
                        onClick = onToggleLanguage, contentPadding = PaddingValues(6.dp),
                        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            .testTag("language_toggle_button").semantics {
                                contentDescription = if (isHindi) "भाषा बदलें, अभी हिन्दी" else "Switch language, currently English"
                            },
                    ) {
                        Icon(Icons.Default.Translate, null, tint = c.secondary)
                        Spacer(Modifier.width(5.dp))
                        Text(if (isHindi) "हिन्दी" else "EN", color = c.onSurface)
                    }
                    IconButton(onOpenSettings, Modifier.size(48.dp).testTag("open_settings_button")) {
                        Icon(Icons.Default.Settings, stringResource(R.string.action_settings), tint = c.onSurface)
                    }
                }
                if (uiState.hasCameraPermission) {
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        AndroidView(
                            factory = { ctx ->
                                PreviewView(ctx).apply {
                                    implementationMode = PreviewView.ImplementationMode.PERFORMANCE
                                    scaleType = PreviewView.ScaleType.FILL_CENTER
                                    importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
                                    onBindCamera(lifecycleOwner, this)
                                }
                            },
                            modifier = Modifier.fillMaxSize().testTag("camera_preview_view"),
                        )
                        FinderMarks(Modifier.fillMaxSize().padding(22.dp))
                        if (tapReady) {
                            Box(Modifier.matchParentSize().testTag("tap_shutter")
                                .semantics { contentDescription = if (isHindi) "कैमरा, $modeLabel" else "Camera, $modeLabel" }
                                .clickable(
                                    role = Role.Button,
                                    onClickLabel = if (isHindi) "फ़ोटो लें" else "Take photo",
                                    onClick = if (read) onCaptureReadText else onCaptureDescribeScene,
                                ))
                        }
                    }
                } else {
                    CameraPermissionPlaceholder(
                        isHindi, onRequestCameraPermission, onPickPhoto,
                        Modifier.weight(1f).align(Alignment.CenterHorizontally).wrapContentHeight()
                            .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    )
                }
            }
        }
        val dock: @Composable (Modifier) -> Unit = { area ->
            Column(
                area.verticalScroll(landscapeScroll).padding(horizontal = 18.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (busy) {
                    Column(Modifier.fillMaxWidth().testTag("processing_overlay")
                        .semantics { liveRegion = LiveRegionMode.Polite }) {
                        LinearProgressIndicator(Modifier.fillMaxWidth(), color = c.secondary)
                        Text(
                            uiState.processingMessage, style = MaterialTheme.typography.titleLarge,
                            color = c.onSurface, modifier = Modifier.padding(vertical = 16.dp),
                        )
                    }
                    ActionKey(
                        if (isHindi) "रद्द करें" else "Cancel", Icons.Default.StopCircle,
                        "cancel_processing_button", onStopAction, Modifier.fillMaxWidth(), true,
                    )
                } else {
                    if (uiState.isSpeaking) {
                        ActionKey(
                            if (isHindi) "रोकें" else stringResource(R.string.action_stop_speech),
                            Icons.Default.StopCircle, "stop_speech_button", onStopAction, Modifier.fillMaxWidth(), true,
                        )
                    }
                    if (!uiState.statusBanner.isNullOrBlank()) {
                        Text(
                            uiState.statusBanner.orEmpty(),
                            color = if (uiState.statusIsWarning) c.error else c.onSurface,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.fillMaxWidth().testTag("status_banner")
                                .semantics { liveRegion = LiveRegionMode.Polite },
                        )
                        if (uiState.canOverrideQualityGate) {
                            ActionKey(
                                if (isHindi) "फिर भी विश्लेषण करें" else "Analyze anyway",
                                Icons.Default.WarningAmber, "analyze_anyway_button", onOverrideQualityGate, Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    if (uiState.safetyNoticeAcknowledged) {
                        VoiceControl(uiState.voiceState, isHindi, uiState.isSpeaking, onVisiOrbTapped, onType, "visi_live_orb")
                    }
                    if (uiState.hasCameraPermission) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            ActionKey(
                                if (isHindi) "टेक्स्ट पढ़ें" else stringResource(R.string.mode_read_text),
                                Icons.Default.DocumentScanner, "read_text_button", onCaptureReadText, Modifier.weight(1f),
                            )
                            ActionKey(
                                if (isHindi) "दृश्य बताएँ" else "Describe",
                                Icons.Default.Visibility, "describe_scene_button", onCaptureDescribeScene, Modifier.weight(1f),
                            )
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onPickPhoto, Modifier.weight(1f).heightIn(min = 48.dp).testTag("pick_photo_button")) {
                                Icon(Icons.Default.PhotoLibrary, null, tint = c.onSurfaceVariant)
                                Spacer(Modifier.width(8.dp))
                                Text(if (isHindi) "फ़ोटो चुनें" else "Open photo", color = c.onSurface)
                            }
                            if (uiState.hasTorchUnit) {
                                TextButton(
                                    onToggleTorch, Modifier.weight(1f).heightIn(min = 48.dp).testTag("torch_toggle_button"),
                                ) {
                                    Icon(
                                        if (uiState.isTorchEnabled) Icons.Default.FlashOn else Icons.Default.FlashOff,
                                        null, tint = if (uiState.isTorchEnabled) c.primary else c.onSurfaceVariant,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        if (uiState.isTorchEnabled) {
                                            if (isHindi) "टॉर्च बंद करें" else "Torch off"
                                        } else if (isHindi) "टॉर्च जलाएँ" else "Torch on",
                                        color = c.onSurface,
                                    )
                                }
                            }
                        }
                    }
                    if (uiState.latestResult != null && !uiState.isSpeaking) {
                        ActionKey(if (isHindi) "पिछला परिणाम" else "Last result", Icons.Default.History,
                            "view_last_result_button", onOpenLastResult, Modifier.fillMaxWidth())
                    }
                    VoiceHint(uiState.voiceState)
                    if (uiState.hasCameraPermission && !compact) {
                        val hint = when {
                            tapReady && uiState.volumeShutterEnabled -> if (isHindi) "कैमरे पर टैप करें या वॉल्यूम अप दबाएँ · $modeLabel" else "Tap the camera or press Volume Up · $modeLabel"
                            tapReady -> if (isHindi) "कैमरे पर टैप करें · $modeLabel" else "Tap the camera · $modeLabel"
                            uiState.volumeShutterEnabled -> if (isHindi) "फ़ोटो के लिए वॉल्यूम अप दबाएँ" else "Press Volume Up to take a photo"
                            else -> if (isHindi) "वॉल्यूम बटन से आवाज़ बदलें" else "Volume buttons adjust speech volume"
                        }
                        Text(
                            hint,
                            style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant,
                            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
        if (wide) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                preview(Modifier.weight(1f).fillMaxHeight())
                dock(Modifier.widthIn(max = 420.dp).fillMaxWidth(.45f))
            }
        } else {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                preview(Modifier.weight(1f).fillMaxWidth())
                dock(Modifier.widthIn(max = 620.dp).fillMaxWidth().heightIn(max = height * .57f))
            }
        }
    }
}

@Composable
private fun FinderMarks(modifier: Modifier) {
    Canvas(modifier) {
        val arm = minOf(26.dp.toPx(), size.minDimension / 5)
        for (x in listOf(0f, size.width)) for (y in listOf(0f, size.height)) {
            val tip = Offset(x, y)
            for (end in listOf(Offset(if (x == 0f) arm else x-arm, y), Offset(x, if (y == 0f) arm else y-arm))) {
                drawLine(Color.Black.copy(.55f), tip, end, 4.dp.toPx(), StrokeCap.Round)
                drawLine(Color.White, tip, end, 2.dp.toPx(), StrokeCap.Round)
            }
        }
    }
}

@Composable
private fun CameraPermissionPlaceholder(
    isHindi: Boolean,
    onRequestCameraPermission: () -> Unit,
    onPickPhoto: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.widthIn(max = 500.dp),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.CameraAlt,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(48.dp),
            )
            Text(
                text = if (isHindi) "कैमरा या फ़ोटो चुनें" else "Camera or photo?",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = if (isHindi) {
                    "विज़नमेट छपा टेक्स्ट पढ़ने और दृश्य बताने के लिए केवल आपके फ़ोन पर कैमरे का उपयोग करता है। कोई फोटो अपलोड नहीं होती।"
                } else {
                    "Use the camera or choose a saved photo. VisionMate processes both on your phone."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Button(
                onClick = onRequestCameraPermission,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .testTag("grant_camera_permission_button"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                Text(
                    text = if (isHindi) "कैमरा अनुमति दें" else stringResource(R.string.camera_permission_grant),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            OutlinedButton(
                onClick = onPickPhoto,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .testTag("permission_pick_photo_button"),
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.secondary),
            ) {
                Icon(
                    imageVector = Icons.Filled.PhotoLibrary,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (isHindi) "गैलरी से फोटो चुनें" else "Choose a photo",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
        }
    }
}
