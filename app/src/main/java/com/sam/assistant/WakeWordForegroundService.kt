package com.sam.assistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.PixelFormat
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.UtteranceProgressListener
import org.vosk.Model
import org.vosk.android.StorageService
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.core.app.NotificationCompat
import java.util.Locale

class WakeWordForegroundService : Service() {
    private var speechRecognizer: SpeechRecognizer? = null
    /** Counts listening attempts, so a late start or callback of an old one is ignored. */
    private var session = 0
    /** Times the speech service itself failed since it last became ready. */
    private var serviceFailures = 0
    private val handler = Handler(Looper.getMainLooper())
    private var listening = false
    private var loading = false
    private var destroyed = false
    private var model: Model? = null
    private var micListener: MicListener? = null
    private var chatting = false
    /** Times in a row nothing was said to Sam during a conversation. */
    private var quietTurns = 0
    /** Until this time, keep the mic open for the answer to Sam's question. */
    private var replyUntil = 0L
    /** The wake listener stays off until this time, so another sound can play. */
    private var pausedUntil = 0L
    private var chargeSound: android.media.MediaPlayer? = null
    private val power = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context?, intent: Intent?) {
            if (!listening || awaitingCommand || inCall() || !SamSettings.flag(this@WakeWordForegroundService, "sounds_fix")) return
            pausedUntil = android.os.SystemClock.elapsedRealtime() + 3_000L
            stopWakeWord()
            handler.postDelayed({ playChargeSound() }, 300L)
        }
    }

    private fun playChargeSound() {
        if (audioManager().ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        runCatching {
            val file = java.io.File("/system/media/audio/ui").listFiles().orEmpty()
                .filter { it.name.contains("charg", true) && !it.name.contains("wireless", true) }
                .minByOrNull { it.name.length }
            val uri = file?.let { android.net.Uri.fromFile(it) }
                ?: android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION)
            chargeSound?.release()
            chargeSound = android.media.MediaPlayer().apply {
                setAudioAttributes(android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                setDataSource(this@WakeWordForegroundService, uri)
                prepare()
                start()
            }
        }
    }
    private var wakeRequested = false
    private var awaitingCommand = false
    private var windowManager: WindowManager? = null
    private var floatingOrb: View? = null
    private lateinit var commandRouter: CommandRouter
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        androidx.core.content.ContextCompat.registerReceiver(this, power,
            android.content.IntentFilter(Intent.ACTION_POWER_CONNECTED), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        commandRouter = CommandRouter(this)
        tts = Voice.create(this) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            if (ttsReady) tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) { handler.post { orbMode(SamOrbView.Mode.SPEAKING); listenForInterrupt() } }
                override fun onDone(utteranceId: String?) { handler.post { afterSpeech() } }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) { handler.removeCallbacks(resume); handler.post(resume) }
            })
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopListening(); hideFloatingOrb(); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf()
            sendStatus("Voice listening stopped.")
            return START_NOT_STICKY
        }
        // Android may refuse a microphone service restarted in the background.
        if (runCatching { startAsForeground() }.isFailure) { stopSelf(); return START_NOT_STICKY }
        Thread { runCatching { AppIndex.apps(this, true) } }.start()
        startListening()
        handler.removeCallbacks(watch)
        handler.postDelayed(watch, 1000L)
        if (intent?.action == ACTION_HUSH) interrupt(false)
        if (intent?.action == ACTION_ASSIST) {
            when {
                awaitingCommand -> interrupt(true)
                model != null -> onWake()
                else -> wakeRequested = true
            }
        }
        return START_STICKY
    }

    private fun serviceAction(code: Int, name: String) = PendingIntent.getService(this, code,
        Intent(this, WakeWordForegroundService::class.java).setAction(name), PendingIntent.FLAG_IMMUTABLE)

    private fun startAsForeground() {
        val pending = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_mic).setContentTitle("Sam voice listening")
            .setContentText("Say “Hey Sam”. Tap to open.")
            .setContentIntent(pending).setOngoing(true).setSilent(true)
            .addAction(0, "Boliye", serviceAction(2, ACTION_ASSIST))
            .addAction(0, "Chup", serviceAction(3, ACTION_HUSH))
            .addAction(0, "Stop", PendingIntent.getService(this, 1,
                Intent(this, WakeWordForegroundService::class.java).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE))
            .setCategory(NotificationCompat.CATEGORY_SERVICE).setPriority(NotificationCompat.PRIORITY_LOW).build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION_ID, notification,
            android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        else startForeground(NOTIFICATION_ID, notification)
    }

    private fun showFloatingOrb() {
        if (floatingOrb != null || MainActivity.visible || !SamSettings.flag(this, "orb")) return
        // The accessibility overlay stays visible over every app, so prefer it.
        val accessibility = AssistantAccessibilityService.instance
        if (accessibility == null && !Settings.canDrawOverlays(this)) return
        try {
            val host: android.content.Context = accessibility ?: this
            val manager = host.getSystemService(WINDOW_SERVICE) as WindowManager
            val view = LayoutInflater.from(this).inflate(R.layout.layout_floating_orb, null)
            val type = when {
                accessibility != null -> WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
                Build.VERSION.SDK_INT >= 26 -> WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                else -> WindowManager.LayoutParams.TYPE_PHONE
            }
            val params = WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT, type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_DIM_BEHIND,
                PixelFormat.TRANSLUCENT).apply { dimAmount = 0.35f }
            if (Build.VERSION.SDK_INT >= 31 && manager.isCrossWindowBlurEnabled) {
                params.flags = params.flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
                params.blurBehindRadius = 60
            } else params.dimAmount = 0.7f
            // Tapping the blurred area closes Sam.
            view.setOnClickListener { interrupt(false) }
            view.findViewById<View>(R.id.floatingOrbCore).setOnClickListener {
                if (tts?.isSpeaking == true) interrupt(false)
            }
            manager.addView(view, params)
            floatingOrb = view
            windowManager = manager
        } catch (_: Exception) { floatingOrb = null }
    }

    private fun orb() = floatingOrb?.findViewById<SamOrbView>(R.id.floatingOrbCore)
    private fun orbMode(mode: SamOrbView.Mode) { orb()?.mode = mode }

    private fun updateTranscript(message: String) {
        floatingOrb?.findViewById<TextView>(R.id.orbTranscript)?.text = message
    }

    private fun hideFloatingOrb() {
        floatingOrb?.let { try { windowManager?.removeView(it) } catch (_: Exception) { } }
        floatingOrb = null
    }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    /** Offline wake-word listening. It reads the phone mic directly, so it makes no beeps
     *  and does not switch Bluetooth audio into call mode. */
    private fun startListening() {
        if (listening) return
        listening = true
        val loaded = model
        if (loaded != null) { listenForWakeWord(); return }
        if (loading) return
        loading = true
        StorageService.unpack(this, "model-en-in", "model", { result ->
            loading = false
            model = result
            if (destroyed) { result.close(); model = null }
            else if (listening && wakeRequested) { wakeRequested = false; onWake() }
            else if (listening) listenForWakeWord()
        }, { error ->
            loading = false
            listening = false
            sendStatus("Wake word model could not load: " + error.message)
        })
    }

    private fun listenForWakeWord() {
        if (!listening || awaitingCommand || micListener != null || inCall()) return
        val loaded = model ?: return
        if (VoiceId.enrolling) return
        if (android.os.SystemClock.elapsedRealtime() < pausedUntil) return
        micListener = MicListener(loaded, { _, voice ->
            if (VoiceId.allows(this, voice)) onWake() else { stopWakeWord(); listenForWakeWord() }
        }, {
            stopWakeWord()
            sendStatus("Microphone is busy. Retrying.")
            handler.postDelayed(resume, 3000L)
        }, audioManager().isMusicActive, speaker = if (VoiceId.enrolled(this)) VoiceId.model(this) else null, soloName = VoiceId.enrolled(this),
            plainMic = SamSettings.flag(this, "sounds_fix"))
    }

    /** Ringing, a phone call or an internet call. */
    private fun inCall() = audioManager().mode != AudioManager.MODE_NORMAL

    /** Once a second: stay out of calls, and switch echo cancelling when sound starts or stops. */
    private val watch: Runnable = object : Runnable {
        override fun run() {
            if (!listening) return
            if (VoiceId.enrolling) stopWakeWord()
            else if (inCall()) {
                if (awaitingCommand) { tts?.stop(); resume.run() }
                stopWakeWord()
            } else if (!awaitingCommand) {
                val current = micListener
                if (current != null && current.echoCancel != audioManager().isMusicActive) stopWakeWord()
                listenForWakeWord()
            }
            handler.postDelayed(this, 1000L)
        }
    }

    /** While Sam is talking, "Hey Sam" or "Sam stop" cuts it off. */
    private fun listenForInterrupt() {
        val loaded = model ?: return
        if (!listening || !awaitingCommand || inCall()) return
        stopWakeWord()
        micListener = MicListener(loaded, { heard, _ -> interrupt(heard == "hey sam") }, { stopWakeWord() },
            true, listOf("sam stop", "stop sam"))
    }

    private fun interrupt(listenAgain: Boolean) {
        stopWakeWord()
        tts?.stop()
        sendBroadcast(Intent(ACTION_HUSH).setPackage(packageName))
        if (listenAgain && awaitingCommand) listenForCommand() else resume.run()
    }

    private fun stopWakeWord() {
        micListener?.stop()
        micListener = null
    }

    private fun onWake() {
        if (!listening || awaitingCommand) return
        awaitingCommand = true
        stopWakeWord()
        sendBroadcast(Intent(ACTION_WAKE_WORD).setPackage(packageName))
        showFloatingOrb()
        updateTranscript("…")
        listenForCommand()
    }

    private fun listenForCommand() {
        if (!listening || !SpeechRecognizer.isRecognitionAvailable(this)) {
            answer("Speech recognition is not available."); return
        }
        stopWakeWord()
        handler.removeCallbacks(resume)
        handler.postDelayed(resume, 30_000L)
        if (Build.VERSION.SDK_INT >= 26) audioManager().requestAudioFocus(hearing)
        val mine = ++session
        speechRecognizer?.cancel()
        // A short gap lets the wake listener release the microphone first.
        handler.postDelayed({ startRecognizer(mine) }, 250L)
    }

    private fun startRecognizer(mine: Int) {
        if (mine != session || !listening || !awaitingCommand) return
        val recognizer = speechRecognizer
            ?: SpeechRecognizer.createSpeechRecognizer(this).also { speechRecognizer = it }
        var ready = false
        recognizer.also {
            it.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    if (mine != session) return
                    ready = true
                    serviceFailures = 0
                    orbMode(SamOrbView.Mode.LISTENING)
                    if (!chatting) updateTranscript("Boliye")
                }
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) { orb()?.voice((rmsdB + 2f) / 12f) }
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() { orbMode(SamOrbView.Mode.THINKING) }
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
                override fun onError(error: Int) {
                    // Some phones report "no match" before listening has even begun.
                    if (mine != session || (!ready && error == SpeechRecognizer.ERROR_NO_MATCH)) return
                    handler.post { quietTurn(error) }
                }
                override fun onPartialResults(partialResults: Bundle?) {
                    partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                        ?.let { text -> updateTranscript(text) }
                }
                override fun onResults(results: Bundle?) {
                    if (mine != session) return
                    val phrase = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()?.trim().orEmpty()
                    if (phrase.isBlank()) { handler.post { quietTurn(SpeechRecognizer.ERROR_NO_MATCH) }; return }
                    abandonHearing()
                    updateTranscript(phrase)
                    sendBroadcast(Intent(ACTION_HEARD).setPackage(packageName).putExtra(EXTRA_STATUS, phrase))
                    if (chatting && phrase.lowercase(Locale.ROOT).trim() in setOf("bas", "stop", "bye", "chup", "ruko", "thank you", "shukriya", "बस", "रुको")) {
                        handler.post(resume); return
                    }
                    commandRouter.execute(phrase) { result -> answer(result) }
                }
            })
            val language = SamSettings.language(this)
            it.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 900L)
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 700L))
        }
    }

    /** Nothing was understood. In a conversation, give the user one more chance before sleeping. */
    private fun quietTurn(error: Int) {
        val canRetry = error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ||
            error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY || error == SpeechRecognizer.ERROR_CLIENT ||
            error == SpeechRecognizer.ERROR_AUDIO || error == 11 // server disconnected
        val answering = commandRouter.expectReply && android.os.SystemClock.elapsedRealtime() < replyUntil &&
            error != SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS
        WakeRule.last += " Command listening error $error."
        // The speech service dropped: start a new one and try again.
        val serviceDown = error == 11 || error == SpeechRecognizer.ERROR_CLIENT ||
            error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY
        if (serviceDown) {
            speechRecognizer?.destroy()
            speechRecognizer = null
            if (awaitingCommand && serviceFailures < 3) {
                serviceFailures++
                handler.removeCallbacks(resume)
                handler.postDelayed({ if (awaitingCommand) listenForCommand() }, 700L)
                return
            }
        }
        if (awaitingCommand && (answering || (canRetry && quietTurns < 1))) {
            quietTurns++
            handler.removeCallbacks(resume)
            handler.postDelayed({ if (awaitingCommand) listenForCommand() }, 500L)
        } else resume.run()
    }

    /** Shows and speaks a reply, then goes back to silent wake-word listening. */
    private fun answer(result: String) {
        if (!listening) return
        chatting = commandRouter.expectReply || (commandRouter.keepListening && SamSettings.flag(this, "follow_up"))
        // Sam chose to stay quiet: keep listening for a little, without speaking.
        if (result.isBlank()) { handler.removeCallbacks(resume); quietTurn(SpeechRecognizer.ERROR_NO_MATCH); return }
        quietTurns = 0
        sendBroadcast(Intent(ACTION_COMMAND_RESULT).setPackage(packageName).putExtra(EXTRA_STATUS, result))
        updateTranscript(result)
        handler.removeCallbacks(resume)
        val engine = tts
        if (!ttsReady || engine == null) { handler.postDelayed(resume, 2000L); return }
        if (!SamSettings.flag(this, "spoken")) { handler.postDelayed({ afterSpeech() }, 1500L); return }
        Voice.apply(engine, this, result)
        if (Build.VERSION.SDK_INT >= 26) audioManager().requestAudioFocus(focus)
        engine.speak(Voice.clean(result), TextToSpeech.QUEUE_FLUSH, null, "sam_voice_reply")
        handler.postDelayed(resume, 60_000L)
    }

    private fun audioManager() = getSystemService(AUDIO_SERVICE) as AudioManager

    @get:androidx.annotation.RequiresApi(26)
    private val hearing: AudioFocusRequest by lazy {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).build()
    }

    private fun abandonHearing() {
        if (Build.VERSION.SDK_INT >= 26) audioManager().abandonAudioFocusRequest(hearing)
    }

    /** Lowers music while Sam speaks. */
    @get:androidx.annotation.RequiresApi(26)
    private val focus: AudioFocusRequest by lazy {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(Voice.attributes()).build()
    }

    /** After a reply, listen again without needing the wake word. */
    private fun afterSpeech() {
        if (!listening || !awaitingCommand) return
        stopWakeWord()
        handler.removeCallbacks(resume)
        if (Build.VERSION.SDK_INT >= 26) audioManager().abandonAudioFocusRequest(focus)
        // Keep the conversation open until the user stays silent; never listen over playing media.
        handler.postDelayed({ listenAgain(0) }, 400L)
    }

    /** Sam's own voice can still count as playing for a moment, so wait a little before giving up. */
    private fun listenAgain(tries: Int) {
        if (!awaitingCommand) return
        if (tries == 0) replyUntil = android.os.SystemClock.elapsedRealtime() + 20_000L
        when {
            !chatting -> resume.run()
            commandRouter.expectReply || !audioManager().isMusicActive -> listenForCommand()
            tries < 10 -> handler.postDelayed({ listenAgain(tries + 1) }, 200L)
            else -> resume.run()
        }
    }

    private val resume: Runnable = Runnable {
        chatting = false
        quietTurns = 0
        session++
        serviceFailures = 0
        commandRouter.cancelPending()
        stopWakeWord()
        abandonHearing()
        speechRecognizer?.destroy()
        speechRecognizer = null
        if (Build.VERSION.SDK_INT >= 26) audioManager().abandonAudioFocusRequest(focus)
        awaitingCommand = false
        hideFloatingOrb()
        listenForWakeWord()
    }

    private fun sendStatus(message: String) {
        sendBroadcast(Intent(ACTION_STATUS).setPackage(packageName).putExtra(EXTRA_STATUS, message))
    }
    private fun stopListening() {
        listening = false; awaitingCommand = false; handler.removeCallbacksAndMessages(null)
        stopWakeWord()
        speechRecognizer?.destroy()
        speechRecognizer = null
        abandonHearing()
    }
    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL_ID, "Sam voice listening", NotificationManager.IMPORTANCE_LOW)
                .apply { description = "Visible notification while voice listening is active."; setShowBadge(false) }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }
    override fun onDestroy() { runCatching { unregisterReceiver(power) }; chargeSound?.release(); destroyed = true; stopListening(); model?.close(); model = null; hideFloatingOrb(); tts?.stop(); tts?.shutdown(); tts = null; super.onDestroy() }
    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "com.sam.assistant.action.START_LISTENING"
        const val ACTION_STOP = "com.sam.assistant.action.STOP_LISTENING"
        const val ACTION_ASSIST = "com.sam.assistant.action.ASSIST_NOW"
        const val ACTION_HUSH = "com.sam.assistant.action.HUSH"
        const val ACTION_HEARD = "com.sam.assistant.action.HEARD"
        const val ACTION_WAKE_WORD = "com.sam.assistant.action.WAKE_WORD"
        const val ACTION_STATUS = "com.sam.assistant.action.LISTENING_STATUS"
        const val ACTION_COMMAND_RESULT = "com.sam.assistant.action.COMMAND_RESULT"
        const val EXTRA_STATUS = "status"
        private const val CHANNEL_ID = "sam_voice_listener"
        private const val NOTIFICATION_ID = 4102
    }
}
