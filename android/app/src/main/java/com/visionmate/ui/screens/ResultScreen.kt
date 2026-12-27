package com.visionmate.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.visionmate.R
import com.visionmate.model.*
import com.visionmate.voice.VoiceUiState
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.AnnotatedString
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
    voiceState: VoiceUiState = VoiceUiState(),
    talkBack: Boolean = false,
) {
    BackHandler { onRetake() }

    val isHindi = language == AppLanguage.HINDI
    val clipboard = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val title = when (result.mode) {
        CaptureMode.READ_TEXT -> if (isHindi) "पढ़ा गया टेक्स्ट" else "Printed text"
        CaptureMode.DESCRIBE_SCENE -> if (isHindi) "दृश्य विवरण" else "Scene description"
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

    val c = MaterialTheme.colorScheme
    val reading = result.mode == CaptureMode.READ_TEXT
    val busy = isSpeaking || result.isStreaming || result.isAnsweringFollowUp
    val scroll = rememberScrollState()
    val last = result.followUpHistory.lastOrNull()
    val small = LocalConfiguration.current.screenHeightDp < 520 ||
        androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.4f
    // Only follow new turns. Never take focus from someone reading with TalkBack.
    LaunchedEffect(last, result.isAnsweringFollowUp) {
        if (!talkBack && last != null && !result.isAnsweringFollowUp) {
            withFrameNanos { }
            scroll.scrollTo(scroll.maxValue)
        }
    }
    val ask: @Composable () -> Unit = {
        VoiceControl(voiceState, isHindi, busy, onAskByVoice, onType, "ask_by_voice_button")
    }

    Scaffold(
        containerColor = c.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp).heightIn(min = 62.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onRetake, Modifier.size(48.dp).testTag("result_back_button")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back))
                }
                Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                IconButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(result.text))
                        scope.launch {
                            snackbarHostState.showSnackbar(if (isHindi) "टेक्स्ट कॉपी हो गया" else "Result copied")
                        }
                    },
                    modifier = Modifier.size(48.dp).testTag("result_copy_button"),
                ) { Icon(Icons.Default.ContentCopy, stringResource(R.string.action_copy)) }
            }
        },
        bottomBar = {
            Column(
                Modifier.fillMaxWidth().navigationBarsPadding(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                HorizontalDivider(color = c.outline)
                Column(
                    Modifier.widthIn(max = 680.dp).fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (!small) ask()
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (busy) {
                            ActionKey(if (isHindi) "रोकें" else "Stop", Icons.Default.StopCircle,
                                "result_stop_button", onStop, Modifier.weight(1f), true)
                        } else {
                            ActionKey(if (isHindi) "सुनें" else stringResource(R.string.action_listen),
                                Icons.AutoMirrored.Filled.VolumeUp, "result_listen_button", onListen, Modifier.weight(1f))
                        }
                        ActionKey(if (isHindi) "फिर से लें" else stringResource(R.string.action_retake),
                            Icons.Default.CameraAlt, "result_retake_button", onRetake, Modifier.weight(1f))
                    }
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 680.dp).fillMaxWidth().verticalScroll(scroll)
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().testTag("result_text_card").then(
                        if (busy) Modifier.clickable(
                            onClickLabel = if (isHindi) "रोकें और बोलें" else "Interrupt and talk",
                            onClick = onAskByVoice,
                        ) else Modifier,
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        if (result.isStreaming) {
                            if (isHindi) "विवरण तैयार हो रहा है…" else "Describing…"
                        } else result.engineBadge + "  ·  " +
                            String.format(java.util.Locale.US, "%.1f s", result.durationMs / 1000.0),
                        style = MaterialTheme.typography.bodySmall, color = c.secondary,
                    )
                    SelectionContainer {
                        Text(
                            result.text,
                            modifier = Modifier.fillMaxWidth().testTag("result_selectable_text")
                                .semantics { if (!result.isStreaming) liveRegion = LiveRegionMode.Polite },
                            style = MaterialTheme.typography.bodyLarge,
                            color = c.onBackground,
                        )
                    }
                }
                if (!reading && packState !is PackInstallState.Active) {
                    Text(
                        if (isHindi) "ज़्यादा जानकारी के लिए ऑफ़लाइन पैक डाउनलोड करें।"
                        else "For more detailed descriptions, install the offline scene pack.",
                        style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant,
                    )
                    ActionKey(if (isHindi) "पैक देखें" else "Scene pack · 578 MB", Icons.Default.Download,
                        "result_open_pack_setup_button", onOpenPackSetup, Modifier.fillMaxWidth())
                }
                if (!result.isStreaming) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        quickPrompts.forEach { (label, action) ->
                            FilledTonalButton(
                                shape = MaterialTheme.shapes.medium,
                                onClick = { onAskFollowUp(action) }, enabled = !result.isAnsweringFollowUp,
                                modifier = Modifier.heightIn(min = 48.dp)
                                    .testTag("followup_chip_${label.lowercase().replace(' ', '_')}"),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            ) { Text(label) }
                        }
                    }
                }
                if (last != null) {
                    HorizontalDivider(color = c.outline)
                    result.followUpHistory.forEachIndexed { i, msg ->
                        val user = msg.isUser
                        Column(
                            modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
                                if (!user && i == result.followUpHistory.lastIndex && !result.isAnsweringFollowUp)
                                    liveRegion = LiveRegionMode.Polite
                            },
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                if (user) { if (isHindi) "आप" else "You" } else "Visi",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (user) c.secondary else c.primary,
                            )
                            Text(msg.text, style = if (user) MaterialTheme.typography.bodyMedium
                                else MaterialTheme.typography.bodyLarge, color = if (user) c.onSurfaceVariant else c.onSurface)
                        }
                    }
                }
                if (result.isAnsweringFollowUp) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(if (isHindi) "जवाब तैयार हो रहा है…" else "Answering…", style = MaterialTheme.typography.bodyMedium)
                } else VoiceHint(voiceState)
                if (busy) {
                    Text(
                        if (isHindi) "रोकने और बोलने के लिए परिणाम पर टैप करें या वॉल्यूम अप दबाएँ।"
                        else "Tap the result or press Volume Up to interrupt and talk. Volume Down adjusts volume.",
                        style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant,
                    )
                }
                if (small) ask()
            }
        }
    }
}
