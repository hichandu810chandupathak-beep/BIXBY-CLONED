package com.sam.assistant

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat

/** Command words, contact names and app names, so the recogniser leans towards them. */
object SpeechHints {
    private val words = listOf("stop", "Bixby stop", "torch on", "torch off", "phone", "call", "camera", "volume",
        "brightness", "reminder", "news", "open", "message")

    fun build(context: Context): ArrayList<String> {
        val hints = LinkedHashSet(words)
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED)
            runCatching {
                context.contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME), null, null, null)?.use {
                    while (it.moveToNext() && hints.size < 400) it.getString(0)?.let { name -> hints.add(name) }
                }
            }
        AppIndex.apps(context).take(100).forEach { hints.add(it.label) }
        return ArrayList(hints)
    }
}
