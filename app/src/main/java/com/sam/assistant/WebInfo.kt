package com.sam.assistant

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Weather from Open-Meteo and facts from Wikipedia; both are free and need no key. Blocking calls. */
object WebInfo {
    private fun encode(text: String) = URLEncoder.encode(text, "UTF-8")

    private fun json(address: String): JSONObject {
        val connection = URL(address).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 8_000
            connection.readTimeout = 10_000
            connection.setRequestProperty("User-Agent", "SamAssistant/1.0 (personal Android app)")
            return JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }

    fun weather(city: String, hindi: Boolean): String? = runCatching {
        val language = if (city.any { it in '\u0900'..'\u097F' }) "hi" else "en"
        val place = json("https://geocoding-api.open-meteo.com/v1/search?count=1&language=$language&name=${encode(city)}")
            .getJSONArray("results").getJSONObject(0)
        val data = json("https://api.open-meteo.com/v1/forecast?latitude=${place.getDouble("latitude")}" +
            "&longitude=${place.getDouble("longitude")}&current=temperature_2m,relative_humidity_2m" +
            "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max&timezone=auto&forecast_days=2")
        val now = data.getJSONObject("current")
        val daily = data.getJSONObject("daily")
        fun day(name: String, index: Int) = daily.getJSONArray(name).optDouble(index).toInt()
        val name = place.getString("name")
        val temperature = now.getDouble("temperature_2m").toInt()
        val humidity = now.getInt("relative_humidity_2m")
        if (hindi) "$name में अभी $temperature डिग्री है और नमी $humidity प्रतिशत है। आज अधिकतम ${day("temperature_2m_max", 0)}, " +
            "न्यूनतम ${day("temperature_2m_min", 0)} और बारिश की संभावना ${day("precipitation_probability_max", 0)} प्रतिशत। " +
            "कल अधिकतम ${day("temperature_2m_max", 1)} डिग्री रहेगा।"
        else "It's $temperature degrees in $name with $humidity percent humidity. Today's high is " +
            "${day("temperature_2m_max", 0)}, low ${day("temperature_2m_min", 0)}, rain chance " +
            "${day("precipitation_probability_max", 0)} percent. Tomorrow's high is ${day("temperature_2m_max", 1)}."
    }.getOrNull()

    /** Recent Google News headlines about [query], newest first, as "date | headline". */
    fun news(query: String, hindi: Boolean): List<String> = runCatching { headlines(feed(query, hindi)) }.getOrDefault(emptyList())

    /** The same news as (title, link), for reading inside the app. */
    fun stories(query: String, hindi: Boolean): List<Pair<String, String>> = runCatching {
        val rss = feed(query, hindi)
        val links = Regex("<item>(.*?)</item>", RegexOption.DOT_MATCHES_ALL).findAll(rss).mapNotNull { match ->
            val item = match.groupValues[1]
            val link = Regex("<link>(.*?)</link>", RegexOption.DOT_MATCHES_ALL).find(item)?.groupValues?.get(1)?.trim()
            headlines("<item>$item</item>").firstOrNull()?.substringAfter(" | ")?.let { title -> link?.let { title to it } }
        }.toMap()
        headlines(rss).map { it.substringAfter(" | ") }.mapNotNull { title -> links[title]?.let { title to it } }
    }.getOrDefault(emptyList())

    private fun feed(query: String, hindi: Boolean): String {
        val language = if (hindi) "hi" else "en"
        val address = "https://news.google.com/rss/search?q=${encode(query)}&hl=$language-IN&gl=IN&ceid=IN:$language"
        val connection = URL(address).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 8_000
            connection.readTimeout = 10_000
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    fun headlines(rss: String, count: Int = 10): List<String> {
        val format = java.text.SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", java.util.Locale.ENGLISH)
        val day = java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.ENGLISH)
        fun tag(item: String, name: String) = Regex("<$name>(.*?)</$name>", RegexOption.DOT_MATCHES_ALL)
            .find(item)?.groupValues?.get(1)?.trim().orEmpty()
        return Regex("<item>(.*?)</item>", RegexOption.DOT_MATCHES_ALL).findAll(rss).mapNotNull { match ->
            val item = match.groupValues[1]
            val title = tag(item, "title").replace("&quot;", "\"").replace("&#39;", "'")
                .replace("&apos;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
            val date = runCatching { format.parse(tag(item, "pubDate")) }.getOrNull()
            if (title.isBlank() || date == null) null else date to title
        }.toList().sortedByDescending { it.first }.take(count).map { day.format(it.first) + " | " + it.second }
    }
}
