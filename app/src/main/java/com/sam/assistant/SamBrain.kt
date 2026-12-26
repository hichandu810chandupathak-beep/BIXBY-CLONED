package com.sam.assistant

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Optional online intelligence through the Gemini API, using the user's own key. */
object SamBrain {
    data class Answer(val command: String, val reply: String)

    private const val URL_TEXT =
        "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent"

    private const val INSTRUCTION = """You are Sam, a voice assistant for Indian users.
You understand every Indian language, dialect, slang and mixed speech such as Hinglish.
Return only JSON: {"command":"","reply":""}.
If the user wants a phone action, set command to exactly one of:
open <app name> | call <contact name or number> | torch on | torch off | <n> minute timer |
alarm <h:mm am/pm> | battery | time | date | volume up | volume down | volume mute |
camera | wifi | bluetooth | settings | home | back
Otherwise leave command empty and put a short spoken answer in reply, in the user's language and script.
Never claim that you did something you have no command for. You have no live data such as weather or news."""

    private val history = ArrayDeque<Pair<String, String>>()

    /** Blocking call; run it off the main thread. Returns null on failure. */
    @Synchronized
    fun ask(context: Context, text: String): Answer? = runCatching {
        fun message(role: String, value: String) = JSONObject().put("role", role)
            .put("parts", JSONArray().put(JSONObject().put("text", value)))

        val contents = JSONArray()
        history.forEach { (user, model) ->
            contents.put(message("user", user)); contents.put(message("model", model))
        }
        contents.put(message("user", text))
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", INSTRUCTION))))
            .put("contents", contents)
            .put("generationConfig", JSONObject().put("responseMimeType", "application/json"))

        val connection = URL(URL_TEXT).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 10_000
            connection.readTimeout = 20_000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("x-goog-api-key", SamSettings.apiKey(context))
            connection.outputStream.use { it.write(body.toString().toByteArray()) }
            if (connection.responseCode != 200) return@runCatching null
            val parts = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                .getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts")
            val output = (0 until parts.length()).joinToString("") { parts.getJSONObject(it).optString("text") }
            val json = JSONObject(output)
            history.addLast(text to output)
            while (history.size > 6) history.removeFirst()
            Answer(json.optString("command").trim(), json.optString("reply").trim())
        } finally {
            connection.disconnect()
        }
    }.getOrNull()
}
