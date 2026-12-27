package com.visionmate.voice

import com.visionmate.model.AppLanguage
import com.visionmate.model.LabelHit
import com.visionmate.model.HorizontalZone
import com.visionmate.model.CaptureMode
import com.visionmate.model.CaptureResultItem

/** Only the current task survives a retake. Never persist a frame or transcript. */
data class VisualTask(
    val mode: CaptureMode,
    val question: String? = null,
    val price: Boolean = false,
    val dateQuery: String? = null,
    val printTarget: String? = null,
    val hinglish: Boolean = false,
)

fun CaptureResultItem.latestAnswer(): String =
    followUpHistory.lastOrNull { !it.isUser }?.text ?: text

class DocumentReader {
    private var lines = emptyList<String>()
    private var cursor = -1
    private val amount = Regex("""(?i)(?:₹|(?<![\p{L}\p{M}])rs\.?|inr|mrp|price|मूल्य|कीमत|एमआरपी)\s*[:.\-]?\s*(?:₹|rs\.?)?\s*\p{Nd}""")

    private var labels = emptyList<LabelHit>()
    private var lastLabel: String? = null
    val isDiscussingLabel get() = lastLabel != null
    val hasText get() = lines.isNotEmpty()
    fun reset(text: String = "", hits: List<LabelHit> = emptyList()) {
        labels = hits
        lastLabel = null
        lines = text.lines().map(String::trim).filter(String::isNotEmpty)
        cursor = -1
    }

    fun find(target: String, language: AppLanguage): String {
        val hi = language == AppLanguage.HINDI
        if (target == "quantity") {
            if (labels.map { it.term }.distinct().size > 1)
                return if (hi) "एक पैकेट का वज़न दिखाएँ।" else "Could you show me the weight on just one packet?"
            val values = lines.flatMap { quantity.findAll(it).map { m -> m.value } }
            return values.singleOrNull() ?: if (hi) "वज़न के पास से दिखाएँ।" else "Could you show me just the printed weight?"
        }
        val selected = if (target == "other") {
            if (labels.none { it.term == lastLabel }) return if (hi) "कौन सा शब्द?" else "Which other word?"
            labels.map { it.term }.distinct().filterNot { it == lastLabel }.singleOrNull()
                ?: return if (hi) "कौन सा शब्द ढूँढूँ?" else "Which other word should I look for?"
        } else target
        lastLabel = selected
        val matches = labels.filter { it.term == selected }
        if (matches.size > 1) return if (hi) "कई जगह लिखा है। एक पैकेट दिखाएँ।"
            else "I see that word more than once. Show me one packet at a time."
        val zone = matches.singleOrNull()?.zone ?: return if (hi) "शब्द साफ़ नहीं दिखा। लेबल पास से दिखाएँ।"
            else "I can't read that word here. Bring the label closer."
        val side = when (zone) {
            HorizontalZone.LEFT -> if (hi) "बाईं ओर" else "on the left"
            HorizontalZone.RIGHT -> if (hi) "दाईं ओर" else "on the right"
            HorizontalZone.CENTER -> if (hi) "बीच में" else "near the middle"
        }
        val hindi = when (selected) {
            "tea" -> "चाय"
            "coffee" -> "कॉफ़ी"
            "salt" -> "नमक"
            "sugar" -> "चीनी"
            else -> selected
        }
        return if (hi) "फ़ोटो में $side $hindi लिखा है।" else "In the photo, I can read $selected $side."
    }

    fun price(language: AppLanguage): String {
        val candidates = lines.filter { amount.containsMatchIn(it) }
        if (labels.map { it.term }.distinct().size > 1 || lines.any { amount.findAll(it).count() > 1 })
            return if (language == AppLanguage.HINDI) "एक पैकेट की कीमत पास से दिखाएँ।" else "Show me the price on just one packet."
        return candidates.singleOrNull() ?: if (language == AppLanguage.HINDI)
            "कीमत साफ़ नहीं है। एक ही पैकेट पर एमआरपी पास से दिखाएँ।"
        else "I can't pick out one price. Show me the MRP on one packet up close."
    }

