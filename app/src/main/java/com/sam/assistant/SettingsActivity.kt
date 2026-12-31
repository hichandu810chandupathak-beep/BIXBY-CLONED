package com.sam.assistant

import android.app.Activity
import android.content.Intent
import android.view.Gravity
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.Typeface
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.text.InputType
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class SettingsActivity : Activity() {
    private lateinit var page: LinearLayout
    /** The card that the current section's controls go into. */
    private lateinit var card: LinearLayout
    private var tint = 0
    private var sections = 0
    private lateinit var key: EditText
    private lateinit var city: EditText
    private var tts: TextToSpeech? = null
    override fun attachBaseContext(base: android.content.Context) = super.attachBaseContext(Look.wrap(base))


    private val swipe by lazy { SideSwipe(this) }
    /** Sliders and the text box need their own sideways drag. */
    private val draggable = mutableListOf<View>()

    /** A swipe from left to right closes Settings. */
    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
        if (swipe.detect(event, draggable, toLeft = false)) {
            swipe.cancel(event) { super.dispatchTouchEvent(it) }
            finish()
            return true
        }
        return super.dispatchTouchEvent(event)
    }

    override fun finish() {
        super.finish()
        @Suppress("DEPRECATION") overridePendingTransition(0, R.anim.sheet_out)
    }

    private fun keepDrags(view: View) {
        if (view is SeekBar || view is EditText) draggable.add(view)
        if (view is android.view.ViewGroup) for (i in 0 until view.childCount) keepDrags(view.getChildAt(i))
    }

    private fun routines() {
        val box = card
        fun field(label: String) = EditText(this).apply {
            hint = label
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            setTextColor(getColor(R.color.primary_text))
            setHintTextColor(getColor(R.color.secondary_text))
        }.also { box.addView(it) }
        text("IF: aapke bole shabd (jaise study mode), time (roz 7 am), charger lage / charger nikle, battery full, battery 20", 13f, R.color.secondary_text)
        val ifBox = field("IF (agar)")
        text("THEN: koi bhi command, comma se alag. Kuchh bulwana ho to \"bolo ...\"", 13f, R.color.secondary_text)
        val thenBox = field("THEN (to)")
        val saved = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun show() {
            saved.removeAllViews()
            Routines.all(this).forEach { routine ->
                saved.addView(TextView(this).apply {
                    text = "IF  ${routine.ifText}\nTHEN  ${routine.thenText}\n✕ hatane ke liye tap karein"
                    textSize = 14f; setTextColor(getColor(R.color.primary_text)); setPadding(0, dp(10), 0, dp(10))
                    setOnClickListener { Routines.remove(this@SettingsActivity, routine.id); show() }
                })
            }
        }
        button("Save") {
            val condition = ifBox.text.toString().trim()
            val action = thenBox.text.toString().trim()
            if (condition.isEmpty() || action.isEmpty()) {
                Toast.makeText(this, "IF aur THEN dono bharein", Toast.LENGTH_SHORT).show()
            } else {
                Routines.add(this, condition, action)
                ifBox.text.clear(); thenBox.text.clear(); show()
                val message = "रूटीन सेव हो गई। अगर $condition, तो $action।"
                Routines.announce(this, message)
                Toast.makeText(this, "Routine save ho gayi", Toast.LENGTH_SHORT).show()
                say(message, true)
            }
        }
        box.addView(saved)
        show()
        text("Taiyaar routines (tap karke bharein, phir Save)", 14f, R.color.primary_text)
        listOf(
            Triple("Good morning", "good morning", "time, date, aaj ka mausam, aaj ki news"),
            Triple("Good night", "good night", "volume mute, torch off, bolo शुभ रात्रि"),
            Triple("Study mode", "study mode", "volume mute, bolo पढ़ाई शुरू, ध्यान लगाइए"),
            Triple("Battery full alert", "battery full", "bolo बैटरी पूरी भर गई, चार्जर निकाल लीजिए"),
            Triple("Low battery alert", "battery 20", "bolo बैटरी कम है, चार्जर लगा लीजिए"),
            Triple("Charger laga", "charger lage", "battery"),
            Triple("Paani yaad dilao", "11:00 am", "bolo पानी पी लीजिए")
        ).forEach { (label, condition, action) ->
            button(label) { ifBox.setText(condition); thenBox.setText(action) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Auto.schedule(this)
        page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(4), dp(16), dp(32)) }
        card = page
        setContentView(sheet())
        // Once the page is filled, note which controls are dragged sideways.
        page.post { keepDrags(page) }
        // The lower part of the screen only; a tap above it closes the settings.
        window.setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            (resources.displayMetrics.heightPixels * 0.68f).toInt())
        window.setGravity(android.view.Gravity.BOTTOM)
        setFinishOnTouchOutside(true)

        section("🎨  Appearance")
        val modes = listOf("Follow phone" to "system", "Light" to "light", "Dark" to "dark")
        spinner(modes.map { it.first }, modes.indexOfFirst { it.second == Look.mode(this) }) {
            SamSettings.put(this, "theme", modes[it].second); recreate()
        }
        button("Choose my own home background") {
            runCatching { startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), PICK_IMAGE) }
        }
        button("Use Bixby's background") { java.io.File(filesDir, "home_bg").delete() }

        section("⛅  Weather")
        city = EditText(this).apply {
            hint = "Your city"
            inputType = InputType.TYPE_CLASS_TEXT
            setText(SamSettings.city(this@SettingsActivity))
            setTextColor(getColor(R.color.primary_text))
            setHintTextColor(getColor(R.color.secondary_text))
        }
        card.addView(city)

        section("🌐  Language")
        val languages = SamSettings.LANGUAGES
        spinner(languages.map { it.first }, languages.indexOfFirst { it.second == SamSettings.language(this) }) {
            SamSettings.put(this, "language", languages[it].second)
        }

        section("🔊  Voice")
        val voiceBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        card.addView(voiceBox)
        tts = Voice.create(this) { status -> if (status == TextToSpeech.SUCCESS) runOnUiThread { showVoices(voiceBox) } }
        slider("Speed", "speed", SamSettings.speed(this))
        slider("Pitch", "pitch", SamSettings.pitch(this))
        button("Test voice") { say("नमस्ते, मैं बिक्सबी हूँ।", true); say("Hello, I am Bixby.", false) }

        section("🔒  Only my voice")
        val status = text(if (VoiceId.enrolled(this)) "On: your voice is saved." else "Off: anyone can say Hey Bixby.",
            14f, R.color.secondary_text)
        button("Record my voice (say Hey Bixby 5 times)") { enroll(status) }
        button("Turn voice match off") { VoiceId.forget(this); status.text = "Off: anyone can say Hey Bixby." }
        text("Strictness (left is stricter)", 14f, R.color.primary_text)
        card.addView(SeekBar(this).apply {
            max = 40
            progress = ((VoiceId.limit(context) - 0.35f) * 100).toInt()
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) SamSettings.put(context, "voice_limit", 0.35f + progress / 100f)
                }
                override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                override fun onStopTrackingTouch(bar: SeekBar?) = Unit
            })
        })

        section("🚨  Emergency")
        button("Emergency numbers") { open(Intent(this, EmergencyActivity::class.java)) }

        section("🎙️  Wake word check")
        val heard = text(WakeRule.last, 13f, R.color.secondary_text)
        button("Show what Bixby last heard") { heard.text = WakeRule.last + "\n" + WakeRule.micState() }

        section("⚙️  Behaviour")
        toggle("Spoken replies", "spoken")
        toggle("Keep listening after a reply", "follow_up")
        toggle("Floating orb", "orb")
        toggle("Vibration alert", "vibrate")

        section("🎵  Music app")
        val apps = listOf("Any installed app" to "") + MediaActions.APPS
        spinner(apps.map { it.first }, apps.indexOfFirst { it.second == SamSettings.musicApp(this) }) {
            SamSettings.put(this, "music_app", apps[it].second)
        }

        section("✨  AI (Google Gemini)")
        key = EditText(this).apply {
            hint = "API key"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(SamSettings.apiKey(this@SettingsActivity))
            setTextColor(getColor(R.color.primary_text))
            setHintTextColor(getColor(R.color.secondary_text))
        }
        card.addView(key)
        text("With a key, questions Bixby cannot handle are sent to Google.", 12f, R.color.secondary_text)

        section("📰  News and reminders")
        toggle("News notifications (every hour, 7 AM to 10 PM)", "news")
        val reminders = text("Reminders set: ${Auto.count(this)}", 14f, R.color.secondary_text)
        button("Clear all reminders") {
            Auto.handle(this, Reminders.Request.Clear); reminders.text = "Reminders set: 0"
        }

        section("🎧  Earbuds")
        card.addView(Switch(this).apply {
            text = "Free earbud taps while music plays (no wake word then)"
            textSize = 16f; setTextColor(getColor(R.color.primary_text))
            isChecked = SamSettings.optIn(context, "free_taps")
            setOnCheckedChangeListener { _, checked -> SamSettings.put(context, "free_taps", checked) }
        })

        section("📱  Phone setup")
        button("Default assistant (orb ke liye zaroori)") { open(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) }
        button("Battery optimisation") { open(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        button("Permissions") { open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }
        button("Phone voice settings") { open(Intent("com.android.settings.TTS_SETTINGS")) }
        if (Build.VERSION.SDK_INT >= 26) button("\"Hey Bixby\" notification band karein") {
            open(Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                .putExtra(Settings.EXTRA_CHANNEL_ID, "sam_voice_listener"))
        }

        section("ℹ️  About")
        button("Welcome page") { open(Intent(this, WelcomeActivity::class.java).putExtra(WelcomeActivity.EXTRA_PREVIEW, true)) }
        text("Bixby\nDesigned and developed by Chandan Pathak", 14f, R.color.secondary_text)

        section("⚡  Routines and modes")
        routines()
    }

    private var wakeModel: org.vosk.Model? = null
    private var sampler: MicListener? = null

    private fun enroll(status: TextView) {
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            status.text = "Allow the microphone first."; return
        }
        stopSampling()
        VoiceId.enrolling = true
        status.text = "Getting ready…"
        val samples = mutableListOf<FloatArray>()
        fun next() {
            val model = wakeModel ?: return
            val speaker = VoiceId.model(this) ?: run { status.text = "Voice model did not load."; stopSampling(); return }
            status.text = "Say “Hey Bixby” (${samples.size + 1} of 5), then pause."
            sampler = MicListener(model, { _, voice ->
                sampler?.stop(); sampler = null
                if (voice != null) samples.add(voice)
                if (samples.size < 5) next()
                else { VoiceId.save(this, samples); status.text = "Saved. Bixby now listens for your voice."; stopSampling() }
            }, { status.text = "Microphone is busy."; stopSampling() }, speaker = speaker)
        }
        // Give the wake service a moment to release the microphone.
        page.postDelayed({
            if (!VoiceId.enrolling) return@postDelayed
            if (wakeModel != null) next()
            else org.vosk.android.StorageService.unpack(this, "model-en-in", "model",
                { wakeModel = it; if (VoiceId.enrolling) next() }, { status.text = "Model did not load." })
        }, 1500L)
    }

    private fun stopSampling() {
        sampler?.stop(); sampler = null
        VoiceId.enrolling = false
    }

    private fun showVoices(box: LinearLayout) {
        val engine = tts ?: return
        for ((code, name) in listOf("hi" to "Hindi", "en" to "English")) {
            val voices = Voice.voices(engine).filter { it.locale.language == code }
            if (voices.isEmpty()) continue
            val labels = listOf("$name: automatic (male)") + voices.indices.map { "$name voice ${it + 1}" }
            val current = voices.indexOfFirst { it.name == SamSettings.voice(this, code) } + 1
            spinner(labels, current, box) {
                SamSettings.put(this, "voice_$code", if (it == 0) "" else voices[it - 1].name)
                say(if (code == "hi") "यह मेरी आवाज़ है।" else "This is my voice.", true)
            }
        }
    }

    private fun say(message: String, flush: Boolean) {
        val engine = tts ?: return
        Voice.apply(engine, this, message)
        engine.speak(message, if (flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, "test")
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun text(value: String, size: Float, color: Int) = TextView(this).apply {
        text = value; textSize = size; setTextColor(getColor(color)); setPadding(0, dp(6), 0, dp(6))
    }.also { card.addView(it) }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat()
    }

    private fun faded(color: Int, alpha: Int) = (color and 0x00FFFFFF) or (alpha shl 24)

    /** A grab handle and title that stay put, with the cards scrolling under them. */
    private fun sheet(): View {
        val sheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val round = dp(28).toFloat()
            background = GradientDrawable().apply {
                setColor(getColor(R.color.screen_background))
                cornerRadii = floatArrayOf(round, round, round, round, 0f, 0f, 0f, 0f)
            }
        }
        sheet.addView(View(this).apply { background = rounded(getColor(R.color.surface_stroke), 3) },
            LinearLayout.LayoutParams(dp(44), dp(5)).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(10) })
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(22), dp(6), dp(12), dp(6)) }
        header.addView(TextView(this).apply {
            text = "Settings"; textSize = 24f; setTypeface(typeface, Typeface.BOLD)
            setTextColor(getColor(R.color.primary_text))
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(TextView(this).apply {
            text = "✕"; textSize = 20f; gravity = Gravity.CENTER; contentDescription = "Close"
            setTextColor(getColor(R.color.secondary_text)); setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(dp(48), dp(48)))
        sheet.addView(header)
        sheet.addView(ScrollView(this).apply { addView(page) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        return sheet
    }

    /** Starts a new card with its own colour; the controls added after this go inside it. */
    private fun section(title: String) {
        tint = TINTS[sections++ % TINTS.size]
        card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(14))
            background = rounded(getColor(R.color.surface), 20).apply { setStroke(dp(1), faded(tint, 0x66)) }
        }
        page.addView(card, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12) })
        card.addView(TextView(this).apply {
            text = title; textSize = 15f; setTypeface(typeface, Typeface.BOLD); setTextColor(tint)
            setPadding(0, 0, 0, dp(8))
        })
    }

    private fun button(label: String, action: () -> Unit) {
        card.addView(Button(this).apply {
            text = label; isAllCaps = false; textSize = 15f; stateListAnimator = null
            setTextColor(getColor(R.color.primary_text))
            background = RippleDrawable(ColorStateList.valueOf(faded(tint, 0x55)), rounded(faded(tint, 0x24), 14), null)
            minimumHeight = dp(48)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            setOnClickListener { action() }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
    }

    private fun toggle(label: String, name: String) {
        card.addView(Switch(this).apply {
            text = label; textSize = 16f; setTextColor(getColor(R.color.primary_text)); setPadding(0, dp(10), 0, dp(10))
            isChecked = SamSettings.flag(context, name)
            setOnCheckedChangeListener { _, checked -> SamSettings.put(context, name, checked) }
        })
    }

    private fun slider(label: String, name: String, value: Float) {
        text(label, 14f, R.color.primary_text)
        // 0.5x to 1.5x
        card.addView(SeekBar(this).apply {
            max = 100
            progress = ((value - 0.5f) * 100).toInt()
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) SamSettings.put(this@SettingsActivity, name, 0.5f + progress / 100f)
                }
                override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                override fun onStopTrackingTouch(bar: SeekBar?) = Unit
            })
        })
    }

    private fun spinner(labels: List<String>, selected: Int, box: LinearLayout = card, onPick: (Int) -> Unit) {
        box.addView(Spinner(this).apply {
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, labels)
            val start = selected.coerceAtLeast(0)
            setSelection(start)
            var last = start
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    (view as? TextView)?.setTextColor(getColor(R.color.primary_text))
                    if (position != last) { last = position; onPick(position) }
                }
                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }
        })
    }

    private fun open(intent: Intent) {
        runCatching { startActivity(intent) }
            .onFailure { Toast.makeText(this, "Not available on this phone.", Toast.LENGTH_SHORT).show() }
    }

    override fun onPause() {
        stopSampling()
        SamSettings.put(this, "api_key", key.text.toString().trim())
        SamSettings.put(this, "city", city.text.toString().trim())
        super.onPause()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val picked = data?.data ?: return
        if (requestCode != PICK_IMAGE || resultCode != RESULT_OK) return
        runCatching {
            contentResolver.openInputStream(picked)!!.use { input ->
                java.io.File(filesDir, "home_bg").outputStream().use { input.copyTo(it) }
            }
        }.onSuccess { Toast.makeText(this, "Background saved.", Toast.LENGTH_SHORT).show() }
    }

    private companion object {
        const val PICK_IMAGE = 7
        val TINTS = listOf(0xFFE0537A.toInt(), 0xFF3F83E8.toInt(), 0xFF1C9C74.toInt(), 0xFFA862D6.toInt(),
            0xFFCF7A12.toInt(), 0xFF0F9BAE.toInt())
    }
    override fun onDestroy() { tts?.shutdown(); super.onDestroy() }
}
