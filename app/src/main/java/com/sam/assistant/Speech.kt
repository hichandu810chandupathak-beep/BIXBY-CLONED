package com.sam.assistant

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.speech.RecognitionService
import android.speech.SpeechRecognizer

/** The phone's speech recogniser, chosen by name so that Sam's empty one is never used. */
object Speech {
    private val preferred = listOf("com.google.android.googlequicksearchbox", "com.google.android.tts")

    fun create(context: Context): SpeechRecognizer {
        val service = context.packageManager
            .queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0)
            .map { it.serviceInfo }.filter { it.packageName != context.packageName }
            .minByOrNull { preferred.indexOf(it.packageName).let { at -> if (at < 0) preferred.size else at } }
        return if (service == null) SpeechRecognizer.createSpeechRecognizer(context)
        else SpeechRecognizer.createSpeechRecognizer(context, ComponentName(service.packageName, service.name))
    }
}
