package com.sam.assistant

import android.app.Activity
import android.content.Intent
import android.net.Uri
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
    private lateinit var key: EditText
    private lateinit var city: EditText
    private var tts: TextToSpeech? = null
    override fun attachBaseContext(base: android.content.Context) = super.attachBaseContext(Look.wrap(base))


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(16), dp(20), dp(40)) }
        setContentView(ScrollView(this).apply {
            fitsSystemWindows = true
            setBackgroundColor(getColor(R.color.screen_background))
            addView(page)
        })
        text("Settings", 26f, R.color.primary_text)

        section("Appearance")
        val modes = listOf("Follow phone" to "system", "Light" to "light", "Dark" to "dark")
        spinner(modes.map { it.first }, modes.indexOfFirst { it.second == Look.mode(this) }) {
            SamSettings.put(this, "theme", modes[it].second); recreate()
        }
        button("Choose my own home background") {
            runCatching { startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), PICK_IMAGE) }
        }
        button("Use Sam's background") { java.io.File(filesDir, "home_bg").delete() }

        section("Weather")
        city = EditText(this).apply {
            hint = "Your city"
            inputType = InputType.TYPE_CLASS_TEXT
            setText(SamSettings.city(this@SettingsActivity))
            setTextColor(getColor(R.color.primary_text))
            setHintTextColor(getColor(R.color.secondary_text))
        }
        page.addView(city)

        section("Language")
        val languages = SamSettings.LANGUAGES
        spinner(languages.map { it.first }, languages.indexOfFirst { it.second == SamSettings.language(this) }) {
            SamSettings.put(this, "language", languages[it].second)
        }

        section("Voice")
        val voiceBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(voiceBox)
        tts = Voice.create(this) { status -> if (status == TextToSpeech.SUCCESS) runOnUiThread { showVoices(voiceBox) } }
        slider("Speed", "speed", SamSettings.speed(this))
        slider("Pitch", "pitch", SamSettings.pitch(this))
        button("Test voice") { say("नमस्ते, मैं सैम हूँ।", true); say("Hello, I am Sam.", false) }

        section("Only my voice")
        val status = text(if (VoiceId.enrolled(this)) "On: your voice is saved." else "Off: anyone can say Hey Sam.",
            14f, R.color.secondary_text)
        button("Record my voice (say Hey Sam 5 times)") { enroll(status) }
        button("Turn voice match off") { VoiceId.forget(this); status.text = "Off: anyone can say Hey Sam." }
        text("Strictness (left is stricter)", 14f, R.color.primary_text)
        page.addView(SeekBar(this).apply {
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

        section("Emergency")
        button("Emergency numbers") { open(Intent(this, EmergencyActivity::class.java)) }

        section("Wake word check")
        val heard = text(WakeRule.last, 13f, R.color.secondary_text)
        button("Show what Sam last heard") { heard.text = WakeRule.last + "\n" + WakeRule.micState() }

        section("Behaviour")
        toggle("Spoken replies", "spoken")
        toggle("Keep listening after a reply", "follow_up")
        toggle("Floating orb", "orb")
        toggle("Vibration alert", "vibrate")
        toggle("Earbuds mic se Hey Sam (sound me cut aa sakta hai)", "bt_mic_wake", false)

        section("Music app")
        val apps = listOf("Any installed app" to "") + MediaActions.APPS
        spinner(apps.map { it.first }, apps.indexOfFirst { it.second == SamSettings.musicApp(this) }) {
            SamSettings.put(this, "music_app", apps[it].second)
        }

        section("AI (Google Gemini)")
        key = EditText(this).apply {
            hint = "API key"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(SamSettings.apiKey(this@SettingsActivity))
            setTextColor(getColor(R.color.primary_text))
            setHintTextColor(getColor(R.color.secondary_text))
        }
        page.addView(key)
        text("With a key, questions Sam cannot handle are sent to Google.", 12f, R.color.secondary_text)

        section("Phone setup")
        button("Default assistant (orb ke liye zaroori)") { open(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) }
        button("Battery optimisation") { open(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        button("Permissions") { open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }
        button("Phone voice settings") { open(Intent("com.android.settings.TTS_SETTINGS")) }

        section("About")
        button("Welcome page") { open(Intent(this, WelcomeActivity::class.java).putExtra(WelcomeActivity.EXTRA_PREVIEW, true)) }
        text("Sam\nDesigned and developed by Chandan Pathak", 14f, R.color.secondary_text)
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
            status.text = "Say “Hey Sam” (${samples.size + 1} of 5), then pause."
            sampler = MicListener(model, { _, voice ->
                sampler?.stop(); sampler = null
                if (voice != null) samples.add(voice)
                if (samples.size < 5) next()
                else { VoiceId.save(this, samples); status.text = "Saved. Sam now listens for your voice."; stopSampling() }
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
    }.also { page.addView(it) }

    private fun section(title: String) {
        text(title, 13f, R.color.accent).setPadding(0, dp(22), 0, dp(6))
    }

    private fun button(label: String, action: () -> Unit) {
        page.addView(Button(this).apply { text = label; isAllCaps = false; setOnClickListener { action() } })
    }

    private fun toggle(label: String, name: String, standard: Boolean = true) {
        page.addView(Switch(this).apply {
            text = label; textSize = 16f; setTextColor(getColor(R.color.primary_text)); setPadding(0, dp(10), 0, dp(10))
            isChecked = if (standard) SamSettings.flag(context, name) else SamSettings.optIn(context, name)
            setOnCheckedChangeListener { _, checked -> SamSettings.put(context, name, checked) }
        })
    }

    private fun slider(label: String, name: String, value: Float) {
        text(label, 14f, R.color.primary_text)
        // 0.5x to 1.5x
        page.addView(SeekBar(this).apply {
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

    private fun spinner(labels: List<String>, selected: Int, box: LinearLayout = page, onPick: (Int) -> Unit) {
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

    private companion object { const val PICK_IMAGE = 7 }
    override fun onDestroy() { tts?.shutdown(); super.onDestroy() }
}
