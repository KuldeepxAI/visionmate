package com.visionmate

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.visionmate.model.CaptureMode
import com.visionmate.model.VisionScreen
import com.visionmate.ui.VisionMateViewModel
import com.visionmate.ui.components.FirstRunSafetyDialog
import com.visionmate.ui.screens.CaptureScreen
import com.visionmate.ui.screens.ResultScreen
import com.visionmate.ui.screens.SetupScreen
import com.visionmate.ui.theme.VisionMateTheme

class MainActivity : ComponentActivity() {

    private val viewModel: VisionMateViewModel by viewModels()

    private var pendingForceVoiceStart: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingForceVoiceStart = intent?.action == com.visionmate.service.VisiQuickSettingsTile.ACTION_START_VISI_LIVE
        enableEdgeToEdge()
        setContent {
            VisionMateTheme {
                VisionMateApp(
                    viewModel = viewModel,
                    forceVoiceStart = pendingForceVoiceStart,
                    onConsumeForceVoiceStart = { pendingForceVoiceStart = false },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == com.visionmate.service.VisiQuickSettingsTile.ACTION_START_VISI_LIVE) {
            viewModel.maybeAutoStartVisiLive(force = true)
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        viewModel.onTrimMemory(level)
    }

    /**
     * Optional Volume-Up short-press shutter while idle on CaptureScreen.
     * Never intercepts Volume Down or long-press chords (preserving system volume & TalkBack 3s shortcut).
     */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP && event?.repeatCount == 0 && viewModel.canTriggerVolumeShutter()) {
            event.startTracking()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyLongPress(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
            // Do not consume long-presses so system volume hold / TalkBack shortcut still work
            return false
        }
        return super.onKeyLongPress(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP &&
            event != null &&
            !event.isCanceled &&
            (event.flags and KeyEvent.FLAG_CANCELED_LONG_PRESS) == 0 &&
            (event.eventTime - event.downTime) < 500L &&
            viewModel.onVolumeUpShutter()
        ) {
            return true
        }
        return super.onKeyUp(keyCode, event)
    }
}

@Composable
fun VisionMateApp(
    viewModel: VisionMateViewModel,
    forceVoiceStart: Boolean = false,
    onConsumeForceVoiceStart: () -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    var typing by remember { mutableStateOf(false) }
    val openQuestion: () -> Unit = {
        viewModel.stopSpeechOrProcessing()
        typing = true
    }
    if (typing) {
        var question by remember { mutableStateOf("") }
        val hindi = uiState.selectedLanguage == com.visionmate.model.AppLanguage.HINDI
        val focus = remember { FocusRequester() }
        val submit: () -> Unit = {
            if (typing && question.isNotBlank()) {
                typing = false
                viewModel.askTyped(question)
            }
        }
        AlertDialog(
            onDismissRequest = { typing = false },
            title = { Text(if (hindi) "Visi से पूछें" else "Ask Visi") },
            text = {
                LaunchedEffect(Unit) { if (!uiState.isTalkBackActive) focus.requestFocus() }
                OutlinedTextField(
                    modifier = Modifier.focusRequester(focus),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { submit() }),
                    maxLines = 4,
                    value = question,
                    onValueChange = { question = it.take(320) },
                    label = { Text(if (hindi) "आप क्या जानना चाहते हैं?" else "What would you like to know?") },
                )
            },
            confirmButton = {
                TextButton(
                    enabled = question.isNotBlank(),
                    onClick = submit,
                ) { Text(if (hindi) "पूछें" else "Ask") }
            },
            dismissButton = {
                TextButton(onClick = { typing = false }) { Text(if (hindi) "रद्द करें" else "Cancel") }
            },
        )
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted -> viewModel.onCameraPermissionChanged(granted) },
    )

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted ->
            viewModel.onMicPermissionChanged(granted)
            if (granted) viewModel.maybeAutoStartVisiLive(force = true)
        },
    )

    // Zero-permission Android Photo Picker (Play Policy compliant)
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri -> uri?.let { viewModel.analyzePickedPhoto(it) } },
    )

    // Zero-permission SAF OpenDocument pickers for local GGUF sideloading
    val weightsSideloadLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri -> uri?.let { viewModel.onSideloadWeightsPicked(it) } },
    )
    val projectorSideloadLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri -> uri?.let { viewModel.onSideloadProjectorPicked(it) } },
    )

    LaunchedEffect(Unit) {
        val camGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA,
        ) == PackageManager.PERMISSION_GRANTED
        viewModel.onCameraPermissionChanged(camGranted)

        val micGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        viewModel.onMicPermissionChanged(micGranted)

        if (forceVoiceStart) {
            onConsumeForceVoiceStart()
            if (micGranted) {
                viewModel.maybeAutoStartVisiLive(force = true)
            } else {
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> viewModel.onLifecyclePause()
                Lifecycle.Event.ON_RESUME -> {
                    val granted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.CAMERA,
                    ) == PackageManager.PERMISSION_GRANTED
                    viewModel.onCameraPermissionChanged(granted)
                    viewModel.onLifecycleResume()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    when (uiState.currentScreen) {
        VisionScreen.CAPTURE -> {
            DisposableEffect(viewModel) { onDispose { viewModel.detachCamera() } }
            CaptureScreen(
                uiState = uiState,
                lifecycleOwner = lifecycleOwner,
                onBindCamera = viewModel::bindCamera,
                onRequestCameraPermission = {
                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                },
                onCaptureReadText = { viewModel.selectModeAndCapture(CaptureMode.READ_TEXT) },
                onCaptureDescribeScene = { viewModel.selectModeAndCapture(CaptureMode.DESCRIBE_SCENE) },
                onPickPhoto = {
                    photoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                    )
                },
                onToggleTorch = viewModel::toggleTorch,
                onToggleLanguage = viewModel::toggleLanguage,
                onOpenSettings = { viewModel.navigateTo(VisionScreen.SETUP) },
                onStopAction = viewModel::stopSpeechOrProcessing,
                onOpenLastResult = { viewModel.navigateTo(VisionScreen.RESULT) },
                onOverrideQualityGate = viewModel::overrideQualityGateAndAnalyze,
                onType = openQuestion,
                onVisiOrbTapped = {
                    if (!uiState.voiceState.hasMicPermission) {
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    } else {
                        viewModel.onVisiOrbTapped()
                    }
                },
            )
        }

        VisionScreen.RESULT -> {
            val result = uiState.latestResult
            if (result != null) {
                ResultScreen(
                    talkBack = uiState.isTalkBackActive,
                    result = result,
                    isSpeaking = uiState.isSpeaking,
                    packState = uiState.packState,
                    onListen = viewModel::speakLatestResult,
                    onStop = viewModel::stopSpeechOrProcessing,
                    onRetake = {
                        viewModel.stopSpeechOrProcessing()
                        viewModel.navigateTo(VisionScreen.CAPTURE)
                    },
                    onOpenPackSetup = { viewModel.navigateTo(VisionScreen.SETUP) },
                    onAskFollowUp = viewModel::onQuickAction,
                    language = uiState.selectedLanguage,
                    onType = openQuestion,
                    onAskByVoice = {
                        if (uiState.voiceState.hasMicPermission) {
                            viewModel.onVisiOrbTapped()
                        } else {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    voiceState = uiState.voiceState,
                )
            } else {
                LaunchedEffect(Unit) { viewModel.navigateTo(VisionScreen.CAPTURE) }
            }
        }

        VisionScreen.SETUP -> {
            SetupScreen(
                uiState = uiState,
                onBack = { viewModel.navigateTo(VisionScreen.CAPTURE) },
                onSelectLanguage = viewModel::setLanguage,
                onToggleAutoSpeak = viewModel::setAutoSpeak,
                onToggleSonar = viewModel::setSonarFeedback,
                onToggleVolumeShutter = viewModel::setVolumeShutter,
                onToggleTapShutter = viewModel::setTapShutter,
                onToggleFollowUp = viewModel::setAutoFollowUp,
                onToggleAutoListen = viewModel::setAutoListenOnLaunch,
                onReadSafetyAloud = viewModel::speakSafetyNotice,
                onStartOrResumeDownload = viewModel::startOrResumePackDownload,
                onPauseDownload = viewModel::pauseOrCancelPackDownload,
                onPickSideloadWeights = { weightsSideloadLauncher.launch(arrayOf("*/*")) },
                onPickSideloadProjector = { projectorSideloadLauncher.launch(arrayOf("*/*")) },
                onImportSideloadPack = viewModel::importSideloadedPack,
                onRemovePack = viewModel::removeInstalledPack,
            )
        }
    }

    if (!uiState.safetyNoticeAcknowledged) {
        FirstRunSafetyDialog(
            selectedLanguage = uiState.selectedLanguage,
            onSelectLanguage = viewModel::setLanguage,
            onReadAloud = viewModel::speakSafetyNotice,
            onAcknowledge = {
                viewModel.acknowledgeSafetyNotice()
                if (!uiState.hasCameraPermission) {
                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                }
            },
        )
    }
}
