package com.sam.assistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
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
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.core.app.NotificationCompat
import java.util.Locale

class WakeWordForegroundService : Service() {
    private var speechRecognizer: SpeechRecognizer? = null
    private val handler = Handler(Looper.getMainLooper())
    private var listening = false
    private var loading = false
    private var destroyed = false
    private var model: Model? = null
    private var micListener: MicListener? = null
    private var chatting = false
    private var ownWordsHaveStop = false
    /** Times in a row nothing was said to Sam during a conversation. */
    private var quietTurns = 0
    /** Until this time, keep the mic open for the answer to Sam's question. */
    private var replyUntil = 0L
    /** The wake listener stays off until this time, so another sound can play. */
    private var pausedUntil = 0L
    private val routineEvents = RoutineEvents()
    private val power = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context?, intent: Intent?) {
            if (!listening || awaitingCommand || inCall()) return
            pausedUntil = android.os.SystemClock.elapsedRealtime() + 3_000L
            stopWakeWord()
            handler.postDelayed({ listenForWakeWord() }, 3_100L)
        }
    }

    private var wakeRequested = false
    @Volatile private var hints = ArrayList<String>()
    /** Seconds for which the phone's sound has differed from what the listener was started for. */
    private var soundChanged = 0
    /** True during a conversation started by holding the earbud button. */
    private var headsetAsked = false
    private var screenLock: PowerManager.WakeLock? = null
    private var micOpen = false
    private var awaitingCommand = false
    private lateinit var commandRouter: CommandRouter
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        // Chat memory was removed; its saved file goes too.
        java.io.File(filesDir, "chat_memory.jsonl").delete()
        androidx.core.content.ContextCompat.registerReceiver(this, power,
            android.content.IntentFilter(Intent.ACTION_POWER_CONNECTED), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        androidx.core.content.ContextCompat.registerReceiver(this, routineEvents, android.content.IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_BATTERY_CHANGED)
        }, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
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
        Auto.schedule(this)
        // Android may refuse a microphone service restarted in the background.
        if (runCatching { startAsForeground() }.isFailure) { stopSelf(); return START_NOT_STICKY }
        Thread { runCatching { AppIndex.apps(this, true); hints = SpeechHints.build(this) } }.start()
        startListening()
        handler.removeCallbacks(watch)
        handler.postDelayed(watch, 1000L)
        if (intent?.action == ACTION_HUSH) interrupt(false)
        if (intent?.action == ACTION_ASSIST) {
            when {
                awaitingCommand -> interrupt(true)
                model != null && intent.getBooleanExtra(EXTRA_HEADSET, false) -> {
                    headsetAsked = true
                    routeMic()
                    // A moment for the earbuds' mic to connect.
                    handler.postDelayed({ onWake() }, 900L)
                }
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
            .setSmallIcon(R.drawable.ic_mic).setContentTitle("Bixby voice listening")
            .setContentText("Say “Hey Bixby”. Tap to open.")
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

    /** The orb is the assistant's own window, so it needs Sam to be the chosen digital assistant. */
    private fun showFloatingOrb() {
        if (MainActivity.visible || !SamSettings.flag(this, "orb")) return
        runCatching {
            SamInteractionService.instance?.showSession(Bundle().apply { putBoolean(SamSession.ORB, true) }, 0)
        }
    }

    private fun orb() = SamSession.view?.findViewById<SamOrbView>(R.id.floatingOrbCore)
    private fun orbMode(mode: SamOrbView.Mode) { SamSession.show(state = mode) }
    private fun updateTranscript(message: String) { SamSession.show(words = message) }
    private fun hideFloatingOrb() { SamSession.close() }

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
        if (!listening || awaitingCommand || micListener != null || inCall() || micOffForTaps()) return
        val loaded = model ?: return
        if (VoiceId.enrolling) return
        if (android.os.SystemClock.elapsedRealtime() < pausedUntil) return
        micListener = MicListener(loaded, { _, voice ->
            if (VoiceId.allows(this, voice)) onWake() else { stopWakeWord(); listenForWakeWord() }
        }, {
            stopWakeWord()
            sendStatus("Microphone is busy. Retrying.")
            handler.postDelayed(resume, 3000L)
        }, audioManager().isMusicActive, speaker = if (VoiceId.enrolled(this)) VoiceId.model(this) else null, soloName = true,
            headset = BtMic.active)
    }

    /** Moves the mic to or from a Bluetooth headset; not during calls or voice enrolment. */
    private fun routeMic() = BtMic.update(audioManager(),
        listening && !inCall() && !VoiceId.enrolling && headsetAsked)

    /** The user's choice: no wake word while music plays on Bluetooth, to see if the earbud taps then work. */
    private fun micOffForTaps() = SamSettings.optIn(this, "free_taps") && audioManager().isMusicActive &&
        audioManager().getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
            it.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == 26 /* BLE headset */
        }

    /** Ringing, a phone call or an internet call. */
    private fun inCall() = audioManager().mode != AudioManager.MODE_NORMAL

    /** Once a second: stay out of calls, and start the wake listener afresh if its mic has gone quiet. */
    private val watch: Runnable = object : Runnable {
        override fun run() {
            if (!listening) return
            if (routeMic() && !awaitingCommand) stopWakeWord()
            if (VoiceId.enrolling || (!awaitingCommand && micOffForTaps())) stopWakeWord()
            else if (inCall()) {
                if (awaitingCommand) { tts?.stop(); resume.run() }
                stopWakeWord()
            } else if (!awaitingCommand) {
                micListener?.let { current ->
                    // A short key or lock sound is ignored; music that goes on is not.
                    soundChanged = if (current.echoCancel != audioManager().isMusicActive) soundChanged + 1 else 0
                    if (soundChanged >= 3 || WakeRule.stale(System.nanoTime() / 1_000_000, current.started,
                            WakeRule.readAt, WakeRule.soundAt, WakeRule.level)) {
                        soundChanged = 0
                        WakeRule.restarts++
                        stopWakeWord()
                    }
                }
                listenForWakeWord()
            }
            handler.postDelayed(this, 1000L)
        }
    }

    /** While Sam is talking, "Hey Bixby" or "Bixby stop" cuts it off. */
    private fun listenForInterrupt() {
        val loaded = model ?: return
        if (!listening || !awaitingCommand || inCall()) return
        stopWakeWord()
        micListener = MicListener(loaded, { heard, _ -> interrupt(heard == "hey bixby") }, { stopWakeWord() },
            true,
            if (ownWordsHaveStop) listOf("bixby stop", "stop bixby") else listOf("bixby stop", "stop bixby", "stop"),
            headset = BtMic.active)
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

    /** A soft buzz when Sam's mic opens, and two shorter ones when it closes, even on silent. */
    private fun buzz(open: Boolean) {
        if (open == micOpen) return
        micOpen = open
        if (!SamSettings.flag(this, "vibrate")) return
        runCatching {
            @Suppress("DEPRECATION")
            val vibrator = getSystemService(VIBRATOR_SERVICE) as Vibrator
            if (Build.VERSION.SDK_INT < 26) {
                @Suppress("DEPRECATION") vibrator.vibrate(if (open) 60L else 30L)
                return
            }
            val effect = if (open) VibrationEffect.createOneShot(60L, 90)
                else VibrationEffect.createWaveform(longArrayOf(0L, 30L, 90L, 30L), intArrayOf(0, 70, 0, 70), -1)
            if (Build.VERSION.SDK_INT >= 33) vibrator.vibrate(effect,
                VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ACCESSIBILITY))
            else vibrator.vibrate(effect)
        }
    }

    private fun onWake() {
        if (!listening || awaitingCommand) return
        awaitingCommand = true
        buzz(true)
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
        keepScreenOn()
        handler.removeCallbacks(resume)
        handler.postDelayed(resume, 30_000L)
        if (Build.VERSION.SDK_INT >= 26) audioManager().requestAudioFocus(hearing)
        speechRecognizer?.destroy()
        speechRecognizer = Speech.create(this).also {
            it.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    buzz(true)
                    orbMode(SamOrbView.Mode.LISTENING)
                    if (!chatting) updateTranscript("Boliye")
                }
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) { orb()?.voice((rmsdB + 2f) / 12f) }
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() { orbMode(SamOrbView.Mode.THINKING) }
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
                override fun onError(error: Int) { handler.post { buzz(false); quietTurn(error) } }
                override fun onPartialResults(partialResults: Bundle?) {
                    partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                        ?.let { text -> updateTranscript(text) }
                }
                override fun onResults(results: Bundle?) {
                    buzz(false)
                    val phrase = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()?.trim().orEmpty()
                    if (phrase.isBlank()) { handler.post { quietTurn(SpeechRecognizer.ERROR_NO_MATCH) }; return }
                    abandonHearing()
                    // Released now, so the next turn does not disconnect and reconnect (a double beep).
                    handler.post { speechRecognizer?.destroy(); speechRecognizer = null }
                    updateTranscript(phrase)
                    sendBroadcast(Intent(ACTION_HEARD).setPackage(packageName).putExtra(EXTRA_STATUS, phrase))
                    if (Phrases.wantsQuiet(phrase)) { handler.post(resume); return }
                    if (chatting && phrase.lowercase(Locale.ROOT).trim() in setOf("bas", "stop", "bye", "chup", "ruko", "thank you", "shukriya", "बस", "रुको")) {
                        handler.post(resume); return
                    }
                    commandRouter.execute(phrase) { result ->
                        // The action is shown first; the reply follows it.
                        val screen = Acted.screen
                        val media = Acted.media
                        Acted.clear()
                        if (screen) hideFloatingOrb()
                        if (screen || media) handler.postDelayed({ if (awaitingCommand) answer(result) },
                            if (media) 650L else 300L)
                        else answer(result)
                    }
                }
            })
            val language = SamSettings.language(this)
            val request = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 700L)
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 500L)
            if (Build.VERSION.SDK_INT >= 33) request.putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, hints)
            it.startListening(request)
        }
    }

    /** Nothing was understood. In a conversation, give the user one more chance before sleeping. */
    private fun quietTurn(error: Int) {
        val answering = commandRouter.expectReply && android.os.SystemClock.elapsedRealtime() < replyUntil &&
            error != SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS
        WakeRule.last += " Command listening error $error."
        if (awaitingCommand && answering) {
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
        keepScreenOn(90_000L + result.length * 150L)
        sendBroadcast(Intent(ACTION_COMMAND_RESULT).setPackage(packageName).putExtra(EXTRA_STATUS, result))
        updateTranscript(result)
        handler.removeCallbacks(resume)
        val engine = tts
        if (!ttsReady || engine == null) { handler.postDelayed(resume, 2000L); return }
        if (!SamSettings.flag(this, "spoken")) { handler.postDelayed({ afterSpeech() }, 1500L); return }
        Voice.apply(engine, this, result)
        if (Build.VERSION.SDK_INT >= 26) audioManager().requestAudioFocus(focus)
        val spoken = Voice.clean(result)
        ownWordsHaveStop = spoken.contains("stop", true) || spoken.contains("स्टॉप")
        // A little softer, so the mic can still hear "Bixby stop".
        val softer = Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 0.75f) }
        engine.speak(spoken, TextToSpeech.QUEUE_FLUSH, softer, "sam_voice_reply")
        // A safety net only; a long answer must not be cut off by it.
        handler.postDelayed(resume, 60_000L + spoken.length * 150L)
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
        buzz(false)
        chatting = false
        quietTurns = 0
        commandRouter.cancelPending()
        stopWakeWord()
        abandonHearing()
        speechRecognizer?.destroy()
        speechRecognizer = null
        if (Build.VERSION.SDK_INT >= 26) audioManager().abandonAudioFocusRequest(focus)
        awaitingCommand = false
        headsetAsked = false
        routeMic()
        releaseScreen()
        sendBroadcast(Intent(ACTION_IDLE).setPackage(packageName))
        hideFloatingOrb()
        listenForWakeWord()
    }

    /** Keeps the screen from timing out while Sam and the user are talking. */
    @Suppress("DEPRECATION")
    private fun keepScreenOn(millis: Long = 90_000L) {
        runCatching {
            val lock = screenLock ?: (getSystemService(POWER_SERVICE) as PowerManager)
                .newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK, "sam:conversation")
                .apply { setReferenceCounted(false) }.also { screenLock = it }
            lock.acquire(millis)
        }
    }

    private fun releaseScreen() {
        runCatching { screenLock?.takeIf { it.isHeld }?.release() }
    }

    private fun sendStatus(message: String) {
        sendBroadcast(Intent(ACTION_STATUS).setPackage(packageName).putExtra(EXTRA_STATUS, message))
    }
    private fun stopListening() {
        listening = false; awaitingCommand = false; handler.removeCallbacksAndMessages(null)
        micOpen = false
        headsetAsked = false
        releaseScreen()
        stopWakeWord()
        speechRecognizer?.destroy()
        speechRecognizer = null
        abandonHearing()
        BtMic.update(audioManager(), false)
    }
    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL_ID, "Bixby voice listening", NotificationManager.IMPORTANCE_LOW)
                .apply { description = "Visible notification while voice listening is active."; setShowBadge(false) }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }
    override fun onDestroy() { runCatching { unregisterReceiver(power) }; runCatching { unregisterReceiver(routineEvents) }; destroyed = true; stopListening(); model?.close(); model = null; hideFloatingOrb(); tts?.stop(); tts?.shutdown(); tts = null; super.onDestroy() }
    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_IDLE = "com.sam.assistant.action.IDLE"
        const val ACTION_START = "com.sam.assistant.action.START_LISTENING"
        const val ACTION_STOP = "com.sam.assistant.action.STOP_LISTENING"
        const val ACTION_ASSIST = "com.sam.assistant.action.ASSIST_NOW"
        const val ACTION_HUSH = "com.sam.assistant.action.HUSH"
        const val ACTION_HEARD = "com.sam.assistant.action.HEARD"
        const val ACTION_WAKE_WORD = "com.sam.assistant.action.WAKE_WORD"
        const val ACTION_STATUS = "com.sam.assistant.action.LISTENING_STATUS"
        const val ACTION_COMMAND_RESULT = "com.sam.assistant.action.COMMAND_RESULT"
        const val EXTRA_STATUS = "status"
        const val EXTRA_HEADSET = "headset"
        private const val CHANNEL_ID = "sam_voice_listener"
        private const val NOTIFICATION_ID = 4102
    }
}
