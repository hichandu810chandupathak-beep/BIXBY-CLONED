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
    private var shownLook = ""
    override fun attachBaseContext(base: android.content.Context) = super.attachBaseContext(Look.wrap(base))

    private val callPermissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }
    private lateinit var messageInput: EditText
    /** The file to send with the next message, as type and contents. */
    private var attachment: Pair<String, ByteArray>? = null
    private val filePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) attach(uri)
    }
    private lateinit var commandRouter: CommandRouter
    private var listeningRequested = false
    private var tts: TextToSpeech? = null
    private var ttsReady = false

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
            if (intent?.action == WakeWordForegroundService.ACTION_HUSH ||
                intent?.action == WakeWordForegroundService.ACTION_WAKE_WORD) tts?.stop()
            // The same screen-on rule when the app itself is open instead of the orb.
            val on = android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            if (intent?.action == WakeWordForegroundService.ACTION_WAKE_WORD) window.addFlags(on)
            if (intent?.action == WakeWordForegroundService.ACTION_IDLE) window.clearFlags(on)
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
        shownLook = Look.mode(this)
        window.statusBarColor = getColor(R.color.home_bar)
        window.navigationBarColor = getColor(R.color.home_bar)
        window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        commandRouter = CommandRouter(this)
        tts = Voice.create(this) { status -> onInit(status) }
        val list = findViewById<RecyclerView>(R.id.chatRecyclerView)
        messageInput = findViewById(R.id.messageInput)
        listeningRequested = getSharedPreferences("sam_setup", MODE_PRIVATE).getBoolean("voice_listening_enabled", false)
        findViewById<android.view.View>(R.id.settingsButton).setOnClickListener { openSettings() }
        chatAdapter = ChatAdapter()
        list.layoutManager = LinearLayoutManager(this).apply { stackFromEnd = true }
        list.adapter = chatAdapter
        findViewById<ImageButton>(R.id.attachButton).setOnClickListener {
            filePicker.launch(arrayOf("image/*", "application/pdf", "text/*", "audio/*", "video/*"))
        }
        findViewById<ImageButton>(R.id.sendButton).setOnClickListener { sendMessage() }
        findViewById<ImageButton>(R.id.micButton).setOnClickListener { toggleVoiceListening() }
        messageInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEND) { sendMessage(); true } else false
        }
        val filter = IntentFilter().apply {
            addAction(WakeWordForegroundService.ACTION_WAKE_WORD)
            addAction(WakeWordForegroundService.ACTION_IDLE)
            addAction(WakeWordForegroundService.ACTION_HEARD)
            addAction(WakeWordForegroundService.ACTION_HUSH)
            addAction(WakeWordForegroundService.ACTION_STATUS)
            addAction(WakeWordForegroundService.ACTION_COMMAND_RESULT)
        }
        val needed = arrayOf(Manifest.permission.CALL_PHONE, Manifest.permission.READ_CONTACTS)
            .filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (needed.isNotEmpty()) callPermissions.launch(needed.toTypedArray())
        ContextCompat.registerReceiver(this, voiceReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    private fun openSettings() {
        startActivity(Intent(this, SettingsActivity::class.java))
        @Suppress("DEPRECATION") overridePendingTransition(R.anim.sheet_in, 0)
    }

    private val swipe by lazy { SideSwipe(this) }

    /** A swipe from right to left opens Settings; typing in the message box is left alone. */
    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
        if (swipe.detect(event, listOf(findViewById<android.view.View>(R.id.messageComposer)), toLeft = true)) {
            swipe.cancel(event) { super.dispatchTouchEvent(it) }
            openSettings()
            return true
        }
        return super.dispatchTouchEvent(event)
    }

    override fun onInit(status: Int) {
        ttsReady = status == TextToSpeech.SUCCESS
        if (ttsReady) {
            tts?.language = Locale.getDefault()
            val prefs = getSharedPreferences("sam_setup", MODE_PRIVATE)
            if (prefs.getBoolean("greeting_pending", false)) {
                prefs.edit().putBoolean("greeting_pending", false).apply()
                speak("Hello, I am Bixby, how can I help you.")
            }
        }
    }

    private fun speak(message: String) {
        if (!ttsReady) return
        val engine = tts ?: return
        if (!SamSettings.flag(this, "spoken")) return
        Voice.apply(engine, this, message)
        tts?.speak(Voice.clean(message), TextToSpeech.QUEUE_FLUSH, null, "sam_reply")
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
        requestVoicePermissions()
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
            chatAdapter.addMessage("Voice listening started. Say “Hey Bixby”, wait for the tone, then speak.")
            if (SamInteractionService.instance == null) chatAdapter.addMessage(
                "Doosri apps ke upar orb ke liye Bixby ko Digital assistant chuniye: Settings → Default assistant.")
            scrollChatToBottom()
        } catch (error: Exception) {
            listeningRequested = false
            Toast.makeText(this, "Could not start voice listening: " + error.localizedMessage, Toast.LENGTH_LONG).show()
        }
    }

    private fun attach(uri: Uri) {
        val mime = contentResolver.getType(uri).orEmpty()
        Thread {
            // Read one byte more than the limit, so a large file is refused without loading it all.
            val data = runCatching {
                contentResolver.openInputStream(uri)!!.use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(64 * 1024)
                    while (out.size() <= MAX_FILE) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        out.write(buffer, 0, count)
                    }
                    out.toByteArray()
                }
            }.getOrNull()
            runOnUiThread {
                if (data == null || mime.isBlank() || data.size > MAX_FILE) {
                    chatAdapter.addMessage("Ye file nahi le sakta. 10 MB tak ki photo, PDF, text, audio ya video chuno.")
                } else {
                    attachment = mime to data
                    chatAdapter.addMessage("File lag gayi. Ab apna sawaal likh kar bhejo.")
                }
                scrollChatToBottom()
            }
        }.start()
    }

    private fun sendFile(question: String, mime: String, data: ByteArray) {
        chatAdapter.addMessage("Ruko, dekh raha hoon…")
        scrollChatToBottom()
        val app = applicationContext
        Thread {
            val words = question.lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{M}\\p{N} ]"), " ")
            val answer = if (mime.startsWith("image/") && Phrases.creation(words) == "image")
                Pictures.create(app, question, mime, data)
            else if (SamSettings.apiKey(app).isBlank()) "Pehle Settings me Gemini key daalo."
            else SamBrain.askAbout(app, question, mime, data)
            runOnUiThread { chatAdapter.addMessage(answer); scrollChatToBottom(); speak(answer) }
        }.start()
    }

    private fun sendMessage() {
        val message = messageInput.text.toString().trim()
        if (message.isEmpty()) return
        chatAdapter.addMessage(message, true)
        messageInput.text.clear()
        scrollChatToBottom()
        attachment?.let { (mime, data) -> attachment = null; sendFile(message, mime, data); return }
        commandRouter.execute(message) { response ->
            runOnUiThread {
                if (response.isBlank()) return@runOnUiThread
                chatAdapter.addMessage(response)
                scrollChatToBottom()
                speak(response)
            }
        }
    }

    private fun scrollChatToBottom() {
        findViewById<RecyclerView>(R.id.chatRecyclerView).scrollToPosition(chatAdapter.itemCount - 1)
    }

    override fun onResume() {
        super.onResume()
        if (shownLook != Look.mode(this)) { recreate(); return }
        val background = findViewById<android.widget.ImageView>(R.id.homeBackground)
        val own = java.io.File(filesDir, "home_bg")
        if (own.exists()) background.setImageURI(null).also { background.setImageURI(Uri.fromFile(own)) }
        else background.setImageResource(R.drawable.bg_home)
    }

    override fun onDestroy() {
        try { unregisterReceiver(voiceReceiver) } catch (_: IllegalArgumentException) { }
        tts?.stop()
        tts?.shutdown()
        tts = null
        super.onDestroy()
    }

    /** Messages are kept outside the adapter so the chat survives a theme change. */
    companion object {
        private const val MAX_FILE = 10 * 1024 * 1024
        private val messages = mutableListOf<Pair<String, Boolean>>()
        /** True while this screen is shown; the orb stays away then. */
        @Volatile var visible = false
    }

    override fun onStart() { super.onStart(); visible = true }
    override fun onStop() { visible = false; super.onStop() }

    private class ChatAdapter : RecyclerView.Adapter<ChatAdapter.MessageViewHolder>() {
        fun addMessage(message: String, mine: Boolean = false) {
            messages.add(message to mine); notifyItemInserted(messages.lastIndex)
        }
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MessageViewHolder {
            val textView = TextView(parent.context).apply {
                textSize = 16f
                setTextColor(parent.context.getColor(R.color.primary_text))
                setPadding(16, 11, 16, 11)
                background = parent.context.getDrawable(R.drawable.bg_chat_bubble)
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { setMargins(0, 6, 0, 6) }
            }
            return MessageViewHolder(textView)
        }
        override fun onBindViewHolder(holder: MessageViewHolder, position: Int) { val (text, mine) = messages[position]
            holder.message.text = text
            holder.message.background.mutate().setTint(holder.message.context.getColor(if (mine) R.color.bubble_me else R.color.bubble_sam))
            (holder.message.layoutParams as RecyclerView.LayoutParams).marginStart =
                if (mine) (holder.message.resources.displayMetrics.density * 56).toInt() else 0
        }
        override fun getItemCount() = messages.size
        class MessageViewHolder(val message: TextView) : RecyclerView.ViewHolder(message)
    }
}
