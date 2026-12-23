package com.visionmate.ui

import android.app.Application
import android.content.ComponentCallbacks2
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import androidx.camera.view.PreviewView
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewModelScope
import com.visionmate.camera.CameraXManager
import com.visionmate.camera.FrameQualityGate
import com.visionmate.data.PreferencesStore
import com.visionmate.model.AppLanguage
import com.visionmate.model.CaptureMode
import com.visionmate.model.CaptureResultItem
import com.visionmate.model.ConversationMessage
import com.visionmate.model.FrameQualityVerdict
import com.visionmate.model.ModelPackManifest
import com.visionmate.model.PackInstallState
import com.visionmate.model.VisionMateUiState
import com.visionmate.model.VisionScreen
import com.visionmate.ocr.MlKitOcrEngine
import com.visionmate.ocr.OcrEngine
import com.visionmate.pack.PackManager
import com.visionmate.scene.HindiTranslator
import com.visionmate.scene.LlamaCppBridge
import com.visionmate.scene.LlamaSceneEngine
import com.visionmate.scene.OfflineSceneEngine
import com.visionmate.scene.VisionModelManager
import com.visionmate.tts.SonarFeedbackController
import com.visionmate.tts.SpeechTextFormatter
import com.visionmate.tts.TtsController
import com.visionmate.voice.AndroidSpeechInputEngine
import com.visionmate.voice.VoiceIntent
import com.visionmate.voice.VoicePhase
import com.visionmate.voice.VoiceSessionController
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class VisionMateViewModel(
    application: Application,
) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val preferencesStore = PreferencesStore(appContext)
    private val cameraManager = CameraXManager(appContext)
    private val frameQualityGate = FrameQualityGate()
    private val ocrEngine: OcrEngine = MlKitOcrEngine()
    private val hindiTranslator = HindiTranslator()
    private val fallbackSceneEngine = OfflineSceneEngine(ocrEngine)
    private val packManager: PackManager = PackManager(
        rootDir = File(appContext.filesDir, "visionmate_packs"),
        beforeCommitOrRemove = { sceneEngine.unloadModelBlocking() },
        nativeSmokeTester = { weights, projector ->
            LlamaCppBridge.smokeTestPack(appContext, weights.absolutePath, projector.absolutePath)
        },
        onPackActivated = {
            if (_uiState.value.selectedLanguage == AppLanguage.HINDI) {
                hindiTranslator.ensureOfflineModelDownloaded()
            }
        },
    )
    private val sceneEngine = LlamaSceneEngine(
        context = appContext,
        packManager = packManager,
        fallbackEngine = fallbackSceneEngine,
        hindiTranslator = hindiTranslator,
    )
    private val visionModelManager = VisionModelManager(sceneEngine)
    private val ttsController = TtsController(appContext)
    private val sonarController = SonarFeedbackController(appContext)
    private val speechInputEngine = AndroidSpeechInputEngine(appContext)
    private val voiceController = VoiceSessionController(
        speechEngine = speechInputEngine,
        scope = viewModelScope,
        onIntent = ::handleVoiceIntent,
        onPlayWakeChime = { sonarController.playWakeChime(_uiState.value.sonarFeedbackEnabled) },
        hasActiveSceneProvider = { visionModelManager.hasActiveScene() },
        isOnResultScreenProvider = { _uiState.value.currentScreen == VisionScreen.RESULT },
        isTalkBackActiveProvider = { ttsController.isTalkBackActive() },
        currentLanguageProvider = { _uiState.value.selectedLanguage },
    )

    private val _uiState = MutableStateFlow(
        VisionMateUiState(
            isTalkBackActive = ttsController.isTalkBackActive(),
        ),
    )
    val uiState: StateFlow<VisionMateUiState> = _uiState.asStateFlow()

    private var activeCaptureJob: Job? = null
    private var activePackJob: Job? = null
    private var pendingOverrideBitmap: Bitmap? = null
    private var pendingOverrideMode: CaptureMode = CaptureMode.READ_TEXT
    private var pendingSideloadWeightsUri: Uri? = null
    private var pendingSideloadProjectorUri: Uri? = null

    private var lastPrefetchedLanguage: AppLanguage? = null
    private var autoListenTriggeredThisSession = false
    private var pendingForceVoiceStart = false

    init {
        _uiState.update {
            it.copy(deviceCompatibility = com.visionmate.model.DeviceCompatibilityChecker.inspect(appContext))
        }
        ttsController.onSpeechSequenceFinished = {
            voiceController.onAssistantFinishedSpeaking()
        }

        viewModelScope.launch {
            preferencesStore.preferencesFlow.collect { prefs ->
                if (prefs.language == AppLanguage.HINDI && lastPrefetchedLanguage != AppLanguage.HINDI) {
                    lastPrefetchedLanguage = AppLanguage.HINDI
                    viewModelScope.launch { hindiTranslator.ensureOfflineModelDownloaded() }
                } else if (prefs.language != AppLanguage.HINDI) {
                    lastPrefetchedLanguage = prefs.language
                }
                voiceController.setAutoListenEnabled(prefs.autoListenOnLaunch)
                _uiState.update { state ->
                    state.copy(
                        selectedLanguage = prefs.language,
                        safetyNoticeAcknowledged = prefs.safetyNoticeAcknowledged,
                        autoSpeakResults = prefs.autoSpeakResults,
                        sonarFeedbackEnabled = prefs.sonarFeedbackEnabled,
                        volumeShutterEnabled = prefs.volumeShutterEnabled,
                        activeMode = prefs.lastCaptureMode,
                    )
                }
                if (prefs.safetyNoticeAcknowledged &&
                    (pendingForceVoiceStart || (prefs.autoListenOnLaunch && !autoListenTriggeredThisSession))
                ) {
                    maybeAutoStartVisiLive(force = pendingForceVoiceStart)
                }
            }
        }

        viewModelScope.launch {
            voiceController.voiceState.collect { vs ->
                _uiState.update { it.copy(voiceState = vs) }
            }
        }

        viewModelScope.launch {
            ttsController.isSpeaking.collect { speaking ->
                if (speaking) {
                    voiceController.onAssistantStartedSpeaking()
                }
                _uiState.update { it.copy(isSpeaking = speaking) }
            }
        }

        viewModelScope.launch {
            ttsController.voiceAvailability.collect { voices ->
                _uiState.update { it.copy(voiceAvailability = voices) }
            }
        }

        viewModelScope.launch {
            packManager.state.collect { packState ->
                _uiState.update { it.copy(packState = packState) }
            }
        }
    }

    fun onCameraPermissionChanged(granted: Boolean) {
        _uiState.update {
            it.copy(
                hasCameraPermission = granted,
                statusBanner = if (granted) null else it.statusBanner,
            )
        }
    }

    fun bindCamera(lifecycleOwner: LifecycleOwner, previewView: PreviewView) {
        cameraManager.bind(
            lifecycleOwner = lifecycleOwner,
            previewView = previewView,
            onCameraReady = { hasTorch ->
                _uiState.update {
                    it.copy(
                        hasTorchUnit = hasTorch,
                        statusBanner = null,
                        statusIsWarning = false,
                    )
                }
            },
            onCameraError = { errorMsg ->
                _uiState.update {
                    it.copy(
                        statusBanner = errorMsg,
                        statusIsWarning = true,
                    )
                }
            },
        )
    }

    fun onLifecyclePause() {
        voiceController.pauseListening()
        cameraManager.turnOffTorchSafely()
        sonarController.stopProcessingSonar()
        ttsController.stop()
        _uiState.update { it.copy(isTorchEnabled = false) }
    }

    fun onLifecycleResume() {
        ttsController.refreshVoiceAvailability()
        _uiState.update { it.copy(isTalkBackActive = ttsController.isTalkBackActive()) }
    }

    fun toggleTorch() {
        val next = !_uiState.value.isTorchEnabled
        val actual = cameraManager.setTorchEnabled(next)
        _uiState.update { it.copy(isTorchEnabled = actual) }
    }

    fun setLanguage(language: AppLanguage) {
        ttsController.stop()
        viewModelScope.launch {
            preferencesStore.setLanguage(language)
        }
    }

    fun toggleLanguage() {
        val next = if (_uiState.value.selectedLanguage == AppLanguage.ENGLISH) {
            AppLanguage.HINDI
        } else {
            AppLanguage.ENGLISH
        }
        setLanguage(next)
    }

    fun setAutoSpeak(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setAutoSpeakResults(enabled) }
    }

    fun setSonarFeedback(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setSonarFeedbackEnabled(enabled) }
    }

    fun setVolumeShutter(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setVolumeShutterEnabled(enabled) }
    }

    fun setAutoListenOnLaunch(enabled: Boolean) {
        voiceController.setAutoListenEnabled(enabled)
        viewModelScope.launch { preferencesStore.setAutoListenOnLaunch(enabled) }
    }

    fun onMicPermissionChanged(granted: Boolean) {
        voiceController.setHasMicPermission(granted)
        if (granted) {
            maybeAutoStartVisiLive(force = false)
        }
    }

    fun maybeAutoStartVisiLive(force: Boolean) {
        val state = _uiState.value
        if (!state.safetyNoticeAcknowledged) {
            if (force) pendingForceVoiceStart = true
            return
        }
        if (!state.voiceState.hasMicPermission) {
            if (force) pendingForceVoiceStart = true
            return
        }
        if (!force && (!state.voiceState.autoListenEnabled || autoListenTriggeredThisSession)) return
        if (!force && ttsController.isTalkBackActive()) return
        if (state.isProcessing || state.isSpeaking) return
        pendingForceVoiceStart = false
        autoListenTriggeredThisSession = true
        voiceController.startListening(
            isFollowUp = state.currentScreen == VisionScreen.RESULT && visionModelManager.hasActiveScene(),
            playChime = true,
        )
    }

    fun onVisiOrbTapped() {
        val state = _uiState.value
        val phase = state.voiceState.phase
        if (state.isProcessing || state.isSpeaking) {
            stopSpeechOrProcessing()
            voiceController.startListening(
                isFollowUp = state.currentScreen == VisionScreen.RESULT && visionModelManager.hasActiveScene(),
                playChime = true,
            )
            return
        }
        if (phase == VoicePhase.LISTENING || phase == VoicePhase.FOLLOW_UP_WINDOW) {
            voiceController.pauseListening()
        } else {
            voiceController.startListening(
                isFollowUp = state.currentScreen == VisionScreen.RESULT && visionModelManager.hasActiveScene(),
                playChime = true,
            )
        }
    }

    private fun captureFreshFromVoice(mode: CaptureMode) {
        val lang = _uiState.value.selectedLanguage
        if (!_uiState.value.hasCameraPermission) {
            ttsController.speakResult(
                if (lang == AppLanguage.HINDI) "कृपया पहले कैमरा अनुमति दें।" else "Please allow camera access first.",
                lang,
            )
            return
        }
        val wasOnCapture = _uiState.value.currentScreen == VisionScreen.CAPTURE
        voiceController.onAssistantStartedProcessing()
        if (!wasOnCapture || !cameraManager.isCameraReady()) {
            _uiState.update {
                it.copy(
                    currentScreen = VisionScreen.CAPTURE,
                    activeMode = mode,
                    isProcessing = true,
                    processingMessage = SpeechTextFormatter.processingLabel(lang, isScene = mode == CaptureMode.DESCRIBE_SCENE),
                    statusBanner = null,
                    statusIsWarning = false,
                    canOverrideQualityGate = false,
                )
            }
            viewModelScope.launch {
                val ready = cameraManager.awaitCameraReady(2_500L)
                if (!ready) {
                    _uiState.update {
                        it.copy(
                            isProcessing = false,
                            processingMessage = "",
                            statusBanner = if (lang == AppLanguage.HINDI) "कैमरा तैयार नहीं हो सका।" else "Camera wasn't ready yet. Please try again.",
                            statusIsWarning = true,
                        )
                    }
                    return@launch
                }
                kotlinx.coroutines.delay(250L)
                selectModeAndCapture(mode)
            }
        } else {
            selectModeAndCapture(mode)
        }
    }

    private fun handleVoiceIntent(intent: VoiceIntent) {
        val lang = _uiState.value.selectedLanguage
        when (intent) {
            VoiceIntent.DescribeScene -> captureFreshFromVoice(CaptureMode.DESCRIBE_SCENE)
            VoiceIntent.ReadText -> captureFreshFromVoice(CaptureMode.READ_TEXT)

            is VoiceIntent.FollowUp -> {
                voiceController.onAssistantStartedProcessing()
                askFollowUp(intent.question)
            }

            is VoiceIntent.SetTorch -> {
                val applied = cameraManager.setTorchEnabled(intent.enabled)
                if (applied) {
                    _uiState.update { it.copy(isTorchEnabled = intent.enabled) }
                }
                val cue = when {
                    !applied && lang == AppLanguage.HINDI -> "टॉर्च उपलब्ध नहीं है।"
                    !applied -> "Flashlight isn't available right now."
                    intent.enabled && lang == AppLanguage.HINDI -> "टॉर्च चालू है।"
                    intent.enabled -> "Flashlight on."
                    lang == AppLanguage.HINDI -> "टॉर्च बंद है।"
                    else -> "Flashlight off."
                }
                if (!ttsController.isTalkBackActive()) {
                    ttsController.speakResult(cue, lang)
                }
            }

            is VoiceIntent.SwitchLanguage -> {
                setLanguage(intent.language)
                val cue = if (intent.language == AppLanguage.HINDI) {
                    "अब हिन्दी में बोल रहा हूँ।"
                } else {
                    "Switched to English."
                }
                if (!ttsController.isTalkBackActive()) {
                    ttsController.speakResult(cue, intent.language)
                }
            }

            VoiceIntent.StopSpeaking -> {
                stopSpeechOrProcessing()
            }

            VoiceIntent.RepeatLast -> {
                speakLatestResult()
            }

            VoiceIntent.Retake -> {
                stopSpeechOrProcessing()
                captureFreshFromVoice(CaptureMode.DESCRIBE_SCENE)
            }

            VoiceIntent.GoToSleep -> {
                voiceController.pauseListening()
                val cue = if (lang == AppLanguage.HINDI) {
                    "ठीक है। बात करने के लिए कभी भी स्क्रीन टैप करें।"
                } else {
                    "Okay. Tap anytime to talk."
                }
                if (!ttsController.isTalkBackActive()) {
                    ttsController.speakResult(cue, lang)
                }
            }
        }
    }

    fun acknowledgeSafetyNotice() {
        ttsController.stop()
        viewModelScope.launch { preferencesStore.setSafetyNoticeAcknowledged(true) }
    }

    fun speakSafetyNotice() {
        val lang = _uiState.value.selectedLanguage
        ttsController.speakResult(SpeechTextFormatter.safetyNotice(lang), lang)
    }

    fun navigateTo(screen: VisionScreen) {
        if (screen == VisionScreen.SETUP) {
            voiceController.pauseListening()
            // Cancel in-flight captures so a delayed result never yanks the user out of Settings
            stopSpeechOrProcessing()
        } else if (screen == VisionScreen.CAPTURE) {
            ttsController.stop()
        }
        _uiState.update {
            it.copy(
                currentScreen = screen,
                statusBanner = null,
                canOverrideQualityGate = false,
            )
        }
    }

    fun selectModeAndCapture(mode: CaptureMode) {
        viewModelScope.launch { preferencesStore.setLastCaptureMode(mode) }
        _uiState.update { it.copy(activeMode = mode) }
        captureFromCamera(mode)
    }

    fun captureFromCamera(mode: CaptureMode = _uiState.value.activeMode) {
        if (!_uiState.value.hasCameraPermission) {
            _uiState.update {
                it.copy(
                    statusBanner = "Grant camera permission or tap Pick Photo to analyze an image.",
                    statusIsWarning = true,
                )
            }
            return
        }

        val requestId = visionModelManager.nextRequestId()
        activeCaptureJob?.cancel()
        clearPendingOverrideBitmap()
        ttsController.stop()

        val stateSnapshot = _uiState.value
        val language = stateSnapshot.selectedLanguage
        sonarController.playShutterTick(stateSnapshot.sonarFeedbackEnabled)

        activeCaptureJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    activeMode = mode,
                    isProcessing = true,
                    processingMessage = SpeechTextFormatter.processingLabel(
                        language = language,
                        isScene = mode == CaptureMode.DESCRIBE_SCENE,
                    ),
                    statusBanner = null,
                    statusIsWarning = false,
                    canOverrideQualityGate = false,
                )
            }
            sonarController.startProcessingSonar(this, stateSnapshot.sonarFeedbackEnabled)

            var bitmap: Bitmap? = null
            var handoffOwned = false
            try {
                bitmap = cameraManager.captureStillBitmap()
                handoffOwned = processBitmap(requestId, bitmap, mode, language, bypassQualityGate = false)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                if (visionModelManager.isRequestCurrent(requestId)) {
                    sonarController.playErrorPulse(_uiState.value.sonarFeedbackEnabled)
                    _uiState.update {
                        it.copy(
                            isProcessing = false,
                            processingMessage = "",
                            statusBanner = e.localizedMessage ?: "Capture failed. Please try again.",
                            statusIsWarning = true,
                            canOverrideQualityGate = false,
                        )
                    }
                }
            } finally {
                sonarController.stopProcessingSonar()
                if (!handoffOwned) {
                    bitmap?.let { bmp ->
                        if (!bmp.isRecycled) bmp.recycle()
                    }
                }
            }
        }
    }

    fun analyzePickedPhoto(uri: Uri, mode: CaptureMode = _uiState.value.activeMode) {
        val requestId = visionModelManager.nextRequestId()
        activeCaptureJob?.cancel()
        clearPendingOverrideBitmap()
        ttsController.stop()

        val stateSnapshot = _uiState.value
        val language = stateSnapshot.selectedLanguage
        sonarController.playShutterTick(stateSnapshot.sonarFeedbackEnabled)

        activeCaptureJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    activeMode = mode,
                    isProcessing = true,
                    processingMessage = SpeechTextFormatter.processingLabel(
                        language = language,
                        isScene = mode == CaptureMode.DESCRIBE_SCENE,
                    ),
                    statusBanner = null,
                    statusIsWarning = false,
                    canOverrideQualityGate = false,
                )
            }
            sonarController.startProcessingSonar(this, stateSnapshot.sonarFeedbackEnabled)

            var bitmap: Bitmap? = null
            var handoffOwned = false
            try {
                bitmap = cameraManager.decodeUriToBitmap(uri)
                handoffOwned = processBitmap(requestId, bitmap, mode, language, bypassQualityGate = false)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                if (visionModelManager.isRequestCurrent(requestId)) {
                    sonarController.playErrorPulse(_uiState.value.sonarFeedbackEnabled)
                    _uiState.update {
                        it.copy(
                            isProcessing = false,
                            processingMessage = "",
                            statusBanner = e.localizedMessage ?: "Could not analyze selected photo.",
                            statusIsWarning = true,
                            canOverrideQualityGate = false,
                        )
                    }
                }
            } finally {
                sonarController.stopProcessingSonar()
                if (!handoffOwned) {
                    bitmap?.let { bmp ->
                        if (!bmp.isRecycled) bmp.recycle()
                    }
                }
            }
        }
    }

    fun overrideQualityGateAndAnalyze() {
        val retained = pendingOverrideBitmap ?: return
        if (retained.isRecycled) {
            pendingOverrideBitmap = null
            return
        }
        pendingOverrideBitmap = null
        val mode = pendingOverrideMode
        val requestId = visionModelManager.nextRequestId()
        activeCaptureJob?.cancel()
        ttsController.stop()
        val language = _uiState.value.selectedLanguage

        activeCaptureJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isProcessing = true,
                    processingMessage = SpeechTextFormatter.processingLabel(
                        language = language,
                        isScene = mode == CaptureMode.DESCRIBE_SCENE,
                    ),
                    statusBanner = null,
                    statusIsWarning = false,
                    canOverrideQualityGate = false,
                )
            }
            sonarController.startProcessingSonar(this, _uiState.value.sonarFeedbackEnabled)
            try {
                processBitmap(requestId, retained, mode, language, bypassQualityGate = true)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                if (visionModelManager.isRequestCurrent(requestId)) {
                    sonarController.playErrorPulse(_uiState.value.sonarFeedbackEnabled)
                    _uiState.update {
                        it.copy(
                            isProcessing = false,
                            processingMessage = "",
                            statusBanner = e.localizedMessage ?: "Analysis failed.",
                            statusIsWarning = true,
                        )
                    }
                }
            } finally {
                sonarController.stopProcessingSonar()
                if (!retained.isRecycled) retained.recycle()
            }
        }
    }

    private suspend fun processBitmap(
        requestId: Long,
        bitmap: Bitmap,
        mode: CaptureMode,
        language: AppLanguage,
        bypassQualityGate: Boolean,
    ): Boolean {
        val verdict = frameQualityGate.evaluate(bitmap)
        if (!visionModelManager.isRequestCurrent(requestId)) return false

        if (!bypassQualityGate) {
            when (verdict) {
                is FrameQualityVerdict.TooDark -> {
                    val msg = SpeechTextFormatter.tooDarkMessage(language)
                    retainForOverride(bitmap, mode)
                    handleQualityRejection(msg, language, allowOverride = true)
                    return true
                }

                is FrameQualityVerdict.TooBlurry -> {
                    val msg = SpeechTextFormatter.tooBlurryMessage(language)
                    retainForOverride(bitmap, mode)
                    handleQualityRejection(msg, language, allowOverride = true)
                    return true
                }

                is FrameQualityVerdict.Good -> Unit
            }
        }

        val outcome = when (mode) {
            CaptureMode.READ_TEXT -> {
                val ocr = ocrEngine.recognize(bitmap, language, verdict.metrics)
                val empty = ocr.text.isBlank()
                val body = if (empty) SpeechTextFormatter.noTextFoundMessage(language) else ocr.text
                val scriptsSuffix = if (ocr.scriptsDetected.isNotEmpty()) {
                    " • ${ocr.scriptsDetected.joinToString("+")}"
                } else {
                    ""
                }
                CaptureResultItem(
                    requestId = requestId,
                    mode = mode,
                    language = language,
                    text = body,
                    engineBadge = "Offline ML Kit OCR$scriptsSuffix",
                    durationMs = ocr.durationMs + verdict.metrics.evaluationTimeMs,
                    isEmptyResult = empty,
                )
            }

            CaptureMode.DESCRIBE_SCENE -> {
                val streamedBuilder = StringBuilder()
                var switchedToResult = false
                val startWallMs = android.os.SystemClock.elapsedRealtime()
                val packActive = _uiState.value.packState is PackInstallState.Active
                val defaultBadge = if (packActive) "VisionPsy2 AI" else "Quick Offline Look"

                val scene = visionModelManager.describeSceneStream(
                    requestId = requestId,
                    bitmap = bitmap,
                    language = language,
                    metrics = verdict.metrics,
                    onSentence = { sentence, isFirst, engName ->
                        if (!visionModelManager.isRequestCurrent(requestId)) return@describeSceneStream
                        if (streamedBuilder.isNotEmpty()) streamedBuilder.append(' ')
                        streamedBuilder.append(sentence)
                        val liveText = streamedBuilder.toString()
                        if (isFirst) {
                            switchedToResult = true
                            sonarController.stopProcessingSonar()
                        }
                        val elapsedLive = (android.os.SystemClock.elapsedRealtime() - startWallMs).coerceAtLeast(1L)
                        _uiState.update {
                            it.copy(
                                isProcessing = false,
                                processingMessage = "",
                                currentScreen = VisionScreen.RESULT,
                                statusBanner = null,
                                statusIsWarning = false,
                                canOverrideQualityGate = false,
                                latestResult = CaptureResultItem(
                                    requestId = requestId,
                                    mode = mode,
                                    language = language,
                                    text = liveText,
                                    engineBadge = engName.ifBlank { defaultBadge },
                                    durationMs = elapsedLive + verdict.metrics.evaluationTimeMs,
                                    isEmptyResult = false,
                                    isStreaming = true,
                                    canAskFollowUp = false,
                                ),
                            )
                        }
                        if (_uiState.value.autoSpeakResults && !ttsController.isTalkBackActive()) {
                            ttsController.speakStreamingSentence(sentence, language, isFirst = isFirst)
                        }
                    },
                )
                if (!visionModelManager.isRequestCurrent(requestId)) return false

                val finalBadge = scene.engineName.ifBlank { defaultBadge }
                val finalItem = CaptureResultItem(
                    requestId = requestId,
                    mode = mode,
                    language = language,
                    text = scene.description,
                    engineBadge = finalBadge,
                    durationMs = scene.durationMs + verdict.metrics.evaluationTimeMs,
                    isEmptyResult = scene.description.isBlank(),
                    isStreaming = false,
                    canAskFollowUp = visionModelManager.hasActiveScene(),
                )
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        processingMessage = "",
                        latestResult = finalItem,
                        currentScreen = VisionScreen.RESULT,
                        statusBanner = null,
                        statusIsWarning = false,
                        canOverrideQualityGate = false,
                    )
                }
                if (_uiState.value.autoSpeakResults && !ttsController.isTalkBackActive()) {
                    if (switchedToResult) {
                        ttsController.finishStreamingUtterance()
                    } else {
                        ttsController.speakResult(finalItem.text, language)
                    }
                }
                return false
            }
        }

        if (!visionModelManager.isRequestCurrent(requestId)) return false

        _uiState.update {
            it.copy(
                isProcessing = false,
                processingMessage = "",
                latestResult = outcome,
                currentScreen = VisionScreen.RESULT,
                statusBanner = null,
                statusIsWarning = false,
                canOverrideQualityGate = false,
            )
        }

        // Single Audio Owner rule: when TalkBack is active, let TalkBack read ResultScreen's
        // LiveRegion.Polite node at the user's speed instead of speaking over TalkBack.
        if (_uiState.value.autoSpeakResults && !ttsController.isTalkBackActive()) {
            ttsController.speakResult(outcome.text, language)
        }
        return false
    }

    /**
     * Answers a follow-up question on the currently cached photo (~2-4s without re-encoding).
     */
    fun askFollowUp(question: String) {
        val trimmed = question.trim()
        val currentResult = _uiState.value.latestResult ?: return
        if (trimmed.isEmpty() || !visionModelManager.hasActiveScene()) return

        val requestId = visionModelManager.nextRequestId()
        activeCaptureJob?.cancel()
        sonarController.stopProcessingSonar()
        ttsController.stop()

        val language = currentResult.language
        val historyWithUser = currentResult.followUpHistory + ConversationMessage(isUser = true, text = trimmed)
        _uiState.update { state ->
            state.copy(
                latestResult = state.latestResult?.copy(
                    followUpHistory = historyWithUser,
                    isAnsweringFollowUp = true,
                ),
            )
        }
        sonarController.playShutterTick(_uiState.value.sonarFeedbackEnabled)

        activeCaptureJob = viewModelScope.launch {
            val answerBuilder = StringBuilder()
            var streamedAny = false
            try {
                val finalAnswer = visionModelManager.askFollowUpStream(
                    requestId = requestId,
                    question = trimmed,
                    language = language,
                    onSentence = { sentence, isFirst ->
                        if (!visionModelManager.isRequestCurrent(requestId)) return@askFollowUpStream
                        if (answerBuilder.isNotEmpty()) answerBuilder.append(' ')
                        answerBuilder.append(sentence)
                        streamedAny = true
                        val liveAnswer = answerBuilder.toString()
                        _uiState.update { state ->
                            state.copy(
                                latestResult = state.latestResult?.copy(
                                    followUpHistory = historyWithUser + ConversationMessage(isUser = false, text = liveAnswer),
                                    isAnsweringFollowUp = true,
                                ),
                            )
                        }
                        if (_uiState.value.autoSpeakResults && !ttsController.isTalkBackActive()) {
                            ttsController.speakStreamingSentence(sentence, language, isFirst = isFirst)
                        }
                    },
                )
                if (!visionModelManager.isRequestCurrent(requestId)) return@launch
                if (!finalAnswer.isNullOrBlank()) {
                    _uiState.update { state ->
                        state.copy(
                            latestResult = state.latestResult?.copy(
                                followUpHistory = historyWithUser + ConversationMessage(isUser = false, text = finalAnswer),
                                isAnsweringFollowUp = false,
                                canAskFollowUp = visionModelManager.hasActiveScene(),
                            ),
                        )
                    }
                    if (_uiState.value.autoSpeakResults && !ttsController.isTalkBackActive()) {
                        if (streamedAny) {
                            ttsController.finishStreamingUtterance()
                        } else {
                            ttsController.speakResult(finalAnswer, language)
                        }
                    }
                } else {
                    val fallbackMsg = if (language == AppLanguage.HINDI) {
                        "इस फ़ोटो पर आगे जवाब देने के लिए कृपया फिर से फ़ोटो लें।"
                    } else {
                        "Please take a fresh photo to ask more questions about it."
                    }
                    _uiState.update { state ->
                        state.copy(
                            latestResult = state.latestResult?.copy(
                                followUpHistory = historyWithUser + ConversationMessage(isUser = false, text = fallbackMsg),
                                isAnsweringFollowUp = false,
                                canAskFollowUp = false,
                            ),
                        )
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                _uiState.update { state ->
                    state.copy(
                        latestResult = state.latestResult?.copy(
                            isAnsweringFollowUp = false,
                        ),
                    )
                }
            }
        }
    }

    private fun retainForOverride(bitmap: Bitmap, mode: CaptureMode) {
        clearPendingOverrideBitmap()
        pendingOverrideBitmap = bitmap
        pendingOverrideMode = mode
    }

    private fun clearPendingOverrideBitmap() {
        pendingOverrideBitmap?.let { bmp ->
            if (!bmp.isRecycled) bmp.recycle()
        }
        pendingOverrideBitmap = null
    }

    private fun handleQualityRejection(
        message: String,
        language: AppLanguage,
        allowOverride: Boolean,
    ) {
        sonarController.playErrorPulse(_uiState.value.sonarFeedbackEnabled)
        _uiState.update {
            it.copy(
                isProcessing = false,
                processingMessage = "",
                statusBanner = message,
                statusIsWarning = true,
                canOverrideQualityGate = allowOverride,
            )
        }
        if (_uiState.value.autoSpeakResults && !ttsController.isTalkBackActive()) {
            ttsController.speakResult(message, language)
        }
    }

    fun speakLatestResult() {
        val result = _uiState.value.latestResult ?: return
        ttsController.speakResult(result.text, result.language)
    }

    fun stopSpeechOrProcessing() {
        visionModelManager.cancelActiveRequests()
        activeCaptureJob?.cancel()
        sonarController.stopProcessingSonar()
        ttsController.stop()
        _uiState.update { state ->
            state.copy(
                isProcessing = false,
                processingMessage = "",
                latestResult = state.latestResult?.copy(
                    isStreaming = false,
                    isAnsweringFollowUp = false,
                ),
            )
        }
    }

    /**
     * Hardware Volume Up short-press acts as:
     * 1. Instant barge-in (stop speech/inference & start listening) while Visi is busy on ANY screen.
     * 2. Capture shutter when idle on CaptureScreen (if enabled).
     * 3. Start listening on ResultScreen (so users can interrupt or ask without hunting buttons).
     * Volume Down is left untouched for system speech volume.
     */
    fun canTriggerVolumeShutter(): Boolean {
        val state = _uiState.value
        val isBusy = state.isProcessing ||
            state.isSpeaking ||
            state.latestResult?.isStreaming == true ||
            state.latestResult?.isAnsweringFollowUp == true
        if (!state.safetyNoticeAcknowledged) return false
        if (isBusy) return true
        if (state.currentScreen == VisionScreen.RESULT && state.voiceState.hasMicPermission) return true
        return state.volumeShutterEnabled && state.currentScreen == VisionScreen.CAPTURE
    }

    fun onVolumeUpShutter(): Boolean {
        val state = _uiState.value
        val isBusy = state.isProcessing ||
            state.isSpeaking ||
            state.latestResult?.isStreaming == true ||
            state.latestResult?.isAnsweringFollowUp == true
        if (!state.safetyNoticeAcknowledged) return false
        if (isBusy) {
            stopSpeechOrProcessing()
            if (state.voiceState.hasMicPermission) {
                voiceController.startListening(
                    isFollowUp = state.currentScreen == VisionScreen.RESULT && visionModelManager.hasActiveScene(),
                    playChime = true,
                )
            }
            return true
        }
        if (state.currentScreen == VisionScreen.RESULT && state.voiceState.hasMicPermission) {
            voiceController.startListening(
                isFollowUp = visionModelManager.hasActiveScene(),
                playChime = true,
            )
            return true
        }
        if (state.volumeShutterEnabled && state.currentScreen == VisionScreen.CAPTURE) {
            captureFromCamera(state.activeMode)
            return true
        }
        return false
    }

    // --- Transactional Scene Pack Manager Actions ---

    fun startOrResumePackDownload() {
        if (activePackJob?.isActive == true) return
        activePackJob = viewModelScope.launch {
            packManager.downloadAndInstallPack(ModelPackManifest.VISION_PSY2_850M)
        }
    }

    fun pauseOrCancelPackDownload() {
        activePackJob?.cancel()
        activePackJob = null
    }

    fun onSideloadWeightsPicked(uri: Uri) {
        pendingSideloadWeightsUri = uri
        val name = queryFileName(uri) ?: "weights.gguf"
        _uiState.update { it.copy(selectedSideloadWeightsName = name) }
    }

    fun onSideloadProjectorPicked(uri: Uri) {
        pendingSideloadProjectorUri = uri
        val name = queryFileName(uri) ?: "mmproj.gguf"
        _uiState.update { it.copy(selectedSideloadProjectorName = name) }
    }

    fun importSideloadedPack() {
        val weights = pendingSideloadWeightsUri
        val projector = pendingSideloadProjectorUri
        if (weights == null || projector == null) return

        activePackJob?.cancel()
        activePackJob = viewModelScope.launch {
            val result = packManager.sideloadLocalPack(
                context = appContext,
                weightsUri = weights,
                projectorUri = projector,
            )
            if (result.isSuccess) {
                pendingSideloadWeightsUri = null
                pendingSideloadProjectorUri = null
                _uiState.update {
                    it.copy(
                        selectedSideloadWeightsName = null,
                        selectedSideloadProjectorName = null,
                    )
                }
            }
        }
    }

    fun removeInstalledPack() {
        activePackJob?.cancel()
        viewModelScope.launch {
            packManager.removeInstalledPack()
        }
    }

    private fun queryFileName(uri: Uri): String? {
        return runCatching {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull()
    }

    fun onTrimMemory(level: Int) {
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            sceneEngine.unloadModel()
        }
    }

    override fun onCleared() {
        super.onCleared()
        activeCaptureJob?.cancel()
        activePackJob?.cancel()
        clearPendingOverrideBitmap()
        voiceController.release()
        sonarController.release()
        ttsController.shutdown()
        cameraManager.release()
        visionModelManager.close()
        ocrEngine.close()
    }
}
