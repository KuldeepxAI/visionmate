package com.visionmate.tts

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.accessibility.AccessibilityManager
import com.visionmate.model.AppLanguage
import com.visionmate.model.VoiceAvailability
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * TalkBack-aware TextToSpeech controller with queued pre-init utterances,
 * explicit en-IN / hi-IN offline voice probing, and AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK.
 */
class TtsController(
    context: Context,
    var onSpeechSequenceFinished: (() -> Unit)? = null,
) : TextToSpeech.OnInitListener {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val accessibilityManager =
        appContext.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
    private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var tts: TextToSpeech? = TextToSpeech(appContext, this)
    @Volatile private var offlineVoices = emptyList<android.speech.tts.Voice>()
    private var isInitialized = false
    private var pendingSpeech: Pair<String, AppLanguage>? = null
    private val utteranceCounter = AtomicInteger(0)
    private var currentFocusRequest: AudioFocusRequest? = null
    @Volatile
    private var activeBatchId: Int = -1
    @Volatile
    private var activeStreamBatchId: Int = -1

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _voiceAvailability = MutableStateFlow(VoiceAvailability())
    val voiceAvailability: StateFlow<VoiceAvailability> = _voiceAvailability.asStateFlow()

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        if (focusChange == AudioManager.AUDIOFOCUS_LOSS ||
            focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
        ) {
            stop()
        }
    }

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) {
            _voiceAvailability.value = VoiceAvailability(ttsReady = false)
            return
        }

        val engine = tts ?: return
        isInitialized = true
        engine.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build(),
        )
        engine.setOnUtteranceProgressListener(
            object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    if (isCurrentUtterance(utteranceId)) {
                        _isSpeaking.value = true
                    }
                }

                override fun onDone(utteranceId: String?) {
                    if (finishProgress(utteranceId)) return
                    if (isCurrentUtterance(utteranceId) && utteranceId?.endsWith("_last") == true) {
                        _isSpeaking.value = false
                        abandonAudioFocus()
                        onSpeechSequenceFinished?.invoke()
                    }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    if (finishProgress(utteranceId)) return
                    if (isCurrentUtterance(utteranceId)) {
                        _isSpeaking.value = false
                        abandonAudioFocus()
                    }
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    if (finishProgress(utteranceId)) return
                    if (isCurrentUtterance(utteranceId)) {
                        _isSpeaking.value = false
                        abandonAudioFocus()
                    }
                }
            },
        )

        bgScope.launch {
            probeOfflineVoices(engine)
            kotlinx.coroutines.withContext(Dispatchers.Main) {
                pendingSpeech?.let { (text, language) ->
                    pendingSpeech = null
                    if (!isTalkBackActive()) speakResult(text, language)
                }
            }
        }
    }

    fun isTalkBackActive(): Boolean = accessibilityManager?.isTouchExplorationEnabled == true

    fun refreshVoiceAvailability() {
        val engine = tts ?: return
        if (isInitialized) {
            bgScope.launch { probeOfflineVoices(engine) }
        }
    }

    /**
     * Speaks a single streamed sentence immediately as it arrives from native llama.cpp.
     * Uses QUEUE_FLUSH on the first sentence and QUEUE_ADD for seamless follow-up sentences.
     */
    @Synchronized
    fun speakStreamingSentence(sentence: String, language: AppLanguage, isFirst: Boolean) {
        val cleaned = SpeechTextFormatter.cleanForSpeech(sentence)
        if (isTalkBackActive() || cleaned.isEmpty() || !isInitialized) return
        val engine = tts ?: return
        if (isFirst) {
            stopInternal(abandonFocus = false)
            if (!applyLocale(engine, language)) return
            requestAudioFocus()
            activeStreamBatchId = utteranceCounter.incrementAndGet()
            activeBatchId = activeStreamBatchId
        } else if (activeStreamBatchId < 0) {
            if (!applyLocale(engine, language)) return
            requestAudioFocus()
            activeStreamBatchId = utteranceCounter.incrementAndGet()
            activeBatchId = activeStreamBatchId
        }
        val queueMode = if (isFirst) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
        val utteranceId = "vm_stream_${activeStreamBatchId}_${utteranceCounter.incrementAndGet()}"
        val rc = engine.speak(cleaned, queueMode, null, utteranceId)
        if (rc == TextToSpeech.ERROR) {
            _isSpeaking.value = false
            abandonAudioFocus()
        } else {
            _isSpeaking.value = true
        }
    }

    fun finishStreamingUtterance() {
        val engine = tts ?: return
        if (!isInitialized || activeStreamBatchId < 0) return
        val utteranceId = "vm_stream_${activeStreamBatchId}_last"
        if (engine.playSilentUtterance(120L, TextToSpeech.QUEUE_ADD, utteranceId) == TextToSpeech.ERROR) stop()
        activeStreamBatchId = -1
    }

    /**
     * Speaks a captured result or explicit user request using sentence-buffered chunks.
     * Single audio owner rule: callers only invoke this for captured results / explicit Listen,
     * letting TalkBack handle regular UI navigation labels.
     */
    @Synchronized
    fun speakResult(text: String, language: AppLanguage) {
        if (isTalkBackActive()) {
            @Suppress("DEPRECATION")
            val event = android.view.accessibility.AccessibilityEvent.obtain(
                android.view.accessibility.AccessibilityEvent.TYPE_ANNOUNCEMENT,
            )
            event.packageName = appContext.packageName
            event.text.add(text)
            if (accessibilityManager?.isEnabled == true) accessibilityManager.sendAccessibilityEvent(event)
            return
        }
        val sentences = SpeechTextFormatter.splitSentences(text)
        if (sentences.isEmpty()) return

        if (!isInitialized || !_voiceAvailability.value.ttsReady) {
            pendingSpeech = text to language
            return
        }

        val engine = tts ?: return
        stopInternal(abandonFocus = false)
        if (!applyLocale(engine, language)) return
        requestAudioFocus()

        val batchId = utteranceCounter.incrementAndGet()
        activeBatchId = batchId
        var anyOk = false
        sentences.forEachIndexed { index, sentence ->
            val isLast = index == sentences.lastIndex
            val utteranceId = "vm_${batchId}_${index}${if (isLast) "_last" else ""}"
            val queueMode = if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            if (engine.speak(sentence, queueMode, null, utteranceId) != TextToSpeech.ERROR) {
                anyOk = true
            }
        }
        if (anyOk) {
            _isSpeaking.value = true
        } else {
            _isSpeaking.value = false
            abandonAudioFocus()
        }
    }

    private fun isCurrentUtterance(utteranceId: String?): Boolean {
        if (utteranceId == null || activeBatchId < 0) return false
        return utteranceId.startsWith("vm_${activeBatchId}_") ||
            utteranceId.startsWith("vm_stream_${activeBatchId}_")
    }

    // A progress cue never ends a turn or opens the microphone.
    private var progressId: String? = null

    @Synchronized
    fun speakProgress(text: String, language: AppLanguage): Boolean {
        val engine = tts ?: return false
        if (!isInitialized || isTalkBackActive() || _isSpeaking.value || progressId != null ||
            !_voiceAvailability.value.ttsReady || !applyLocale(engine, language)) return false
        val id = "progress_" + utteranceCounter.incrementAndGet()
        progressId = id
        requestAudioFocus()
        if (engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, id) != TextToSpeech.ERROR) return true
        finishProgress(id)
        return false
    }

    @Synchronized
    private fun finishProgress(id: String?): Boolean {
        if (id == null || id != progressId) return false
        progressId = null
        abandonAudioFocus()
        return true
    }

    @Synchronized
    fun stopProgress() {
        if (progressId != null) stopInternal(abandonFocus = true)
    }

    @Synchronized
    fun stop() {
        pendingSpeech = null
        stopInternal(abandonFocus = true)
    }

    fun shutdown() {
        stop()
        bgScope.cancel()
        runCatching { tts?.shutdown() }
        tts = null
        isInitialized = false
    }

    private fun stopInternal(abandonFocus: Boolean) {
        progressId = null
        activeBatchId = -1
        activeStreamBatchId = -1
        runCatching { tts?.stop() }
        _isSpeaking.value = false
        if (abandonFocus) {
            abandonAudioFocus()
        }
    }

    private fun applyLocale(engine: TextToSpeech, language: AppLanguage): Boolean {
        val preferred = Locale.forLanguageTag(language.localeTag)
        val local = offlineVoices.firstOrNull { it.locale == preferred }
            ?: offlineVoices.firstOrNull { it.locale.language == preferred.language }
            ?: return false
        return engine.setVoice(local) == TextToSpeech.SUCCESS && engine.voice?.name == local.name
    }

    private fun probeOfflineVoices(engine: TextToSpeech) {
        val voices = runCatching { engine.voices }.getOrNull().orEmpty()
            .filterNot { it.isNetworkConnectionRequired || TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED in it.features.orEmpty() }
        offlineVoices = voices
        val enReady = voices.any { it.locale.language == "en" }
        val hiReady = voices.any { it.locale.language == "hi" }
        _voiceAvailability.value = VoiceAvailability(
            ttsReady = true,
            englishAvailable = enReady,
            hindiAvailable = hiReady,
        )
    }

    @Suppress("DEPRECATION")
    private fun requestAudioFocus() {
        val manager = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                .setOnAudioFocusChangeListener(audioFocusListener)
                .build()
            currentFocusRequest = request
            manager.requestAudioFocus(request)
        } else {
            manager.requestAudioFocus(
                audioFocusListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK,
            )
        }
    }

    @Suppress("DEPRECATION")
    private fun abandonAudioFocus() {
        val manager = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            currentFocusRequest?.let { manager.abandonAudioFocusRequest(it) }
            currentFocusRequest = null
        } else {
            manager.abandonAudioFocus(audioFocusListener)
        }
    }
}
