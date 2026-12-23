package com.visionmate.voice

import com.visionmate.model.AppLanguage

/**
 * Fast (< 5 ms), 100% offline deterministic intent router for English, Hindi (Devanagari),
 * and Romanized Hinglish ("hey visi, mere saamne kya hai?", "ispe kya likha hai?", etc.).
 */
object VoiceIntentRouter {

    private val WAKE_PREFIXES = listOf(
        "hey visi", "hey vizzy", "hey vizi", "hey vishi", "hi visi", "hello visi",
        "ok visi", "okay visi", "visi", "vizzy", "vizi", "vishi",
        "हे विज़ी", "हे विजी", "हे विसी", "विज़ी", "विजी", "विसी",
    )

    private val STOP_PHRASES = listOf(
        "stop", "cancel", "quiet", "shut up", "be quiet", "enough", "never mind",
        "ruko", "ruk jao", "chup", "bas", "band karo", "shant", "rehne do",
        "रुको", "रुक जाओ", "चुप", "बस", "बंद करो", "शांत", "रहने दो",
    )

    private val SLEEP_PHRASES = listOf(
        "go to sleep", "sleep", "stop listening", "pause listening", "bye", "goodbye",
        "so jao", "sunna band karo", "ab band karo", "bye visi",
        "सो जाओ", "सुनना बंद", "अलविदा",
    )

    private val REPEAT_PHRASES = listOf(
        "repeat", "say that again", "say again", "speak again", "what did you say", "pardon",
        "phir se bolo", "fir se bolo", "phir bolo", "fir bolo", "dobara bolo", "ek baar aur",
        "फिर से बोलो", "दोबारा बोलो", "एक बार और",
    )

    private val RETAKE_PHRASES = listOf(
        "retake", "take another", "new photo", "another photo", "try again", "capture again",
        "naya photo", "nayi photo", "dobara photo", "phir se photo", "ek aur photo",
        "नई फोटो", "नया फोटो", "दोबारा फोटो", "फिर से फोटो",
    )

    private val TORCH_ON_PHRASES = listOf(
        "torch on", "turn on torch", "turn on the torch", "flashlight on", "turn on flashlight",
        "turn on the flashlight", "turn on light", "light on", "flash on",
        "torch jalao", "light jalao", "flash jalao", "torch chalu", "light chalu",
        "टॉर्च चालू", "टॉर्च जलाओ", "लाइट चालू", "लाइट जलाओ", "फ़्लैश चालू",
    )

    private val TORCH_OFF_PHRASES = listOf(
        "torch off", "turn off torch", "turn off the torch", "flashlight off", "turn off flashlight",
        "turn off the flashlight", "turn off light", "light off", "flash off",
        "torch band", "light band", "flash band", "torch bujhao",
        "टॉर्च बंद", "लाइट बंद", "फ़्लैश बंद",
    )

    private val SWITCH_HI_PHRASES = listOf(
        "switch to hindi", "speak hindi", "speak in hindi", "hindi mode", "use hindi", "hindi please",
        "hindi mein", "hindi me", "hindi bolo", "hindi mein bolo",
        "हिंदी में बोलो", "हिन्दी में बोलो", "हिंदी मोड", "हिन्दी मोड", "हिंदी इस्तेमाल",
    )

    private val SWITCH_EN_PHRASES = listOf(
        "switch to english", "speak english", "speak in english", "english mode", "use english", "english please",
        "english mein", "english me", "english bolo", "angrezi mein",
        "अंग्रेजी में बोलो", "इंग्लिश में बोलो", "इंग्लिश मोड", "अंग्रेजी मोड",
    )

    private val SCENE_PHRASES = listOf(
        "in front of me", "in front", "what's in front", "whats in front", "what is in front",
        "what do you see", "what you see", "what can you see", "see now", "right now",
        "what am i looking at", "describe", "look around", "look again", "take a look",
        "new look", "new view", "new scene", "what about now", "check now", "scan now",
        "what's here", "whats here", "what is here", "what's there", "whats there", "what is there",
        "what's this", "whats this", "what is this", "what is ahead", "what's ahead",
        "i moved", "i turned", "changed", "show me", "look at this", "capture",
        "saamne kya", "samne kya", "mere saamne", "mere samne", "kya dikh raha", "kya hai",
        "yeh kya hai", "ye kya hai", "batao kya hai", "dekho", "scene batao",
        "ab kya", "ab dikhao", "ab batao", "ab dekho", "idhar dekho", "udhar dekho",
        "yahan kya", "aage kya", "dobara dekho", "phir se dekho",
        "सामने क्या", "मेरे सामने", "क्या दिख रहा", "यह क्या है", "ये क्या है", "देखो", "दृश्य बताओ",
        "अब क्या", "आगे क्या", "इधर देखो", "उधर देखो", "यहाँ क्या", "दोबारा देखो",
    )

