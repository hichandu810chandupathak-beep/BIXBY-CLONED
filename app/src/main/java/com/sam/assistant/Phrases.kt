package com.sam.assistant

/** Text-only parsing of commands. Inputs are lower case, without punctuation except commas. */
object Phrases {
    private val joiner = Regex("\\s*,\\s*|\\s+(?:and then|after that|uske baad|aur phir|then|and|aur|phir|fir|or|और फिर|उसके बाद|और|फिर)\\s+")
    private val command = Regex(
        "^(?:open|launch|start|call|phone|play|take|torch) .+|" +
        ".+ (?:kholo|khol do|open karo|chalao|bajao|lagao|badhao|kam karo|on karo|off karo|call karo|click karo|photo lo|खोलो|बजाओ|करो)$|" +
        ".*(?:torch|alarm|timer|volume|battery|selfie).*|" +
        "^(?:time|date|camera|home|back|settings|wifi|bluetooth)$")
    private val openVerb = Regex("^(?:open|launch) (.+)$|^(.+) (?:kholo|khol do|open karo|खोलो)$")

    fun hasJoiner(text: String) = joiner.containsMatchIn(text)

    /** Splits one sentence into several commands, or returns it whole when unsure. */
    fun steps(text: String): List<String> {
        val parts = text.split(joiner).map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size < 2) return listOf(text)
        if (parts.all { command.matches(it) }) {
            // "open camera and take a photo" needs only the photo.
            return if (parts.any(::isPhoto)) parts.filterNot { it in setOf("camera", "open camera", "camera kholo", "camera open karo") }
            else parts
        }
        // "youtube aur whatsapp kholo"
        val match = openVerb.find(text) ?: return listOf(text)
        val names = match.groupValues.drop(1).first { it.isNotEmpty() }.split(joiner)
        return if (names.size > 1 && names.none { command.matches(it) }) names.map { "open $it" } else listOf(text)
    }

    fun splitApps(text: String): List<String>? {
        val words = text.split(' ')
        if ("split" !in words) return null
        val filler = setOf("split", "screen", "me", "mein", "main", "mode", "karo", "kar", "do", "open", "kholo",
            "ko", "in", "please", "ek", "saath", "sath", "apps", "app")
        return text.split(joiner).map { part -> part.split(' ').filterNot { it in filler }.joinToString(" ") }
            .filter { it.isNotBlank() }
    }

    data class Music(val query: String, val playlist: Boolean, val preferYouTube: Boolean)

    fun music(text: String): Music? {
        val words = text.split(' ')
        val nouns = setOf("gana", "gaana", "gaane", "song", "songs", "music", "playlist", "गाना", "गाने")
        val verbs = setOf("play", "bajao", "baja", "chalao", "chala", "sunao", "बजाओ", "चलाओ", "सुनाओ")
        val playFirst = words.first() == "play" && words.getOrNull(1) !in setOf("store", "games")
        if (words.any { it in setOf("kholo", "open", "खोलो") }) return null
        if (!playFirst && !(words.any { it in nouns } && words.any { it in verbs })) return null
        val filler = nouns + verbs + setOf("do", "karo", "kar", "meri", "mera", "mere", "my", "koi", "ek", "please",
            "se", "from", "wala", "on", "par", "pe", "spotify", "youtube", "yt")
        return Music(words.filterNot { it in filler }.joinToString(" "), "playlist" in words,
            "youtube" in words || "yt" in words)
    }

    fun isPhoto(text: String): Boolean {
        val words = text.split(' ')
        if ("selfie" in words) return words.none { it in setOf("kholo", "dikhao") }
        return words.any { it == "photo" || it == "फोटो" } &&
            words.any { it in setOf("click", "lo", "le", "khicho", "khincho", "kheencho", "take", "खींचो", "लो") }
    }
}
