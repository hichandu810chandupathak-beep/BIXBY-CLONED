package com.sam.assistant

/** Matching contact names and reading the answer to "Should I call …?". Plain Kotlin, so it can be tested. */
object ContactMatch {
    /** 3 exact, 2 whole words, 1 only a part of the name, 0 no match. Both inputs are normalized. */
    fun level(saved: String, wanted: String): Int = when {
        wanted.isBlank() || saved.isBlank() -> 0
        saved == wanted -> 3
        " $saved ".contains(" $wanted ") -> 2
        wanted.length >= 3 && (saved.contains(wanted) || saved.replace(" ", "").contains(wanted.replace(" ", ""))) -> 1
        saved.length >= 3 && " $wanted ".contains(" $saved ") -> 1
        else -> 0
    }

    /** Words many contacts share; alone they do not say who is meant. */
    private val generic = setOf("bhai", "bhaiya", "bhaiyya", "ji", "sir", "madam", "didi", "uncle", "aunty", "shop",
        "vendor", "dukan", "wala", "wale", "bhabhi", "mama", "chacha").map { key(it) }.toSet()

    /** Spelling that ignores doubled letters: "imraan bhaii" and "imran bhai" are the same. */
    fun key(word: String): String =
        word.replace("ee", "i").replace("oo", "u").replace(Regex("(\\p{L})\\1+"), "$1")

    private const val VOWELS = "a aa i ee u oo ri lri e e e ai o o o au"
    private val vowel = VOWELS.split(' ')
    /** Letters in Unicode order from offset 0x15; the Indian scripts share this layout. */
    private val consonant = ("k kh g gh n ch chh j jh n t th d dh n t th d dh n n p ph b bh m y r r l l l v sh sh s h").split(' ')
    private val matra = mapOf(0x3E to "a", 0x3F to "i", 0x40 to "i", 0x41 to "u", 0x42 to "u", 0x43 to "ri",
        0x45 to "e", 0x46 to "e", 0x47 to "e", 0x48 to "ai", 0x49 to "o", 0x4A to "o", 0x4B to "o", 0x4C to "au")
    private val dotted = listOf("k", "kh", "g", "z", "r", "rh", "f", "y")

    /** An Indian-script name written in English letters; other text is kept. */
    fun romanize(text: String): String {
        val out = StringBuilder()
        var inherent = false
        fun flush() { if (inherent) out.append('a'); inherent = false }
        for (char in text) {
            val code = char.code
            if (code !in 0x0900..0x0D7F) {
                // The last "a" of a word is not spoken.
                if (char.isLetterOrDigit()) flush() else inherent = false
                out.append(char)
                continue
            }
            val at = code % 0x80
            when {
                at in 0x15..0x39 -> { flush(); out.append(consonant[at - 0x15]); inherent = true }
                at in 0x58..0x5F -> { flush(); out.append(dotted[at - 0x58]); inherent = true }
                at in matra -> { out.append(matra[at]); inherent = false }
                at == 0x4D -> inherent = false
                at in 0x05..0x14 -> { flush(); out.append(vowel[at - 0x05]) }
                at == 0x01 || at == 0x02 || at == 0x70 -> { flush(); out.append('n') }
            }
        }
        return out.toString()
    }

    /** Only the consonants, so "tharkulla" and "tarkul" sound the same. */
    fun sound(name: String): String {
        val plain = romanize(name).lowercase().replace("ph", "f").replace('w', 'v').replace('q', 'k')
            .replace('z', 'j').replace(Regex("c(?!h)"), "k").replace(Regex("(?<=[bcdfgjklmnpqrstvx])h+"), "")
            .replace(Regex("(?<=.)y(?= |$)"), "i")
        return plain.split(' ').filter { it.isNotBlank() }.joinToString(" ") { word ->
            (if (word.first() in "aeiou") "a" else "") +
                word.filterNot { it in "aeiou" }.replace(Regex("(.)\\1+"), "$1")
        }
    }

    /** [find], then the same in English letters, then by sound. A guess is always asked about. */
    fun findAny(wanted: String, names: List<String>): Found {
        val first = find(wanted, names)
        if (first.choices.isNotEmpty()) return first
        val said = romanize(wanted)
        val written = names.map { romanize(it) }
        val second = find(said, written)
        if (second.choices.isNotEmpty())
            return Found(second.direct && written[second.choices[0]] == said, second.choices)
        val heard = sound(said)
        val short = heard.replace(" ", "").length < 3
        if (heard.isBlank()) return Found(false, emptyList())
        val alike = written.indices.filter { index ->
            val saved = sound(written[index])
            // A very short sound fits many names, so the whole name must be about as long too.
            if (short) saved == heard && kotlin.math.abs(written[index].length - said.length) <= 1
            else saved.replace(" ", "") == heard.replace(" ", "") || saved.split(' ').any { it == heard }
        }
        return Found(false, alike.take(4))
    }

    /** 2 same word, 1 nearly the same, 0 different. */
    private fun word(said: String, saved: String): Int {
        val a = key(said)
        val b = key(saved)
        return when {
            a == b -> 2
            minOf(a.length, b.length) < 4 -> 0
            a.startsWith(b) || b.startsWith(a) -> 1
            distance(a, b) <= (if (minOf(a.length, b.length) >= 8) 2 else 1) -> 1
            else -> 0
        }
    }

