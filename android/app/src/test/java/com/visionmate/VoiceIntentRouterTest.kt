package com.visionmate

import com.visionmate.model.AppLanguage
import com.visionmate.voice.SpeechInputEngine
import com.visionmate.voice.VoiceIntent
import com.visionmate.voice.VoiceIntentRouter
import com.visionmate.voice.VoicePhase
import com.visionmate.voice.VoiceSessionController
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceIntentRouterTest {

    @Test
    fun stripsWakePrefixesInEnglishHinglishAndDevanagari() {
        assertEquals("what's in front of me?", VoiceIntentRouter.stripWakeWord("Hey Visi, what's in front of me?"))
        assertEquals("mere saamne kya hai?", VoiceIntentRouter.stripWakeWord("hey visi mere saamne kya hai?"))
        assertEquals("पढ़ो", VoiceIntentRouter.stripWakeWord("हे विज़ी, पढ़ो"))
        assertEquals("", VoiceIntentRouter.stripWakeWord("Hey Visi"))
    }

    @Test
    fun routesEnglishSceneOcrAndControlIntents() {
        assertEquals(
            VoiceIntent.DescribeScene,
            VoiceIntentRouter.route("Hey Visi, what's in front of me?", hasActiveScene = false, isOnResultScreen = false),
        )
        assertEquals(
            VoiceIntent.ReadText,
            VoiceIntentRouter.route("read what is written here", hasActiveScene = false, isOnResultScreen = false),
        )
        assertEquals(
            VoiceIntent.SetTorch(true),
            VoiceIntentRouter.route("turn on flashlight", hasActiveScene = false, isOnResultScreen = false),
        )
        assertEquals(
            VoiceIntent.SetTorch(false),
            VoiceIntentRouter.route("torch off", hasActiveScene = true, isOnResultScreen = true),
        )
        assertEquals(
            VoiceIntent.StopSpeaking,
            VoiceIntentRouter.route("stop", hasActiveScene = true, isOnResultScreen = true),
        )
        assertEquals(
            VoiceIntent.RepeatLast,
            VoiceIntentRouter.route("say that again", hasActiveScene = true, isOnResultScreen = true),
        )
        assertEquals(
            VoiceIntent.SwitchLanguage(AppLanguage.HINDI),
            VoiceIntentRouter.route("switch to hindi", hasActiveScene = false, isOnResultScreen = false),
        )
        assertEquals(
            VoiceIntent.GoToSleep,
            VoiceIntentRouter.route("go to sleep", hasActiveScene = false, isOnResultScreen = false),
        )
    }

    @Test
    fun routesHinglishAndDevanagariCommandsCorrectly() {
        assertEquals(
            VoiceIntent.DescribeScene,
            VoiceIntentRouter.route("Hey Visi mere saamne kya hai?", hasActiveScene = false, isOnResultScreen = false),
        )
        assertEquals(
            VoiceIntent.ReadText,
            VoiceIntentRouter.route("ispe kya likha hai", hasActiveScene = false, isOnResultScreen = false),
        )
        assertEquals(
            VoiceIntent.ReadText,
            VoiceIntentRouter.route("हे विज़ी, यह क्या लिखा है", hasActiveScene = false, isOnResultScreen = false),
        )
        assertEquals(
            VoiceIntent.SetTorch(true),
            VoiceIntentRouter.route("torch jalao", hasActiveScene = false, isOnResultScreen = false),
        )
        assertEquals(
            VoiceIntent.SwitchLanguage(AppLanguage.HINDI),
            VoiceIntentRouter.route("hindi mein bolo", hasActiveScene = false, isOnResultScreen = false),
        )
        assertEquals(
            VoiceIntent.StopSpeaking,
            VoiceIntentRouter.route("ruko", hasActiveScene = true, isOnResultScreen = true),
        )
    }

    @Test
    fun routesFollowUpQuestionsOnActiveResultWithoutRetaking() {
        val intent = VoiceIntentRouter.route(
            rawTranscript = "what color is it?",
            hasActiveScene = true,
            isOnResultScreen = true,
        )
        assertTrue(intent is VoiceIntent.FollowUp)
        assertEquals("what color is it?", (intent as VoiceIntent.FollowUp).question)

        val ocrFollowUp = VoiceIntentRouter.route(
            rawTranscript = "is there text written on it?",
            hasActiveScene = true,
            isOnResultScreen = true,
        )
        assertTrue(ocrFollowUp is VoiceIntent.FollowUp)

        // Explicit fresh scene phrase still triggers fresh capture
        val fresh = VoiceIntentRouter.route(
            rawTranscript = "what's in front of me now",
            hasActiveScene = true,
            isOnResultScreen = true,
        )
        assertEquals(VoiceIntent.DescribeScene, fresh)

        // Real user phrasing after moving: "what you see now?" / "ab kya dikh raha hai?" / ambiguous
        assertEquals(
            VoiceIntent.DescribeScene,
            VoiceIntentRouter.route("what you see now?", hasActiveScene = true, isOnResultScreen = true),
        )
        assertEquals(
            VoiceIntent.DescribeScene,
            VoiceIntentRouter.route("ab kya dikh raha hai", hasActiveScene = true, isOnResultScreen = true),
        )
        assertEquals(
            VoiceIntent.Retake,
            VoiceIntentRouter.route("look again", hasActiveScene = true, isOnResultScreen = true),
        )
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun sessionControllerPausesMicDuringSpeechAndReopensFollowUpWindow() = runTest {
        var starts = 0
        var cancels = 0
        val received = mutableListOf<VoiceIntent>()

        val fakeEngine = object : SpeechInputEngine {
            override val isOnDevicePreferred: Boolean = true
            override fun startListening(
                language: AppLanguage,
                onReady: () -> Unit,
                onPartialResult: (String) -> Unit,
                onFinalResult: (String) -> Unit,
                onNoSpeechOrTimeout: () -> Unit,
                onError: (String) -> Unit,
            ) {
                starts++
                onReady()
            }
            override fun stopListening() = Unit
            override fun cancel() { cancels++ }
            override fun destroy() = Unit
        }

        val controller = VoiceSessionController(
            speechEngine = fakeEngine,
            scope = backgroundScope,
            onIntent = { received.add(it) },
            onPlayWakeChime = {},
            hasActiveSceneProvider = { true },
            isOnResultScreenProvider = { true },
            isTalkBackActiveProvider = { false },
            currentLanguageProvider = { AppLanguage.ENGLISH },
        )

        controller.setHasMicPermission(true)
        controller.setAutoListenEnabled(true)
        controller.startListening(isFollowUp = false, playChime = false)
        assertEquals(VoicePhase.LISTENING, controller.voiceState.value.phase)
        assertEquals(1, starts)

        controller.onAssistantStartedSpeaking()
        assertEquals(VoicePhase.SPEAKING, controller.voiceState.value.phase)
        assertTrue(cancels >= 1)

        controller.onAssistantFinishedSpeaking()
        advanceTimeBy(VoiceSessionController.ECHO_GUARD_DELAY_MS + 50L)
        runCurrent()
        assertEquals(VoicePhase.FOLLOW_UP_WINDOW, controller.voiceState.value.phase)
        assertEquals(2, starts)
    }
}
