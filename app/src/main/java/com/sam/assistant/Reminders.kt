package com.sam.assistant

/** Reads spoken reminder requests. Plain Kotlin, so it can be tested. */
object Reminders {
    sealed class Request {
        object ListAll : Request()
        object Clear : Request()
        object NeedTime : Request()
        /** At a clock time, today or tomorrow, and every day if [daily]. */
        data class At(val hour: Int, val minute: Int, val daily: Boolean, val text: String) : Request()
        data class After(val minutes: Int, val text: String) : Request()
    }

    private val topic = Regex("reminder|रिमाइंडर|yaad (?:dila|dilana|dilao|dila do|dilaana)|याद दिला|remind me")
    private val daily = Regex("\\b(?:roz|daily|har din|every day|everyday)\\b|रोज|हर दिन")
    private val relative = Regex("(\\d{1,3}) ?(minutes?|min|मिनट|ghante|ghanta|hours?|घंटे|घंटा) ?(?:baad|later|mein|me|बाद|में)?")
    private val clock = Regex("(\\d{1,2})(?:[:.](\\d{2}))? ?(a\\.?m\\.?|p\\.?m\\.?|baje|बजे|o'clock)|(\\d{1,2}):(\\d{2})")
    private val filler = Regex("\\b(?:hey|bixby|bixbi|reminder|remind me|set|lagao|laga do|karo|kar do|yaad|dilana|dilao|dila|do|" +
        "mujhe|ko|ka|ki|ke|liye|at|to|a|an|the|please|roz|daily|har din|every day|everyday|subah|shaam|sham|raat|dopahar|" +
        "morning|evening|night|sunana|sunao|batana)\\b|रिमाइंडर|याद|दिलाना|दिलाओ|दिला|लगाओ|लगा|करो|कर|दो|मुझे|को|का|की|के|लिए|रोज़|रोज|हर दिन|सुबह|शाम|रात|दोपहर|सुनाना|सुनाओ|बताना")

    private val action = Regex("(^| )(lagao|laga|lagado|lagana|set|add|लगाओ|लगा|लगादो|लगाना|सेट)( |$)|yaad dila|याद दिला|remind me")

    /** Without a time, only a clear request is asked "at what time?". */
    private fun wantsOne(text: String) = action.containsMatchIn(text) || text.split(' ').size <= 2

    fun parse(raw: String): Request? {
        val text = raw.lowercase().replace(Regex("[,!?।]"), " ").replace(Regex("\\s+"), " ").trim()
        val everyDay = daily.containsMatchIn(text)
        if (!topic.containsMatchIn(text)) return null
        if (Phrases.isComplaint(text) || Phrases.isQuestion(text)) return null
        if (Regex("hatao|delete|cancel|mitao|band|हटाओ|मिटाओ|बंद").containsMatchIn(text)) return Request.Clear
        if (Regex("batao|dikhao|list|kaun se|बताओ|दिखाओ").containsMatchIn(text) && !clock.containsMatchIn(text)) return Request.ListAll

        fun about(time: MatchResult) = text.removeRange(time.range)
            .replace(filler, " ").replace(Regex("\\s+"), " ").trim()

        val at = clock.find(text)
        if (at == null) {
            val after = relative.find(text) ?: return if (wantsOne(text)) Request.NeedTime else null
            val number = after.groupValues[1].toInt()
            val unit = after.groupValues[2]
            val minutes = if (unit.startsWith("h") || unit.startsWith("gh") || unit.startsWith("घ")) number * 60 else number
            return if (minutes < 1) Request.NeedTime else Request.After(minutes, about(after))
        }
        var hour = (at.groupValues[1].ifEmpty { at.groupValues[4] }).toInt()
        val minute = (at.groupValues[2].ifEmpty { at.groupValues[5] }).ifEmpty { "0" }.toInt()
        if (hour > 23 || minute > 59) return Request.NeedTime
        val half = at.groupValues[3]
        fun said(vararg words: String) = words.any { it in text }
        hour = when {
            half.startsWith("p") && hour < 12 -> hour + 12
            half.startsWith("a") && hour == 12 -> 0
            said("raat", "रात", "night") && hour == 12 -> 0
            said("raat", "रात", "night") && hour in 6..11 -> hour + 12
            said("shaam", "sham", "dopahar", "evening", "शाम", "दोपहर") && hour < 12 -> hour + 12
            else -> hour
        }
        return Request.At(hour, minute, everyDay, about(at))
    }
}
