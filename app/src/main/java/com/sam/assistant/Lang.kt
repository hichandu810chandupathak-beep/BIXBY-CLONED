package com.sam.assistant

/** Keeps Sam's built-in replies in the language the user spoke. Plain Kotlin, so it can be tested. */
object Lang {
    private val hindiWords = setOf("karo", "kholo", "khol", "kya", "hai", "hain", "mera", "meri", "mujhe", "tum", "aap",
        "ko", "se", "aur", "chalao", "bajao", "lagao", "batao", "sunao", "kitne", "baje", "nahi", "badhao",
        "band", "kam", "kaise", "haan", "nahi", "dikhao", "ho", "kaun", "gaana", "gana", "lo", "abhi", "aaj")

    fun isHindi(text: String): Boolean = text.any { it in '\u0900'..'\u097F' } ||
        text.lowercase().split(Regex("[^a-z]+")).any { it in hindiWords }

    /** Pattern of a built-in message to its Hindi and English wording. */
    private val table: List<Triple<String, String, String>> = listOf(
        Triple("Abhi (.+?) baje hain\\.", "अभी $1 बजे हैं।", "It's $1."),
        Triple("Aaj (.+?) hai\\.", "आज $1 है।", "Today is $1."),
        Triple("Torch on\\.", "टॉर्च चालू कर दी।", "Torch on."),
        Triple("Torch off\\.", "टॉर्च बंद कर दी।", "Torch off."),
        Triple("Media volume updated\\.", "आवाज़ बदल दी।", "Volume updated."),
        Triple("Battery (\\d+)% hai\\.", "बैटरी $1 प्रतिशत है।", "Battery is at $1 percent."),
        Triple("Opening (.+?)\\.(?= |$)", "$1 खोल रहा हूँ।", "Opening $1."),
        Triple("Setting the timer\\.", "टाइमर लगा रहा हूँ।", "Setting the timer."),
        Triple("Setting an alarm for (\\d\\d:\\d\\d)\\.", "$1 का अलार्म लगा रहा हूँ।", "Setting an alarm for $1."),
        Triple("Photo le raha hoon\\.", "फ़ोटो ले रहा हूँ।", "Taking a photo."),
        Triple("(\\S.*?) ko call kar raha hoon\\.", "$1 को कॉल कर रहा हूँ।", "Calling $1."),
        Triple("(.+?) naam ka contact nahi mila\\.", "$1 नाम का कॉन्टैक्ट नहीं मिला।", "I couldn't find a contact named $1."),
        Triple("Kaunsa\\? (.+?)\\. Poora naam bolo\\.", "कौन सा? $1। पूरा नाम बोलिए।", "Which one? $1. Say the full name."),
        Triple("(.+?) chalane ke liye bhej diya\\.", "$1 चला रहा हूँ।", "Playing $1."),
        Triple("YouTube par (.+?) search kiya\\.", "YouTube पर $1 खोजा है।", "I searched YouTube for $1."),
        Triple("This app is not available on your device: (.+?)\\.", "$1 ऐप आपके फ़ोन में नहीं मिला।", "$1 is not on your phone."),
        Triple("Gaana rok diya\\.", "गाना रोक दिया।", "Music paused."),
        Triple("Agla gaana\\.", "अगला गाना।", "Next song."),
        Triple("Pichla gaana\\.", "पिछला गाना।", "Previous song."),
        Triple("Gaana chalu kiya\\.", "गाना चालू कर दिया।", "Music resumed."),
        Triple("Going back\\.", "पीछे जा रहा हूँ।", "Going back."),
        Triple("आपका स्वागत है! 😊", "आपका स्वागत है।", "You're welcome."),
        Triple("नमस्ते! मैं Bixbi हूँ। बताइए, मैं आपकी क्या मदद कर सकता हूँ\\?",
            "नमस्ते! मैं बिक्सबी हूँ। बताइए, क्या मदद करूँ?", "Hello! I'm Bixbi. How can I help?"),
        Triple("मैं Bixbi हूँ — आपके डिवाइस पर चलने वाला निजी voice assistant\\.",
            "मैं बिक्सबी हूँ, आपका निजी सहायक।", "I'm Bixbi, your personal voice assistant."),
        Triple("मैं तैयार हूँ। आप कैसे हैं\\?", "मैं तैयार हूँ। आप कैसे हैं?", "I'm ready. How are you?")
    )

    fun localize(reply: String, hindi: Boolean): String = table.fold(reply) { text, (pattern, hi, en) ->
        Regex(pattern).replace(text, if (hindi) hi else en)
    }
}