    fun date(query: String, language: AppLanguage): String {
        val expiryOnly = Regex("expiry|expiration|expire|एक्सपायरी", RegexOption.IGNORE_CASE).containsMatchIn(query)
        val matches = lines.filter { !expiryOnly || expiryLabel.containsMatchIn(it) }
            .flatMap { line -> dates.findAll(line).map { it.value }.toList() }.distinct()
        val found = matches.singleOrNull()
        return when {
            found != null && language == AppLanguage.HINDI -> "यहाँ लिखा है $found।"
            found != null -> "I can read $found."
            language == AppLanguage.HINDI -> "तारीख साफ़ नहीं दिख रही। तारीख के पास से फिर दिखाएँ।"
            expiryOnly -> "I can't read a clear expiry date. Show me the line marked EXP."
            else -> "I can't make out one clear date. Could you show me just the date line?"
        }
    }

    private companion object {
        val quantity = Regex("""(?i)(?<![\d.,])\d+(?:[.,]\d+)?\s*(?:kg|g|grams?|ml|litres?|l|ग्राम|किलो)(?![\p{L}\p{M}])""")
        val expiryLabel = Regex("""(?i)\b(exp|expiry|expiration|expires|use by|best before)\b|एक्सपायरी""")
        const val MONTH = "(?:jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|jun(?:e)?|jul(?:y)?|aug(?:ust)?|sep(?:tember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)"
        val dates = Regex("""(?i)(?<!\d)(?:$MONTH\.?\s+\d{1,2},?\s+\d{4}|\d{1,2}\s+$MONTH\.?\s+\d{4}|\d{1,2}[./-]\d{1,2}[./-]\d{2,4}|\d{4}-\d{2}-\d{2})(?!\d)""")
    }

    fun move(step: Int, language: AppLanguage): String {
        val next = if (step == 0) 0 else cursor + step
        if (next !in lines.indices) return if (language == AppLanguage.HINDI)
            "इस ओर और लाइनें नहीं हैं।" else "No more lines in that direction."
        cursor = next
        return lines[next]
    }
}

/** Report a word's position in the photo. Never infer contents or pair it with a price. */
object PrintTargets {
    private val terms = mapOf("tea" to "tea|chai|चाय", "coffee" to "coffee|कॉफी|कॉफ़ी",
        "sugar" to "sugar|cheeni|चीनी", "salt" to "salt|namak|नमक")
    private val names = terms.mapValues { Regex("(?i)(?:${it.value})") }
    private val locate = Regex("""(?:which (?:one|packet) is|where is|where's|find) (?:the )?(\S+)|(\S+) (?:wala|wali|वाला|वाली)?\s*(?:kaunsa|kahan|kahaan|kidhar|कहाँ|किधर)(?: hai| है)?""")
    private val weight = Regex("""(?:what is the |what's the |iska |इसका )?(?:net weight|printed weight|weight on the label|kitne gram|kitna weight|wazan kitna|vajan kitna|कितने ग्राम|वज़न कितना)(?: hai| है)?""")

    fun continuation(command: String): String? {
        val text = BuddySpeech.normalize(command)
        return when (text) {
            "and the other one", "the other one", "aur doosra", "aur dusra", "dusra wala", "doosra wala", "aur doosri", "और दूसरा", "दूसरा वाला" -> "other"
            else -> name(text.removePrefix("aur ").removePrefix("and ").removePrefix("और ").removePrefix("nahi ").removePrefix("नहीं "))
        }
    }

    fun target(command: String): String? {
        if (weight.matches(command)) return "quantity"
        val match = locate.matchEntire(command) ?: return null
        return name(match.groupValues[1] + match.groupValues[2])
    }

    private fun name(word: String) = names.entries.firstOrNull { it.value.matches(word) }?.key
    fun hit(word: String, x: Float): LabelHit? {
        val term = name(word.trim('.', ',', ':', ' ')) ?: return null
        return LabelHit(term, when {
            x < 0.38f -> HorizontalZone.LEFT
            x > 0.62f -> HorizontalZone.RIGHT
            else -> HorizontalZone.CENTER
        })
    }
}
