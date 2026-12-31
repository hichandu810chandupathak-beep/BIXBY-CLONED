package com.sam.assistant

/** Text-only parsing of commands. Inputs are lower case, without punctuation except commas. */
object Phrases {
    private val stopService = Regex("^(?:hey )?(?:(?:bixby|bixbi|बिक्सबी) )?(?:(?:apni|अपनी) )?" +
        "(?:(?:service|सर्विस) (?:band|off|stop|बंद|ऑफ)(?: (?:karo|kar do|ho jao|करो|कर दो))?" +
        "|(?:stop|turn off|switch off) (?:the |your )?service)$")

    /** "Sam, apni service band karo" switches Sam off completely. */
    private val quiet = Regex("^(?:(?:(?:hey|हे) )?(?:bixby|bixbi|बिक्सबी) (?:stop|chup|ruko|bas|स्टॉप|चुप|रुको|बस)" +
        "(?: (?:karo|kar do|ho jao|raho|करो|कर दो|हो जाओ|रहो))?|(?:stop|स्टॉप) (?:bixby|bixbi|बिक्सबी))$")

    /** "Sam stop": end the conversation. A bare "stop" is left alone, as it may mean the music. */
    fun wantsQuiet(text: String) = quiet.matches(text.lowercase().replace(Regex("[,.!?।]"), " ")
        .trim().replace(Regex("\\s+"), " "))

    private val emergency = Regex("^(?:(?:hey )?(?:(?:bixby|bixbi|बिक्सबी) )?)?(?:(?:show|open) )?(?:emergency|इमरजेंसी|एमरजेंसी)" +
        "(?: (?:contacts?|numbers?|कॉन्टैक्ट्स|कॉन्टैक्ट|नंबर))?(?: (?:dikhao|dikha do|kholo|batao|दिखाओ|दिखा दो|खोलो|बताओ))?$")

    fun wantsEmergency(text: String) = emergency.matches(text.lowercase().replace(Regex("[,.!?।]"), " ")
        .trim().replace(Regex("\\s+"), " "))

    private val asking = setOf("kyu", "kyun", "kyon", "kyo", "why", "kaise", "kaisi", "kaisa",
        "क्यों", "क्यूं", "क्यूँ", "कैसे", "कैसी", "कैसा")

    /** A why or how question, or "what is ...": to be answered, not taken as a command. */
    fun isQuestion(command: String): Boolean {
        val words = command.lowercase().split(' ')
        return words.any { it in asking } || "kya hota" in command || "क्या होता" in command ||
            Regex("(^| )how (?!much|many)").containsMatchIn(command.lowercase())
    }

    private val complaint = Regex("(bola|kaha|boli|kahi) (tha|thi|hi nahi)|(nahi|nhi) (bola|kaha)|kab (bola|kaha)|" +
        "(बोला|कहा|बोली|कही) (था|थी|ही नहीं)|नहीं (बोला|कहा)|कब (बोला|कहा)")

    /** "I did not say that": talk about a command, not the command. A time in it makes it a request again. */
    fun isComplaint(command: String) = command.none { it.isDigit() } && complaint.containsMatchIn(command.lowercase())

    private val doIt = setOf("lagao", "laga", "lagado", "lagana", "set", "start", "chalu", "karo", "kar", "kardo",
        "लगाओ", "लगा", "लगादो", "लगाना", "सेट", "चालू", "करो", "कर")

    /** An alarm or timer word alone in a long sentence is only talk. */
    fun asksToSet(command: String): Boolean {
        val words = command.lowercase().split(' ').filter { it.isNotBlank() }
        return !isComplaint(command) && (command.any { it.isDigit() } || words.size <= 2 || words.any { it in doIt })
    }

    fun wantsSamOff(text: String) = stopService.matches(text.lowercase().replace(Regex("[,.!?।]"), " ")
        .replace(Regex("\\s+"), " ").trim())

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

    data class Music(val query: String, val playlist: Boolean, val app: String = "")

    fun music(text: String): Music? {
        val words = text.split(' ')
        val app = namedApp(" $text ")
        val nouns = setOf("gana", "gaana", "gaane", "song", "songs", "music", "playlist", "playlish", "video", "videos",
            "गाना", "गाने", "वीडियो")
        val verbs = setOf("play", "bajao", "baja", "chalao", "chala", "sunao", "बजाओ", "चलाओ", "सुनाओ") +
            if (app.isEmpty()) emptySet() else setOf("find", "fine", "lagao", "लगाओ")
        val playFirst = words.first() == "play" && words.getOrNull(1) !in setOf("store", "games")
        if (words.any { it in setOf("kholo", "open", "खोलो") }) return null
        var filler = nouns + verbs + setOf("do", "karo", "kar", "meri", "mera", "mere", "my", "koi", "ek", "please",
            "se", "from", "wala", "search", "karke", "ke", "google", "sunayen", "सर्च", "करके", "सुनाओ", "on", "par", "pe",
            "spotify", "youtube", "yt")
        if (app.isNotEmpty()) filler = filler + setOf("samsung", "jiosaavn", "jio", "saavn", "app", "me", "mein", "m",
            "k", "ka", "find", "fine", "यूट्यूब", "स्पॉटिफाई", "सैमसंग", "पर", "में", "के", "से")
        val query = words.filterNot { it in filler }.joinToString(" ")
        val asked = words.any { it in nouns } && words.any { it in verbs }
        val appRequest = app.isNotEmpty() && words.any { it in verbs } && query.isNotBlank()
        if (!playFirst && !asked && !appRequest) return null
        return Music(query, "playlist" in words || "playlish" in words, app)
    }

