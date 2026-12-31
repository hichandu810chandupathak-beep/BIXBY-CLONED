package com.sam.assistant

import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

/**
 * Gemini through Firebase AI Logic, for users without their own key. It takes and returns the same
 * JSON as the direct Gemini call, so SamBrain handles both alike.
 */
object FirebaseBrain {
    fun post(model: String, body: String, timeout: Int): Pair<Int, String> {
        val request = JSONObject(body)
        fun words(message: JSONObject): String {
            val parts = message.getJSONArray("parts")
            return (0 until parts.length()).joinToString("") { parts.getJSONObject(it).optString("text") }
        }
        val contents = request.getJSONArray("contents")
        val turns = (0 until contents.length()).map {
            val message = contents.getJSONObject(it)
            content(role = message.optString("role", "user")) { text(words(message)) }
        }
        val mime = request.optJSONObject("generationConfig")?.optString("responseMimeType").orEmpty()
        return try {
            val gemini = Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
                modelName = model,
                generationConfig = if (mime.isEmpty()) null else generationConfig { responseMimeType = mime },
                systemInstruction = request.optJSONObject("systemInstruction")?.let { content { text(words(it)) } })
            val text = runBlocking {
                withTimeout(timeout.toLong()) {
                    gemini.generateContent(turns.first(), *turns.drop(1).toTypedArray()).text.orEmpty()
                }
            }
            200 to JSONObject().put("candidates", JSONArray().put(JSONObject().put("content",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", text)))))).toString()
        } catch (error: TimeoutCancellationException) {
            throw java.net.SocketTimeoutException()
        } catch (error: QuotaExceededException) {
            429 to ""
        } catch (error: Exception) {
            android.util.Log.w("Bixby", "Firebase AI failed", error)
            503 to JSONObject().put("error", JSONObject().put("message", error.message.orEmpty())).toString()
        }
    }
}
