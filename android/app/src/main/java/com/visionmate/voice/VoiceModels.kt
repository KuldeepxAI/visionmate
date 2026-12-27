package com.visionmate.voice

import com.visionmate.model.AppLanguage

enum class VoicePhase {
    IDLE, STARTING,
    LISTENING,
    FOLLOW_UP_WINDOW,
    CAPTURING,
    THINKING,
    SPEAKING,
    PAUSED,
}

data class VoiceUiState(
    val phase: VoicePhase = VoicePhase.IDLE,
    val partialTranscript: String = "",
    val lastHeardText: String = "",
    val autoListenEnabled: Boolean = true,
    val hasMicPermission: Boolean = false,
    val isUsingOnDeviceStt: Boolean = false,
    val statusHint: String = "",
)

/**
 * Deterministic intents parsed from English, Hindi (Devanagari), or Romanized Hinglish speech.
 */
sealed interface VoiceIntent {
    data class AskFresh(val question: String) : VoiceIntent
    data class FindPrint(val target: String, val fresh: Boolean, val hinglish: Boolean = false) : VoiceIntent
    data class PrintedDate(val query: String, val fresh: Boolean) : VoiceIntent
    data object MedicationLimit : VoiceIntent
    data class ProgressSpeech(val enabled: Boolean) : VoiceIntent
    data object CheckView : VoiceIntent
    data object FreshPrice : VoiceIntent
    data object Price : VoiceIntent
    data object SafetyLimit : VoiceIntent
    data class ReadLine(val step: Int) : VoiceIntent
    data object DescribeScene : VoiceIntent
    data object ReadText : VoiceIntent
    data class FollowUp(val question: String) : VoiceIntent
    data class SetTorch(val enabled: Boolean) : VoiceIntent
    data class SwitchLanguage(val language: AppLanguage) : VoiceIntent
    data object StopSpeaking : VoiceIntent
    data object RepeatLast : VoiceIntent
    data object Retake : VoiceIntent
    data object GoToSleep : VoiceIntent
}
