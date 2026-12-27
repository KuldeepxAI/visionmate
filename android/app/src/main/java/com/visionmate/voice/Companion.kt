package com.visionmate.voice

import com.visionmate.model.AppLanguage

/** One observation, one selected object, one unresolved question. Never saved to disk. */
class Companion {
    sealed interface Turn {
        data class Reply(val text: String) : Turn
        data class Look(val question: String) : Turn
    }

    private enum class Property { COLOR, LOCATION, OPEN, COUNT }
    private var prior: String? = null
    private var focus: String? = null
        set(value) {
            if (value != field && field != null) prior = field
            if (value != null) {
                topics.remove(value)
                topics.add(value)
                if (topics.size > 4) topics.removeAt(0)
            }
            field = value
        }
    private val answers = linkedMapOf<Pair<AppLanguage, String>, String>()

    // Only completed, self-contained questions about this still frame are reusable.
    fun remember(question: String, language: AppLanguage, answer: String) {
        if (answer.isBlank() || answer.length > 500 || !reusable.matches(question)) return
        answers[language to question] = answer
        if (answers.size > 8) answers.remove(answers.keys.first())
    }

    fun recall(question: String, language: AppLanguage) = answers[language to question]
    private var pending: Property? = null
    private var previous: Property? = null
    private var candidates = emptyList<String>()
    private val topics = mutableListOf<String>()
    private var choicesOffered = emptyList<String>()

    private fun rejectAnswer() {
        answers.clear()
        choicesOffered = emptyList()
    }

    fun reset() {
        focus = null
        prior = null
        answers.clear()
        topics.clear()
        choicesOffered = emptyList()
        pending = null
        previous = null
        candidates = emptyList()
    }

    fun observe(description: String, goal: String?) {
        reset()
        candidates = objects(description)
        focus = goal?.let { objects(it).singleOrNull() } ?: candidates.singleOrNull()
        previous = goal?.let { property(it) }
    }