    private val FRESH_LOOK_CUES = listOf(
        " now", "now?", "again", "moved", "turned", "changed", "new scene", "new view", "new photo",
        "ab ", "dobara", "phir se", "idhar", "udhar", "aage", "अब ", "दोबारा", "फिर से", "आगे",
    )

    private val OCR_PHRASES = listOf(
        "read this", "read text", "read it", "read aloud", "what does it say", "what is written",
        "what's written", "whats written", "written here", "read the label", "read label",
        "kya likha", "likha hai", "padh", "padho", "padh ke", "ispe kya likha", "isme kya likha",
        "क्या लिखा", "लिखा है", "पढ़ो", "पढ़ के", "टेक्स्ट पढ़ो", "इसपर क्या लिखा",
    )

    private val FOLLOW_UP_QUESTION_HINTS = listOf(
        "color", "colour", "price", "expiry", "expire", "cost", "brand", "name", "number",
        "hazard", "danger", "safe", "step", "obstacle", "left", "right", "detail", "more",
        "size", "how many", "where", "which", "who", "when", "does it", "is there", "are there",
        "can you", "tell me more", "rang", "keemat", "kimat", "paisa", "khatra", "aur batao",
        "vistar", "kaisa", "kitna", "kahan", "kaun", "कौन", "कितना", "कहाँ", "रंग", "कीमत",
        "ख़तरा", "खतरा", "विस्तार", "और बताओ", "कैसा", "नाम",
    )

    fun stripWakeWord(rawText: String): String {
        var text = rawText.trim()
        val lower = text.lowercase()
        for (prefix in WAKE_PREFIXES) {
            if (lower == prefix) return ""
            if (lower.startsWith(prefix)) {
                val rest = text.substring(prefix.length).trimStart(',', '.', ' ', ':', '!', '-')
                if (rest.length < text.length) {
                    return rest.trim()
                }
            }
        }
        return text
    }

    fun route(
        rawTranscript: String,
        hasActiveScene: Boolean,
        isOnResultScreen: Boolean,
    ): VoiceIntent {
        val cleaned = stripWakeWord(rawTranscript)
        if (cleaned.isBlank()) {
            // Bare wake word ("Hey Visi") -> fresh look at scene
            return VoiceIntent.DescribeScene
        }
        val lower = cleaned.lowercase()

        // 1. Immediate control intents always win
        if (STOP_PHRASES.any { lower == it || lower.startsWith("$it ") }) {
            return VoiceIntent.StopSpeaking
        }
        if (SLEEP_PHRASES.any { lower.contains(it) }) {
            return VoiceIntent.GoToSleep
        }
        if (TORCH_OFF_PHRASES.any { lower.contains(it) }) {
            return VoiceIntent.SetTorch(false)
        }
        if (TORCH_ON_PHRASES.any { lower.contains(it) }) {
            return VoiceIntent.SetTorch(true)
        }
        if (SWITCH_HI_PHRASES.any { lower.contains(it) }) {
            return VoiceIntent.SwitchLanguage(AppLanguage.HINDI)
        }
        if (SWITCH_EN_PHRASES.any { lower.contains(it) }) {
            return VoiceIntent.SwitchLanguage(AppLanguage.ENGLISH)
        }
        if (lower == "again" || lower == "phir se" || lower == "dobara" || REPEAT_PHRASES.any { lower.contains(it) }) {
            return VoiceIntent.RepeatLast
        }
        if (RETAKE_PHRASES.any { lower.contains(it) }) {
            return VoiceIntent.Retake
        }

        // 2. Fresh-look cues ("now", "again", "moved", "ab kya") always take a NEW photo,
        // even when viewing an older result on ResultScreen!
        val looksLikeFollowUp = FOLLOW_UP_QUESTION_HINTS.any { lower.contains(it) }
        val looksLikeFreshScene = SCENE_PHRASES.any { lower.contains(it) }
        val hasFreshLookCue = FRESH_LOOK_CUES.any { lower.contains(it) } || lower == "now"
        val looksLikeOcr = OCR_PHRASES.any { lower.contains(it) }

        if (looksLikeFreshScene || (hasFreshLookCue && !looksLikeFollowUp)) {
            return VoiceIntent.DescribeScene
        }

        // 3. Only stay on the cached photo KV when the user clearly asks about the CURRENT photo
        if (isOnResultScreen && hasActiveScene && (looksLikeFollowUp || looksLikeOcr)) {
            return VoiceIntent.FollowUp(cleaned)
        }

        // 4. Fresh capture routing
        if (looksLikeOcr) {
            return VoiceIntent.ReadText
        }

        // Default when uncertain: take a FRESH photo so moving users never hear stale scenes!
        return VoiceIntent.DescribeScene
    }
}
