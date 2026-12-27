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
