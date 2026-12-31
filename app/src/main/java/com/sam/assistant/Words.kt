package com.sam.assistant

/** The many ways one thing is said or written down, brought to one. Plain Kotlin, so it can be tested. */
object Words {
    private fun swap(text: String, pairs: List<Pair<String, String>>) = pairs.fold(" $text ") { out, (from, to) ->
        out.replace(Regex("(?<= )(?:$from)(?= )"), to)
    }.trim()

    private val common = listOf(
        "टार्च|तोर्च|टोर्च|torc|tourch|flash light|फ्लैश लाइट|फ्लैशलाइट|फ़्लैशलाइट" to "torch",
        "ओपन" to "open", "खोलिए|खोलिये|खोल दो|खोल दीजिए|खोल दीजिये" to "खोलो", "kholiye|khol dijiye" to "kholo",
        "फ़ोन" to "फोन")

    private val off = "ऑफ|आफ|बन्द|बंध|bandh|bnd|bujhao|bujha do|bujha|बुझाओ|बुझा दो|बुझा|disable"
    private val on = "ऑन|आन|चालू|chalu|chaalu|jalao|jala do|jala|जलाओ|जला दो|जला|enable"

    /** On and off are only rewritten around the torch and volume, as "chalu" also resumes music. */
    fun command(text: String): String {
        var out = swap(text, common)
        val words = out.split(' ')
        if (words.any { it in setOf("torch", "flashlight", "टॉर्च", "volume", "वॉल्यूम") }) {
            out = swap(out, listOf(off to "off", on to "on"))
            // "turn of torch" is how "turn off torch" is often written down.
            out = out.replace(Regex("\\bturn of\\b|\\btorch of\\b|^of torch\\b")) { it.value.replace("of", "off") }
        }
        return out
    }

    private val apps = listOf(
        "यूट्यूब|यू ट्यूब|युट्यूब" to "youtube", "व्हाट्सएप|व्हाट्सऐप|वाट्सएप|वॉट्सऐप|व्हाट्सअप|वाट्सअप" to "whatsapp",
        "इंस्टाग्राम|इन्स्टाग्राम|इंस्टा" to "instagram", "फेसबुक|फ़ेसबुक" to "facebook", "मैसेंजर" to "messenger",
        "गूगल" to "google", "क्रोम" to "chrome", "जीमेल" to "gmail", "मैप्स|मैप" to "maps", "गैलरी" to "gallery",
        "सेटिंग्स|सेटिंग" to "settings", "टेलीग्राम" to "telegram", "स्नैपचैट" to "snapchat", "पेटीएम" to "paytm",
        "फोनपे|फोन पे" to "phonepe", "प्ले स्टोर" to "play store", "कैलकुलेटर" to "calculator", "घड़ी" to "clock",
        "कैलेंडर" to "calendar", "म्यूजिक|म्यूज़िक" to "music", "स्पॉटिफाई|स्पोटिफाई" to "spotify",
        "नेटफ्लिक्स" to "netflix", "अमेज़न|अमेजन|अमेज़ॉन" to "amazon", "फ्लिपकार्ट" to "flipkart",
        "ट्विटर" to "twitter", "कैमरा" to "camera", "फाइल्स|फ़ाइल" to "files", "कॉन्टैक्ट्स|कॉन्टैक्ट" to "contacts")

    /** An app name said in Hindi, as it is written on the phone. */
    fun app(name: String) = swap(name, apps)
}
