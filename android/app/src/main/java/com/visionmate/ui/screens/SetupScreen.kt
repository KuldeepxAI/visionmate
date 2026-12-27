package com.visionmate.ui.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.visionmate.R
import com.visionmate.model.AppLanguage
import com.visionmate.model.ModelPackManifest
import com.visionmate.model.PackInstallSource
import com.visionmate.model.PackInstallState
import com.visionmate.model.VisionMateUiState
import com.visionmate.tts.SpeechTextFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupScreen(
    uiState: VisionMateUiState,
    onBack: () -> Unit,
    onSelectLanguage: (AppLanguage) -> Unit,
    onToggleAutoSpeak: (Boolean) -> Unit,
    onToggleSonar: (Boolean) -> Unit,
    onToggleVolumeShutter: (Boolean) -> Unit,
    onToggleFollowUp: (Boolean) -> Unit = {},
    onToggleAutoListen: (Boolean) -> Unit = {},
    onReadSafetyAloud: () -> Unit,
    onStartOrResumeDownload: () -> Unit,
    onPauseDownload: () -> Unit,
    onPickSideloadWeights: () -> Unit,
    onPickSideloadProjector: () -> Unit,
    onImportSideloadPack: () -> Unit,
    onRemovePack: () -> Unit,
) {
    BackHandler { onBack() }

    val isHindi = uiState.selectedLanguage == AppLanguage.HINDI
    val context = LocalContext.current

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("setup_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                title = {
                    Text(
                        text = if (isHindi) "सेटिंग्स" else "Settings",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.semantics { heading() },
                    )
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // 1. Language & Offline Voice Status
            SectionCard(
                title = if (isHindi) "भाषा और ऑफ़लाइन आवाज़" else "Language & Offline Voices",
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AppLanguage.entries.forEach { lang ->
                        val selected = lang == uiState.selectedLanguage
                        if (selected) {
                            Button(
                                onClick = { onSelectLanguage(lang) },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(54.dp)
                                    .testTag("setup_lang_${lang.code}"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                ),
                            ) {
                                Text(lang.nativeLabel, style = MaterialTheme.typography.titleMedium)
                            }
                        } else {
                            OutlinedButton(
                                onClick = { onSelectLanguage(lang) },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(54.dp)
                                    .testTag("setup_lang_${lang.code}"),
                                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Text(
                                    lang.nativeLabel,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(4.dp))

                VoiceStatusRow(
                    label = "English (en-IN)",
                    available = uiState.voiceAvailability.englishAvailable,
                )
                VoiceStatusRow(
                    label = "हिन्दी (hi-IN)",
                    available = uiState.voiceAvailability.hindiAvailable,
                )

                if (!uiState.voiceAvailability.englishAvailable || !uiState.voiceAvailability.hindiAvailable) {
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent("com.android.settings.TTS_SETTINGS"))
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("open_tts_settings_button"),
                        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.secondary),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.RecordVoiceOver,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (isHindi) "Android TTS वॉइस सेटिंग्स खोलें" else "Open Android TTS Voice Settings",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                }
            }

            // 2. Audio & TalkBack Accessibility Preferences
            SectionCard(
                title = if (isHindi) "ऑडियो और एक्सेसिबिलिटी" else "Audio & Accessibility",
            ) {
                ToggleRow(
                    title = if (isHindi) "परिणाम अपने आप बोलें" else "Auto-speak captured results",
                    subtitle = if (isHindi) {
                        "TalkBack के साथ सुरक्षित ऑडियो फ़ोकस (टच या वॉल्यूम डाउन से तुरंत रुकता है)"
                    } else {
                        "TalkBack-safe transient audio focus; stops instantly with Stop button or new tap"
                    },
                    checked = uiState.autoSpeakResults,
                    onCheckedChange = onToggleAutoSpeak,
                    testTag = "toggle_auto_speak",
                )
                ToggleRow(
                    title = if (isHindi) "सोनार और हैप्टिक पल्स" else "Sonar & haptic progress cues",
                    subtitle = if (isHindi) {
                        "फ़ोटो लेते समय संकेत। आवाज़ चालू होने पर देर लगे तो एक छोटा संदेश।"
                    } else {
                        "Shutter and progress pulses. With automatic speech, Visi gives one short update on slower photos."
                    },
                    checked = uiState.sonarFeedbackEnabled,
                    onCheckedChange = onToggleSonar,
                    testTag = "toggle_sonar_feedback",
                )
                ToggleRow(
                    title = if (isHindi) "ऐप खुलते ही बोलकर सुनें (Visi Live)" else "Auto-listen on launch (Visi Live)",
                    subtitle = if (isHindi) {
                        "बिना स्क्रीन छुए सीधे 'मेरे सामने क्या है' या 'टेक्स्ट पढ़ो' बोलकर बात करें"
                    } else {
                        "Start hands-free listening automatically when VisionMate opens"
                    },
                    checked = uiState.autoStart,
                    onCheckedChange = onToggleAutoListen,
                    testTag = "toggle_auto_listen",
                )
                ToggleRow(
                    title = if (isHindi) "जवाब के बाद फिर सुनें" else "Listen after a voice answer",
                    subtitle = if (isHindi) "TalkBack में हर बार बोलने का बटन दबाएँ।" else "During a voice session. With TalkBack, press Talk for each turn.",
                    checked = uiState.voiceState.autoListenEnabled,
                    onCheckedChange = onToggleFollowUp,
                    testTag = "toggle_follow_up",
                )
                ToggleRow(
                    title = if (isHindi) "वॉल्यूम अप से फ़ोटो कैप्चर" else "Volume Up shutter shortcut",
                    subtitle = if (isHindi) {
                        "कैमरा स्क्रीन पर केवल हल्का प्रेस कैप्चर करता है; वॉल्यूम डाउन आवाज़ बदलने के लिए मुक्त रहता है"
                    } else {
                        "Short press captures only when camera is idle; Volume Down stays free for speech volume"
                    },
                    checked = uiState.volumeShutterEnabled,
                    onCheckedChange = onToggleVolumeShutter,
                    testTag = "toggle_volume_shutter",
                )
                Text(
                    text = if (uiState.isTalkBackActive) {
                        if (isHindi) "TalkBack सक्रिय: आवाज़ TalkBack से आती है।"
                        else "TalkBack active: UI labels and auto-results stay with TalkBack; Listen requests a TalkBack announcement."
                    } else {
                        if (isHindi) "हार्डवेयर कुंजी: वॉल्यूम अप (छोटा प्रेस) = कैप्चर, वॉल्यूम डाउन = आवाज़ नियंत्रण।"
                        else "Hardware keys: short-press Volume Up = Capture (idle camera); Volume Down adjusts volume."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // 3. Optional Offline AI Brain (VisionPsy2-850M Scene Pack)
            SectionCard(
                title = if (isHindi) "ऑफ़लाइन AI ब्रेन (VisionPsy2-850M)" else "Offline AI Brain (VisionPsy2-850M)",
            ) {
                Text(
                    text = if (isHindi) {
                        "टेक्स्ट पढ़ना बिना डाउनलोड के तुरंत ऑफ़लाइन काम करता है। इंसानों जैसे प्राकृतिक दृश्य विवरण और फ़ोटो पर सवाल पूछने के लिए नीचे से एक बार ~578 MB ऑफ़लाइन AI पैक डाउनलोड या साइडलोड करें।"
                    } else {
                        "Read Text works immediately offline with no download. Download or sideload the ~578 MB VisionPsy2-850M AI brain once for natural spoken descriptions and follow-up questions on your photos."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                uiState.deviceCompatibility?.let { compat ->
                    val tint = when {
                        compat.tier == com.visionmate.model.CompatibilityTier.READER_ONLY -> MaterialTheme.colorScheme.error
                        compat.tier == com.visionmate.model.CompatibilityTier.TIGHT_FIT || !compat.hasEnoughStorageForPack ->
                            MaterialTheme.colorScheme.secondary
                        else -> MaterialTheme.colorScheme.tertiary
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, tint),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = if (isHindi) compat.summaryHi else compat.summaryEn,
                            style = MaterialTheme.typography.bodySmall,
                            color = tint,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }

                PackStatusPanel(
                    packState = uiState.packState,
                    isHindi = isHindi,
                    canDownload = uiState.deviceCompatibility?.canDownloadVlm ?: true,
                    onStartOrResumeDownload = onStartOrResumeDownload,
                    onPauseDownload = onPauseDownload,
                    onRemovePack = onRemovePack,
                )

                // Local GGUF Sideloading via zero-permission Android SAF
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = if (isHindi) "लोकल .gguf फ़ाइलें साइडलोड करें (ऑफ़लाइन)" else "Sideload Local .gguf Files (Zero-Data / NGO)",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = onPickSideloadWeights,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("sideload_pick_weights_button"),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = uiState.selectedSideloadWeightsName ?: "Model .gguf",
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                )
                            }
                            OutlinedButton(
                                onClick = onPickSideloadProjector,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("sideload_pick_projector_button"),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = uiState.selectedSideloadProjectorName ?: "mmproj .gguf",
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                )
                            }
                        }

                        val canImport = uiState.selectedSideloadWeightsName != null &&
                            uiState.selectedSideloadProjectorName != null &&
                            uiState.packState !is PackInstallState.Downloading &&
                            uiState.packState !is PackInstallState.Verifying

                        Button(
                            onClick = onImportSideloadPack,
                            enabled = canImport,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("sideload_verify_install_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondary,
                                contentColor = MaterialTheme.colorScheme.onSecondary,
                            ),
                        ) {
                            Text(
                                text = if (isHindi) "सत्यापित करें और इंस्टॉल करें" else "Verify GGUF & Install Locally",
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }

            // 4. Safety Disclosure & Open-Source / Privacy Notices
            SectionCard(
                title = if (isHindi) "सुरक्षा, गोपनीयता और लाइसेंस" else "Safety, Privacy & Model Notices",
            ) {
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.HealthAndSafety,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = SpeechTextFormatter.safetyNotice(uiState.selectedLanguage),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                OutlinedButton(
                    onClick = onReadSafetyAloud,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("setup_read_safety_button"),
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (isHindi) "सुरक्षा सूचना सुनें" else "Read Safety Notice Aloud",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                    )
                    Text(
                        text = "Privacy: 100% on-device photo and text processing — no photos or recognized text leave your phone. " +
                            "Bundled Google ML Kit SDKs may collect standard diagnostic and performance metrics per Google ML Kit terms.\n\n" +
                            "Notices: VisionMate v2 (Apache 2.0) • Modular OcrEngine / SceneEngine interfaces • Optional VisionPsy2-850M GGUF pack (Apache 2.0).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 640.dp),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() },
            )
            content()
        }
    }
}

@Composable
private fun VoiceStatusRow(
    label: String,
    available: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = if (available) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                contentDescription = null,
                tint = if (available) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = if (available) "Offline voice ready" else "Voice pack missing",
                style = MaterialTheme.typography.labelMedium,
                color = if (available) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .testTag(testTag),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
        )
    }
}

@Composable
private fun PackStatusPanel(
    packState: PackInstallState,
    isHindi: Boolean,
    canDownload: Boolean = true,
    onStartOrResumeDownload: () -> Unit,
    onPauseDownload: () -> Unit,
    onRemovePack: () -> Unit,
) {
    when (packState) {
        is PackInstallState.NotInstalled -> {
            Button(
                onClick = onStartOrResumeDownload,
                enabled = canDownload,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("pack_download_button"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                Icon(Icons.Filled.Download, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (isHindi) {
                        "ऑफ़लाइन AI ब्रेन डाउनलोड करें (~578 MB)"
                    } else {
                        "Download Offline AI Brain (~578 MB)"
                    },
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }

        is PackInstallState.Downloading -> {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Downloading ${packState.currentFileName} (${formatMb(packState.bytesDownloaded)} / ${formatMb(packState.totalBytes)})",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                LinearProgressIndicator(
                    progress = { packState.progressFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp),
                )
                OutlinedButton(
                    onClick = onPauseDownload,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("pack_pause_button"),
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.error),
                ) {
                    Icon(Icons.Filled.Pause, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (isHindi) "डाउनलोड रोकें" else "Pause Download",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }

        is PackInstallState.Verifying -> {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = packState.stepMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.secondary,
                )
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }

        is PackInstallState.SmokeTesting -> {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Running GGUF transactional smoke test…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.secondary,
                )
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }

        is PackInstallState.Active -> {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.tertiaryContainer,
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.tertiary),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                        )
                        Text(
                            text = "${packState.displayName} • Active",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                    }
                    Text(
                        text = "Weights: ${packState.weightsFileName}\nProjector: ${packState.projectorFileName}\n" +
                            "Size: ${formatMb(packState.totalInstalledBytes)} • Source: ${if (packState.source == PackInstallSource.LOCAL_SIDELOAD) "Local Sideload" else "Resumable Download"}\n" +
                            "SHA-256: ${packState.weightsSha256.take(16)}…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                    OutlinedButton(
                        onClick = onRemovePack,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("pack_remove_button"),
                        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.error),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (isHindi) "पैक हटाएँ" else "Remove Installed Pack",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }

        is PackInstallState.Error -> {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = packState.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                Button(
                    onClick = onStartOrResumeDownload,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("pack_resume_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                ) {
                    Text(
                        text = if (packState.canResume) {
                            if (isHindi) "डाउनलोड जारी रखें" else "Resume Download"
                        } else {
                            if (isHindi) "पुनः प्रयास करें" else "Retry Download"
                        },
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

private fun formatMb(bytes: Long): String {
    val mb = bytes.toDouble() / (1024.0 * 1024.0)
    return String.format(Locale.US, "%.1f MB", mb)
}
