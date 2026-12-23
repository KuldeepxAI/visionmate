package com.visionmate

import com.visionmate.tts.SpeechTextFormatter
import org.junit.Assert.assertEquals
import org.junit.Test

class SpeechTextFormatterTest {

    @Test
    fun preservesDosageDecimalsCurrencyAndAbbreviations() {
        val input = "Take 2.5 mg after meals. Price is ₹12.50 per strip. Consult Dr. Sharma today!"
        val sentences = SpeechTextFormatter.splitSentences(input)

        assertEquals(
            listOf(
                "Take 2.5 mg after meals.",
                "Price is ₹12.50 per strip.",
                "Consult Dr. Sharma today!",
            ),
            sentences,
        )
    }

    @Test
    fun splitsHindiSentencesOnPurnaViram() {
        val input = "यह दवा दिन में दो बार लें। कीमत ₹45.50 है।"
        val sentences = SpeechTextFormatter.splitSentences(input)

        assertEquals(
            listOf(
                "यह दवा दिन में दो बार लें।",
                "कीमत ₹45.50 है।",
            ),
            sentences,
        )
    }

    @Test
    fun stripsMarkdownHeadersBoldAndBullets() {
        val input = "## **Medicine Label**\n- Take **1 tablet** daily\n* Keep dry"
        val cleaned = SpeechTextFormatter.cleanForSpeech(input)

        assertEquals("Medicine Label\nTake 1 tablet daily\nKeep dry", cleaned)
    }
}
