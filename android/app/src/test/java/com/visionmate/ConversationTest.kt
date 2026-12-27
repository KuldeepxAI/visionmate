package com.visionmate

import com.visionmate.camera.SteadyFrame
import com.visionmate.model.AppLanguage
import com.visionmate.model.CaptureMode
import com.visionmate.model.CaptureResultItem
import com.visionmate.model.ConversationMessage
import com.visionmate.scene.LlamaSceneEngine
import com.visionmate.voice.*
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ConversationTest {
    @Test fun questionsSurviveFreshCapture() {
        for (q in listOf("Where's my mug?", "Is it open?", "What is on the left?",
            "Mera cup kahan hai", "इसका रंग क्या है", "Is the light on?", "बस कितने बजे आएगी")) {
            assertEquals(VoiceIntent.AskFresh(q), VoiceIntentRouter.route(q, false, false))
            assertEquals(VoiceIntent.FollowUp(q), VoiceIntentRouter.route(q, true, true))
            assertTrue(LlamaSceneEngine.promptFor(q).contains(q))
        }
        assertEquals(LlamaSceneEngine.DESCRIBE_USER_PROMPT, LlamaSceneEngine.promptFor(null))
    }

    @Test fun controlsAndEvidenceSelectionAreIndependentOfScreen() {
        val cases = mapOf(
            "Where is my mug now?" to VoiceIntent.AskFresh("Where is my mug now?"),
            "Read the label" to VoiceIntent.ReadText, "Read this now" to VoiceIntent.ReadText,
            "look again" to VoiceIntent.Retake, "stop listening" to VoiceIntent.GoToSleep,
            "How much is it?" to VoiceIntent.Price, "MRP kitna hai?" to VoiceIntent.Price,
            "इसका दाम क्या है?" to VoiceIntent.Price, "Is it safe to cross?" to VoiceIntent.SafetyLimit,
            "ये दवा ले लूँ?" to VoiceIntent.MedicationLimit, "गोली कितनी लूँ?" to VoiceIntent.MedicationLimit,
            "एमआरपी क्या है" to VoiceIntent.Price, "again" to VoiceIntent.RepeatLast,
        )
        for ((q, intent) in cases) for (cached in listOf(true, false)) {
            assertEquals(q, intent, VoiceIntentRouter.route(q, cached, cached))
        }
    }

    @Test fun readerUsesLiteralEvidenceAndDoesNotGuess() {
        val reader = DocumentReader()
        val en = AppLanguage.ENGLISH
        reader.reset("Tea\n200 g\nMRP ₹120")
        assertEquals("MRP ₹120", reader.price(en))
        assertEquals("Tea", reader.move(0, en))
        assertEquals("200 g", reader.move(1, en))
        assertEquals("Tea", reader.move(-1, en))
        reader.reset("MRP 150\nRs. 90")
        assertTrue(reader.price(en).contains("can't"))
        reader.reset("200 g")
        assertTrue(reader.price(en).contains("can't"))
    }

    @Test fun replaySkipsAnUnansweredQuestion() {
        val result = CaptureResultItem(1, CaptureMode.DESCRIBE_SCENE, AppLanguage.ENGLISH, "A mug", "test", 0,
            followUpHistory = listOf(ConversationMessage(false, "Blue"), ConversationMessage(true, "Where?")))
        assertEquals("Blue", result.latestAnswer())
    }

    @Test fun motionRestartsStabilityWindow() {
        val steady = SteadyFrame()
        assertFalse(steady.accept(intArrayOf(44, 50)))
        assertFalse(steady.accept(intArrayOf(43, 49)))
        assertFalse(steady.accept(intArrayOf(200, 180)))
        assertFalse(steady.accept(intArrayOf(201, 184)))
        assertTrue(steady.accept(intArrayOf(200, 179)))
    }

    private class Mic : SpeechInputEngine {
        override val isOnDevicePreferred = true
        var starts = 0
        lateinit var ready: () -> Unit
        lateinit var silence: () -> Unit
        lateinit var result: (String) -> Unit
        override fun startListening(language: AppLanguage, onReady: () -> Unit,
            onPartialResult: (String) -> Unit, onFinalResult: (String) -> Unit,
            onNoSpeechOrTimeout: () -> Unit, onError: (String) -> Unit) {
            starts++
            ready = onReady
            silence = onNoSpeechOrTimeout
            result = onFinalResult
        }
        override fun stopListening() = Unit
        override fun cancel() = Unit
        override fun destroy() = Unit
    }

    @Test fun lateCallbacksAndSleepCannotOpenAnotherTurn() = runTest {
        val mic = Mic()
        var chimes = 0
        var intents = 0
        val session = VoiceSessionController(mic, backgroundScope, { intents++ }, { chimes++ },
            { false }, { false }, { false }, { AppLanguage.ENGLISH })
        session.setHasMicPermission(true)
        session.startListening()
        assertEquals(0, chimes)
        val stale = mic.result
        session.startListening()
        stale("turn on torch")
        assertEquals(0, intents)
        mic.ready()
        assertEquals(1, chimes)
        session.pauseListening()
        session.onAssistantFinishedSpeaking()
        advanceTimeBy(1000)
        assertEquals(2, mic.starts)
    }

    @Test fun onlyOneSilentRetryAndNoAutomaticMicWithTalkBack() = runTest {
        val mic = Mic()
        var talkBack = false
        val session = VoiceSessionController(mic, backgroundScope, {}, {},
            { true }, { true }, { talkBack }, { AppLanguage.HINDI })
        session.setHasMicPermission(true)
        session.startListening(isFollowUp = true)
        mic.ready()
        mic.silence()
        advanceTimeBy(500)
        assertEquals(2, mic.starts)
        mic.ready()
        mic.silence()
        advanceTimeBy(1000)
        assertEquals(2, mic.starts)
        session.startListening()
        session.onAssistantStartedSpeaking()
        session.onAssistantFinishedSpeaking()
        talkBack = true
        advanceTimeBy(1000)
        assertEquals(3, mic.starts)
    }
}
