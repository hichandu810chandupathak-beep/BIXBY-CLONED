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
        Routines.schedule(context)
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

    private fun notify(context: Context, id: Int, title: String, text: String, screen: Class<*> = MainActivity::class.java) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(
            NotificationChannel("bixbi_auto", "Reminders and news", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, if (screen == MainActivity::class.java) 9 else 10,
            Intent(context, screen), PendingIntent.FLAG_IMMUTABLE)
        manager.notify(id, NotificationCompat.Builder(context, "bixbi_auto").setSmallIcon(R.drawable.ic_mic)
            .setContentTitle(title).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open).setAutoCancel(true).build())
    }

    private class Topic(val label: String, val query: String, val hindiLabel: String, val hindiQuery: String)

    /** India and abroad, across the usual subjects. */
    private val topics = listOf(Topic("India", "India", "भारत", "भारत"), Topic("World", "world", "दुनिया", "दुनिया"),
        Topic("Politics", "politics", "राजनीति", "राजनीति"), Topic("Sports", "sports", "खेल", "खेल"),
        Topic("Tech", "technology", "तकनीक", "टेक्नोलॉजी"), Topic("Business", "business", "कारोबार", "कारोबार"),
        Topic("Entertainment", "entertainment", "मनोरंजन", "मनोरंजन"), Topic("Beauty", "makeup beauty", "सौंदर्य", "ब्यूटी मेकअप"))

    /** Headlines from recent notifications, newest first, for reading inside the app. */
    fun stories(context: Context): List<NewsStory> = runCatching {
        val list = JSONArray(prefs(context).getString("stories", "[]"))
        (0 until list.length()).map { list.getJSONObject(it) }
            .map { NewsStory(it.getString("label"), it.getString("title"), it.getString("link")) }
    }.getOrDefault(emptyList())

    /** Runs in the background: fetches the news and shows only headlines not shown before. */
    fun checkNews(context: Context) {
        if (!SamSettings.flag(context, "news")) return
        if (Calendar.getInstance().get(Calendar.HOUR_OF_DAY) !in 7..21) return
        val seen = prefs(context).getString("seen", "").orEmpty().split('\n').filter { it.isNotEmpty() }
        val allHindi = SamSettings.language(context) == "hi-IN"
        // Fetched side by side: Android gives a background receiver only a short time.
        val pool = java.util.concurrent.Executors.newFixedThreadPool(topics.size)
        // Every other subject is in Hindi, so both scripts show up.
        val found = topics.mapIndexed { index, topic ->
            val hindi = allHindi || index % 2 == 0
            val label = if (hindi) topic.hindiLabel else topic.label
            val query = if (hindi) topic.hindiQuery else topic.query
            label to pool.submit<List<Pair<String, String>>> { WebInfo.stories("$query when:1d", hindi) }
        }
        val fresh = mutableListOf<NewsStory>()
        found.forEach { (label, result) ->
            val story = runCatching { result.get(20, java.util.concurrent.TimeUnit.SECONDS) }.getOrDefault(emptyList())
                .firstOrNull { (title, _) -> title !in seen && fresh.none { it.title == title } }
            if (story != null) fresh.add(NewsStory(label, story.first, story.second))
        }
        pool.shutdownNow()
        if (fresh.isEmpty()) return
        val kept = (fresh + stories(context)).distinctBy { it.title }.take(40)
        prefs(context).edit()
            .putString("seen", (fresh.map { it.title } + seen).take(200).joinToString("\n"))
            .putString("stories", JSONArray(kept.map {
                JSONObject().put("label", it.label).put("title", it.title).put("link", it.link)
            }).toString()).apply()
        notify(context, 4201, "Latest news", fresh.joinToString("\n") { "${it.label}: ${it.title}" }, NewsActivity::class.java)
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
        // Left over from the removed daily read-out.
        if (text == "news") { alarms(context).cancel(pending(context, REMIND, id)); store(context, list.filter { it !== item }); return }
        notify(context, id, "Reminder", text.ifBlank { "आपका रिमाइंडर।" })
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
                    Routines.ACTION -> Routines.all(app).firstOrNull { it.id == intent.getIntExtra("id", 0) }?.let {
                        Routines.schedule(app)
                        Routines.fire(app, it)
                    }
                }
            }
            result.finish()
        }.start()
    }
}
