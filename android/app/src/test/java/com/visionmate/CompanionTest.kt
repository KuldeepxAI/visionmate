package com.visionmate

import com.visionmate.model.AppLanguage
import com.visionmate.scene.LlamaSceneEngine
import com.visionmate.voice.Companion
import com.visionmate.voice.DocumentReader
import com.visionmate.voice.VoiceIntent
import com.visionmate.voice.VoiceIntentRouter
import org.junit.Assert.*
import org.junit.Test

class CompanionTest {
    private val en = AppLanguage.ENGLISH
    private val hi = AppLanguage.HINDI
    private val dialogue = Companion()

    private fun question(text: String) = (dialogue.plan(text, en) as Companion.Turn.Look).question
    private fun reply(text: String) = (dialogue.plan(text, en) as Companion.Turn.Reply).text

    @Test fun bottleConversationResolvesAndRepairs() {
        dialogue.observe("A clear plastic bottle, a laptop, and a plaid blanket.", null)
        val clarification = reply("put what colour is it")
        assertTrue(clarification.contains("bottle") && clarification.contains("blanket"))
        assertEquals("What color is the bottle?", question("the bottle"))
        assertEquals("Where is the bottle in the picture?", question("where is it?"))
        assertEquals("Where is the laptop in the picture?", question("Nahi, laptop"))
        assertEquals("What color is the laptop?", question("iska rang kya hai"))
    }

    @Test fun replacementPhotoCannotReuseTheOldFocus() {
        dialogue.observe("a phone and a bottle", "Where is the bottle?")
        assertTrue(question("where is it").contains("bottle"))
        dialogue.observe("A cup and a door", null)
        assertFalse(reply("what colour is it").contains("bottle"))
        assertTrue(question("cup").contains("cup"))
        dialogue.reset()
        assertFalse(reply("what color is it").contains("cup"))
    }

    @Test fun hinglishAndHindi() {
        assertEquals("Where is the blue object in the picture?", question("Neela wala kidhar hai?"))
        assertEquals("Where is the blue object in the picture?", question("नीला वाला कहाँ है?"))
        assertEquals("Where is the key in the picture?", question("Meri chabi kahan hai?"))
        assertEquals("What color is the bottle?", question("बोतल का रंग क्या है"))
        assertEquals("Is the door open or closed?", question("darwaza khula hai?"))
        dialogue.observe("एक बोतल और एक किताब", null)
        assertTrue((dialogue.plan("इसका रंग क्या है", hi) as Companion.Turn.Reply).text.contains("किताब"))
    }

    @Test fun substanceClaimsAndCasualConversationNeedNoModel() {
        for (q in listOf("as water or not", "Is there water?", "Is it milk?", "paani hai?", "इसमें पानी है?")) {
            assertTrue(reply(q).contains("can't tell"))
        }
        assertTrue(question("Where is the water bottle?").contains("bottle"))
        assertEquals("Anytime.", reply("thanks"))
        assertTrue(reply("hello").contains("here"))
        assertFalse(LlamaSceneEngine.grounded("A bottle filled with water.").contains("water"))
    }

    @Test fun literalDatesOnly() {
        val reader = DocumentReader()
        reader.reset("Late City Edition\nMonday, July 21, 1969")
        assertTrue(reader.date("What date is it?", en).contains("July 21, 1969"))
        assertFalse(reader.date("expiry date?", en).contains("1969"))
        reader.reset("Made 12/01/2025\nEXP 01/02/2027")
        assertTrue(reader.date("expiry date", en).contains("01/02/2027"))
        assertTrue(reader.date("date", en).contains("can't"))
        reader.reset("Late city edition")
        assertTrue(reader.date("date", en).contains("can't"))
        assertTrue(VoiceIntentRouter.route("expiry date kya hai", true, true) is VoiceIntent.PrintedDate)
    }

    @Test fun repairSupportsOtherAndNewTarget() {
        dialogue.observe("A cup and a phone", "What color is the phone?")
        assertEquals("What color is the cup?", question("aur doosra wala"))
        assertTrue(question("bhai mera charger kidhar hai").contains("charger"))
        assertTrue(question("laal bottle kahan hai").contains("red bottle"))
        assertTrue(VoiceIntentRouter.route("price now", true, true) == VoiceIntent.FreshPrice)
        assertTrue(VoiceIntentRouter.route("help me aim", false, false) == VoiceIntent.CheckView)
        assertTrue(LlamaSceneEngine.followUpPrompt("What color is the car in this picture?").contains("car visible"))
    }

