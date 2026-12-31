package com.sam.assistant

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.NotificationCompat
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** The user's own "if this, then that" routines and modes. */
object Routines {
    const val ACTION = "com.sam.assistant.action.ROUTINE"

    data class Routine(val id: Int, val ifText: String, val thenText: String)

    sealed class Trigger {
        data class Time(val hour: Int, val minute: Int) : Trigger()
        object Plugged : Trigger()
        object Unplugged : Trigger()
        object Full : Trigger()
        data class Below(val level: Int) : Trigger()
        data class Phrase(val words: String) : Trigger()
    }

    fun clean(text: String) = text.lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{M}\\p{N} ]"), " ")
        .replace(Regex("\\s+"), " ").trim()

    /** Reads the "if" box: a time, the charger, the battery, or otherwise words the user will say. */
    fun trigger(ifText: String): Trigger {
        val text = clean(ifText)
        fun has(pattern: String) = Regex(pattern).containsMatchIn(text)
        if (has("charger|charging|चार्ज")) return if (has("nikal|nikle|nikla|nikaal|hata|unplug|remove|disconnect|निकाल|निकल|हटा"))
            Trigger.Unplugged else Trigger.Plugged
        if (has("battery|बैटरी")) {
            if (has("full|फुल|poori|पूरी")) return Trigger.Full
            val level = Regex("\\d{1,3}").find(text)?.value?.toInt()
            if (level != null && level in 1..99) return Trigger.Below(level)
            if (level == 100) return Trigger.Full
            if (has("low|kam|कम")) return Trigger.Below(20)
        }
        val time = Reminders.parse(ifText + " reminder")
        if (time is Reminders.Request.At) return Trigger.Time(time.hour, time.minute)
        return Trigger.Phrase(text.replace(Regex("^(?:(?:jab|agar|if|when|जब|अगर) )?(?:(?:main|mai|i|मैं) )?"), "")
            .replace(Regex(" (?:bolu|bolun|boloon|bole|kahu|kahun|say|बोलूं|बोलूँ|कहूं|कहूँ)$"), ""))
    }

    /** One thing to do: [say] is spoken as it is, anything else is run as a command. */
    data class Step(val say: Boolean, val text: String)

    private val sayWords = Regex("^\\s*(?:bolo|bol do|say|बोलो|बोल दो)\\s+", RegexOption.IGNORE_CASE)

    fun steps(thenText: String): List<Step> = thenText.split(',', ';', '\n').map { it.trim() }.filter { it.isNotEmpty() }
        .map { if (sayWords.containsMatchIn(it)) Step(true, it.replace(sayWords, "")) else Step(false, it) }

    private fun prefs(context: Context) = context.getSharedPreferences("sam_routines", Context.MODE_PRIVATE)

    fun all(context: Context): List<Routine> = runCatching {
        val list = JSONArray(prefs(context).getString("list", "[]"))
        (0 until list.length()).map { list.getJSONObject(it) }
            .map { Routine(it.getInt("id"), it.getString("if"), it.getString("then")) }
    }.getOrDefault(emptyList())

    private fun store(context: Context, list: List<Routine>) = prefs(context).edit().putString("list",
        JSONArray(list.map { JSONObject().put("id", it.id).put("if", it.ifText).put("then", it.thenText) }).toString()).apply()

    fun add(context: Context, ifText: String, thenText: String) {
        val id = prefs(context).getInt("last_id", 0) + 1
        prefs(context).edit().putInt("last_id", id).apply()
        store(context, all(context) + Routine(id, ifText.trim(), thenText.trim()))
        schedule(context)
    }

    fun remove(context: Context, id: Int) {
        alarms(context).cancel(pending(context, id))
        store(context, all(context).filterNot { it.id == id })
    }

    /** The routine the user just asked for by its words, if any. */
    fun spoken(context: Context, said: String): Routine? {
        val words = clean(said)
        return all(context).firstOrNull { (trigger(it.ifText) as? Trigger.Phrase)?.words == words }
    }

    private fun alarms(context: Context) = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    private fun pending(context: Context, id: Int) = PendingIntent.getBroadcast(context, 20_000 + id,
        Intent(context, AutoReceiver::class.java).setAction(ACTION).putExtra("id", id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    /** Sets the next alarm of every routine that has a time. */
    fun schedule(context: Context) = all(context).forEach { routine ->
        val time = trigger(routine.ifText) as? Trigger.Time ?: return@forEach
        val at = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, time.hour); set(Calendar.MINUTE, time.minute); set(Calendar.SECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_MONTH, 1)
        }.timeInMillis
        alarms(context).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(context, routine.id))
    }

    /** Runs a routine that started by itself. Blocking: call it off the main thread. */
    fun fire(context: Context, routine: Routine) {
        val done = CountDownLatch(1)
        var reply = ""
        CommandRouter(context).routine(routine) { reply = it; done.countDown() }
        done.await(8, TimeUnit.SECONDS)
        val message = reply.ifBlank { "Routine चल गई: ${routine.ifText}" }
        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(
            NotificationChannel("bixbi_auto", "Reminders and news", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, 9, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        manager.notify(30_000 + routine.id, NotificationCompat.Builder(context, "bixbi_auto")
            .setSmallIcon(R.drawable.ic_mic).setContentTitle("Routine").setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message)).setContentIntent(open).setAutoCancel(true).build())
        announce(context, message)
        speak(context, message)
    }

    /** Shows the message in the chat, when the app is open. */
    fun announce(context: Context, message: String) = context.sendBroadcast(Intent(WakeWordForegroundService.ACTION_STATUS)
        .setPackage(context.packageName).putExtra(WakeWordForegroundService.EXTRA_STATUS, message))

    private fun speak(context: Context, message: String) {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (!SamSettings.flag(context, "spoken") || audio.mode != AudioManager.MODE_NORMAL ||
            audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        val ready = CountDownLatch(1)
        val done = CountDownLatch(1)
        var ok = false
        val engine = Voice.create(context) { ok = it == TextToSpeech.SUCCESS; ready.countDown() }
        if (ready.await(4, TimeUnit.SECONDS) && ok) {
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) = done.countDown()
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) = done.countDown()
            })
            Voice.apply(engine, context, message)
            engine.speak(Voice.clean(message), TextToSpeech.QUEUE_FLUSH, null, "routine")
            done.await(8, TimeUnit.SECONDS)
        }
        engine.shutdown()
    }
}

/** Charger and battery routines. Android sends these only while the listening service runs. */
class RoutineEvents : BroadcastReceiver() {
    private var last = -1

    override fun onReceive(context: Context, intent: Intent) {
        val wanted: (Routines.Trigger) -> Boolean = when (intent.action) {
            Intent.ACTION_POWER_CONNECTED -> { trigger -> trigger == Routines.Trigger.Plugged }
            Intent.ACTION_POWER_DISCONNECTED -> { trigger -> trigger == Routines.Trigger.Unplugged }
            Intent.ACTION_BATTERY_CHANGED -> {
                val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) * 100 / scale
                val before = last
                last = level
                // The first reading only tells where the battery is now.
                if (before < 0 || level == before) return
                { trigger -> (trigger == Routines.Trigger.Full && level >= 100 && before < 100) ||
                    (trigger is Routines.Trigger.Below && level <= trigger.level && before > trigger.level) }
            }
            else -> return
        }
        val app = context.applicationContext
        val matching = Routines.all(app).filter { wanted(Routines.trigger(it.ifText)) }
        if (matching.isEmpty()) return
        val result = goAsync()
        Thread {
            runCatching { matching.forEach { Routines.fire(app, it) } }
            result.finish()
        }.start()
    }
}
