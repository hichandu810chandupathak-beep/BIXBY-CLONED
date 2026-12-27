package com.sam.assistant

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice as SystemVoice

/** One place for Sam's speaking voice: engine, male voice, speed and pitch. */
object Voice {
    private const val GOOGLE = "com.google.android.tts"
    /** Google's male Indian voices. Android does not report a voice's gender. */
    private val male = listOf("hi-in-x-hid", "hi-in-x-hie", "en-in-x-end", "en-in-x-ene")

    /** Google's engine pronounces Indian languages more naturally, so prefer it when installed. */
    fun create(context: Context, ready: (Int) -> Unit): TextToSpeech {
        val google = runCatching { context.packageManager.getPackageInfo(GOOGLE, 0) }.isSuccess
        return if (google) TextToSpeech(context, ready, GOOGLE) else TextToSpeech(context, ready)
    }

    fun voices(engine: TextToSpeech): List<SystemVoice> = runCatching {
        engine.voices.orEmpty().filter { it.locale.country == "IN" && it.locale.language in setOf("hi", "en") }
            .sortedBy { it.name }
    }.getOrDefault(emptyList())

    /** Marks sound as an assistant's, so Android 17 and later give it a separate volume slider. */
    fun attributes(): android.media.AudioAttributes = android.media.AudioAttributes.Builder()
        .setUsage(android.media.AudioAttributes.USAGE_ASSISTANT)
        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build()

    fun apply(engine: TextToSpeech, context: Context, text: String) {
        engine.setAudioAttributes(attributes())
        val locale = SamSettings.speechLocale(context, text)
        val result = engine.setLanguage(locale)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            engine.language = java.util.Locale.US
        }
        val available = runCatching { engine.voices.orEmpty().filter { it.locale.language == locale.language } }
            .getOrDefault(emptyList())
        val chosen = available.firstOrNull { it.name == SamSettings.voice(context, locale.language) }
            ?: male.firstNotNullOfOrNull { wanted ->
                available.filter { it.name.startsWith(wanted) }.minByOrNull { if (it.isNetworkConnectionRequired) 1 else 0 }
            }
        if (chosen != null) engine.voice = chosen
        // Without a known male voice, a lower pitch is the closest substitute.
        engine.setPitch(SamSettings.pitch(context) * if (chosen == null) 0.8f else 1f)
        engine.setSpeechRate(SamSettings.speed(context))
    }

    /** Removes emoji and markdown marks, which engines read aloud as odd words. */
    fun clean(text: String) = text.replace(Regex("[\\p{So}\\p{Cs}*#_`]"), "").trim()
}
