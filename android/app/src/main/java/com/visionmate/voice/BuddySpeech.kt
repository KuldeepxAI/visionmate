package com.visionmate.voice

import com.visionmate.model.AppLanguage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Keep the recognizer's transcript intact for history. Normalize only the matching copy. */
object BuddySpeech {
    fun hints(language: AppLanguage) = if (language == AppLanguage.HINDI) arrayListOf(
        "विज़ी", "मेरे सामने क्या है", "किस तरफ", "दूसरा वाला", "इसका रंग", "फिर से देखो",
        "फिर से बोलो", "सुनना बंद करो", "कितने ग्राम", "अगली लाइन",
    ) else arrayListOf(
        "Visi", "mere saamne kya hai", "kidhar hai", "kaunsa rang", "aur doosra", "nahi",
        "chabi", "kitne gram", "phir se dekho", "phir se bolo", "stop listening", "look again",
    )

    private val spelling = mapOf(
        "kidr" to "kidhar", "kidhr" to "kidhar", "kahn" to "kahan",
        "kaha" to "kahan", "kahaan" to "kahan", "kidher" to "kidhar",
        "kyaa" to "kya", "ky" to "kya", "nhi" to "nahi", "nahin" to "nahi",
        "vo" to "woh", "wo" to "woh", "uski" to "uska", "iski" to "iska",
        "btao" to "batao", "dhundho" to "dhundo", "dhundna" to "dhundo",
        "h" to "hai", "kon" to "kaun", "kaunse" to "kaunsa", "konsa" to "kaunsa",
    )
    private val markers = Regex("""\b(mera|meri|mere|hai|hain|yaar|bhai|kidhar|kahan|rang|kya|nahi|batao|wala|wali|kaunsa|aur|kaise|dhoondho|dhundo|kitne|daam|iska|uska|chahiye|dikhao|chalo|seedha|jawab|thoda|mujhe|bhi|bata|bottle ka|bolo)\b""")
    private val filler = Regex("""^(?:(?:arre|arey|accha|achha|acha|yaar|bhai|suno|please|zara|अरे|ज़रा) )+""")
    private val tail = Regex("""(?: (?:please|yaar|bhai|batao na|na|bata do|बता दो))+$""")
    fun normalize(raw: String): String = raw.lowercase().trim().trimEnd('?', '.', '!', '।')
        .replace(Regex("""[,\s]+"""), " ").trim().replace(filler, "").replace(tail, "")
        .split(' ').joinToString(" ") { spelling[it] ?: it }

    fun mixed(text: String) = markers.containsMatchIn(normalize(text))

    fun cue(language: AppLanguage, hinglish: Boolean, imported: Boolean): String = when {
        language == AppLanguage.HINDI -> if (imported) "फ़ोटो देख रहा हूँ।" else "फ़ोटो मिल गई। अब फ़ोन नीचे रख सकते हैं।"
        hinglish -> if (imported) "Photo dekh raha hoon." else "Photo mil gayi. Ab phone neeche rakh sakte ho."
        imported -> "I'm checking the photo."
        else -> "Got the photo. You can lower your phone."
    }

    // Only whole, unambiguous model sentences qualify. Preserve negations and uncertainty.
    private val side = Regex("""(?i)(?:it is |it's )?(?:on the )?(left|right)(?: side)?(?: of the (?:image|picture|photo))?\.?""")
    private val color = Regex("""(?i)(?:it is |it's )?(blue|red|green|yellow|white|black|purple|pink|brown|grey|gray|orange)\.?""")
    private val label = Regex("""In the photo, I can read (tea|coffee|sugar|salt) (on the left|on the right|near the middle)\.""")
    fun render(text: String, mixed: Boolean): String {
        if (!mixed) return text
        side.matchEntire(text)?.let { return "Photo mein " + it.groupValues[1].lowercase() + " taraf hai." }
        color.matchEntire(text)?.let { return it.groupValues[1].replaceFirstChar { c -> c.uppercase() } + " hai." }
        label.matchEntire(text)?.let {
            val position = when (it.groupValues[2]) {
                "on the left" -> "Left pe"
                "on the right" -> "Right pe"
                else -> "Beech mein"
            }
            return "$position " + it.groupValues[1] + " likha hai."
        }
        return when (text) {
            "Could you show me the weight on just one packet?" -> "Ek packet ka weight dikhaoge?"
            "I see that word more than once. Show me one packet at a time." -> "Kai jagah likha hai. Ek packet dikhaoge?"
            "I can't make out one clear date. Could you show me just the date line?" -> "Date saaf nahi dikh rahi. Date wali line paas se dikhaoge?"
            "I can't pick out one price. Show me the MRP on one packet up close." -> "Price saaf nahi dikh raha. Ek packet ka MRP paas se dikhaoge?"
            "Show me the price on just one packet." -> "Ek packet ka price paas se dikhaoge?"
            "I can't read that word here. Bring the label closer." -> "Woh word saaf nahi dikh raha. Label thoda paas lao."
            else -> text
        }
    }

    fun schedule(scope: CoroutineScope, active: () -> Boolean, signal: () -> Unit) = scope.launch {
        delay(1250)
        if (active()) signal()
    }
}
