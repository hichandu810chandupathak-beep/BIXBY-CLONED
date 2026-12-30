package com.sam.assistant

/** Finds an earlier exchange that answers a new question. Plain Kotlin, so it can be tested. */
object Recall {
    data class Entry(val question: String, val answer: String)

    private val filler = ("a an the is are was were am i you me my your to of in on for and or do does did can could " +
        "what who when where which how why tell about please hai hain tha thi the ho hu hoon kya kaun kab kahan kaise " +
        "kyun kyu mera meri mere tumhara aap tum main mujhe mujhko batao bataya bolo bola ka ki ke ko se me mein par " +
        "ne to bhi yaad pehle pahle maine humne " +
        "है हैं था थी थे हो हूँ क्या कौन कब कहाँ कैसे क्यों मेरा मेरी मेरे तुम्हारा आप तुम मैं मुझे बताओ बताया बोलो बोला " +
        "का की के को से में पर ने तो भी याद पहले मैंने हमने").split(' ').toSet()
    private val fresh = listOf("today", "latest", "now", "news", "score", "price", "weather", "aaj", "abhi", "taza",
        "khabar", "mausam", "आज", "अभी", "ताज़ा", "खबर", "मौसम", "भाव")
    private val past = listOf("yaad hai", "yaad he", "maine bataya", "maine kya", "pehle bataya", "pehle kya", "pahle",
        "i told you", "do you remember", "did i tell", "याद है", "मैंने बताया", "मैंने क्या", "पहले बताया", "पहले क्या")

    private fun plain(text: String) = text.lowercase().replace(Regex("[^\\p{L}\\p{M}\\p{N} ]"), " ")
        .replace(Regex("\\s+"), " ").trim()

    fun keywords(text: String): Set<String> = plain(text).split(' ').filter { it.isNotEmpty() && it !in filler }.toSet()

    /**
     * With internet only a question about the past, or nearly the same question again, is answered from
     * memory. Without it, a looser match is better than nothing. The newest match wins.
     */
    fun find(entries: List<Entry>, question: String, online: Boolean): String? {
        val asked = plain(question)
        val words = keywords(question)
        if (words.isEmpty()) return null
        val aboutPast = past.any { it in asked }
        if (online && !aboutPast && (words.size < 3 || fresh.any { it in asked.split(' ') })) return null
        var best: Entry? = null
        var top = 0.0
        for (entry in entries) {
            val saved = keywords(entry.question)
            val score = when {
                aboutPast -> words.count { it in saved || it in keywords(entry.answer) }.toDouble() / words.size
                else -> words.intersect(saved).size.toDouble() / words.union(saved).size
            }
            if (score >= top && score > 0) { best = entry; top = score }
        }
        val needed = if (aboutPast) 0.5 else if (online) 0.8 else 0.6
        return best?.takeIf { top >= needed }?.let {
            // What the user said then may itself be the answer to what is asked now.
            if (aboutPast) "${it.question}. ${it.answer}" else it.answer
        }
    }
}
