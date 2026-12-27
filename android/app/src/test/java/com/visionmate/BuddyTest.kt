package com.visionmate

import com.visionmate.model.AppLanguage
import com.visionmate.voice.BuddySpeech
import com.visionmate.voice.Companion
import com.visionmate.voice.VoiceIntent
import com.visionmate.voice.VoiceIntentRouter
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BuddyTest {
    private val buddy = Companion()
    private val en = AppLanguage.ENGLISH
    private fun ask(q: String) = (buddy.plan(q, en) as Companion.Turn.Look).question
    private fun reply(q: String) = (buddy.plan(q, en) as Companion.Turn.Reply).text

    @Test fun cueFiresOnceAndOnlyForCurrentSlowRequest() = runTest {
        var active = true
        var cues = 0
        val first = BuddySpeech.schedule(this, { active }) { cues++ }
        advanceTimeBy(1200)
        assertEquals(0, cues)
        first.cancel()
        BuddySpeech.schedule(this, { active }) { cues++ }
        active = false
        advanceTimeBy(2000)
        assertEquals(0, cues)
        active = true
        BuddySpeech.schedule(this, { active }) { cues++ }
        advanceTimeBy(1250)
        runCurrent()
        assertEquals(1, cues)
        advanceTimeBy(9000)
        assertEquals(1, cues)
    }

    @Test fun correctTargetAcrossInterruptions() {
        buddy.observe("a phone, bottle and laptop", null)
        assertTrue(ask("yaar bottle kidhr h?").contains("bottle"))
        reply("thanks")
        assertEquals("Where is the laptop in the picture?", ask("bottle nhi, laptop"))
        assertTrue(ask("kis taraf?").contains("laptop"))
        assertTrue(ask("aur phone?").contains("phone"))
        val recap = reply("kya kya dekha tha")
        assertTrue(listOf("phone", "laptop", "bottle").all { recap.contains(it) })
        buddy.reset()
        assertFalse(reply("kya kya dekha").contains("phone"))
    }

    @Test fun wrongAnswerIsEvicted() {
        buddy.observe("A mug", null)
        val q = ask("iska rang kya hai")
        buddy.remember(q, en, "Red.")
        assertTrue(reply("galat hai").contains("dobara"))
        assertNull(buddy.recall(q, en))
        assertEquals(q, ask("mug"))
    }

    @Test fun normalizeControlsBeforeRouting() {
        fun route(q: String) = VoiceIntentRouter.route(q, true, true)
        assertEquals(VoiceIntent.Retake, route("arey yaar fir se dekho na"))
        assertEquals(VoiceIntent.RepeatLast, route("bhai phir se bolo na"))
        assertEquals(VoiceIntent.GoToSleep, route("yaar bas karo"))
        assertEquals(VoiceIntent.MedicationLimit, route("zara dawai ka daam bata do"))
        assertEquals(VoiceIntent.SafetyLimit, route("bhai rasta saaf hai kya"))
        assertTrue(ask("meri chaabhi kidr h").contains("key"))
    }

    @Test fun preserveQualifications() {
        assertEquals("Blue hai.", BuddySpeech.render("It's blue.", true))
        assertTrue(BuddySpeech.render("It is on the left side of the image.", true).contains("left taraf"))
        for (s in listOf("It might be blue.", "It is not blue.", "On the left of the door.", "It is red. I'm unsure."))
            assertEquals(s, BuddySpeech.render(s, true))
        assertEquals("Blue.", BuddySpeech.render("Blue.", false))
    }

    @Test fun spokenPreferencesAreSeparateFromEndingOrRetaking() {
        fun route(s: String) = VoiceIntentRouter.route(s, true, true)
        assertEquals(VoiceIntent.ProgressSpeech(false), route("seedha jawab do"))
        assertEquals(VoiceIntent.ProgressSpeech(true), route("give me updates"))
        assertEquals(VoiceIntent.RepeatLast, route("ek baar aur"))
        assertEquals(VoiceIntent.Retake, route("look again"))
        assertEquals(VoiceIntent.GoToSleep, route("stop listening"))
    }

    @Test fun supportsBothScriptsWithoutLosingCorrections() {
        buddy.observe("A bag and a phone", null)
        assertTrue(ask("बैग कहाँ है").contains("bag"))
        assertEquals("Where is the phone in the picture?", ask("बैग नहीं फोन"))
        assertTrue(ask("किस तरफ").contains("phone"))
        assertTrue(BuddySpeech.hints(AppLanguage.HINDI).contains("अगली लाइन"))
        assertTrue(BuddySpeech.hints(en).contains("kidhar hai"))
    }

    @Test fun cuesMatchCaptureAndLanguage() {
        assertFalse(BuddySpeech.cue(en, false, true).contains("lower"))
        assertTrue(BuddySpeech.cue(en, true, false).contains("neeche"))
        assertTrue(BuddySpeech.cue(AppLanguage.HINDI, true, false).contains("फ़ोटो"))
        assertTrue(BuddySpeech.render("In the photo, I can read tea on the left.", true).startsWith("Left pe"))
    }

    @Test fun clarificationStaysWithinSpokenList() {
        buddy.observe("A mug and a phone", null)
        reply("what color is it")
        assertTrue(reply("third one").contains("many"))
        assertTrue(ask("second one").contains("phone"))
        assertTrue(ask("aur batao").contains("phone"))
    }
}