    @Test fun selectByOrderThenSwitchAndReturn() {
        dialogue.observe("A laptop, a bottle and a phone.", null)
        assertTrue(reply("iska rang kya hai").contains("bottle"))
        assertEquals("What color is the bottle?", question("second one"))
        assertEquals("What color is the laptop?", question("aur laptop?"))
        assertEquals("What color is the bottle?", question("pehle wala"))
        assertEquals("Where is the bottle in the picture?", question("aur woh kidhar h"))
        assertEquals("Where are the glasses in the picture?", question("mera chashma dhundo"))
    }

    @Test fun answersAreScopedToLanguageAndObservation() {
        val q = "What color is the mug?"
        dialogue.remember(q, en, "Red.")
        assertNull(dialogue.recall(q, hi))
        assertEquals("Red.", dialogue.recall(q, en))
        dialogue.remember("what about it?", en, "A cup.")
        assertNull(dialogue.recall("what about it?", en))
        dialogue.observe("A different mug", null)
        assertNull(dialogue.recall(q, en))
    }

    @Test fun printedWordsUseOnlyLiteralEvidence() {
        val reader = DocumentReader()
        val targets = com.visionmate.voice.PrintTargets
        val tea = targets.hit("TEA", .8f)!!
        val coffee = targets.hit("Coffee", .1f)!!
        assertNull(targets.hit("teapot", .1f))
        reader.reset("TEA 200 g\nCOFFEE 250 g", listOf(tea, coffee))
        assertTrue(reader.find("tea", en).contains("right"))
        assertTrue(reader.find("coffee", en).contains("left"))
        assertTrue(reader.find("quantity", en).contains("show"))
        reader.reset("200 g", listOf(tea, tea))
        assertTrue(reader.find("tea", en).contains("more than once"))
        assertEquals("200 g", reader.find("quantity", en))
        reader.reset()
        assertFalse(reader.find("tea", en).contains("right"))
    }

    @Test fun printedRequestsRespectFreshnessAndSafety() {
        fun route(q: String) = VoiceIntentRouter.route(q, true, true)
        assertEquals(VoiceIntent.FindPrint("tea", false, true), route("Chai kidhar hai?"))
        assertEquals(VoiceIntent.FindPrint("coffee", true), route("Which one is coffee now?"))
        assertEquals(VoiceIntent.FindPrint("quantity", false, true), route("kitne gram hai"))
        assertEquals(VoiceIntent.MedicationLimit, route("medicine kitne gram hai"))
    }

    @Test fun twoLabelsDoNotShareOnePrice() {
        val reader = DocumentReader()
        val targets = com.visionmate.voice.PrintTargets
        reader.reset("Tea 200 g\nCoffee\nMRP Rs. 120", listOf(targets.hit("tea", .15f)!!, targets.hit("coffee", .8f)!!))
        assertTrue(reader.find("tea", en).contains("left"))
        assertTrue(reader.find(targets.continuation("Aur doosra?")!!, en).contains("right"))
        assertFalse(reader.price(en).contains("120"))
        assertFalse(reader.find("quantity", en).contains("200"))
        reader.reset("Rs. 50 Rs. 120")
        assertFalse(reader.isDiscussingLabel)
        assertFalse(reader.price(en).contains("120"))
    }

    @Test fun brightnessAndMotion() {
        val frame = com.visionmate.camera.SteadyFrame()
        assertEquals(com.visionmate.camera.ViewCheck.DARK, frame.check(intArrayOf(15)))
        assertEquals(com.visionmate.camera.ViewCheck.BRIGHT, frame.check(intArrayOf(250)))
        assertEquals(com.visionmate.camera.ViewCheck.MOVING, frame.check(intArrayOf(100)))
        frame.check(intArrayOf(97))
        assertEquals(com.visionmate.camera.ViewCheck.STEADY, frame.check(intArrayOf(99)))
    }

    @Test fun unknownSubjectsRemainInQuestion() {
        dialogue.observe("a book", null)
        assertEquals("What colour is the umbrella?", question("What colour is the umbrella?"))
        assertEquals("What is on the left?", question("What is on the left?"))
    }
}