    fun plan(raw: String, language: AppLanguage, fresh: Boolean = false): Turn {
        val hi = language == AppLanguage.HINDI
        fun reply(en: String, hindi: String) = Turn.Reply(if (hi) hindi else en)
        val text = BuddySpeech.normalize(raw)
            .removePrefix("bhai ").removePrefix("yaar ").removePrefix("please ")
            .removeSuffix(" please").removeSuffix(" batao na").removeSuffix(" yaar")
            .replace(Regex("""\b(?:h|he|hai na)$"""), "hai")
        val roman = !hi && BuddySpeech.mixed(raw)
        when (text) {
            "what did we check", "what have we talked about", "kya kya dekha", "kya kya dekha tha", "क्या क्या देखा" -> {
                if (topics.isEmpty()) return reply("We haven't picked an item in this photo yet.", "इस फ़ोटो में अभी कोई चीज़ नहीं चुनी।")
                val list = topics.joinToString(", ") { if (hi) dictionary[it]?.substringBefore('|') ?: it else it }
                return if (roman) Turn.Reply("Hum $list ki baat kar rahe the.")
                    else reply("We talked about $list.", "हम $list की बात कर रहे थे।")
            }
            "are you sure", "pakka", "pakka hai", "sure ho", "पक्का", "पक्का है" ->
                return if (roman || text.startsWith("pakka")) Turn.Reply("Galti ho sakti hai. Doosre angle se dikha sakte ho?")
                else reply("I could be wrong. Can you show me another angle?", "गलती हो सकती है। दूसरे कोण से दिखाएँगे?")
            "wrong", "that's wrong", "nahi galat hai", "galat", "galat hai", "गलत है", "you got it wrong" -> {
                rejectAnswer()
                pending = previous
                return if (roman || text.startsWith("galat")) Turn.Reply("Theek hai. Kis cheez ko dobara check karun?")
                    else reply("Thanks for catching that. Which item should I check?", "कौन सी चीज़ दोबारा देखूँ?")
            }
            "more detail", "tell me more", "aur batao", "thoda aur batao", "और बताओ", "aur kya dikh raha hai", "what other useful details can you see", "iske baare mein aur batao" ->
                return Turn.Look(focus?.let { "What other visible details can you see on the $it?" }
                    ?: "What other useful details can you see?")
            "tum ho", "sun rahe ho", "sunn rahe ho", "ho na" -> return Turn.Reply("Haan, yahin hoon. Bolo.")
            "theek hai", "thik hai", "accha", "achha", "okay", "ok" -> return reply("Okay.", "ठीक है।")
            "hi", "hello", "hey", "namaste", "नमस्ते", "are you there" ->
                return reply("Hey, I'm here. What would you like to check?", "हाँ, मैं हूँ। क्या देखना है?")
            "kya haal hai", "kaise ho", "kaise ho visi" -> return Turn.Reply("Main theek hoon. Batao, kya dekhna hai?")
            "kya kar sakte ho", "madad karo" -> return Turn.Reply("Kya dhoondhna hai? Tum pooch sakte ho, meri chaabi kidhar hai? Ya bolo, label padho.")
            "thanks", "thank you", "shukriya", "धन्यवाद", "शुक्रिया" -> return reply("Anytime.", "खुशी हुई।")
            "help", "what can you do", "madad", "मदद" -> return reply(
                "Ask me where something is, or say read this. Say look again for a new photo.",
                "पूछें कि कोई चीज़ कहाँ है, या कहें टेक्स्ट पढ़ो। नई फ़ोटो के लिए कहें फिर से देखो।",
            )
        }
        if (liquid.containsMatchIn(text) && !location.containsMatchIn(text) &&
            !text.contains("water bottle") && !text.contains("पानी की बोतल")) {
            pending = null
            return reply(
                "I can't tell what's in it just by looking. If there's a label, show it to me and say read this.",
                "सिर्फ़ देखकर नहीं बता सकता कि अंदर क्या है। लेबल दिखाकर कहें, इसे पढ़ो।",
            )
        }
        // “Bottle nahi, laptop” replaces the subject without losing the question.
        val repair = Regex("""^(.+?) (?:nahi|नहीं|i mean|i meant|rather) (.+)$""").matchEntire(text)
        val replacing = repair != null && objects(repair.groupValues[1]).isNotEmpty() &&
            objects(repair.groupValues[2]).size == 1
        val subjectText = if (replacing) repair!!.groupValues[2] else text
        val named = objects(subjectText)
        if (text in setOf("what were we talking about", "kis ki baat ho rahi thi", "what are we looking at", "किसकी बात कर रहे थे")) {
            val item = focus ?: return reply("What would you like to check?", "क्या देखना है?")
            if (roman || text.startsWith("kis ki")) return Turn.Reply("Hum $item ki baat kar rahe the.")
            return reply("We were talking about the $item.", "हम $item की बात कर रहे थे।")
        }
        val other = otherCue.containsMatchIn(text)
        val shade = shades.entries.firstOrNull { it.value.containsMatchIn(subjectText) }?.key
        val correcting = correction.containsMatchIn(text) || replacing
        if (correcting) rejectAnswer()
        val back = backCue.matches(text) && pending == null
        val ordinal = if (pending != null) ordinalChoices.indexOfFirst { it.matches(text) } else -1
        val continuation = continuationCue.containsMatchIn(text) && named.size == 1 && text.split(" ").size <= 5
        val attribute = property(subjectText) ?: pending ?: if (correcting || other || back || continuation) previous else null
        val short = reference.matches(text) || compact.matches(text) ||
            text in setOf("kahan par hai", "kahan pe hai", "which side is it on", "kis taraf hai", "kaunsi side hai") ||
            text in setOf("where", "where exactly", "which side", "kis taraf", "kaun si side", "किस तरफ", "कौन सी तरफ", "kaunsa rang", "what about its color", "what about its colour")
        if (ordinal >= 0 && ordinal !in choicesOffered.indices) {
            return reply("I didn't list that many. Which item do you mean?", "कौन सी चीज़ चाहिए? नाम बताइए।")
        }
        val target = when {
            back -> prior
            ordinal >= 0 -> choicesOffered[ordinal]
            named.size > 1 -> null
            named.size == 1 && shade != null -> shade + " " + named.first()
            named.size == 1 -> named.first()
            shade != null && oneCue.containsMatchIn(text) -> "$shade object"
            other -> candidates.filterNot { it == focus }.singleOrNull()
            short -> focus
            else -> null
        }
        if (back && target == null) return reply("Which item should we go back to?", "फिर से कौन सी चीज़ देखें?")
        if (target != null && attribute == null && (back || correcting || continuation)) {
            focus = target
            return Turn.Look("Describe the $target briefly.")
        }
        if (target != null && attribute == null && mixed.containsMatchIn(text) &&
            (text.contains("kaisa") || text.contains("kaisi") || text.contains("batao"))) {
            focus = target
            return Turn.Look("Describe the $target briefly.")
        }
        if (target != null && attribute != null &&
            (mixed.containsMatchIn(text) || correcting || pending != null || short || other || back || continuation)) {
            focus = target
            pending = null
            previous = attribute
            return Turn.Look(when (attribute) {
                Property.COLOR -> if (target.endsWith("glasses") || target.endsWith("headphones"))
                    "What color are the $target?" else "What color is the $target?"
                Property.LOCATION -> if (target.endsWith("glasses") || target.endsWith("headphones"))
                    "Where are the $target in the picture?" else "Where is the $target in the picture?"
                Property.OPEN -> "Is the $target open or closed?"
                Property.COUNT -> "How many " + plural(target) + " are visible?"
            })
        }
        if (!fresh && target == null && named.isEmpty() && attribute != null && (short || other || correcting)) {
            pending = attribute
            choicesOffered = candidates.take(3)
            val choices = choicesOffered.map { if (hi) dictionary[it]?.substringBefore('|') ?: it else it }
            if (choices.size < 2) return reply("Which item do you mean?", "किस चीज़ की बात कर रहे हैं?")
            val options = choices.dropLast(1).joinToString(", ")
            val last = choices.last()
            if (!hi && mixed.containsMatchIn(text)) return Turn.Reply("$options ya $last? Kis ki baat kar rahe ho?")
            return reply("Do you mean the $options or the $last?", "$options या $last?")
        }
        if (correcting && target == null) {
            focus = null
            pending = previous
            return reply("Sorry, which item did you mean?", "माफ़ कीजिए, कौन सी चीज़?")
        }
        pending = null
        if (target != null) focus = target
        if (attribute != null) previous = attribute
        return Turn.Look(raw)
    }