    private fun distance(a: String, b: String): Int {
        var row = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val next = IntArray(b.length + 1)
            next[0] = i
            for (j in 1..b.length)
                next[j] = minOf(next[j - 1] + 1, row[j] + 1, row[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            row = next
        }
        return row[b.length]
    }

    /** [direct] means call the only choice without asking. */
    data class Found(val direct: Boolean, val choices: List<Int>)

    /** Picks who was meant by [wanted] among [names]; all are normalized. */
    fun find(wanted: String, names: List<String>): Found {
        val said = wanted.split(' ').filter { it.isNotBlank() }
        if (said.isEmpty()) return Found(false, emptyList())
        val whole = said.joinToString("") { key(it) }
        val tiers = List(4) { mutableListOf<Int>() }
        var sure = true
        names.forEachIndexed { index, name ->
            val saved = name.split(' ').filter { it.isNotBlank() }
            if (saved.isEmpty()) return@forEachIndexed
            val best = said.map { w -> saved.maxOf { word(w, it) } }
            val matched = said.indices.filter { best[it] > 0 }
            val distinctive = matched.any { key(said[it]) !in generic }
            val savedInSaid = distinctive && saved.all { s -> said.any { word(it, s) > 0 } }
            val compact = saved.joinToString("") { key(it) }
            when {
                compact == whole -> tiers[0].add(index)
                best.all { it == 2 } -> tiers[1].add(index)
                best.all { it > 0 } || savedInSaid -> {
                    tiers[2].add(index)
                    // A small difference in a short name may be another person.
                    if (matched.any { best[it] == 1 && key(said[it]).length < 5 }) sure = false
                }
                (distinctive && matched.size * 2 >= said.size) || (whole.length >= 3 && compact.contains(whole)) ->
                    tiers[3].add(index)
            }
        }
        val tier = tiers.indexOfFirst { it.isNotEmpty() }
        if (tier < 0) return Found(false, emptyList())
        val choices = tiers[tier]
        val direct = tier == 0 || (choices.size == 1 && (tier == 1 || (tier == 2 && sure)))
        return Found(direct, if (direct) choices.take(1) else choices.take(4))
    }

    sealed class Answer {
        data class Pick(val index: Int) : Answer()
        object Cancel : Answer()
        /** Not an answer to the question; treat it as a new command. */
        object Other : Answer()
    }

    private val yes = setOf("haan", "han", "ha", "haa", "yes", "yeah", "yep", "ok", "okay", "sure", "bilkul", "sahi",
        "हाँ", "हां", "हा", "हान", "बिल्कुल", "सही", "ओके", "यस")
    private val no = setOf("no", "nahi", "nahin", "nope", "mat", "cancel", "नहीं", "नही", "मत", "नो", "कैंसल")
    private val filler = setOf("call", "karo", "kar", "do", "de", "lagao", "ko", "please", "ji", "hai", "theek", "thik",
        "rehne", "it", "him", "her", "wala", "wale", "number", "कॉल", "करो", "कर", "दो", "दे", "लगाओ", "को", "जी",
        "है", "ठीक", "रहने", "वाला", "वाले", "नंबर")
    private val order = listOf(
        setOf("1", "one", "first", "pehla", "pehle", "pahla", "पहला", "पहले", "एक"),
        setOf("2", "two", "second", "dusra", "doosra", "dusre", "दूसरा", "दूसरे"),
        setOf("3", "three", "third", "teesra", "tisra", "तीसरा", "तीसरे"),
        setOf("4", "four", "fourth", "chautha", "चौथा", "चौथे"))

    /** [answer] and [names] are normalized; [names] are the contacts that were offered. */
    fun read(answer: String, names: List<String>): Answer {
        val words = answer.split(' ').filter { it.isNotBlank() }
        if (words.isEmpty()) return Answer.Other
        val meaning = words.filterNot { it in filler }
        if (meaning.any { it in no } && meaning.all { it in no }) return Answer.Cancel
        if (words == listOf("rehne", "do") || words == listOf("रहने", "दो")) return Answer.Cancel
        if (names.size == 1) {
            val agreed = (meaning.isNotEmpty() && meaning.all { it in yes }) || words.joinToString(" ") in
                setOf("call karo", "kar do", "karo", "theek hai", "thik hai", "कॉल करो", "कर दो", "करो", "ठीक है")
            if (agreed && words.none { it in no }) return Answer.Pick(0)
        }
        val said = words.filterNot { it in filler || it in yes || it in no }.joinToString(" ")
        if (said.isBlank()) return Answer.Other
        val exact = names.indexOf(said)
        if (exact >= 0) return Answer.Pick(exact)
        val close = names.indices.filter { level(names[it], said) == 2 }
        if (close.size == 1) return Answer.Pick(close[0])
        if (words.none { it in setOf("torch", "volume", "timer", "alarm") }) {
            val position = order.indexOfFirst { group -> said.split(' ').let { it.size <= 2 && it.first() in group } }
            if (names.size > 1 && position in names.indices) return Answer.Pick(position)
        }
        return Answer.Other
    }
}
