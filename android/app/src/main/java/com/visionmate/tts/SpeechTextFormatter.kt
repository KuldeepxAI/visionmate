package com.visionmate.tts

import com.visionmate.model.AppLanguage

/**
 * Cleans markdown and splits long OCR or scene descriptions into natural speech chunks
 * without breaking decimals (2.5 mg, ₹12.50), abbreviations (Dr., Rs.), or Hindi purna viram (।).
 */
object SpeechTextFormatter {

    private val ABBREVIATIONS = setOf(
        "dr.", "mr.", "mrs.", "ms.", "st.", "rs.", "no.", "prof.", "jr.", "sr.", "vs.", "etc.", "e.g.", "i.e.",
    )

    private val MARKDOWN_HEADER_REGEX = Regex("(?m)^\\s{0,3}#{1,6}\\s+")
    private val MARKDOWN_BULLET_REGEX = Regex("(?m)^\\s*[-*•]\\s+")
    private val MARKDOWN_INLINE_REGEX = Regex("(\\*\\*|__|`|~~)")
    private val MULTI_SPACE_REGEX = Regex("[ \\t]+")

    fun cleanForSpeech(rawText: String): String {
        if (rawText.isBlank()) return ""
        return rawText
            .replace("\r\n", "\n")
            .replace(MARKDOWN_HEADER_REGEX, "")
            .replace(MARKDOWN_BULLET_REGEX, "")
            .replace(MARKDOWN_INLINE_REGEX, "")
            .replace(MULTI_SPACE_REGEX, " ")
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
    }

    /**
     * Splits text into spoken sentences ONLY when punctuation [.!?।] is followed by
     * whitespace or end-of-string, preserving decimals (2.5 mg, ₹12.50) and abbreviations (Dr.).
     */
    fun splitSentences(rawText: String): List<String> {
        val cleaned = cleanForSpeech(rawText)
        if (cleaned.isEmpty()) return emptyList()

        val sentences = mutableListOf<String>()
        for (paragraph in cleaned.split('\n')) {
            val trimmed = paragraph.trim()
            if (trimmed.isEmpty()) continue

            val buffer = StringBuilder()
            var i = 0
            while (i < trimmed.length) {
                val ch = trimmed[i]
                buffer.append(ch)

                val isTerminator = ch == '.' || ch == '!' || ch == '?' || ch == '\u0964'
                val nextIsBoundary = (i == trimmed.lastIndex) || trimmed[i + 1].isWhitespace()

                if (isTerminator && nextIsBoundary && !endsWithAbbreviation(buffer)) {
                    val candidate = buffer.toString().trim()
                    if (candidate.isNotEmpty()) {
                        sentences.add(candidate)
                    }
                    buffer.setLength(0)
                    while (i + 1 < trimmed.length && trimmed[i + 1].isWhitespace()) {
                        i++
                    }
                }
                i++
            }
            val remainder = buffer.toString().trim()
            if (remainder.isNotEmpty()) {
                sentences.add(remainder)
            }
        }
        return sentences
    }

    private fun endsWithAbbreviation(buffer: StringBuilder): Boolean {
        val text = buffer.toString().trimEnd()
        if (!text.endsWith('.')) return false
        val wsIdx = text.lastIndexOfAny(charArrayOf(' ', '\n', '\t', '\r'))
        val lastToken = (if (wsIdx >= 0) text.substring(wsIdx + 1) else text).lowercase()
        return lastToken in ABBREVIATIONS
    }

    fun tooDarkMessage(language: AppLanguage): String = when (language) {
        AppLanguage.ENGLISH -> "Too dark or lens covered. Turn on light or flashlight and try again."
        AppLanguage.HINDI -> "बहुत अंधेरा है या कैमरा ढका हुआ है। रोशनी या टॉर्च चालू करके फिर से प्रयास करें।"
    }

    fun tooBlurryMessage(language: AppLanguage): String = when (language) {
        AppLanguage.ENGLISH -> "Image is blurry. Hold steady and try again."
        AppLanguage.HINDI -> "तस्वीर धुंधली है। फ़ोन को स्थिर पकड़ें और फिर से प्रयास करें।"
    }

    fun noTextFoundMessage(language: AppLanguage): String = when (language) {
        AppLanguage.ENGLISH -> "No clear text found. Hold steady, check lighting, and move closer."
        AppLanguage.HINDI -> "कोई स्पष्ट टेक्स्ट नहीं मिला। फ़ोन स्थिर रखें, रोशनी जाँचें और थोड़ा पास लाएँ।"
    }

    fun processingLabel(language: AppLanguage, isScene: Boolean): String = when (language) {
        AppLanguage.ENGLISH -> if (isScene) "Looking at scene…" else "Reading text…"
        AppLanguage.HINDI -> if (isScene) "दृश्य देख रहा हूँ…" else "टेक्स्ट पढ़ रहा हूँ…"
    }

    fun safetyNotice(language: AppLanguage): String = when (language) {
        AppLanguage.ENGLISH ->
            "VisionMate describes single photos as an assistive aid. Do not rely on it alone for walking safety, traffic, or medical dosages."
        AppLanguage.HINDI ->
            "विज़नमेट एक सहायक उपकरण है जो एक फोटो का विवरण देता है। चलने की सुरक्षा, ट्रैफ़िक या दवा की खुराक के लिए केवल इस पर निर्भर न रहें।"
    }
}