    private fun property(text: String) = when {
        location.containsMatchIn(text) -> Property.LOCATION
        color.containsMatchIn(text) -> Property.COLOR
        open.containsMatchIn(text) -> Property.OPEN
        count.containsMatchIn(text) -> Property.COUNT
        else -> null
    }

    private fun objects(text: String) = names.mapNotNull { (name, pattern) ->
        pattern.find(text)?.let { it.range.first to name }
    }.sortedBy { it.first }.map { it.second }

    companion object {
        private fun words(s: String) = Regex("""(?i)(?<![\p{L}\p{M}])(?:$s)(?![\p{L}\p{M}])""")
        private val reusable = Regex("""(?:Where (?:is|are) the .+ in the picture|What color (?:is|are) the .+|Is the .+ open or closed)\?""")
        private val backCue = Regex("the previous one|go back to the previous one|pehle wala|pichla wala|पिछला वाला")
        private val continuationCue = Regex("^(?:and|what about|how about|aur|और) ")
        private val ordinalChoices = listOf(
            Regex("(?:the )?first(?: one)?|pehla(?: wala)?|pehle wala|पहला(?: वाला)?"),
            Regex("(?:the )?second(?: one)?|doo?sra(?: wala)?|dusra(?: wala)?|दूसरा(?: वाला)?"),
            Regex("(?:the )?third(?: one)?|teesra(?: wala)?|तीसरा(?: वाला)?"),
        )
        private val location = words("which side|kis taraf|kaun si side|kaunsi side|किस तरफ|कौन सी तरफ|where|dhoondho|dhundo|ढूंढो|ढूँढो|kidhar|kidar|kaha[n]?|kahaan|kidhhar|किधर|कहाँ|कहां")
        private val color = words("colou?r|rang|रंग|कलर")
        private val open = words("open|closed|khuli|khula|band|खुली|खुला|बंद")
        private val count = words("how many|kitne|kitni|कितनी|कितने")
        private val mixed = words("kis taraf|which side|kaun si side|kaunsi side|किस तरफ|कौन सी तरफ|hai|hain|wala|wali|kidhar|kidar|kaha[n]?|kahaan|kidhhar|rang|kitne|kitni|dhoondho|dhundo|ढूंढो|ढूँढो|batao|है|हैं|कहाँ|कहां|किधर|रंग|कलर")
        private val oneCue = words("one|wala|wali|वाला|वाली")
        private val otherCue = words("other one|dusra|dusri|doosra|doosri|दूसरा|दूसरी")
        private val correction = words("no|nahi|nahin|नहीं|i meant|i mean|that's wrong|galat|गलत")
        private val compact = Regex("""(?:(?:aur|and|और) )?(?:(?:woh?|yeh?|iska|uska|वो|उसका|इसका) )?(?:colou?r|rang|kidhar|kaha[n]?|कहाँ|किधर|रंग|khula|band)(?: kya| kaunsa)?(?: hai| है)?""")
        private val reference = Regex("""(?:(?:put|but|and|aur|ab|now|और|अब) )?(?:(?:what|which) colou?r(?: is (?:it|that|this))?|what(?:'s| is) its colou?r|where(?:'s| is) (?:it|that)|is it (?:open|closed)|(?:iska|uska|yeh?|इसका|उसका|ये|यह) .+|(?:kidhar|kahan|कहाँ|किधर) .+)(?: now)?""")
        private val liquid = words("water|pani|paani|liquid|drinkable|milk|पानी|दूध|what(?:'s| is) (?:inside|in) (?:it|the bottle)|andar kya|अंदर क्या")
        private val shades = mapOf(
            "blue" to words("blue|neela|nila|neeli|nili|नीला|नीली|ब्लू"),
            "red" to words("red|laal|lal|लाल"), "green" to words("green|hara|hari|हरा|हरी"),
            "black" to words("black|kala|kaala|काला"), "white" to words("white|safed|सफेद|सफ़ेद"),
            "yellow" to words("yellow|peela|pila|पीला"),
        )
        private val dictionary = mapOf(
            "bottle" to "बोतल|botal|bottal|botel|बॉटल", "blanket" to "कंबल|kambal",
            "laptop" to "लैपटॉप", "cup" to "कप", "mug" to "मग", "phone" to "फ़ोन|फोन|mobile",
            "book" to "किताब|kitab|kitaab", "bag" to "बैग", "key" to "चाबी|चाभी|chabi|chaabi|chabhi|chaabhi",
            "door" to "दरवाज़ा|दरवाजा|darwaza|darvaza|darwaja", "chair" to "कुर्सी|kursi", "table" to "मेज़",
            "packet" to "पैकेट", "cap" to "ढक्कन|dhakkan", "glass" to "गिलास", "box" to "डिब्बा|dabba",
            "car" to "गाड़ी|कार|gaadi|gadi", "switch" to "स्विच", "remote" to "रिमोट",
            "charger" to "चार्जर", "wallet" to "बटुआ|batua|purse", "shoe" to "जूता|जूते|joota|joote",
            "slipper" to "चप्पल|chappal", "pen" to "पेन|kalam", "plate" to "प्लेट|थाली|thali",
            "glasses" to "चश्मा|chasma|chashma|spectacles", "watch" to "घड़ी|ghadi",
            "fan" to "पंखा|pankha", "window" to "खिड़की|khidki", "bed" to "बिस्तर|bistar",
            "towel" to "तौलिया|tauliya", "headphones" to "हेडफोन|earphones",
            "shirt" to "शर्ट", "bowl" to "कटोरी|katori", "spoon" to "चम्मच|chammach",
            "circle" to "गोला", "square" to "वर्ग", "newspaper" to "अख़बार",
        )
        private fun plural(en: String) = when {
            en in setOf("glasses", "headphones") -> en
            en.endsWith("box") || en.endsWith("glass") || en.endsWith("ch") -> en + "es"
            else -> en + "s"
        }
        private val names = dictionary.mapValues { (en, aliases) ->
            words(if (en == "glass") "glass|$aliases" else "$en|${plural(en)}|$aliases")
        }
    }
}
