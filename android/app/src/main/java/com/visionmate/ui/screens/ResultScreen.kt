package com.visionmate.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.visionmate.R
import com.visionmate.model.AppLanguage
import com.visionmate.model.CaptureMode
import com.visionmate.model.CaptureResultItem
import com.visionmate.model.PackInstallState
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResultScreen(
    result: CaptureResultItem,
    isSpeaking: Boolean,
    packState: PackInstallState,
    onListen: () -> Unit,
    onStop: () -> Unit,
    onRetake: () -> Unit,
    onOpenPackSetup: () -> Unit,
    language: AppLanguage = result.language,
    onAskFollowUp: (String) -> Unit = {},
    onType: () -> Unit = {},
    onAskByVoice: () -> Unit = {},
    voiceState: com.visionmate.voice.VoiceUiState = com.visionmate.voice.VoiceUiState(),
) {
    BackHandler { onRetake() }

    val isHindi = language == AppLanguage.HINDI
    val clipboard = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val title = when (result.mode) {
        CaptureMode.READ_TEXT -> if (isHindi) "पढ़ा गया टेक्स्ट" else "Read Text Result"
        CaptureMode.DESCRIBE_SCENE -> if (isHindi) "दृश्य विवरण" else "VisionMate View"
    }

    val quickPrompts = buildList {
        if (result.mode == CaptureMode.READ_TEXT && !result.isEmptyResult) {
            add((if (isHindi) "पहली लाइन" else "First line") to "first")
            add((if (isHindi) "अगली लाइन" else "Next line") to "next")
            add((if (isHindi) "पिछली लाइन" else "Previous line") to "previous")
        }
        add((if (isHindi) "फिर से देखें" else "Look again") to "again")
        add((if (isHindi) "कीमत पढ़ें" else "Read price") to "price")
        add((if (isHindi) "वज़न पढ़ें" else "Read weight") to "printed weight")
        add((if (isHindi) "तारीख पढ़ें" else "Read date") to "date")
        if (result.mode != CaptureMode.READ_TEXT) add((if (isHindi) "टेक्स्ट पढ़ें" else "Read text") to "read")
        if (result.canAskFollowUp) {
            add((if (isHindi) "और बताएँ" else "More detail") to "What other useful details can you see?")
        }
        add((if (isHindi) "बातचीत बंद करें" else "End conversation") to "end")
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onRetake,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("result_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                title = {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.semantics { heading() },
                    )
                },
                actions = {
                    IconButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(result.text))
                            scope.launch {
                                snackbarHostState.showSnackbar(
                                    if (isHindi) "टेक्स्ट कॉपी हो गया" else "Result copied to clipboard",
                                )
                            }
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("result_copy_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ContentCopy,
                            contentDescription = stringResource(R.string.action_copy),
                        )
                    }
                },
            )
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (isSpeaking || result.isStreaming || result.isAnsweringFollowUp) {
                            Button(
                                onClick = onStop,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(64.dp)
                                    .testTag("result_stop_button"),
                                shape = RoundedCornerShape(18.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError,
                                ),
                            ) {
                                Icon(Icons.Filled.StopCircle, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (isHindi) "रोकें" else "Stop",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            }
                        } else {
                            Button(
                                onClick = onListen,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(64.dp)
                                    .testTag("result_listen_button"),
                                shape = RoundedCornerShape(18.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.secondary,
                                    contentColor = MaterialTheme.colorScheme.onSecondary,
                                ),
                            ) {
                                Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (isHindi) "सुनें" else stringResource(R.string.action_listen),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            }
                        }

                        Button(
                            onClick = onRetake,
                            modifier = Modifier
                                .weight(1f)
                                .height(64.dp)
                                .testTag("result_retake_button"),
                            shape = RoundedCornerShape(18.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                        ) {
                            Icon(Icons.Filled.CameraAlt, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (isHindi) "फिर से लें" else stringResource(R.string.action_retake),
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                    }

                    Text(
                        text = if (isHindi) {
                            "बोलकर रोकने के लिए वॉल्यूम अप दबाएँ या कार्ड टैप करें • वॉल्यूम डाउन: आवाज़ नियंत्रण"
                        } else {
                            "Press Volume Up or tap card to interrupt & talk • Volume Down adjusts volume"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Metadata strip (engine, live status, latency)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Text(
                        text = if (result.isStreaming) {
                            if (isHindi) "लाइव बोल रहा हूँ…" else "Speaking live…"
                        } else {
                            result.engineBadge
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Text(
                        text = String.format(java.util.Locale.US, "%.1f s", result.durationMs / 1000.0),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }

            // Main response card (tap anywhere while speaking/streaming to interrupt & ask!)
            val isBusySpeaking = isSpeaking || result.isStreaming || result.isAnsweringFollowUp
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .testTag("result_text_card")
                    .then(
                        if (isBusySpeaking) {
                            Modifier.clickable(
                                onClickLabel = if (isHindi) "रोकें और बोलें" else "Interrupt and talk",
                                onClick = onAskByVoice,
                            )
                        } else {
                            Modifier
                        },
                    )
                    .semantics { if (!result.isStreaming) liveRegion = LiveRegionMode.Polite },
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(
                    width = 2.dp,
                    color = if (result.mode == CaptureMode.READ_TEXT) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.secondary
                    },
                ),
            ) {
                SelectionContainer {
                    Text(
                        text = result.text,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(22.dp)
                            .testTag("result_selectable_text"),
                    )
                }
            }

            // Live follow-up Q&A thread (reuses encoded photo KV cache — ~2-4s answers!)
            if (result.followUpHistory.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 640.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    result.followUpHistory.forEach { msg ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                            colors = CardDefaults.cardColors(
                                containerColor = if (msg.isUser) {
                                    MaterialTheme.colorScheme.surfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.surface
                                },
                            ),
                            border = BorderStroke(
                                1.5.dp,
                                if (msg.isUser) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                            ),
                        ) {
                            Text(
                                text = msg.text,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp)
                                    .semantics {
                                        if (!msg.isUser && !result.isAnsweringFollowUp) liveRegion = LiveRegionMode.Polite
                                    },
                            )
                        }
                    }
                }
            }

            // Conversational follow-up bar (Ask by Voice + 1-tap quick chips)
            if (!result.isStreaming) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 640.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = if (isHindi) "Visi से बात करें" else "Talk to Visi",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.semantics { heading() },
                    )
                    Button(
                        onClick = onAskByVoice,
                        enabled = !result.isAnsweringFollowUp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .testTag("ask_by_voice_button"),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (voiceState.phase == com.visionmate.voice.VoicePhase.FOLLOW_UP_WINDOW ||
                                voiceState.phase == com.visionmate.voice.VoicePhase.LISTENING
                            ) {
                                MaterialTheme.colorScheme.tertiary
                            } else {
                                MaterialTheme.colorScheme.secondary
                            },
                            contentColor = MaterialTheme.colorScheme.onSecondary,
                        ),
                    ) {
                        Icon(Icons.Filled.Mic, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = when {
                                result.isAnsweringFollowUp ->
                                    if (isHindi) "जवाब तैयार हो रहा है…" else "Answering…"
                                voiceState.partialTranscript.isNotBlank() ->
                                    "“${voiceState.partialTranscript}”"
                                voiceState.phase == com.visionmate.voice.VoicePhase.FOLLOW_UP_WINDOW ||
                                    voiceState.phase == com.visionmate.voice.VoicePhase.LISTENING ->
                                    if (isHindi) "सुन रहा हूँ… अपना सवाल बोलें" else "Listening… ask your question"
                                else ->
                                    if (isHindi) "बोलकर सवाल पूछें" else "Ask a Question by Voice"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                        )
                    }
                    androidx.compose.material3.TextButton(onClick = onType) {
                        Text(if (isHindi) "सवाल लिखें" else "Type a question")
                    }
                    if (voiceState.statusHint.isNotBlank()) {
                        Text(voiceState.statusHint, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        quickPrompts.forEach { (chipLabel, promptText) ->
                            OutlinedButton(
                                onClick = { onAskFollowUp(promptText) },
                                enabled = !result.isAnsweringFollowUp,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("followup_chip_${chipLabel.lowercase().replace(' ', '_')}"),
                            ) {
                                Text(
                                    text = chipLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }

            // Friendly zero-jargon prompt when user hasn't installed the offline AI brain yet
            if (result.mode == CaptureMode.DESCRIBE_SCENE && packState !is PackInstallState.Active) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 640.dp),
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = if (isHindi) {
                                "बेहतर AI विवरण चाहिए?"
                            } else {
                                "Want natural AI descriptions?"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = if (isHindi) {
                                "इंसानों जैसे साफ़ जवाब और फ़ोटो पर बोलकर सवाल पूछने के लिए सेटिंग्स से एक बार ~578 MB ऑफ़लाइन AI ब्रेन डाउनलोड करें।"
                            } else {
                                "Download the offline AI brain (~578 MB) once from Settings for rich, human-like scene descriptions and voice follow-up questions."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedButton(
                            onClick = onOpenPackSetup,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("result_open_pack_setup_button"),
                            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.secondary),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Download,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (isHindi) "ऑफ़लाइन AI डाउनलोड करें" else "Get Offline AI Brain",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                        }
                    }
                }
            }
        }
    }
}
