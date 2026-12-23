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
 * - Pauses mic cleanly while VisionMate speaks (zero self-echo!)
 * - Automatically opens an 8-second follow-up listening window right after speech finishes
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
    private var consecutiveSilences = 0

    fun setHasMicPermission(granted: Boolean) {
        _voiceState.update { it.copy(hasMicPermission = granted) }
    }

    fun setAutoListenEnabled(enabled: Boolean) {
        _voiceState.update { it.copy(autoListenEnabled = enabled) }
        if (!enabled) {
            pauseListening()
        }
    }

    fun startListening(isFollowUp: Boolean = false, playChime: Boolean = true) {
        val snapshot = _voiceState.value
        if (!snapshot.hasMicPermission) {
            _voiceState.update { it.copy(phase = VoicePhase.IDLE, partialTranscript = "") }
            return
        }

        followUpTimerJob?.cancel()
        if (playChime) onPlayWakeChime()

        val language = currentLanguageProvider()
        _voiceState.update {
            it.copy(
                phase = if (isFollowUp) VoicePhase.FOLLOW_UP_WINDOW else VoicePhase.LISTENING,
                partialTranscript = "",
                isUsingOnDeviceStt = speechEngine.isOnDevicePreferred,
                statusHint = when {
                    isFollowUp && language == AppLanguage.HINDI -> "कोई और सवाल पूछें…"
                    isFollowUp -> "Ask a follow-up…"
                    language == AppLanguage.HINDI -> "सुन रहा हूँ…"
                    else -> "Listening…"
                },
            )
        }

        speechEngine.startListening(
            language = language,
            onPartialResult = { partial ->
                _voiceState.update { it.copy(partialTranscript = partial) }
            },
            onFinalResult = { transcript ->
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
            onNoSpeechOrTimeout = {
                consecutiveSilences++
                if (isFollowUp && consecutiveSilences < MAX_SILENT_WINDOWS && !isTalkBackActiveProvider()) {
                    // Gently offer one more brief moment only once before resting
                    _voiceState.update { it.copy(phase = VoicePhase.IDLE, partialTranscript = "", statusHint = "") }
                } else {
                    consecutiveSilences = 0
                    _voiceState.update { it.copy(phase = VoicePhase.IDLE, partialTranscript = "", statusHint = "") }
                }
            },
            onError = { message ->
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
        followUpTimerJob?.cancel()
        speechEngine.cancel()
        _voiceState.update {
            it.copy(phase = VoicePhase.THINKING, partialTranscript = "")
        }
    }

    fun onAssistantStartedSpeaking() {
        followUpTimerJob?.cancel()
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
        if (!state.autoListenEnabled || !state.hasMicPermission || isTalkBackActiveProvider()) {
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
            startListening(isFollowUp = true, playChime = true)
        }
    }

    fun pauseListening() {
        followUpTimerJob?.cancel()
        speechEngine.cancel()
        consecutiveSilences = 0
        _voiceState.update {
            it.copy(
                phase = VoicePhase.IDLE,
                partialTranscript = "",
                statusHint = "",
            )
        }
    }

    fun release() {
        followUpTimerJob?.cancel()
        speechEngine.destroy()
    }

    companion object {
        const val ECHO_GUARD_DELAY_MS: Long = 450L
        const val MAX_SILENT_WINDOWS: Int = 2
    }
}
