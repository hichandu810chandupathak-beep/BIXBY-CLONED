package com.sam.assistant

import android.accessibilityservice.AccessibilityServiceInfo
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
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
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

    fun cancelPending() { offered = emptyList(); expectReply = false }

    /** AI replies are already in the right language. */
    @Volatile private var fromAi = false
        private set

    fun execute(raw: String, respond: (String) -> Unit) {
        worker.execute {
            keepListening = true
            fromAi = false
            expectReply = false
            val text = raw.trim().replace(Regex("(?i)^(?:hey\\s+)?sam\\b[,!.]?\\s*"), "")
            val reply: (String) -> Unit = { message ->
                val spoken = if (fromAi) message else Lang.localize(message, Lang.isHindi(text))
                mainHandler.post { respond(spoken) }
            }
            runCatching { if (!answerPending(text, reply)) run(text, reply) }.onFailure {
                Log.e("Sam", "Command failed", it)
                reply("Ye command poori nahi ho payi: " + it.javaClass.simpleName)
            }
        }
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
        // Commas are kept here because they separate commands.
        val spoken = text.lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{M}\\p{N}, ]"), " ")
            .replace(Regex("\\s+"), " ").trim()
        Phrases.splitApps(spoken)?.let { splitScreen(it, respond); return }
        val steps = Phrases.steps(spoken)
        if (steps.size > 1) runAll(steps, respond) else executeCommand(text, true, respond)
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

    private fun splitScreen(names: List<String>, respond: (String) -> Unit) {
        keepListening = false
        if (names.size != 2) { respond("Split screen ke liye do apps ke naam bolo."); return }
        val apps = names.map { name ->
            val wanted = normalize(name)
            AppIndex.apps(context).map { it to score(wanted, normalize(it.label), normalize(it.packageName.substringAfterLast('.'))) }
                .filter { it.second >= 65 }.maxByOrNull { it.second }?.first
                ?: run { respond("$name app nahi mila."); return }
        }
        val service = AssistantAccessibilityService.instance
        if (service == null) {
            runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            respond("Split screen ke liye Sam ki Accessibility service on karo."); return
        }
        val intents = apps.map { context.packageManager.getLaunchIntentForPackage(it.packageName)
            ?: run { respond(it.label + " nahi khul sakta."); return } }
        context.startActivity(intents[0].addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        Thread.sleep(1500L)
        if (!service.splitScreen()) { respond("Is phone ne split screen allow nahi kiya."); return }
        Thread.sleep(1200L)
        context.startActivity(intents[1].addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT))
        respond(apps[0].label + " aur " + apps[1].label + " split screen me khol raha hoon.")
    }

    private fun executeCommand(raw: String, useBrain: Boolean, respond: (String) -> Unit) {
        val command = normalize(raw)
        if (command.isBlank()) { respond("Please say a complete command."); return }
        val words = command.split(' ')
        val wantsCall = command.startsWith("call ") || command.startsWith("phone ") ||
            Regex("(call|phone) (karo|kar do|lagao|karna)|कॉल|फोन लगाओ|फोन करो| ko (call|phone)$").containsMatchIn(command)
        if (wantsCall && words.none { it in setOf("mat", "nahi", "not", "don", "मत", "नहीं") }) {
            call(raw, command, respond)
            return
        }
        when {
            command in setOf("home", "go home", "open home screen", "show home screen") -> {
                launchIntent(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), "Opening Home screen.", respond); return
            }
            command in setOf("back", "go back", "press back") -> { goBack(respond); return }
            command.contains("wifi") || command.contains("wi fi") -> {
                val action = if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS
                launchIntent(Intent(action), "Opening Wi-Fi controls. Confirm the change in Android settings.", respond); return
            }
            command.contains("bluetooth") -> {
                launchIntent(Intent(Settings.ACTION_BLUETOOTH_SETTINGS), "Opening Bluetooth settings. Confirm the change in Android settings.", respond); return
            }
            command.contains("airplane") || command.contains("flight mode") -> {
                launchIntent(Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS), "Opening Airplane Mode settings. Android controls this toggle.", respond); return
            }
            command in setOf("settings", "open settings", "phone settings", "system settings") -> {
                launchIntent(Intent(Settings.ACTION_SETTINGS), "Opening Settings.", respond); return
            }
        }
        if (Phrases.asksDeveloper(command)) {
            fromAi = true
            respond(if (Lang.isHindi(raw)) "मुझे चंदन पाठक ने डेवलप किया है।" else "Sam was developed by Chandan Pathak.")
            return
        }
        Phrases.mediaControl(command)?.let { keepListening = false; MediaActions.control(context, it, respond); return }
        val music = Phrases.music(command)
        // A long description of a song is a hint: let the AI work out which song is meant.
        val hint = music != null && useBrain && !music.playlist && music.app.isEmpty() && music.query.split(' ').size >= 4 &&
            SamSettings.apiKey(context).isNotBlank() && hasInternet()
        if (music != null && !hint) { keepListening = false; MediaActions.play(context, music, respond); return }
        Phrases.creation(command)?.let {
            keepListening = false
            fromAi = true
            respond(if (it == "video") "Video banana abhi Sam me nahi hai." else Pictures.create(context, raw))
            return
        }
        val hindi = Lang.isHindi(raw)
        Phrases.weatherCity(command)?.let { spoken ->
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
        if (Phrases.isPhoto(command)) {
            keepListening = false
            val front = command.split(' ').contains("selfie")
            launchIntent(Intent(context, CameraActivity::class.java).putExtra(CameraActivity.EXTRA_FRONT, front),
                "Photo le raha hoon.", respond)
            return
        }
        if (DeviceActions(context).handle(raw, command, respond)) return
        val brain = useBrain && SamSettings.apiKey(context).isNotBlank() && hasInternet()
        // Canned replies are only a fallback, so that real conversation reaches the AI.
        if (!brain) AssistantCore.reply(raw)?.let { respond(it); return }
        val appName = extractAppName(raw)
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
            respond("Sam app kholkar Contacts permission do."); return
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
        val found = ContactMatch.find(name, list.map { normalize(it.first) })
        return found.direct to found.choices.map { list[it] }
    }

    private fun launchApp(name: String, respond: (String) -> Unit, exactOnly: Boolean = false): Boolean {
        val wanted = normalize(name)
        fun best(apps: List<AppIndex.App>) = apps
            .map { it to score(wanted, normalize(it.label), normalize(it.packageName.substringAfterLast('.'))) }
            .filter { it.second >= if (exactOnly) 96 else 65 }
            .maxByOrNull { it.second }?.first
        // Rescan only when an explicit "open" request misses, for newly installed apps.
        val app = best(AppIndex.apps(context)) ?: (if (exactOnly) null else best(AppIndex.apps(context, true))) ?: return false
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
            .onSuccess { respond(message) }
            .onFailure { respond("That action is not available on this Android version.") }
    }

    private fun goBack(respond: (String) -> Unit) {
        val manager = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        val enabled = manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any { it.resolveInfo.serviceInfo.packageName == context.packageName &&
                it.resolveInfo.serviceInfo.name == AssistantAccessibilityService::class.java.name }
        if (enabled && AssistantAccessibilityService.instance?.goBack() == true) respond("Going back.")
        else {
            runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            respond("Enable Sam's Accessibility service in Settings to use the Back voice command.")
        }
    }

    private fun hasInternet(): Boolean {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = manager.activeNetwork ?: return false
        val caps = manager.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    companion object {
        private val callWords = setOf("call", "phone", "please", "ko", "karo", "karna", "kar", "do", "lagao", "कॉल", "फोन", "को", "करो", "कर", "दो", "लगाओ")
        private val worker = Executors.newSingleThreadExecutor()
        private val mainHandler = Handler(Looper.getMainLooper())
    }

    private fun normalize(value: String) = value.lowercase(Locale.ROOT)
        .replace(Regex("[^\\p{L}\\p{M}\\p{N} ]"), " ").replace(Regex("\\s+"), " ").trim()
}
