package com.sam.assistant

import android.Manifest
import android.app.AlertDialog
import android.text.InputType
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.Spinner
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import android.speech.tts.TextToSpeech
import java.util.Locale
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

class MainActivity : ComponentActivity(), TextToSpeech.OnInitListener {
    private lateinit var chatAdapter: ChatAdapter
    private val callPermissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }
    private lateinit var messageInput: EditText
    private lateinit var commandRouter: CommandRouter
    private var listeningRequested = false
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    private val overlaySettingsLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (Settings.canDrawOverlays(this)) requestVoicePermissions()
        else Toast.makeText(this, "Allow display over other apps to show the floating orb.", Toast.LENGTH_LONG).show()
    }
    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permissions ->
        val granted = permissions[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (granted) startVoiceService()
        else Toast.makeText(this, "Microphone permission is required for voice input.", Toast.LENGTH_LONG).show()
    }
    private val voiceReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == WakeWordForegroundService.ACTION_HEARD) {
                chatAdapter.addMessage(intent.getStringExtra(WakeWordForegroundService.EXTRA_STATUS).orEmpty(), true)
                scrollChatToBottom()
                return
            }
            val message = when (intent?.action) {
                WakeWordForegroundService.ACTION_WAKE_WORD -> "Wake word detected. Say your command."
                WakeWordForegroundService.ACTION_STATUS,
                WakeWordForegroundService.ACTION_COMMAND_RESULT -> intent.getStringExtra(WakeWordForegroundService.EXTRA_STATUS)
                else -> null
            }
            if (!message.isNullOrBlank()) {
                chatAdapter.addMessage(message)
                scrollChatToBottom()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        window.statusBarColor = getColor(R.color.system_bar)
        window.navigationBarColor = getColor(R.color.system_bar)
        window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        commandRouter = CommandRouter(this)
        tts = TextToSpeech(this, this)
        val list = findViewById<RecyclerView>(R.id.chatRecyclerView)
        messageInput = findViewById(R.id.messageInput)
        listeningRequested = getSharedPreferences("sam_setup", MODE_PRIVATE).getBoolean("voice_listening_enabled", false)
        findViewById<TextView>(R.id.settingsButton).setOnClickListener { showSettings() }
        chatAdapter = ChatAdapter()
        list.layoutManager = LinearLayoutManager(this).apply { stackFromEnd = true }
        list.adapter = chatAdapter
        findViewById<ImageButton>(R.id.sendButton).setOnClickListener { sendMessage() }
        findViewById<ImageButton>(R.id.micButton).setOnClickListener { toggleVoiceListening() }
        messageInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEND) { sendMessage(); true } else false
        }
        val filter = IntentFilter().apply {
            addAction(WakeWordForegroundService.ACTION_WAKE_WORD)
            addAction(WakeWordForegroundService.ACTION_HEARD)
            addAction(WakeWordForegroundService.ACTION_STATUS)
            addAction(WakeWordForegroundService.ACTION_COMMAND_RESULT)
        }
        val needed = arrayOf(Manifest.permission.CALL_PHONE, Manifest.permission.READ_CONTACTS)
            .filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (needed.isNotEmpty()) callPermissions.launch(needed.toTypedArray())
        ContextCompat.registerReceiver(this, voiceReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onInit(status: Int) {
        ttsReady = status == TextToSpeech.SUCCESS
        if (ttsReady) {
            tts?.language = Locale.getDefault()
            val prefs = getSharedPreferences("sam_setup", MODE_PRIVATE)
            if (prefs.getBoolean("greeting_pending", false)) {
                prefs.edit().putBoolean("greeting_pending", false).apply()
                speak("Hello, I am Sam, how can I help you.")
            }
        }
    }

    private fun speak(message: String) {
        if (!ttsReady) return
        val result = tts?.setLanguage(SamSettings.speechLocale(this, message))
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) tts?.language = Locale.US
        tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "sam_reply")
    }

    private fun showSettings() {
        val padding = (20 * resources.displayMetrics.density).toInt()
        val language = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                SamSettings.LANGUAGES.map { it.first })
            setSelection(SamSettings.LANGUAGES.indexOfFirst { it.second == SamSettings.language(this@MainActivity) }.coerceAtLeast(0))
        }
        val key = EditText(this).apply {
            hint = "Gemini API key (for AI answers)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(SamSettings.apiKey(this@MainActivity))
        }
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, padding, padding, 0)
            addView(language)
            addView(key)
        }
        AlertDialog.Builder(this).setTitle("Sam settings")
            .setMessage("With a key, questions Sam cannot handle are sent to Google Gemini.")
            .setView(layout)
            .setPositiveButton("Save") { _, _ ->
                SamSettings.save(this, SamSettings.LANGUAGES[language.selectedItemPosition].second, key.text.toString())
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun toggleVoiceListening() {
        if (listeningRequested) {
            startService(Intent(this, WakeWordForegroundService::class.java).setAction(WakeWordForegroundService.ACTION_STOP))
            listeningRequested = false
            getSharedPreferences("sam_setup", MODE_PRIVATE).edit().putBoolean("voice_listening_enabled", false).apply()
            chatAdapter.addMessage("Voice listening stopped.")
            scrollChatToBottom()
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            overlaySettingsLauncher.launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        } else requestVoicePermissions()
    }

    private fun requestVoicePermissions() {
        val permissions = mutableListOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_CONTACTS)
        if (Build.VERSION.SDK_INT >= 33) permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        val missing = permissions.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) startVoiceService() else permissionLauncher.launch(missing.toTypedArray())
    }

    private fun startVoiceService() {
        try {
            ContextCompat.startForegroundService(this, Intent(this, WakeWordForegroundService::class.java)
                .setAction(WakeWordForegroundService.ACTION_START))
            listeningRequested = true
            getSharedPreferences("sam_setup", MODE_PRIVATE).edit().putBoolean("voice_listening_enabled", true).apply()
            chatAdapter.addMessage("Voice listening started. Say “Hey Sam”, wait for the tone, then speak.")
            scrollChatToBottom()
        } catch (error: Exception) {
            listeningRequested = false
            Toast.makeText(this, "Could not start voice listening: " + error.localizedMessage, Toast.LENGTH_LONG).show()
        }
    }

    private fun sendMessage() {
        val message = messageInput.text.toString().trim()
        if (message.isEmpty()) return
        chatAdapter.addMessage(message, true)
        messageInput.text.clear()
        scrollChatToBottom()
        commandRouter.execute(message) { response ->
            runOnUiThread {
                chatAdapter.addMessage(response)
                scrollChatToBottom()
                speak(response)
            }
        }
    }

    private fun scrollChatToBottom() {
        findViewById<RecyclerView>(R.id.chatRecyclerView).scrollToPosition(chatAdapter.itemCount - 1)
    }

    override fun onDestroy() {
        try { unregisterReceiver(voiceReceiver) } catch (_: IllegalArgumentException) { }
        tts?.stop()
        tts?.shutdown()
        tts = null
        super.onDestroy()
    }

    private class ChatAdapter : RecyclerView.Adapter<ChatAdapter.MessageViewHolder>() {
        private val messages = mutableListOf<Pair<String, Boolean>>()
        fun addMessage(message: String, mine: Boolean = false) {
            messages.add(message to mine); notifyItemInserted(messages.lastIndex)
        }
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MessageViewHolder {
            val textView = TextView(parent.context).apply {
                textSize = 16f
                setTextColor(android.graphics.Color.WHITE)
                setPadding(16, 11, 16, 11)
                background = parent.context.getDrawable(R.drawable.bg_chat_bubble)
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { setMargins(0, 6, 0, 6) }
            }
            return MessageViewHolder(textView)
        }
        override fun onBindViewHolder(holder: MessageViewHolder, position: Int) { val (text, mine) = messages[position]
            holder.message.text = text
            holder.message.background.mutate().setTint(android.graphics.Color.parseColor(if (mine) "#0F766E" else "#1A2A2E"))
            (holder.message.layoutParams as RecyclerView.LayoutParams).marginStart =
                if (mine) (holder.message.resources.displayMetrics.density * 56).toInt() else 0
        }
        override fun getItemCount() = messages.size
        class MessageViewHolder(val message: TextView) : RecyclerView.ViewHolder(message)
    }
}
