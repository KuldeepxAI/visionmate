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
import com.visionmate.camera.ViewCheck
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
import com.visionmate.voice.Companion
import com.visionmate.voice.DocumentReader
import com.visionmate.voice.VisualTask
import com.visionmate.voice.BuddySpeech
import com.visionmate.voice.latestAnswer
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
        onIntent = ::onSpokenIntent,
        onPlayWakeChime = { sonarController.playWakeChime(_uiState.value.sonarFeedbackEnabled) },
        hasActiveSceneProvider = ::canAskCurrent,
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

    private val document = DocumentReader()
    private val lifetime = viewModelScope.coroutineContext[Job]
    private val dialogue = Companion()
    private var allowProgressSpeech = true
    private var mixedTurn = false

    private fun noteLanguage(transcript: String) {
        val text = com.visionmate.voice.VoiceIntentRouter.stripWakeWord(transcript)
        // A one-word item choice inherits the preceding question's style.
        if (BuddySpeech.mixed(text)) mixedTurn = true
        else if (' ' in text.trim() || text.any { it in '\u0900'..'\u097F' }) mixedTurn = false
    }

    private fun onSpokenIntent(intent: VoiceIntent) {
        noteLanguage(voiceController.voiceState.value.lastHeardText)
        handleVoiceIntent(intent, voiceController.voiceState.value.lastHeardText)
    }
    private var evidence: Bitmap? = null
    private var evidenceExpiry: Job? = null

    private fun clearObservation() {
        dialogue.reset()
        document.reset()
        evidenceExpiry?.cancel()
        // An outstanding OCR call may still hold a reference. Let the VM release it.
        evidence = null
    }

    private fun rememberEvidence(source: Bitmap) {
        if (!com.visionmate.model.DeviceCompatibilityChecker.inspect(appContext).canLoadVlmNow) return
        val scale = minOf(1f, 1280f / maxOf(source.width, source.height))
        val small = Bitmap.createBitmap(
            (source.width * scale).toInt().coerceAtLeast(1),
            (source.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.RGB_565,
        )
        android.graphics.Canvas(small).drawBitmap(source, null,
            android.graphics.Rect(0, 0, small.width, small.height), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
        evidence = small
        evidenceExpiry = viewModelScope.launch {
            kotlinx.coroutines.delay(120_000)
            document.reset()
            evidence = null
        }
    }

    private var task = VisualTask(CaptureMode.DESCRIBE_SCENE)
    private var waitingForCamera: Job? = null
    private var pickedPhoto = false

    private fun canAskCurrent(): Boolean {
        val item = _uiState.value.latestResult ?: return false
        return item.canAskFollowUp && sceneEngine.ownsScene(item.requestId)
    }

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
            viewModelScope.launch { voiceController.onAssistantFinishedSpeaking() }
        }

        viewModelScope.launch {
            preferencesStore.preferencesFlow.collect { prefs ->
                if (prefs.language == AppLanguage.HINDI && lastPrefetchedLanguage != AppLanguage.HINDI) {
                    lastPrefetchedLanguage = AppLanguage.HINDI
                    viewModelScope.launch { hindiTranslator.ensureOfflineModelDownloaded() }
                } else if (prefs.language != AppLanguage.HINDI) {
                    lastPrefetchedLanguage = prefs.language
                }
                voiceController.setAutoListenEnabled(prefs.autoFollowUp)
                _uiState.update { state ->
                    state.copy(
                        selectedLanguage = prefs.language,
                        safetyNoticeAcknowledged = prefs.safetyNoticeAcknowledged,
                        autoStart = prefs.autoListenOnLaunch,
                        autoSpeakResults = prefs.autoSpeakResults,
                        sonarFeedbackEnabled = prefs.sonarFeedbackEnabled,
                        tapShutterEnabled = prefs.tapShutterEnabled,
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

    fun detachCamera() {
        cameraManager.detach()
        _uiState.update { it.copy(isTorchEnabled = false) }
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
        stopSpeechOrProcessing()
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

    fun setTapShutter(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setTapShutterEnabled(enabled) }
    }

    fun setVolumeShutter(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setVolumeShutterEnabled(enabled) }
    }

    fun setAutoFollowUp(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setAutoFollowUp(enabled) }
    }

    fun setAutoListenOnLaunch(enabled: Boolean) {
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
        if (!force && (!state.autoStart || autoListenTriggeredThisSession)) return
        if (!force && ttsController.isTalkBackActive()) return
        if (state.isProcessing || state.isSpeaking || state.currentScreen == VisionScreen.SETUP) return
        pendingForceVoiceStart = false
        autoListenTriggeredThisSession = true
        voiceController.startListening(
            isFollowUp = state.currentScreen == VisionScreen.RESULT && canAskCurrent(),
            playChime = true,
        )
    }

    fun onVisiOrbTapped() {
        val state = _uiState.value
        val phase = state.voiceState.phase
        if (state.isProcessing || state.isSpeaking || state.latestResult?.isAnsweringFollowUp == true || state.latestResult?.isStreaming == true) {
            stopSpeechOrProcessing()
            voiceController.startListening(
                isFollowUp = state.currentScreen == VisionScreen.RESULT && canAskCurrent(),
                playChime = true,
            )
            return
        }
        if (phase == VoicePhase.STARTING || phase == VoicePhase.LISTENING || phase == VoicePhase.FOLLOW_UP_WINDOW) {
            voiceController.pauseListening()
        } else {
            voiceController.startListening(
                isFollowUp = state.currentScreen == VisionScreen.RESULT && canAskCurrent(),
                playChime = true,
            )
        }
    }

    private fun captureFreshFromVoice(next: VisualTask) {
        if (pickedPhoto && _uiState.value.currentScreen == VisionScreen.RESULT) {
            respond(if (_uiState.value.selectedLanguage == AppLanguage.HINDI) "कैमरा खोलने के लिए वापस जाएँ।"
                else "This is an imported photo. Go back to use the camera.")
            return
        }
        waitingForCamera?.cancel()
        val mode = next.mode
        val lang = _uiState.value.selectedLanguage
        if (!_uiState.value.hasCameraPermission) {
            respond(if (lang == AppLanguage.HINDI) "कृपया पहले कैमरा अनुमति दें।" else "Please allow camera access first.")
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
            waitingForCamera = viewModelScope.launch {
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
                captureFromCamera(mode, next, steady = true)
            }
        } else {
            captureFromCamera(mode, next, steady = true)
        }
    }

    fun askTyped(question: String) {
        if (question.isBlank()) return
        noteLanguage(question)
        handleVoiceIntent(com.visionmate.voice.VoiceIntentRouter.route(
            question, canAskCurrent(), _uiState.value.currentScreen == VisionScreen.RESULT,
        ), question)
    }

    fun onQuickAction(action: String) {
        when (action) {
            "next" -> handleVoiceIntent(VoiceIntent.ReadLine(1))
            "previous" -> handleVoiceIntent(VoiceIntent.ReadLine(-1))
            "first" -> handleVoiceIntent(VoiceIntent.ReadLine(0))
            "end" -> handleVoiceIntent(VoiceIntent.GoToSleep)
            "again" -> handleVoiceIntent(VoiceIntent.Retake)
            "price" -> inspectPrint(price = true)
            "date" -> inspectPrint(query = "date")
            "read" -> inspectPrint()
            else -> askTyped(action)
        }
    }

    private fun inspectPrint(query: String? = null, price: Boolean = false, fresh: Boolean = false, target: String? = null, hinglish: Boolean = false, utterance: String? = null) {
        val state = _uiState.value
        val item = state.latestResult
        val language = state.selectedLanguage
        val image = evidence
        val mixed = (hinglish || mixedTurn) && language == AppLanguage.ENGLISH
        fun answer(reader: DocumentReader) = BuddySpeech.render(when {
            target != null -> reader.find(target, language)
            query != null -> reader.date(query, language)
            price -> reader.price(language)
            else -> ""
        }, mixed)
        if (!fresh && state.currentScreen == VisionScreen.RESULT && item != null) {
            if ((item.mode == CaptureMode.READ_TEXT || document.hasText) && (target != null || price || query != null)) {
                respond(answer(document), utterance)
                return
            }
            if (item.mode == CaptureMode.DESCRIBE_SCENE && image != null) {
                val id = visionModelManager.nextRequestId()
                activeCaptureJob?.cancel()
                voiceController.onAssistantStartedProcessing()
                ttsController.stop()
                _uiState.update { it.copy(latestResult = item.copy(isAnsweringFollowUp = true)) }
                activeCaptureJob = viewModelScope.launch {
                    val text = try {
                        val result = ocrEngine.recognize(image, language, frameQualityGate.evaluate(image).metrics)
                        if (!visionModelManager.isRequestCurrent(id)) return@launch
                        document.reset(result.text, result.labels)
                        if (target != null || price || query != null) answer(document)
                        else result.text.ifBlank { SpeechTextFormatter.noTextFoundMessage(language) }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Exception) {
                        SpeechTextFormatter.noTextFoundMessage(language)
                    }
                    if (visionModelManager.isRequestCurrent(id)) {
                        _uiState.update { it.copy(latestResult = item) }
                        respond(text, utterance ?: query)
                    }
                }
                return
            }
            if (item.mode == CaptureMode.DESCRIBE_SCENE) {
                respond(if (language == AppLanguage.HINDI) "फ़ोटो दोबारा दिखाएँ।" else "That view expired. Show me the label again.")
                return
            }
        }
        captureFreshFromVoice(VisualTask(CaptureMode.READ_TEXT, price = price, dateQuery = query, printTarget = target, hinglish = mixed))
    }

    private fun visualTurn(question: String, fresh: Boolean) {
        if (document.isDiscussingLabel && _uiState.value.currentScreen == VisionScreen.RESULT) {
            com.visionmate.voice.PrintTargets.continuation(question)?.let {
                inspectPrint(target = it, hinglish = mixedTurn, utterance = question)
                return
            }
        }
        when (val turn = dialogue.plan(question, _uiState.value.selectedLanguage, fresh)) {
            is Companion.Turn.Reply -> respond(turn.text, question)
            is Companion.Turn.Look -> if (fresh) {
                captureFreshFromVoice(VisualTask(CaptureMode.DESCRIBE_SCENE, turn.question, hinglish = mixedTurn))
            } else {
                val remembered = dialogue.recall(turn.question, _uiState.value.selectedLanguage)
                if (remembered != null) respond(BuddySpeech.render(remembered,
                    mixedTurn && _uiState.value.selectedLanguage == AppLanguage.ENGLISH), question)
                else askFollowUp(turn.question, question)
            }
        }
    }

    private fun checkView() {
        val hi = _uiState.value.selectedLanguage == AppLanguage.HINDI
        if (_uiState.value.currentScreen != VisionScreen.CAPTURE || !cameraManager.isCameraReady()) {
            respond(if (hi) "पहले कैमरा खोलें।" else "Open the camera first, then say help me aim.")
            return
        }
        voiceController.onAssistantStartedProcessing()
        activeCaptureJob?.cancel()
        activeCaptureJob = viewModelScope.launch {
            _uiState.update { it.copy(isProcessing = true, processingMessage = if (hi) "जाँच रहा हूँ" else "Checking the view") }
            val advice = when (cameraManager.waitForSteadyView()) {
                ViewCheck.DARK -> if (hi) "अँधेरा है। टॉर्च चालू करके देखें।" else "It's dark. Try saying torch on."
                ViewCheck.BRIGHT -> if (hi) "बहुत रोशनी है। फ़ोन थोड़ा झुकाएँ।" else "Very bright. Try tilting the phone a little."
                ViewCheck.MOVING -> if (hi) "फ़ोन हिल रहा है। कोहनी टिकाकर देखें।" else "The view is moving. Try resting your elbows."
                ViewCheck.STEADY -> if (hi) "फ़ोन स्थिर है। अब क्या देखना है?" else "The phone looks steady. What should I check?"
                ViewCheck.UNAVAILABLE -> if (hi) "कैमरा जाँच उपलब्ध नहीं है।" else "I can't check the preview on this phone."
            }
            _uiState.update { it.copy(isProcessing = false, processingMessage = "") }
            respond(advice)
        }
    }

    private fun handleVoiceIntent(intent: VoiceIntent, utterance: String? = null) {
        val lang = _uiState.value.selectedLanguage
        when (intent) {
            is VoiceIntent.ProgressSpeech -> {
                allowProgressSpeech = intent.enabled
                respond(when {
                    lang == AppLanguage.HINDI -> if (intent.enabled) "देर लगी तो बताऊँगा।" else "ठीक है, सीधे जवाब दूँगा।"
                    !intent.enabled -> if (mixedTurn) "Theek hai, seedha jawab dunga." else "Okay, I'll skip the spoken update."
                    !_uiState.value.sonarFeedbackEnabled || !_uiState.value.autoSpeakResults -> "Turn on progress cues and automatic speech in settings for spoken updates."
                    else -> "I'll let you know if a photo takes a moment."
                })
            }
            VoiceIntent.DescribeScene -> captureFreshFromVoice(VisualTask(CaptureMode.DESCRIBE_SCENE, hinglish = mixedTurn))
            is VoiceIntent.AskFresh -> visualTurn(intent.question, true)
            VoiceIntent.ReadText -> captureFreshFromVoice(VisualTask(CaptureMode.READ_TEXT))
            VoiceIntent.CheckView -> checkView()
            VoiceIntent.FreshPrice -> inspectPrint(price = true, fresh = true)
            VoiceIntent.Price -> inspectPrint(price = true, utterance = utterance)
            is VoiceIntent.FindPrint -> inspectPrint(target = intent.target, fresh = intent.fresh, hinglish = intent.hinglish, utterance = utterance)
            is VoiceIntent.PrintedDate -> inspectPrint(query = intent.query, fresh = intent.fresh, utterance = utterance)
            VoiceIntent.MedicationLimit -> respond(if (lang == AppLanguage.HINDI)
                "फ़ोटो से दवा या खुराक की पुष्टि नहीं कर सकता। फ़ार्मासिस्ट से जाँच करवाएँ।"
                else "I can't verify medicine or dosage from a photo. Please check with a pharmacist.")
            VoiceIntent.SafetyLimit -> respond(if (lang == AppLanguage.HINDI)
                "फ़ोटो से रास्ता सुरक्षित है या नहीं, नहीं बता सकता। किसी भरोसेमंद व्यक्ति से मदद लें।"
                else "I can't tell if the way is safe from a photo. Please ask someone you trust for help.")
            is VoiceIntent.ReadLine -> {
                val result = _uiState.value.latestResult
                if (result != null && document.hasText) {
                    respond(document.move(intent.step, lang))
                } else respond(if (lang == AppLanguage.HINDI) "पहले टेक्स्ट पढ़ें।" else "Say read this first.")
            }

            is VoiceIntent.FollowUp -> visualTurn(intent.question, false)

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
                ttsController.speakResult(cue, lang)
            }

            is VoiceIntent.SwitchLanguage -> {
                mixedTurn = false
                setLanguage(intent.language)
                val cue = if (intent.language == AppLanguage.HINDI) {
                    "अब हिन्दी में बोल रहा हूँ।"
                } else {
                    "Switched to English."
                }
                ttsController.speakResult(cue, intent.language)
            }

            VoiceIntent.StopSpeaking -> {
                stopSpeechOrProcessing()
            }

            VoiceIntent.RepeatLast -> {
                speakLatestResult()
            }

            VoiceIntent.Retake -> {
                captureFreshFromVoice(task)
            }

            VoiceIntent.GoToSleep -> {
                stopSpeechOrProcessing()
                task = VisualTask(CaptureMode.DESCRIBE_SCENE)
                allowProgressSpeech = true
                mixedTurn = false
                clearObservation()
                clearPendingOverrideBitmap()
                sceneEngine.unloadModel()
                _uiState.update { it.copy(currentScreen = VisionScreen.CAPTURE, latestResult = null, canOverrideQualityGate = false) }
                val cue = if (lang == AppLanguage.HINDI) {
                    "ठीक है। बात करने के लिए कभी भी स्क्रीन टैप करें।"
                } else {
                    "Okay. Tap anytime to talk."
                }
                ttsController.speakResult(cue, lang)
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

    fun captureFromCamera(mode: CaptureMode = _uiState.value.activeMode, next: VisualTask = VisualTask(mode), steady: Boolean = false) {
        if (!_uiState.value.hasCameraPermission) {
            _uiState.update {
                it.copy(
                    statusBanner = "Grant camera permission or tap Pick Photo to analyze an image.",
                    statusIsWarning = true,
                )
            }
            return
        }

        if (!steady) waitingForCamera?.cancel()
        waitingForCamera = null
        task = next
        pickedPhoto = false
        clearObservation()
        voiceController.onAssistantStartedProcessing()
        _uiState.update { it.copy(latestResult = null) }
        val requestId = visionModelManager.nextRequestId()
        activeCaptureJob?.cancel()
        clearPendingOverrideBitmap()
        ttsController.stop()

        val stateSnapshot = _uiState.value
        val language = stateSnapshot.selectedLanguage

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
            sonarController.startProcessingSonar(this, stateSnapshot.sonarFeedbackEnabled && !ttsController.isTalkBackActive())

            var bitmap: Bitmap? = null
            var handoffOwned = false
            try {
                if (steady) cameraManager.waitForSteadyView()
                bitmap = cameraManager.captureStillBitmap()
                sonarController.playShutterTick(stateSnapshot.sonarFeedbackEnabled)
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
        task = VisualTask(mode)
        waitingForCamera?.cancel()
        pickedPhoto = true
        clearObservation()
        voiceController.onAssistantStartedProcessing()
        _uiState.update { it.copy(latestResult = null) }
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
            sonarController.startProcessingSonar(this, stateSnapshot.sonarFeedbackEnabled && !ttsController.isTalkBackActive())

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
            sonarController.startProcessingSonar(this, _uiState.value.sonarFeedbackEnabled && !ttsController.isTalkBackActive())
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
        val goal = task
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
                if (!visionModelManager.isRequestCurrent(requestId)) return false
                document.reset(ocr.text, ocr.labels)
                val body = when {
                    empty -> SpeechTextFormatter.noTextFoundMessage(language)
                    goal.printTarget != null -> BuddySpeech.render(document.find(goal.printTarget, language), goal.hinglish && language == AppLanguage.ENGLISH)
                    goal.dateQuery != null -> BuddySpeech.render(document.date(goal.dateQuery, language), goal.hinglish)
                    goal.price -> BuddySpeech.render(document.price(language), goal.hinglish)
                    else -> ocr.text
                }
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

                val mixed = goal.hinglish && language == AppLanguage.ENGLISH
                val cue = BuddySpeech.cue(language, mixed, pickedPhoto)
                val progress = BuddySpeech.schedule(viewModelScope, {
                    visionModelManager.isRequestCurrent(requestId) && _uiState.value.isProcessing &&
                        _uiState.value.sonarFeedbackEnabled
                }) {
                    _uiState.update { if (it.isProcessing) it.copy(processingMessage = cue) else it }
                    if (ttsController.isTalkBackActive() ||
                        (allowProgressSpeech && _uiState.value.autoSpeakResults && ttsController.speakProgress(cue, language))) {
                        sonarController.stopProcessingSonar()
                    }
                }
                val scene = try {
                    visionModelManager.describeSceneStream(
                        question = goal.question,
                        requestId = requestId,
                        bitmap = bitmap,
                        language = language,
                        metrics = verdict.metrics,
                        onSentence = { rawSentence, isFirst, engName ->
                            val sentence = BuddySpeech.render(rawSentence, mixed)
                            if (!visionModelManager.isRequestCurrent(requestId)) return@describeSceneStream
                            if (streamedBuilder.isNotEmpty()) streamedBuilder.append(' ')
                            streamedBuilder.append(sentence)
                            val liveText = streamedBuilder.toString()
                            if (isFirst) {
                                progress.cancel()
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
                } finally {
                    progress.cancel()
                    if (visionModelManager.isRequestCurrent(requestId)) ttsController.stopProgress()
                }
                if (!visionModelManager.isRequestCurrent(requestId)) return false

                val answer = BuddySpeech.render(scene.description, mixed)
                dialogue.observe(scene.description, goal.question)
                if (sceneEngine.ownsScene(requestId)) {
                    rememberEvidence(bitmap)
                    goal.question?.let { dialogue.remember(it, language, scene.description) }
                }
                val finalBadge = scene.engineName.ifBlank { defaultBadge }
                val finalItem = CaptureResultItem(
                    requestId = requestId,
                    mode = mode,
                    language = language,
                    text = answer,
                    engineBadge = finalBadge,
                    durationMs = scene.durationMs + verdict.metrics.evaluationTimeMs,
                    isEmptyResult = scene.description.isBlank(),
                    isStreaming = false,
                    canAskFollowUp = sceneEngine.ownsScene(requestId),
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
    fun askFollowUp(question: String, heard: String = question) {
        val trimmed = question.trim()
        val currentResult = _uiState.value.latestResult ?: return
        if (trimmed.isEmpty()) return
        if (!canAskCurrent()) {
            respond(if (_uiState.value.selectedLanguage == AppLanguage.HINDI) "फिर से फ़ोटो लें।" else "That view has expired. Say look again.")
            return
        }
        voiceController.onAssistantStartedProcessing()

        val requestId = visionModelManager.nextRequestId()
        activeCaptureJob?.cancel()
        sonarController.stopProcessingSonar()
        ttsController.stop()

        val language = _uiState.value.selectedLanguage
        val historyWithUser = currentResult.followUpHistory.takeLast(18) + ConversationMessage(isUser = true, text = heard)
        _uiState.update { state ->
            state.copy(
                latestResult = state.latestResult?.copy(
                    followUpHistory = historyWithUser,
                    isAnsweringFollowUp = true,
                ),
            )
        }
        activeCaptureJob = viewModelScope.launch {
            val answerBuilder = StringBuilder()
            var streamedAny = false
            try {
                val mixed = mixedTurn && language == AppLanguage.ENGLISH
                val rawAnswer = visionModelManager.askFollowUpStream(
                    requestId = requestId,
                    question = trimmed,
                    language = language,
                    onSentence = { rawSentence, isFirst ->
                        val sentence = BuddySpeech.render(rawSentence, mixed)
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
                if (!rawAnswer.isNullOrBlank()) {
                    val finalAnswer = BuddySpeech.render(rawAnswer, mixed)
                    dialogue.remember(trimmed, language, rawAnswer)
                    _uiState.update { state ->
                        state.copy(
                            latestResult = state.latestResult?.copy(
                                followUpHistory = historyWithUser + ConversationMessage(isUser = false, text = finalAnswer),
                                isAnsweringFollowUp = false,
                                canAskFollowUp = canAskCurrent(),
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
                    if (_uiState.value.autoSpeakResults && !ttsController.isTalkBackActive()) {
                        ttsController.speakResult(fallbackMsg, language)
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                if (!visionModelManager.isRequestCurrent(requestId)) return@launch
                respond(if (language == AppLanguage.HINDI) "फिर से फ़ोटो लें।" else "I couldn't answer that. Try a fresh photo.")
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

    private fun respond(text: String, heard: String? = null) {
        val state = _uiState.value
        voiceController.onAssistantStartedProcessing()
        _uiState.update {
            val item = it.latestResult
            if (it.currentScreen == VisionScreen.RESULT && item != null) {
                val messages = listOfNotNull(
                    heard?.let { q -> ConversationMessage(true, q) },
                    ConversationMessage(false, text),
                )
                it.copy(latestResult = item.copy(followUpHistory = (item.followUpHistory + messages).takeLast(20)))
            } else it.copy(statusBanner = text, statusIsWarning = false)
        }
        if (ttsController.isTalkBackActive()) {
            voiceController.pauseListening()
            return
        }
        ttsController.speakResult(text, state.selectedLanguage)
    }

    fun speakLatestResult() {
        val result = _uiState.value.latestResult ?: return respond(
            if (_uiState.value.selectedLanguage == AppLanguage.HINDI) "अभी कोई जवाब नहीं है।" else "I don't have an answer to repeat yet.",
        )
        voiceController.onAssistantStartedProcessing()
        ttsController.speakResult(result.latestAnswer(), _uiState.value.selectedLanguage)
    }

    fun stopSpeechOrProcessing() {
        waitingForCamera?.cancel()
        voiceController.pauseListening()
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
                    isFollowUp = state.currentScreen == VisionScreen.RESULT && canAskCurrent(),
                    playChime = true,
                )
            }
            return true
        }
        if (state.currentScreen == VisionScreen.RESULT && state.voiceState.hasMicPermission) {
            voiceController.startListening(
                isFollowUp = canAskCurrent(),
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
            if (_uiState.value.latestResult?.mode != CaptureMode.READ_TEXT) clearObservation()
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
        // Let any native readers drain before closing their clients, even after
        // viewModelScope has been cancelled by the framework.
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            lifetime?.join()
            visionModelManager.close()
            ocrEngine.close()
        }
    }
}
