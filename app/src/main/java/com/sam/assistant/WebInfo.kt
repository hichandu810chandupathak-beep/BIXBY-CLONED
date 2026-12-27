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

    fun wikipedia(query: String, hindi: Boolean): String? = runCatching {
        val site = if (hindi) "hi" else "en"
        val pages = json("https://$site.wikipedia.org/w/api.php?action=query&generator=search&gsrlimit=1" +
            "&prop=extracts&exintro=1&explaintext=1&exsentences=3&format=json&gsrsearch=${encode(query)}")
            .getJSONObject("query").getJSONObject("pages")
        val text = pages.getJSONObject(pages.keys().next()).getString("extract").trim()
        if (text.isBlank()) null else (if (hindi) "विकिपीडिया के अनुसार: " else "According to Wikipedia: ") + text.take(500)
    }.getOrNull()
}
