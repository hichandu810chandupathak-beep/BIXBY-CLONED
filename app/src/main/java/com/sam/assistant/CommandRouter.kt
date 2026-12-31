package com.sam.assistant

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.Manifest
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.provider.MediaStore
import android.provider.Settings
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.Executors

class CommandRouter(private val context: Context) {
    /** False after actions that should not be followed by more listening, such as calls or music. */
    @Volatile var keepListening = true
    /** True while Sam has asked a question and waits for the answer. */
    @Volatile var expectReply = false
        private set
    /** Contacts offered in the last question, as name to number. */
    @Volatile private var offered: List<Pair<String, String>> = emptyList()
    @Volatile private var offeredAt = 0L
    @Volatile private var offeredInHindi = false

    fun cancelPending() { offered = emptyList(); draft = null; expectReply = false }

    /** A message being put together; nothing is sent until the user says yes. */
    private class Draft(var name: String, var body: String, var app: String, val hindi: Boolean, var second: Boolean) {
        var number = ""
        var contact = ""
        var people: List<Pair<String, String>> = emptyList()
        var step = ""
        var at = System.currentTimeMillis()
    }
    @Volatile private var draft: Draft? = null
    /** True when this exchange is conversation worth remembering. */

    /** AI replies are already in the right language. */
    @Volatile private var fromAi = false
        private set

    fun execute(raw: String, respond: (String) -> Unit) {
        worker.execute {
            // Commands end here; conversation switches this back on.
            keepListening = false
            fromAi = false
            expectReply = false
            Acted.clear()
            val text = raw.trim().replace(Regex("(?i)^(?:hey\\s+)?(?:bixby\\b|bixbi\\b|बिक्सबी)[,!.]?\\s*"), "")
            val reply: (String) -> Unit = { message ->
                val spoken = if (fromAi) message else Lang.localize(message, Lang.isHindi(text))
                mainHandler.post { respond(spoken) }
            }
            runCatching { if (!answerDraft(text, reply) && !answerPending(text, reply)) run(text, reply) }.onFailure {
                Log.e("Sam", "Command failed", it)
                reply("Ye command poori nahi ho payi: " + it.javaClass.simpleName)
            }
        }
    }

    /** For a routine started by time, charger or battery. */
    fun routine(routine: Routines.Routine, respond: (String) -> Unit) {
        worker.execute {
            keepListening = false
            expectReply = false
            var message = ""
            runCatching { runRoutine(routine) { message = it } }.onFailure { Log.e("Sam", "Routine failed", it) }
            mainHandler.post { respond(message) }
        }
    }

    private fun runRoutine(routine: Routines.Routine, respond: (String) -> Unit) {
        val replies = mutableListOf<String>()
        var first = true
        Routines.steps(routine.thenText).forEach { step ->
            if (step.say) replies.add(step.text) else Phrases.steps(step.text.lowercase()).forEach { command ->
                // Give the previous app time to open.
                if (!first) Thread.sleep(1500L)
                first = false
                executeCommand(command, true) { replies.add(Lang.localize(it, Lang.isHindi(routine.thenText))) }
            }
        }
        keepListening = false
        fromAi = true
        respond(replies.filter { it.isNotBlank() }.joinToString(" "))
    }

    /** Handles "yes", "no" or a name said after Sam asked whom to call. */
    private fun answerPending(text: String, respond: (String) -> Unit): Boolean {
        val choices = offered
        offered = emptyList()
        if (choices.isEmpty() || System.currentTimeMillis() - offeredAt > 60_000L) return false
        return when (val answer = ContactMatch.read(normalize(text), choices.map { normalize(it.first) })) {
            is ContactMatch.Answer.Pick -> {
                fromAi = true
                val (name, number) = choices[answer.index]
                dial(number, name) { respond(Lang.localize(it, offeredInHindi)) }
                true
            }
            ContactMatch.Answer.Cancel -> {
                fromAi = true
                respond(if (offeredInHindi) "ठीक है, कॉल नहीं कर रहा।" else "Okay, I won't call.")
                true
            }
            ContactMatch.Answer.Other -> false
        }
    }

