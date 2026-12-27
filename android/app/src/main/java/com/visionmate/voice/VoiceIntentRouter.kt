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
        "end conversation", "end session", "go to sleep", "sleep", "stop listening", "stop listening now", "bas karo", "बस करो", "pause listening", "bye", "goodbye",
        "so jao", "sunna band karo", "ab band karo", "sunna bandh karo", "sunna band kar do", "bye visi",
        "सो जाओ", "सुनना बंद", "अलविदा",
    )

    private val REPEAT_PHRASES = listOf(
        "repeat", "say that again", "say again", "speak again", "what did you say", "pardon",
        "repeat kar do", "dobara bolna", "phir se bolo", "fir se bolo", "phir bolo", "fir bolo", "dobara bolo", "ek baar aur",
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
        "torch off", "turn the torch off", "turn off torch", "turn off the torch", "flashlight off", "turn off flashlight",
        "turn off the flashlight", "turn off light", "light off", "flash off",
        "torch band", "light band", "flash band", "torch bujhao",
        "टॉर्च बंद", "लाइट बंद", "फ़्लैश बंद",
    )

    private val SWITCH_HI_PHRASES = listOf(
        "switch to hindi", "speak hindi", "speak in hindi", "hindi mode", "use hindi", "hindi please",
        "hindi mein", "hindi me", "hindi", "hindi bolo", "hindi mein bolo",
        "हिंदी में बोलो", "हिन्दी में बोलो", "हिंदी मोड", "हिन्दी मोड", "हिंदी इस्तेमाल",
    )

    private val SWITCH_EN_PHRASES = listOf(
        "switch to english", "speak english", "speak in english", "english mode", "use english", "english please",
        "english mein", "english me", "english", "english bolo", "angrezi mein",
        "अंग्रेजी में बोलो", "इंग्लिश में बोलो", "इंग्लिश मोड", "अंग्रेजी मोड",
    )

    private val OCR_PHRASES = listOf(
        "read this", "read text", "read it", "read aloud", "what does it say", "what is written",
        "what's written", "whats written", "written here", "read the label", "read label",
        "kya likha", "likha hai", "padh", "padho", "padh ke", "ispe kya likha", "isme kya likha",
        "क्या लिखा", "लिखा है", "पढ़ो", "पढ़ के", "टेक्स्ट पढ़ो", "इसपर क्या लिखा",
    )

    fun stripWakeWord(rawText: String): String {
        var text = rawText.trim()
        val lower = text.lowercase()
        for (prefix in WAKE_PREFIXES) {
            if (lower == prefix) return ""
            if (lower.startsWith(prefix) && !lower[prefix.length].isLetterOrDigit()) {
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
        val lower = cleaned.lowercase().trimEnd('?', '.', '!', '।').trim()
        val command = BuddySpeech.normalize(lower)
        when (command) {
            "skip updates", "no progress updates", "seedha jawab do", "seedha jawab", "सीधा जवाब दो" ->
                return VoiceIntent.ProgressSpeech(false)
            "give me updates", "progress updates on", "updates do", "अपडेट दो" ->
                return VoiceIntent.ProgressSpeech(true)
            "help me aim", "check framing", "camera check", "camera check karo", "कैमरा चेक करो" -> return VoiceIntent.CheckView
            in SLEEP_PHRASES -> return VoiceIntent.GoToSleep
            in STOP_PHRASES -> return VoiceIntent.StopSpeaking
            in TORCH_OFF_PHRASES -> return VoiceIntent.SetTorch(false)
            in TORCH_ON_PHRASES -> return VoiceIntent.SetTorch(true)
            in SWITCH_HI_PHRASES -> return VoiceIntent.SwitchLanguage(AppLanguage.HINDI)
            in SWITCH_EN_PHRASES -> return VoiceIntent.SwitchLanguage(AppLanguage.ENGLISH)
            in REPEAT_PHRASES, "again", "phir se", "dobara" -> return VoiceIntent.RepeatLast
            in RETAKE_PHRASES -> return VoiceIntent.Retake
            "aage padho", "agla padho", "next line", "agli line", "अगली लाइन" -> return VoiceIntent.ReadLine(1)
            "previous line", "pichli line", "पिछली लाइन" -> return VoiceIntent.ReadLine(-1)
            "first line", "पहली लाइन", "pehli line" -> return VoiceIntent.ReadLine(0)
        }
        if (medical.containsMatchIn(lower) || medical.containsMatchIn(command)) return VoiceIntent.MedicationLimit
        if (restricted.containsMatchIn(lower) || restricted.containsMatchIn(command)) return VoiceIntent.SafetyLimit
        if (printedDate.containsMatchIn(lower)) return VoiceIntent.PrintedDate(cleaned, fresh.containsMatchIn(lower))
        if (price.containsMatchIn(lower)) return if (fresh.containsMatchIn(lower)) VoiceIntent.FreshPrice else VoiceIntent.Price
        PrintTargets.target(command.removeSuffix(" now").removePrefix("ab "))?.let {
            return VoiceIntent.FindPrint(it, fresh.containsMatchIn(lower), BuddySpeech.mixed(command))
        }
        if (OCR_PHRASES.any { lower.contains(it) }) return VoiceIntent.ReadText
        if (command in refresh) return VoiceIntent.Retake
        if (command in general) return VoiceIntent.DescribeScene
        if (isOnResultScreen && hasActiveScene && !fresh.containsMatchIn(lower)) {
            return VoiceIntent.FollowUp(cleaned)
        }
        return VoiceIntent.AskFresh(cleaned)
    }

    private val general = setOf(
        "what's in front of me", "what's in front of me now", "what is in front of me",
        "what you see now", "what do you see", "what do you see now", "describe scene",
        "mere saamne kya hai", "mere samne kya hai", "ab kya dikh raha hai", "kya dikh raha hai", "kya dikh raha hai abhi", "main kya dekh raha hoon",
        "अब क्या दिख रहा है", "क्या दिख रहा है", "मैं क्या देख रहा हूँ", "मेरे सामने क्या है",
    )
    private val refresh = setOf(
        "dobara dekhna", "phir dekho", "fir se dekho", "ek aur baar dekho", "look again", "what about now", "now", "check again", "ab dekho",
        "phir se dekho", "dobara dekho", "फिर से देखो", "अब देखो", "अब क्या", "ab kya")

    private val fresh = Regex("""(?i)(?<![\p{L}\p{M}])(now|again|moved|turned|changed|swapped|new view|new photo|in front of me|look at this|what's this|what is this|ab|dobara|phir se|अब|दोबारा|फिर से|सामने)(?![\p{L}\p{M}])""")
    private val price = Regex("""(?i)(?<![\p{L}\p{M}])(price|mrp|cost|how much is|kitne ka|kitne ki|keemat|kimat|daam|दाम|कीमत|क़ीमत|एमआरपी)(?![\p{L}\p{M}])""")
    private val printedDate = Regex("""(?i)(?<![\p{L}\p{M}])(date|expiry|expiration|expires|tareekh|tarikh|तारीख|तारीख़|एक्सपायरी)(?![\p{L}\p{M}])""")
    private val medical = Regex("""(?i)(?<![\p{L}\p{M}])(dosage|dose|pills?|medicines?|medication|dawai|davai|dawa|goli|दवा|दवाई|दवाइयाँ|गोली|खुराक)(?![\p{L}\p{M}])""")
    private val restricted = Regex("""(?i)(?<![\p{L}\p{M}])(cross|crossing|traffic|safe|is the way clear|rasta saaf|raasta saaf|chal sakta|chal sakti|road paar|रास्ता साफ|चल सकता|चल सकती|clear path|path clear|can i walk|paar|पार|सुरक्षित)(?![\p{L}\p{M}])""")
}
