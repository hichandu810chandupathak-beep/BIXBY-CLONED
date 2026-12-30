package com.sam.assistant

import android.content.Context
import java.util.Locale

object SamSettings {
    /** Label to speech-recognition language tag. */
    val LANGUAGES = listOf(
        "Hinglish / English (India)" to "en-IN", "हिन्दी" to "hi-IN", "বাংলা" to "bn-IN",
        "தமிழ்" to "ta-IN", "తెలుగు" to "te-IN", "मराठी" to "mr-IN", "ગુજરાતી" to "gu-IN",
        "ಕನ್ನಡ" to "kn-IN", "മലയാളം" to "ml-IN", "ਪੰਜਾਬੀ" to "pa-IN", "اردو" to "ur-IN",
        "ଓଡ଼ିଆ" to "or-IN", "অসমীয়া" to "as-IN"
    )

    private fun prefs(context: Context) = context.getSharedPreferences("sam_setup", Context.MODE_PRIVATE)
    fun language(context: Context): String = prefs(context).getString("language", "en-IN") ?: "en-IN"
    fun apiKey(context: Context): String = prefs(context).getString("api_key", "").orEmpty()
    fun voice(context: Context, language: String): String = prefs(context).getString("voice_$language", "").orEmpty()
    fun city(context: Context): String = prefs(context).getString("city", "").orEmpty()
    fun musicApp(context: Context): String = prefs(context).getString("music_app", "").orEmpty()
    fun speed(context: Context): Float = prefs(context).getFloat("speed", 1f)
    fun pitch(context: Context): Float = prefs(context).getFloat("pitch", 1f)
    /** On/off settings; all are on unless the user turns them off. */
    fun flag(context: Context, name: String): Boolean = prefs(context).getBoolean(name, true)
    /** Settings that stay off until the user turns them on. */
    fun optIn(context: Context, name: String): Boolean = prefs(context).getBoolean(name, false)
    fun put(context: Context, name: String, value: Any) {
        val editor = prefs(context).edit()
        when (value) {
            is Boolean -> editor.putBoolean(name, value)
            is Float -> editor.putFloat(name, value)
            else -> editor.putString(name, value.toString())
        }
        editor.apply()
    }
    /** Picks a voice from the script of the reply. */
    fun speechLocale(context: Context, text: String): Locale {
        val chosen = language(context)
        val tag = text.firstNotNullOfOrNull { c ->
            when (c) {
                in '\u0900'..'\u097F' -> if (chosen == "mr-IN") "mr-IN" else "hi-IN"
                in '\u0980'..'\u09FF' -> if (chosen == "as-IN") "as-IN" else "bn-IN"
                in '\u0A00'..'\u0A7F' -> "pa-IN"
                in '\u0A80'..'\u0AFF' -> "gu-IN"
                in '\u0B00'..'\u0B7F' -> "or-IN"
                in '\u0B80'..'\u0BFF' -> "ta-IN"
                in '\u0C00'..'\u0C7F' -> "te-IN"
                in '\u0C80'..'\u0CFF' -> "kn-IN"
                in '\u0D00'..'\u0D7F' -> "ml-IN"
                in '\u0600'..'\u06FF' -> "ur-IN"
                else -> null
            }
        } ?: "en-IN"
        return Locale.forLanguageTag(tag)
    }
}