    private fun run(text: String, respond: (String) -> Unit) {
        val whole = normalize(text)
        // Read before commands are split at "and", which may be part of a message.
        if (Phrases.wantsSamOff(whole)) { switchOff(respond); return }
        Routines.spoken(context, whole)?.let { runRoutine(it, respond); return }
        Reminders.parse(text)?.let { respond(Auto.handle(context, it)); return }
        Messaging.request(whole)?.let {
            val next = Draft(it.name, it.body, it.app, Lang.isHindi(text), Messaging.second(whole))
            proceed(next, respond)
            return
        }
        val camera = Messaging.camera(whole)
        if (camera != null && !Phrases.isQuestion(whole) && listOf("torch", "flash", "alarm", "timer").none { it in whole.split(' ') }) {
            openCamera(camera, respond)
            return
        }
        // Commas are kept here because they separate commands.
        val spoken = text.lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{M}\\p{N}, ]"), " ")
            .replace(Regex("\\s+"), " ").trim()
        Phrases.splitApps(spoken)?.let { splitScreen(it, respond); return }
        val steps = Phrases.steps(spoken)
        if (steps.size > 1) runAll(steps, respond) else executeCommand(text, true, respond)
    }

    private fun say(draft: Draft, hi: String, en: String) = if (draft.hindi) hi else en

    private fun question(next: Draft, step: String, text: String, respond: (String) -> Unit) {
        next.step = step
        next.at = System.currentTimeMillis()
        draft = next
        expectReply = true
        keepListening = true
        fromAi = true
        respond(text)
    }

    /** Asks for whatever is still missing, then for the final yes. */
    private fun proceed(next: Draft, respond: (String) -> Unit) {
        fromAi = true
        keepListening = true
        if (next.contact.isEmpty()) {
            if (next.name.isBlank()) return question(next, "name", say(next, "किसे मैसेज भेजूँ?", "Who should I message?"), respond)
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED)
                return respond("Bixby app kholkar Contacts permission do.")
            val (clear, matches) = findContacts(next.name)
            if (matches.isEmpty()) return question(next, "name",
                say(next, "${next.name} नाम का contact नहीं मिला। नाम दोबारा बोलिए।", "I found no contact called ${next.name}. Say the name again."), respond)
            if (!clear && matches.size > 1) {
                next.people = matches
                val names = matches.joinToString(", ") { it.first }
                return question(next, "person", say(next, "किसे भेजूँ? $names।", "Which one? $names."), respond)
            }
            next.contact = matches[0].first
            next.number = matches[0].second
        }
        if (next.body.isBlank()) return question(next, "body",
            say(next, "${next.contact} को क्या लिखूँ?", "What should I write to ${next.contact}?"), respond)
        if (next.app.isEmpty()) {
            val apps = MessageSender.choices(context).joinToString(", ")
            return question(next, "app", say(next, "किस app से भेजूँ? $apps।", "Which app? $apps."), respond)
        }
        val app = MessageSender.label(next.app) + if (next.second) " 2" else ""
        question(next, "confirm", say(next, "$app से ${next.contact} को भेजूँ: ${next.body}?",
            "Send to ${next.contact} on $app: ${next.body}?"), respond)
    }

    private fun answerDraft(text: String, respond: (String) -> Unit): Boolean {
        val current = draft ?: return false
        draft = null
        if (System.currentTimeMillis() - current.at > 60_000L) return false
        val said = normalize(text)
        fromAi = true
        // While writing the message, "no" may be part of it, so only a clear cancel stops.
        val stop = if (current.step == "body") said in setOf("cancel", "cancel karo", "rehne do", "कैंसल", "रहने दो")
            else Messaging.refused(said)
        if (stop) { respond(say(current, "ठीक है, नहीं भेज रहा।", "Okay, I won't send it.")); return true }
        when (current.step) {
            "name" -> { current.name = said; proceed(current, respond) }
            "person" -> {
                val answer = ContactMatch.read(said, current.people.map { normalize(it.first) })
                if (answer is ContactMatch.Answer.Pick) {
                    current.contact = current.people[answer.index].first
                    current.number = current.people[answer.index].second
                    proceed(current, respond)
                } else { current.name = said; proceed(current, respond) }
            }
            "body" -> { current.body = said; proceed(current, respond) }
            "app" -> {
                current.app = Messaging.app(said)
                current.second = Messaging.second(said)
                proceed(current, respond)
            }
            else -> {
                if (!Messaging.agreed(said)) { fromAi = false; return false }
                keepListening = false
                Acted.screen = true
                respond(MessageSender.send(context, current.app, current.number, current.body, current.hindi))
            }
        }
        return true
    }

    /** The phone's own camera. A photo is taken only when asked. */
    private fun openCamera(request: Messaging.Camera, respond: (String) -> Unit) {
        keepListening = false
        if (request.click) {
            val side = if (request.front) "Front camera" else "Back camera"
            // Sam's own camera: the phone camera's shutter cannot be pressed from outside.
            runCatching {
                context.startActivity(Intent(context, CameraActivity::class.java)
                    .putExtra(CameraActivity.EXTRA_FRONT, request.front).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.onSuccess { Acted.screen = true; respond("$side se photo le raha hoon.") }.onFailure { respond("Camera nahi khul paya.") }
            return
        }
        val intent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val side = if (request.front) 1 else 0
        intent.putExtra("android.intent.extras.CAMERA_FACING", side)
            .putExtra("android.intent.extra.USE_FRONT_CAMERA", request.front)
            .putExtra("android.intent.extras.LENS_FACING_FRONT", side)
        if (runCatching { context.startActivity(intent) }.isFailure) { respond("Camera nahi khul paya."); return }
        Acted.screen = true
        val name = if (request.front) "Front camera" else "Back camera"
        respond("$name khol diya.")
    }

    /** Google-grounded answer if the key allows it, else today's Google News. Never opens the browser. */
    private fun search(query: String, hindi: Boolean, respond: (String) -> Unit, question: String = query) {
        val key = SamSettings.apiKey(context).isNotBlank()
        var found = if (key) SamBrain.search(context, question, hindi) else null
        if (found == null) {
            val headlines = WebInfo.news(query, hindi)
            if (key) found = SamBrain.fromHeadlines(context, question, headlines, hindi)
            if (found == null && headlines.isNotEmpty()) found =
                (if (hindi) "ताज़ा खबरें: " else "Latest headlines: ") + headlines.take(3).joinToString(". ")
        }
        fromAi = true
        keepListening = true
        respond(found ?: if (hindi) "इसका ताज़ा जवाब अभी नहीं मिला। देखना हो तो 'search करके दिखाओ' बोलिए।"
            else "I couldn't get a fresh answer. Say 'search and show' to see it.")
    }

    private fun browse(query: String, respond: (String) -> Unit) {
        keepListening = false
        val url = "https://www.google.com/search?q=" + URLEncoder.encode(query, "UTF-8")
        launchIntent(Intent(Intent.ACTION_VIEW, Uri.parse(url)), "Searching the web for: $query", respond)
    }

    private fun runAll(steps: List<String>, respond: (String) -> Unit) {
        val replies = mutableListOf<String>()
        steps.forEachIndexed { index, step ->
            // Give the previous app time to open.
            if (index > 0) Thread.sleep(1500L)
            executeCommand(step, false) { replies.add(it) }
        }
        respond(replies.joinToString(" "))
    }

    /** Says goodbye first, then stops listening until the user starts Sam again. */
    private fun switchOff(respond: (String) -> Unit) {
        keepListening = false
        context.getSharedPreferences("sam_setup", Context.MODE_PRIVATE).edit().putBoolean("voice_listening_enabled", false).apply()
        respond("Bixby band ho raha hai.")
        val app = context.applicationContext
        mainHandler.postDelayed({
            runCatching { app.startService(Intent(app, WakeWordForegroundService::class.java)
                .setAction(WakeWordForegroundService.ACTION_STOP)) }
        }, 3_000L)
    }

    private fun splitScreen(names: List<String>, respond: (String) -> Unit) {
        keepListening = false
        respond("Split screen " + names.joinToString(" aur ") + " ke liye abhi nahi hota.")
    }

    private fun executeCommand(raw: String, useBrain: Boolean, respond: (String) -> Unit) {
        val command = Words.command(normalize(raw))
        if (command.isBlank()) { respond("Please say a complete command."); return }
        val words = command.split(' ')
        val wantsCall = command.startsWith("call ") || command.startsWith("phone ") ||
            Regex("(call|phone) (karo|kar do|lagao|karna)|कॉल|फोन लगाओ|फोन करो| ko (call|phone)$").containsMatchIn(command)
        if (wantsCall && words.none { it in setOf("mat", "nahi", "not", "don", "मत", "नहीं") }) {
            call(raw, command, respond)
            return
        }
        if (Phrases.wantsEmergency(command)) {
            keepListening = false
            launchIntent(Intent(context, EmergencyActivity::class.java), "Emergency numbers khol diye. 112 sabhi emergency ke liye hai.", respond)
            return
        }
        when {
            command in setOf("home", "go home", "open home screen", "show home screen") -> {
                launchIntent(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), "Opening Home screen.", respond); return
            }
            command in setOf("back", "go back", "press back") -> { goBack(respond); return }
            !Phrases.isQuestion(command) && (command.contains("wifi") || command.contains("wi fi")) -> {
                val action = if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS
                launchIntent(Intent(action), "Opening Wi-Fi controls. Confirm the change in Android settings.", respond); return
            }
            !Phrases.isQuestion(command) && command.contains("bluetooth") -> {
                launchIntent(Intent(Settings.ACTION_BLUETOOTH_SETTINGS), "Opening Bluetooth settings. Confirm the change in Android settings.", respond); return
            }
            !Phrases.isQuestion(command) && (command.contains("airplane") || command.contains("flight mode")) -> {
                launchIntent(Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS), "Opening Airplane Mode settings. Android controls this toggle.", respond); return
            }
            command in setOf("settings", "open settings", "phone settings", "system settings") -> {
                launchIntent(Intent(Settings.ACTION_SETTINGS), "Opening Settings.", respond); return
            }
        }
        if (Phrases.asksDeveloper(command)) {
            fromAi = true
            keepListening = true
            respond(if (Lang.isHindi(raw)) "मुझे चंदन पाठक ने डेवलप किया है।" else "Bixby was developed by Chandan Pathak.")
            return
        }
        val question = Phrases.isQuestion(command)
        Phrases.mediaControl(command)?.takeUnless { question }?.let { keepListening = false; MediaActions.control(context, it, respond); return }
        val music = Phrases.music(command).takeUnless { question }
        // A long description of a song is a hint: let the AI work out which song is meant.
        val hint = music != null && useBrain && !music.playlist && music.app.isEmpty() && music.query.split(' ').size >= 4 &&
            SamSettings.apiKey(context).isNotBlank() && hasInternet()
        if (music != null && !hint) { keepListening = false; MediaActions.play(context, music, respond); return }
        Phrases.creation(command)?.let {
            keepListening = false
            fromAi = true
            respond(if (it == "video") "Video banana abhi Bixby me nahi hai." else Lang.localize(Pictures.create(context, raw), Lang.isHindi(raw)))
            return
        }
        val hindi = Lang.isHindi(raw)
        Phrases.weatherCity(command)?.let { spoken ->
            keepListening = true
            val city = spoken.ifBlank { SamSettings.city(context) }
            fromAi = true
            respond(when {
                city.isBlank() -> if (hindi) "किस शहर का मौसम? या Settings में अपना शहर डालिए।" else "Which city? You can also set it in Settings."
                else -> WebInfo.weather(city, hindi)
                    ?: if (hindi) "$city का मौसम नहीं मिल पाया।" else "I couldn't get the weather for $city."
            })
            return
        }
        Phrases.searchQuery(command)?.let {
            if (Phrases.wantsToSee(command)) browse(it, respond) else search(it, hindi, respond)
            return
        }
        // The AI's "take photo" and "take selfie" commands end up here.
        Messaging.camera(command)?.let { openCamera(it, respond); return }
        if (DeviceActions(context).handle(raw, command, respond)) return
        val brain = useBrain && SamSettings.apiKey(context).isNotBlank() && hasInternet()
        // Canned replies are only a fallback, so that real conversation reaches the AI.
        if (!brain) AssistantCore.reply(raw)?.let { keepListening = true; respond(it); return }
        val appName = extractAppName(Words.command(normalize(raw)))
        val several = brain && Phrases.hasJoiner(command)
        if (!several && appName != null && launchApp(appName, respond)) return
        if (!hint && launchApp(command, respond, exactOnly = true)) return
        if (brain) {
            val answer = SamBrain.ask(context, raw)
            val actions = answer.commands
            val topic = actions.singleOrNull()?.takeIf { it.startsWith("search ", true) }?.substring(7)?.trim()
            when {
                !topic.isNullOrBlank() ->
                    if (Phrases.wantsToSee(normalize(raw))) browse(topic, respond)
                    else search(topic, Lang.isHindi(raw), respond, raw)
                actions.size > 1 -> runAll(actions, respond)
                actions.size == 1 -> Phrases.splitApps(actions[0])?.let { splitScreen(it, respond) }
                    ?: executeCommand(actions[0], false, respond)
                else -> {
                    fromAi = true
                    keepListening = true
                    respond(if (answer.silent) "" else answer.reply.ifBlank { "Ek baar phir boliye." })
                }
            }
            return
        }
        if (appName != null) { respond("This app is not available on your device: $appName."); return }
        if (!hasInternet()) { respond("You're offline. Installed apps and supported device settings still work."); return }
        val url = "https://www.google.com/search?q=" + URLEncoder.encode(raw.trim(), "UTF-8")
        launchIntent(Intent(Intent.ACTION_VIEW, Uri.parse(url)), "Searching the web for: " + raw.trim(), respond)
    }


    private fun call(raw: String, command: String, respond: (String) -> Unit) {
        val typed = Regex("[+]?[0-9][0-9() -]{1,}[0-9]").find(raw)?.value?.replace(Regex("[^0-9+]"), "")
        if (typed != null) { dial(typed, typed, respond); return }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            respond("Bixby app kholkar Contacts permission do."); return
        }
        val name = command.split(' ').filterNot { it in callWords }.joinToString(" ")
        val (exact, matches) = findContacts(name)
        when {
            matches.isEmpty() -> respond("$name naam ka contact nahi mila.")
            exact -> dial(matches[0].second, matches[0].first, respond)
            else -> ask(raw, matches.take(4), respond)
        }
    }

    /** Never call on a partial name without asking. */
    private fun ask(raw: String, choices: List<Pair<String, String>>, respond: (String) -> Unit) {
        offered = choices
        offeredAt = System.currentTimeMillis()
        offeredInHindi = Lang.isHindi(raw)
        expectReply = true
        keepListening = true
        fromAi = true
        val names = choices.joinToString(", ") { it.first }
        respond(when {
            choices.size == 1 -> if (offeredInHindi) "क्या $names को कॉल करूँ?" else "Should I call $names?"
            offeredInHindi -> "किसे कॉल करूँ? $names।"
            else -> "Which one should I call? $names."
        })
    }

    private fun dial(number: String, label: String, respond: (String) -> Unit) {
        keepListening = false
        val direct = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        val intent = Intent(if (direct) Intent.ACTION_CALL else Intent.ACTION_DIAL, Uri.fromParts("tel", number, null))
        launchIntent(intent, if (direct) "$label ko call kar raha hoon." else "Call permission nahi hai, dialer khol diya.", respond)
    }

    /** True when the contact is clear enough to call, otherwise false with the ones to ask about. */
    private fun findContacts(name: String): Pair<Boolean, List<Pair<String, String>>> {
        if (name.isBlank()) return false to emptyList()
        val contacts = LinkedHashMap<String, String>()
        runCatching {
            context.contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null)?.use {
                while (it.moveToNext()) {
                    val saved = it.getString(0).orEmpty()
                    val phone = it.getString(1).orEmpty().replace(Regex("[^0-9+]"), "")
                    if (phone.isNotBlank()) contacts.putIfAbsent(saved, phone)
                }
            }
        }
        val list = contacts.entries.map { it.toPair() }
        val found = ContactMatch.findAny(name, list.map { normalize(it.first) })
        return found.direct to found.choices.map { list[it] }
    }

    private fun launchApp(name: String, respond: (String) -> Unit, exactOnly: Boolean = false): Boolean {
        val wanted = Words.app(normalize(name))
        fun best(apps: List<AppIndex.App>) = apps
            .map { it to score(wanted, normalize(it.label), normalize(it.packageName.substringAfterLast('.'))) }
            .filter { it.second >= if (exactOnly) 96 else 65 }
            .maxByOrNull { it.second }?.first
        // Rescan only when an explicit "open" request misses, for newly installed apps.
        // A name written differently may still sound the same; only a single such app is opened.
        fun alike() = ContactMatch.sound(wanted).takeIf { it.replace(" ", "").length >= 3 }?.let { heard ->
            AppIndex.apps(context).filter { ContactMatch.sound(normalize(it.label)) == heard }.singleOrNull()
        }
        val app = best(AppIndex.apps(context)) ?: (if (exactOnly) null else best(AppIndex.apps(context, true)) ?: alike())
            ?: return false
        val intent = context.packageManager.getLaunchIntentForPackage(app.packageName) ?: return false
        launchIntent(intent, "Opening " + app.label + ".", respond)
        return true
    }

    private fun score(wanted: String, label: String, packageName: String): Int {
        if (wanted == label) return 100
        if (wanted == packageName) return 96
        if (label.startsWith(wanted)) return 88
        if (label.contains(wanted)) return 80
        val a = wanted.split(' ').filter { it.length > 1 }.toSet()
        val b = label.split(' ').filter { it.length > 1 }.toSet()
        return if (a.isNotEmpty() && a.intersect(b).isNotEmpty()) 65 + 15 * a.intersect(b).size / a.size else 0
    }

    private fun extractAppName(raw: String): String? {
        val value = raw.trim()
        val lower = normalize(value)
        val suffix = listOf(" kholo", " khol do", " open karo", " chalao", " खोलो").firstOrNull { lower.endsWith(it) }
        if (suffix != null) return lower.removeSuffix(suffix).takeIf { it.isNotBlank() }
        val prefixes = listOf("please open ", "open ", "launch ", "start ")
        val prefix = prefixes.firstOrNull { lower.startsWith(it.trim()) } ?: return null
        return value.drop(prefix.trim().length).trim().takeIf { it.isNotBlank() }
    }

    private fun launchIntent(intent: Intent, message: String, respond: (String) -> Unit) {
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onSuccess { Acted.screen = true; respond(message) }
            .onFailure { respond("That action is not available on this Android version.") }
    }

    private fun goBack(respond: (String) -> Unit) {
        respond("Back dabana abhi Bixby nahi kar sakta.")
    }

    private fun hasInternet(): Boolean {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = manager.activeNetwork ?: return false
        val caps = manager.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    companion object {
        private val callWords = setOf("call", "phone", "please", "ko", "karo", "karna", "kar", "do", "lagao", "kijiye", "karein", "lagaiye", "dijiye", "कीजिए", "करें", "लगाइए", "लगा", "दीजिए", "प्लीज", "कॉल", "फोन", "को", "करो", "कर", "दो", "लगाओ")
        private val worker = Executors.newSingleThreadExecutor()
        private val mainHandler = Handler(Looper.getMainLooper())
    }

    private fun normalize(value: String) = value.lowercase(Locale.ROOT)
        .replace(Regex("[^\\p{L}\\p{M}\\p{N} ]"), " ").replace(Regex("\\s+"), " ").trim()
}
