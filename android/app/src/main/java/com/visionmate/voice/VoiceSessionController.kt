package com.visionmate.voice

import com.visionmate.model.AppLanguage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Coordinates the hands-free Visi Live conversational loop:
 * - Pauses mic cleanly while VisionMate speaks
 * - Automatically opens a bounded follow-up listening window right after speech finishes
 * - Sleeps gently after 2 consecutive silent windows to save battery
 * - Supports instant single-tap / voice-button barge-in anytime
 */
class VoiceSessionController(
    private val speechEngine: SpeechInputEngine,
    private val scope: CoroutineScope,
    private val onIntent: (VoiceIntent) -> Unit,
    private val onPlayWakeChime: () -> Unit,
    private val hasActiveSceneProvider: () -> Boolean,
    private val isOnResultScreenProvider: () -> Boolean,
    private val isTalkBackActiveProvider: () -> Boolean,
    private val currentLanguageProvider: () -> AppLanguage,
) {
    private val _voiceState = MutableStateFlow(VoiceUiState())
    val voiceState: StateFlow<VoiceUiState> = _voiceState.asStateFlow()

    private var followUpTimerJob: Job? = null
    private var generation = 0L
    private var listeningTimeout: Job? = null
    private var sessionOpen = false
    private fun invalidate() {
        generation++
        listeningTimeout?.cancel()
        followUpTimerJob?.cancel()
    }

    private var consecutiveSilences = 0

    fun setHasMicPermission(granted: Boolean) {
        if (!granted) pauseListening()
        _voiceState.update { it.copy(hasMicPermission = granted) }
    }

    fun setAutoListenEnabled(enabled: Boolean) {
        _voiceState.update { it.copy(autoListenEnabled = enabled) }
        if (!enabled && followUpTimerJob?.isActive == true) {
            pauseListening()
        }
    }

    fun startListening(isFollowUp: Boolean = false, playChime: Boolean = true) {
        val snapshot = _voiceState.value
        if (!snapshot.hasMicPermission) {
            _voiceState.update { it.copy(phase = VoicePhase.IDLE, partialTranscript = "") }
            return
        }

        invalidate()
        sessionOpen = true
        if (!isFollowUp) consecutiveSilences = 0
        val id = generation

        val language = currentLanguageProvider()
        _voiceState.update {
            it.copy(
                phase = VoicePhase.STARTING,
                partialTranscript = "",
                statusHint = if (language == AppLanguage.HINDI) "माइक शुरू हो रहा है…" else "Starting microphone…",
            )
        }
        fun silence() {
            if (generation != id) return
            invalidate()
            speechEngine.cancel()
            _voiceState.update { it.copy(phase = VoicePhase.IDLE, partialTranscript = "", statusHint = "") }
            if (isFollowUp && ++consecutiveSilences < MAX_SILENT_WINDOWS && !isTalkBackActiveProvider()) {
                onAssistantFinishedSpeaking()
            } else {
                sessionOpen = false
                consecutiveSilences = 0
            }
        }
        listeningTimeout = scope.launch {
            delay(5_000)
            if (generation == id) {
                pauseListening()
                _voiceState.update { it.copy(statusHint = "Microphone unavailable. Try again.") }
            }
        }
        speechEngine.startListening(
            language = language,
            onReady = {
                if (id == generation) {
                    listeningTimeout?.cancel()
                    _voiceState.update { it.copy(
                        phase = if (isFollowUp) VoicePhase.FOLLOW_UP_WINDOW else VoicePhase.LISTENING,
                        isUsingOnDeviceStt = speechEngine.isOnDevicePreferred, statusHint = "",
                    ) }
                    if (playChime) onPlayWakeChime()
                    listeningTimeout = scope.launch { delay(15_000); silence() }
                }
            },
            onPartialResult = { partial ->
                if (id == generation) _voiceState.update { it.copy(partialTranscript = partial) }
            },
            onFinalResult = final@{ transcript ->
                if (id != generation) return@final
                invalidate()
                consecutiveSilences = 0
                val intent = VoiceIntentRouter.route(
                    rawTranscript = transcript,
                    hasActiveScene = hasActiveSceneProvider(),
                    isOnResultScreen = isOnResultScreenProvider(),
                )
                _voiceState.update {
                    it.copy(
                        phase = VoicePhase.THINKING,
                        lastHeardText = transcript,
                        partialTranscript = "",
                        statusHint = "",
                    )
                }
                onIntent(intent)
            },
            onNoSpeechOrTimeout = ::silence,
            onError = error@{ message ->
                if (id != generation) return@error
                invalidate()
                sessionOpen = false
                consecutiveSilences = 0
                _voiceState.update {
                    it.copy(
                        phase = VoicePhase.IDLE,
                        partialTranscript = "",
                        statusHint = message,
                    )
                }
            },
        )
    }

    fun onAssistantStartedProcessing() {
        invalidate()
        speechEngine.cancel()
        _voiceState.update {
            it.copy(phase = VoicePhase.THINKING, partialTranscript = "")
        }
    }

    fun onAssistantStartedSpeaking() {
        invalidate()
        speechEngine.cancel()
        _voiceState.update {
            it.copy(phase = VoicePhase.SPEAKING, partialTranscript = "")
        }
    }

    /**
     * Called by TtsController when the last spoken sentence finishes.
     * Automatically re-opens the hands-free follow-up mic window unless TalkBack owns audio
     * or user disabled auto-listen.
     */
    fun onAssistantFinishedSpeaking() {
        val state = _voiceState.value
        if (!sessionOpen || !state.autoListenEnabled || !state.hasMicPermission || isTalkBackActiveProvider()) {
            _voiceState.update { it.copy(phase = VoicePhase.IDLE, partialTranscript = "") }
            return
        }
        if (consecutiveSilences >= MAX_SILENT_WINDOWS) {
            consecutiveSilences = 0
            _voiceState.update { it.copy(phase = VoicePhase.IDLE, partialTranscript = "") }
            return
        }

        // Small tail gap (450 ms) prevents picking up speaker echo reverb in small rooms
        followUpTimerJob?.cancel()
        followUpTimerJob = scope.launch {
            delay(ECHO_GUARD_DELAY_MS)
            if (sessionOpen && !isTalkBackActiveProvider()) startListening(isFollowUp = true, playChime = true)
        }
    }

    fun pauseListening() {
        sessionOpen = false
        invalidate()
        speechEngine.cancel()
        consecutiveSilences = 0
        _voiceState.update {
            it.copy(
                phase = VoicePhase.IDLE,
                lastHeardText = "",
                partialTranscript = "",
                statusHint = "",
            )
        }
    }

    fun release() {
        pauseListening()
        followUpTimerJob?.cancel()
        speechEngine.destroy()
    }

    companion object {
        const val ECHO_GUARD_DELAY_MS: Long = 450L
        const val MAX_SILENT_WINDOWS: Int = 2
    }
}
