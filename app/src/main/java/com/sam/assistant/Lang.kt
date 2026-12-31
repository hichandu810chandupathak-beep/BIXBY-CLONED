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
        Triple("Torch on karni hai ya off\\? Dobara boliye\\.", "टॉर्च चालू करनी है या बंद? दोबारा बोलिए।", "Torch on or off? Please say it again."),
        Triple("Ye command poori nahi ho payi: (\\w+)", "यह काम पूरा नहीं हो पाया: $1", "I couldn't finish that: $1"),
        Triple("Bixby app kholkar Contacts permission do\\.", "Bixby ऐप खोलकर कॉन्टैक्ट की अनुमति दीजिए।", "Open the Bixby app and allow Contacts."),
        Triple("(Front|Back) camera se photo le raha hoon\\.", "$1 कैमरे से फ़ोटो ले रहा हूँ।", "Taking a photo with the $1 camera."),
        Triple("Camera nahi khul paya\\.", "कैमरा नहीं खुल पाया।", "I couldn't open the camera."),
        Triple("(Front|Back) camera khol diya\\.", "$1 कैमरा खोल दिया।", "$1 camera is open."),
        Triple("Bixby band ho raha hai\\.", "बिक्सबी बंद हो रहा है।", "Bixby is switching off."),
        Triple("Split screen (.+?) ke liye abhi nahi hota\\.", "$1 के लिए अभी स्प्लिट स्क्रीन नहीं होती।", "Split screen isn't possible for $1 yet."),
        Triple("Emergency numbers khol diye\\. 112 sabhi emergency ke liye hai\\.", "इमरजेंसी नंबर खोल दिए हैं। 112 हर इमरजेंसी के लिए है।", "Emergency numbers are open. 112 is for every emergency."),
        Triple("Video banana abhi Bixby me nahi hai\\.", "वीडियो बनाना अभी बिक्सबी में नहीं है।", "Bixby can't make videos yet."),
        Triple("Ek baar phir boliye\\.", "एक बार फिर बोलिए।", "Please say that again."),
        Triple("Call permission nahi hai, dialer khol diya\\.", "कॉल की अनुमति नहीं है, इसलिए डायलर खोल दिया।", "I don't have call permission, so I opened the dialer."),
        Triple("Back dabana abhi Bixby nahi kar sakta\\.", "बैक बटन दबाना अभी बिक्सबी से नहीं हो सकता।", "Bixby can't press back yet."),
        Triple("Please say a complete command\\.", "पूरी बात बोलिए।", "Please say a complete command."),
        Triple("That action is not available on this Android version\\.", "यह काम इस फ़ोन में नहीं हो सकता।", "That action is not available on this Android version."),
        Triple("You're offline\\. Installed apps and supported device settings still work\\.", "इंटरनेट बंद है। फ़ोन के ऐप और सेटिंग वाले काम फिर भी होंगे।", "You're offline. Installed apps and supported device settings still work."),
        Triple("Torch is not available right now\\.", "अभी टॉर्च नहीं चल पा रही।", "Torch is not available right now."),
        Triple("Say the timer length, for example: 5 minute timer\\.", "कितनी देर का टाइमर? जैसे: 5 मिनट का टाइमर।", "Say the timer length, for example: 5 minute timer."),
        Triple("Say the alarm time, for example: alarm 6:30 am\\.", "कितने बजे का अलार्म? जैसे: सुबह 6:30 का अलार्म।", "Say the alarm time, for example: alarm 6:30 am."),
        Triple("Couldn't change the volume\\.", "आवाज़ नहीं बदल पाई।", "I couldn't change the volume."),
        Triple("Volume (\\d+)% hai\\.", "आवाज़ $1 प्रतिशत है।", "Volume is at $1 percent."),
        Triple("Ek baar Bixby ko \"Modify system settings\" ki permission dijiye, phir dobara boliye\\.", "एक बार बिक्सबी को सिस्टम सेटिंग बदलने की अनुमति दीजिए, फिर दोबारा बोलिए।", "Allow Bixby to modify system settings once, then ask again."),
        Triple("Brightness (\\d+)% hai\\.", "ब्राइटनेस $1 प्रतिशत है।", "Brightness is at $1 percent."),
        Triple("Brightness nahi badal payi\\.", "ब्राइटनेस नहीं बदल पाई।", "I couldn't change the brightness."),
        Triple("No app on this phone can do that\\.", "इस काम के लिए फ़ोन में कोई ऐप नहीं है।", "No app on this phone can do that."),
        Triple("Koi music app nahi mila\\.", "कोई म्यूज़िक ऐप नहीं मिला।", "I couldn't find a music app."),
        Triple("(\\S.*?) phone me nahi mila\\.", "$1 फ़ोन में नहीं मिला।", "$1 isn't on your phone."),
        Triple("(\\S.*?) nahi khul paya\\.", "$1 नहीं खुल पाया।", "I couldn't open $1."),
        Triple("YouTube par (.*?) khol diya\\. Na chale to video dabaiye\\.", "YouTube पर $1 खोल दिया। न चले तो वीडियो दबाइए।", "I opened $1 on YouTube. Tap the video if it doesn't play."),
        Triple("(\\S.*?) par (.+?) chala raha hoon\\.", "$1 पर $2 चला रहा हूँ।", "Playing $2 on $1."),
        Triple("Pehle Settings me Gemini key daalo\\.", "पहले Settings में Gemini key डालिए।", "Add your Gemini key in Settings first."),
        Triple("Photo banana Android 10 ya naye phone par hi chalta hai\\.", "फ़ोटो बनाना Android 10 या नए फ़ोन पर ही चलता है।", "Making photos needs Android 10 or newer."),
        Triple("Photo save nahi ho payi\\.", "फ़ोटो सेव नहीं हो पाई।", "I couldn't save the photo."),
        Triple("Photo ban gayi\\. Gallery ke Bixby folder me save hai\\.", "फ़ोटो बन गई। गैलरी में सेव है।", "The photo is ready and saved in your gallery."),
        Triple("Photo banane ke liye Gemini key par paid billing chahiye\\.", "फ़ोटो बनाने के लिए Gemini key पर paid billing चाहिए।", "Making photos needs paid billing on the Gemini key."),
        Triple("AI ne photo nahi banayi\\. Kuchh aur likh kar try karo\\.", "AI ने फ़ोटो नहीं बनाई। कुछ और लिखकर देखिए।", "The AI didn't make a photo. Try different words."),
        Triple("Time bhi boliye, jaise: roz 9 baje dawai ka reminder\\.", "समय भी बोलिए, जैसे: रोज़ 9 बजे दवाई का रिमाइंडर।", "Say the time too, for example: medicine reminder at 9 every day."),
        Triple("Saare reminder hata diye\\.", "सारे रिमाइंडर हटा दिए।", "I removed all reminders."),
        Triple("Koi reminder nahi hai\\.", "कोई रिमाइंडर नहीं है।", "There are no reminders."),
        Triple("Roz (\\d\\d:\\d\\d) ka reminder laga diya\\.", "रोज़ $1 का रिमाइंडर लगा दिया।", "Daily reminder set for $1."),
        Triple("(\\d\\d:\\d\\d) ka reminder laga diya\\.", "$1 का रिमाइंडर लगा दिया।", "Reminder set for $1."),
        Triple("(\\d+) minute baad yaad dilaunga\\.", "$1 मिनट बाद याद दिलाऊँगा।", "I'll remind you in $1 minutes."),
        Triple("Roz (\\d\\d:\\d\\d),", "रोज़ $1,", "Daily $1,"),
        Triple("Opening Wi-Fi controls\\. Confirm the change in Android settings\\.", "वाई-फ़ाई की सेटिंग खोल रहा हूँ, बदलाव वहीं कीजिए।", "Opening Wi-Fi controls. Confirm the change in Android settings."),
        Triple("Opening (Bluetooth|Airplane Mode) settings\\. [^.]+\\.", "$1 की सेटिंग खोल रहा हूँ, बदलाव वहीं कीजिए।", "Opening $1 settings. Change it there."),
        Triple("Searching the web for: ", "वेब पर खोज रहा हूँ: ", "Searching the web for: "),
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
        Triple("नमस्ते! मैं Bixby हूँ। बताइए, मैं आपकी क्या मदद कर सकता हूँ\\?",
            "नमस्ते! मैं बिक्सबी हूँ। बताइए, क्या मदद करूँ?", "Hello! I'm Bixby. How can I help?"),
        Triple("मैं Bixby हूँ — आपके डिवाइस पर चलने वाला निजी voice assistant\\.",
            "मैं बिक्सबी हूँ, आपका निजी सहायक।", "I'm Bixby, your personal voice assistant."),
        Triple("मैं तैयार हूँ। आप कैसे हैं\\?", "मैं तैयार हूँ। आप कैसे हैं?", "I'm ready. How are you?")
    )

    fun localize(reply: String, hindi: Boolean): String = table.fold(reply) { text, (pattern, hi, en) ->
        Regex(pattern).replace(text, if (hindi) hi else en)
    }
}