    /** Package of the music or video app said by name, or "". */
    private fun namedApp(text: String): String {
        fun said(vararg names: String) = names.any { " $it " in text }
        return when {
            said("youtube music", "yt music") -> "com.google.android.apps.youtube.music"
            said("youtube", "yt", "यूट्यूब") -> "com.google.android.youtube"
            said("spotify", "स्पॉटिफाई") -> "com.spotify.music"
            said("samsung", "सैमसंग") -> "com.sec.android.app.music"
            said("jiosaavn", "jio saavn", "saavn") -> "com.jio.media.jiobeats"
            said("gaana app") -> "com.gaana"
            else -> ""
        }
    }

    /** The city asked about ("" if none was said), or null when this is not a weather question. */
    fun weatherCity(text: String): String? {
        val words = text.split(' ')
        val topic = setOf("weather", "mausam", "temperature", "taapman", "मौसम", "तापमान")
        if (words.none { it in topic }) return null
        if (words.any { it in setOf("open", "kholo", "app") }) return null
        val filler = topic + setOf("ka", "ki", "ke", "kya", "hai", "kaisa", "kaisi", "batao", "btao", "bataiye", "in", "me",
            "mein", "of", "the", "what", "s", "is", "how", "today", "aaj", "kal", "tomorrow", "abhi", "tell", "about",
            "google", "pe", "par", "search", "karke", "kar", "karo", "mujhe", "please", "like", "right", "now",
            "का", "की", "कैसा", "है", "आज", "कल", "अभी", "बताओ", "में", "क्या")
        return words.filterNot { it in filler }.joinToString(" ")
    }

    /** "image" or "video" when the user asks Sam to create one, otherwise null. */
    fun creation(text: String): String? {
        val words = text.split(' ')
        fun has(vararg options: String) = options.any { it in words }
        if (!has("banao", "bana", "banado", "banaiye", "generate", "create", "बनाओ", "बना") &&
            words.firstOrNull() !in setOf("draw", "make")) return null
        return when {
            has("video", "वीडियो") -> "video"
            has("photo", "image", "picture", "tasveer", "फोटो", "तस्वीर", "इमेज") -> "image"
            else -> null
        }
    }

    /** True when the results should be shown on screen instead of spoken. */
    fun wantsToSee(text: String) = text.split(' ').any { it in showWords }

    private val showWords = setOf("dikhao", "dikha", "dikhaye", "dikhaiye", "show", "दिखाओ", "दिखा", "दिखाइए")

    /** What to look up, or null when this is not a search request. */
    fun searchQuery(text: String): String? {
        val words = text.split(' ')
        val search = words.any { it in setOf("search", "सर्च", "khojo", "खोजो") } ||
            ("google" in words && words.any { it in setOf("pe", "par", "karke", "kar") })
        if (!search || words.any { it in setOf("kholo", "open") }) return null
        val filler = setOf("search", "google", "pe", "par", "on", "karke", "kar", "ke", "karo", "batao", "btao",
            "bataiye", "tell", "me", "about", "for", "please", "and", "sunao", "ko", "mujhe", "kya", "k", "khojo",
            "सर्च", "करके", "करो", "बताओ", "गूगल", "पर", "खोजो", "मुझे", "do") + showWords
        return words.filterNot { it in filler }.joinToString(" ").takeIf { it.isNotBlank() }
    }

    /** "pause", "resume", "next" or "previous" for the music that is playing. */
    fun mediaControl(text: String): String? {
        val words = text.split(' ').toSet()
        fun has(vararg options: String) = options.any { it in words }
        val music = has("gana", "gaana", "gaane", "song", "music", "गाना", "गाने", "म्यूजिक")
        if (!music && text !in setOf("pause", "resume", "next", "previous", "pause karo")) return null
        return when {
            has("band", "roko", "rok", "stop", "pause", "बंद", "रोको", "रोक") -> "pause"
            has("next", "agla", "अगला") -> "next"
            has("previous", "pichla", "पिछला") -> "previous"
            has("resume") -> "resume"
            else -> null
        }
    }

    fun asksDeveloper(text: String): Boolean {
        val aboutSam = Regex("(?:^| )(bixby|bixbi|बिक्सबी|tum|tumhe|tumhein|you|your|aap|aapko|तुम|तुम्हें|आपको)(?: |$)").containsMatchIn(text)
        val maker = Regex("developer|developed|creator|created|made you|kisne banaya|किसने बनाया|डेवलपर").containsMatchIn(text)
        return aboutSam && maker
    }

    fun isPhoto(text: String): Boolean {
        val words = text.split(' ')
        if ("selfie" in words) return words.none { it in setOf("kholo", "dikhao") }
        return words.any { it == "photo" || it == "फोटो" } &&
            words.any { it in setOf("click", "lo", "le", "khicho", "khincho", "kheencho", "take", "खींचो", "लो") }
    }
}
