package com.sam.assistant

/** Reading camera and message requests. Plain Kotlin, so it can be tested. Inputs are normalized. */
object Messaging {
    data class Camera(val front: Boolean, val click: Boolean)

    fun camera(text: String): Camera? {
        val words = text.split(' ')
        fun has(vararg options: String) = options.any { it in words }
        val selfie = has("selfie", "सेल्फी")
        val camera = has("camera", "कैमरा")
        val photo = selfie || has("photo", "picture", "pic", "फोटो")
        val take = has("click", "clik", "khinch", "khincho", "kheench", "kheencho", "lo", "lelo", "le", "take", "capture",
            "क्लिक", "खींचो", "खींच", "लो")
        val open = has("open", "kholo", "khol", "chalu", "on", "खोलो", "खोल", "चालू")
        if (has("band", "close", "gallery", "banao", "bhejo", "send", "dikhao", "बंद", "भेजो")) return null
        val click = (take && (photo || camera)) || (selfie && !open && !camera)
        val asked = click || (camera && (open || words.size == 1 || has("front", "back", "rear")))
        if (!asked) return null
        return Camera(selfie || has("front", "फ्रंट"), click)
    }

    const val SMS = "sms"
    const val GOOGLE = "com.google.android.apps.messaging"
    const val WHATSAPP = "com.whatsapp"
    const val INSTAGRAM = "com.instagram.android"
    const val MESSENGER = "com.facebook.orca"

    /** The app said by name, or "". */
    fun app(text: String): String {
        fun said(vararg names: String) = names.any { " $it " in " $text " }
        return when {
            said("whatsapp", "whats app", "watsapp", "व्हाट्सएप", "वाट्सएप", "व्हाट्सऐप") -> WHATSAPP
            said("instagram", "insta", "इंस्टाग्राम") -> INSTAGRAM
            said("facebook", "messenger", "फेसबुक", "मैसेंजर") -> MESSENGER
            said("google message", "google messages") -> GOOGLE
            said("sms", "default", "normal", "simple", "एसएमएस") -> SMS
            else -> ""
        }
    }

    /** True when the app said is the cloned "WhatsApp 2". */
    fun second(text: String) = Regex("(whatsapp|whats app|व्हाट्सएप) ?(2|two|do number|dusra|दो|दूसरा)( |$)").containsMatchIn(text)

    data class Request(val name: String, val body: String, val app: String)

    private val nouns = setOf("text", "message", "msg", "massage", "sms", "मैसेज", "मेसेज", "संदेश", "टेक्स्ट")
    private val verbs = setOf("karo", "kar", "kardo", "do", "de", "bhejo", "bhej", "bhejdo", "send", "likho", "likh",
        "करो", "कर", "भेजो", "भेज", "लिखो", "दो")
    private val appWords = setOf("whatsapp", "whats", "app", "watsapp", "instagram", "insta", "facebook", "messenger",
        "google", "sms", "default", "2", "two", "व्हाट्सएप", "वाट्सएप", "व्हाट्सऐप", "इंस्टाग्राम", "फेसबुक", "मैसेंजर")
    private val glue = setOf("pe", "par", "pr", "se", "me", "mein", "on", "from", "via", "using", "a", "an", "the",
        "ek", "please", "पर", "से", "में", "एक")

    /** A request such as "text karo rohit ko kaisa h bhai", or null. Missing parts are left blank. */
    fun request(text: String): Request? {
        val words = text.split(' ').filter { it.isNotBlank() }
        val app = app(text)
        val noun = words.any { it in nouns }
        val verb = words.any { it in verbs }
        val english = words.firstOrNull() in setOf("send", "text", "message")
        if (!((noun && verb) || (app.isNotEmpty() && words.any { it in setOf("bhejo", "bhej", "send", "भेजो") }) || english))
            return null
        if (words.any { it in setOf("padho", "padh", "read", "dikhao", "open", "kholo", "पढ़ो", "खोलो") }) return null

        val ko = words.indexOfFirst { it == "ko" || it == "को" }
        val to = words.indexOf("to")
        val name: List<String>
        var body: List<String>
        if (ko >= 0) {
            name = words.take(ko).filterNot { it in nouns || it in verbs || it in appWords || it in glue }
            body = words.drop(ko + 1)
        } else if (to >= 0) {
            val rest = words.drop(to + 1)
            val cut = rest.indexOfFirst { it in setOf("saying", "that", "ki") }
            name = (if (cut < 0) rest else rest.take(cut)).filterNot { it in appWords || it in glue }
            body = if (cut < 0) emptyList() else rest.drop(cut + 1)
        } else {
            name = emptyList()
            body = emptyList()
        }
        // Drop command words around the message, such as "message bhejo ki".
        while (body.isNotEmpty() && (body.first() in nouns || body.first() in verbs || body.first() in appWords ||
                body.first() in glue || body.first() in setOf("ki", "likho", "कि"))) body = body.drop(1)
        if (body.size >= 2 && body[body.size - 2] in nouns && body.last() in verbs) body = body.dropLast(2)
        return Request(name.joinToString(" "), body.joinToString(" "), app)
    }

    private val yes = setOf("haan", "han", "haa", "ha", "yes", "yeah", "ok", "okay", "sure", "bilkul", "theek", "thik",
        "hai", "h", "bhejo", "bhej", "do", "de", "send", "karo", "kar", "it", "ji", "हाँ", "हां", "हा", "भेजो", "भेज",
        "दो", "करो", "जी", "ठीक", "है")
    private val no = setOf("nahi", "nahin", "no", "mat", "cancel", "ruko", "rehne", "नहीं", "नही", "मत", "रुको", "कैंसल")

    fun agreed(text: String): Boolean {
        val words = text.split(' ').filter { it.isNotBlank() }
        return words.isNotEmpty() && words.all { it in yes } &&
            words.any { it in setOf("haan", "han", "haa", "ha", "yes", "yeah", "ok", "okay", "sure", "bilkul", "bhejo",
                "bhej", "send", "theek", "thik", "हाँ", "हां", "हा", "भेजो", "भेज", "ठीक") }
    }

    fun refused(text: String) = text.split(' ').any { it in no }

    /** Digits with the country code, as WhatsApp wants them. Ten digit numbers are taken as Indian. */
    fun international(number: String): String {
        val digits = number.filter { it.isDigit() }
        return when {
            number.startsWith("+") -> digits
            digits.length == 10 -> "91$digits"
            digits.length == 11 && digits.startsWith("0") -> "91" + digits.drop(1)
            else -> digits
        }
    }
}
