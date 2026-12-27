package com.visionmate.ui.screens

import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.RemoveRedEye
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.LifecycleOwner
import com.visionmate.R
import com.visionmate.model.AppLanguage
import com.visionmate.model.CaptureMode
import com.visionmate.model.VisionMateUiState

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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // Layer 1: Full-bleed CameraX PERFORMANCE SurfaceView preview or accessible permission card
        if (uiState.hasCameraPermission) {
            AndroidView(
                factory = { ctx ->
                    PreviewView(ctx).apply {
                        implementationMode = PreviewView.ImplementationMode.PERFORMANCE
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                        importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
                        onBindCamera(lifecycleOwner, this)
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("camera_preview_view"),
            )

            // Subtle dark vignette at top and bottom for guaranteed WCAG AAA button contrast
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color(0xCC080C12),
                            0.24f to Color(0x22080C12),
                            0.62f to Color(0x33080C12),
                            1.0f to Color(0xEE080C12),
                        ),
                    ),
            )
        } else {
            CameraPermissionPlaceholder(
                isHindi = isHindi,
                onRequestCameraPermission = onRequestCameraPermission,
                onPickPhoto = onPickPhoto,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 24.dp),
            )
        }

        // Layer 2: Top Tactile Toolbar (Torch, Language, Pick Photo, Settings)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Brand badge + offline indicator
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.tertiary),
                        )
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.semantics { heading() },
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Language toggle button (EN / हिन्दी)
                    Surface(
                        onClick = onToggleLanguage,
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.secondary),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("language_toggle_button")
                            .semantics {
                                contentDescription = if (isHindi) {
                                    "भाषा बदलें, वर्तमान में हिन्दी"
                                } else {
                                    "Switch language, currently English"
                                }
                            },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Translate,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = if (isHindi) "हिन्दी" else "EN",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }

                    // Torch button (when flash hardware exists)
                    if (uiState.hasCameraPermission && uiState.hasTorchUnit) {
                        IconButton(
                            onClick = onToggleTorch,
                            colors = IconButtonDefaults.iconButtonColors(
                                containerColor = if (uiState.isTorchEnabled) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)
                                },
                                contentColor = if (uiState.isTorchEnabled) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                            ),
                            modifier = Modifier
                                .size(48.dp)
                                .border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                .testTag("torch_toggle_button"),
                        ) {
                            Icon(
                                imageVector = if (uiState.isTorchEnabled) Icons.Filled.FlashOn else Icons.Filled.FlashOff,
                                contentDescription = stringResource(
                                    if (uiState.isTorchEnabled) R.string.action_torch_off else R.string.action_torch_on,
                                ),
                            )
                        }
                    }

                    // Photo Picker button (zero-permission gallery analysis)
                    IconButton(
                        onClick = onPickPhoto,
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape)
                            .testTag("pick_photo_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PhotoLibrary,
                            contentDescription = stringResource(R.string.action_pick_photo),
                        )
                    }

                    // Settings & Scene Pack Manager
                    IconButton(
                        onClick = onOpenSettings,
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape)
                            .testTag("open_settings_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Settings,
                            contentDescription = stringResource(R.string.action_settings),
                        )
                    }
                }
            }

            // Live quality warning / status banner
            AnimatedVisibility(
                visible = !uiState.statusBanner.isNullOrBlank(),
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (uiState.statusIsWarning) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    border = BorderStroke(
                        1.5.dp,
                        if (uiState.statusIsWarning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("status_banner")
                        .semantics { liveRegion = LiveRegionMode.Polite },
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.WarningAmber,
                                contentDescription = null,
                                tint = if (uiState.statusIsWarning) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                            )
                            Text(
                                text = uiState.statusBanner.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (uiState.statusIsWarning) {
                                    MaterialTheme.colorScheme.onErrorContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                            )
                        }
                        if (uiState.canOverrideQualityGate) {
                            OutlinedButton(
                                onClick = onOverrideQualityGate,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("analyze_anyway_button"),
                                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.error),
                            ) {
                                Text(
                                    text = if (isHindi) "फिर भी विश्लेषण करें" else "Analyze Anyway",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Layer 3: Center Visi Live Voice Orb (hands-free conversational trigger) OR Processing Ring
        if (!uiState.isProcessing && uiState.safetyNoticeAcknowledged) {
            VisiLiveOrb(
                voiceState = uiState.voiceState,
                isHindi = isHindi,
                isSpeaking = uiState.isSpeaking,
                onClick = onVisiOrbTapped,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(bottom = 120.dp),
            )
        }

        AnimatedVisibility(
            visible = uiState.isProcessing,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center),
        ) {
            SonarProcessingOverlay(
                message = uiState.processingMessage,
                isHindi = isHindi,
                onCancel = onStopAction,
            )
        }

        // Layer 4: Oversized High-Contrast Blind-First Action Dock
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 640.dp)
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Quick stop bar when speaking OR jump to last result chip
            if (uiState.isSpeaking || uiState.isProcessing) {
                Button(
                    onClick = onStopAction,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .testTag("stop_speech_button"),
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Filled.StopCircle,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = if (uiState.isProcessing && !uiState.isSpeaking) {
                            if (isHindi) "रद्द करें" else "Cancel"
                        } else {
                            if (isHindi) "रोकें" else stringResource(R.string.action_stop_speech)
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            } else if (uiState.latestResult != null) {
                Surface(
                    onClick = onOpenLastResult,
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("view_last_result_button"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = if (isHindi) "पिछला परिणाम खोलें" else "Open Last Result",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = if (uiState.latestResult.mode == CaptureMode.READ_TEXT) {
                                if (isHindi) "टेक्स्ट" else "Text"
                            } else {
                                if (isHindi) "दृश्य" else "Scene"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            // Primary Dual Tactile Action Dock: READ TEXT (Amber) + DESCRIBE SCENE (Cyan)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Button(
                    onClick = onCaptureReadText,
                    enabled = !uiState.isProcessing,
                    modifier = Modifier
                        .weight(1f)
                        .height(84.dp)
                        .testTag("read_text_button"),
                    shape = RoundedCornerShape(22.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DocumentScanner,
                            contentDescription = null,
                            modifier = Modifier.size(28.dp),
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (isHindi) "टेक्स्ट पढ़ें" else stringResource(R.string.mode_read_text),
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center,
                        )
                    }
                }

                Button(
                    onClick = onCaptureDescribeScene,
                    enabled = !uiState.isProcessing,
                    modifier = Modifier
                        .weight(1f)
                        .height(84.dp)
                        .testTag("describe_scene_button"),
                    shape = RoundedCornerShape(22.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary,
                    ),
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.RemoveRedEye,
                            contentDescription = null,
                            modifier = Modifier.size(28.dp),
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (isHindi) "दृश्य बताएँ" else stringResource(R.string.mode_describe_scene),
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }

            if (!uiState.isProcessing && uiState.safetyNoticeAcknowledged) {
                androidx.compose.material3.TextButton(onClick = onType, modifier = Modifier.fillMaxWidth()) {
                    Text(if (isHindi) "सवाल लिखें" else "Type a question")
                }
            }

            // Hardware Volume Key cue bar (shown accurately only when shortcut is enabled)
            Text(
                text = if (uiState.volumeShutterEnabled) {
                    if (isHindi) {
                        "वॉल्यूम अप: फ़ोटो लें • वॉल्यूम डाउन: आवाज़ बदलें"
                    } else {
                        stringResource(R.string.volume_keys_hint)
                    }
                } else {
                    if (isHindi) "वॉल्यूम बटन: आवाज़ बदलें" else "Volume buttons adjust speech volume"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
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
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline),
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
                text = if (isHindi) "कैमरा अनुमति आवश्यक है" else stringResource(R.string.camera_permission_title),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = if (isHindi) {
                    "विज़नमेट छपा टेक्स्ट पढ़ने और दृश्य बताने के लिए केवल आपके फ़ोन पर कैमरे का उपयोग करता है। कोई फोटो अपलोड नहीं होती।"
                } else {
                    stringResource(R.string.camera_permission_body)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Button(
                onClick = onRequestCameraPermission,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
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
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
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
                    text = if (isHindi) "गैलरी से फोटो चुनें" else "Pick Photo from Device",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
        }
    }
}

@Composable
private fun VisiLiveOrb(
    voiceState: com.visionmate.voice.VoiceUiState,
    isHindi: Boolean,
    isSpeaking: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isListening = voiceState.phase == com.visionmate.voice.VoicePhase.LISTENING ||
        voiceState.phase == com.visionmate.voice.VoicePhase.FOLLOW_UP_WINDOW
    val label = when {
        isSpeaking -> if (isHindi) "रोकें और बोलें" else "Tap to interrupt & speak"
        !voiceState.hasMicPermission -> if (isHindi) "बोलने के लिए माइक अनुमति दें" else "Tap to enable voice"
        voiceState.partialTranscript.isNotBlank() -> "“${voiceState.partialTranscript}”"
        isListening -> if (isHindi) "सुन रहा हूँ… कुछ भी पूछें" else "Listening… ask Visi anything"
        voiceState.statusHint.isNotBlank() -> voiceState.statusHint
        else -> if (isHindi) "Visi से बात करने के लिए टैप करें" else "Tap to talk to Visi"
    }

    val ringColor = when {
        isListening -> MaterialTheme.colorScheme.secondary
        isSpeaking -> MaterialTheme.colorScheme.primary
        !voiceState.hasMicPermission -> MaterialTheme.colorScheme.outline
        else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
    }

    Column(
        modifier = modifier.semantics(mergeDescendants = true) {
            contentDescription = label
        },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = if (isListening) {
                MaterialTheme.colorScheme.secondary.copy(alpha = 0.28f)
            } else {
                Color(0xB8080C12)
            },
            border = BorderStroke(3.dp, ringColor),
            modifier = Modifier
                .size(108.dp)
                .testTag("visi_live_orb"),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (voiceState.hasMicPermission) Icons.Filled.Mic else Icons.Filled.MicOff,
                    contentDescription = null,
                    tint = if (isListening) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(44.dp),
                )
            }
        }
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = Color(0xCC080C12),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun SonarProcessingOverlay(
    message: String,
    isHindi: Boolean,
    onCancel: () -> Unit,
) {
    val infiniteTransition = rememberInfiniteTransition(label = "sonar_pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulse_scale",
    )

    Card(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
        ),
        border = BorderStroke(2.dp, MaterialTheme.colorScheme.primary),
        modifier = Modifier
            .padding(horizontal = 32.dp)
            .testTag("processing_overlay")
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 28.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .scale(pulseScale)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .border(2.5.dp, MaterialTheme.colorScheme.primary, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                )
            }

            Text(
                text = message,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )

            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("cancel_processing_button"),
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.error),
            ) {
                Text(
                    text = if (isHindi) "रद्द करें" else "Cancel",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}
