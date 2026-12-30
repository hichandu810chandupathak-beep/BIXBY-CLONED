package com.sam.assistant

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/** Reminders and news notifications, run by Android alarms. */
object Auto {
    private const val NEWS = "com.sam.assistant.action.NEWS"
    private const val REMIND = "com.sam.assistant.action.REMIND"

    private fun prefs(context: Context) = context.getSharedPreferences("sam_auto", Context.MODE_PRIVATE)
    private fun alarms(context: Context) = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    private fun pending(context: Context, action: String, id: Int, flags: Int = PendingIntent.FLAG_UPDATE_CURRENT) =
        PendingIntent.getBroadcast(context, id, Intent(context, AutoReceiver::class.java).setAction(action)
            .putExtra("id", id), flags or PendingIntent.FLAG_IMMUTABLE)

    private fun load(context: Context): List<JSONObject> = runCatching {
        val list = JSONArray(prefs(context).getString("reminders", "[]"))
        (0 until list.length()).map { list.getJSONObject(it) }
    }.getOrDefault(emptyList())

    private fun store(context: Context, list: List<JSONObject>) =
        prefs(context).edit().putString("reminders", JSONArray(list).toString()).apply()

    private fun next(hour: Int, minute: Int): Long = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute); set(Calendar.SECOND, 0)
        if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_MONTH, 1)
    }.timeInMillis

    private fun arm(context: Context, item: JSONObject) = alarms(context).setAndAllowWhileIdle(
        AlarmManager.RTC_WAKEUP, item.getLong("at"), pending(context, REMIND, item.getInt("id")))

    private fun add(context: Context, at: Long, daily: Boolean, hour: Int, minute: Int, text: String) {
        val id = prefs(context).getInt("last_id", 100) + 1
        prefs(context).edit().putInt("last_id", id).apply()
        val item = JSONObject().put("id", id).put("at", at).put("daily", daily).put("h", hour).put("m", minute).put("text", text)
        store(context, load(context) + item)
        arm(context, item)
    }

    /** Carries out a reminder request and returns what to say. */
    fun handle(context: Context, request: Reminders.Request): String = when (request) {
        Reminders.Request.NeedTime -> "Time bhi boliye, jaise: roz 9 baje dawai ka reminder."
        Reminders.Request.Clear -> {
            load(context).forEach { alarms(context).cancel(pending(context, REMIND, it.getInt("id"))) }
            store(context, emptyList())
            "Saare reminder hata diye."
        }
        Reminders.Request.ListAll -> load(context).let { list ->
            if (list.isEmpty()) "Koi reminder nahi hai." else list.joinToString(". ") {
                "%s%02d:%02d, %s".format(if (it.getBoolean("daily")) "Roz " else "", it.getInt("h"), it.getInt("m"),
                    it.getString("text").ifBlank { "reminder" })
            }
        }
        is Reminders.Request.At -> {
            add(context, next(request.hour, request.minute), request.daily, request.hour, request.minute, request.text)
            "%s%02d:%02d ka reminder laga diya.".format(if (request.daily) "Roz " else "", request.hour, request.minute)
        }
        is Reminders.Request.After -> {
            val time = Calendar.getInstance().apply { add(Calendar.MINUTE, request.minutes) }
            add(context, time.timeInMillis, false, time.get(Calendar.HOUR_OF_DAY), time.get(Calendar.MINUTE), request.text)
            "${request.minutes} minute baad yaad dilaunga."
        }
    }

    fun count(context: Context) = load(context).size

    /** Starts the hourly news check if it is not already set. */
    fun schedule(context: Context) {
        if (pending(context, NEWS, 1, PendingIntent.FLAG_NO_CREATE) != null) return
        alarms(context).setInexactRepeating(AlarmManager.RTC, System.currentTimeMillis() + 60_000L,
            AlarmManager.INTERVAL_HOUR, pending(context, NEWS, 1))
    }

    /** After a restart of the phone, alarms have to be set again. */
    fun restore(context: Context) {
        val now = System.currentTimeMillis()
        val list = load(context)
        list.forEach {
            if (it.getLong("at") < now) it.put("at", if (it.getBoolean("daily")) next(it.getInt("h"), it.getInt("m")) else now + 5_000L)
            arm(context, it)
        }
        store(context, list)
        schedule(context)
    }

    private fun notify(context: Context, id: Int, title: String, text: String) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(
            NotificationChannel("bixbi_auto", "Reminders and news", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, 9, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        manager.notify(id, NotificationCompat.Builder(context, "bixbi_auto").setSmallIcon(R.drawable.ic_mic)
            .setContentTitle(title).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open).setAutoCancel(true).build())
    }

    /** Reads aloud only while Bixbi is already listening; otherwise the notification is enough. */
    private fun say(context: Context, words: String) {
        runCatching { context.startService(Intent(context, WakeWordForegroundService::class.java)
            .setAction(WakeWordForegroundService.ACTION_SAY).putExtra(WakeWordForegroundService.EXTRA_STATUS, words)) }
    }

    private fun headlines(context: Context) = WebInfo.news("India", SamSettings.language(context) == "hi-IN")
        .map { it.substringAfter(" | ") }

    /** Runs in the background: fetches the news and shows only headlines not shown before. */
    fun checkNews(context: Context) {
        if (!SamSettings.flag(context, "news")) return
        if (Calendar.getInstance().get(Calendar.HOUR_OF_DAY) !in 7..21) return
        val seen = prefs(context).getString("seen", "").orEmpty().split('\n')
        val fresh = headlines(context).filter { it !in seen }.take(3)
        if (fresh.isEmpty()) return
        notify(context, 4201, "Latest news", fresh.joinToString("\n") { "• $it" })
        prefs(context).edit().putString("seen", (fresh + seen).take(60).joinToString("\n")).apply()
    }

    fun fire(context: Context, id: Int) {
        val list = load(context).toMutableList()
        val item = list.firstOrNull { it.getInt("id") == id } ?: return
        if (item.getBoolean("daily")) {
            item.put("at", next(item.getInt("h"), item.getInt("m")))
            arm(context, item)
        } else list.remove(item)
        store(context, list)
        val text = item.getString("text")
        val message = if (text == "news") headlines(context).take(3).joinToString(". ")
            .ifBlank { "News abhi nahi mil payi." } else text.ifBlank { "Aapka reminder." }
        notify(context, id, if (text == "news") "Aaj ki news" else "Reminder", message)
        say(context, if (text == "news") message else "Reminder: $message")
    }

    const val ACTION_NEWS = NEWS
    const val ACTION_REMIND = REMIND
}

class AutoReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) { Auto.restore(app); return }
        val result = goAsync()
        Thread {
            runCatching {
                when (intent.action) {
                    Auto.ACTION_NEWS -> Auto.checkNews(app)
                    Auto.ACTION_REMIND -> Auto.fire(app, intent.getIntExtra("id", 0))
                }
            }
            result.finish()
        }.start()
    }
}
