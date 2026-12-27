package com.sam.assistant

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.KeyEvent

/** Asks one of the installed music apps to search and play, then makes sure playback starts. */
object MediaActions {
    /** Label to package name. */
    val APPS = listOf(
        "Spotify" to "com.spotify.music", "YouTube Music" to "com.google.android.apps.youtube.music",
        "JioSaavn" to "com.jio.media.jiobeats", "Gaana" to "com.gaana",
        "Samsung Music" to "com.sec.android.app.music"
    )

    /** Sends a headphone-button style command to whatever is playing. */
    private fun key(context: Context, code: Int) {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }

    fun control(context: Context, action: String, respond: (String) -> Unit) {
        val (code, message) = when (action) {
            "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE to "Gaana rok diya."
            "next" -> KeyEvent.KEYCODE_MEDIA_NEXT to "Agla gaana."
            "previous" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS to "Pichla gaana."
            else -> KeyEvent.KEYCODE_MEDIA_PLAY to "Gaana chalu kiya."
        }
        // Music paused for listening resumes by itself, so send the key just after that.
        Handler(Looper.getMainLooper()).postDelayed({ key(context, code) }, 500L)
        respond(message)
    }

    fun play(context: Context, music: Phrases.Music, respond: (String) -> Unit) {
        val intent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(SearchManager.QUERY, music.query)
        if (music.playlist && music.query.isNotBlank()) {
            intent.putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/playlist")
                .putExtra("android.intent.extra.playlist", music.query)
        }
        val installed = APPS.map { it.second }
            .filter { context.packageManager.getLaunchIntentForPackage(it) != null }
        // A spoken app wins, then the one chosen in Settings, otherwise any installed app.
        // YouTube Music is the most reliable at starting the exact song that was asked for.
        val youTube = "com.google.android.apps.youtube.music"
        val preferred = if (music.preferYouTube) youTube
            else SamSettings.musicApp(context).ifBlank { if (music.query.isNotBlank()) youTube else "" }
        // Stop the old track first, so it is not mistaken for the new one.
        if (music.query.isNotBlank()) key(context, KeyEvent.KEYCODE_MEDIA_PAUSE)
        val order = installed.shuffled().sortedBy { if (it == preferred) 0 else 1 }
        val what = music.query.ifBlank { "music" }
        for (app in order + listOf<String?>(null)) {
            if (runCatching { context.startActivity(Intent(intent).setPackage(app)) }.isSuccess) {
                respond("$what chalane ke liye bhej diya.")
                if (app != null) ensurePlaying(context.applicationContext, app, music.query)
                return
            }
        }
        val web = Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(what))
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, web).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onSuccess { respond("YouTube par $what search kiya.") }
            .onFailure { respond("Koi music app nahi mila.") }
    }

    /** If nothing is playing after a while, choose the requested song or press Play on screen. */
    private fun ensurePlaying(context: Context, app: String, query: String) {
        val handler = Handler(Looper.getMainLooper())
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        handler.postDelayed({
            if (!audio.isMusicActive) AssistantAccessibilityService.instance?.let {
                if (query.isBlank()) it.tapPlay(app) else it.tapResult(app, query)
            }
        }, 5000L)
        // The media key resumes the previous track, so it is only right when no song was named.
        if (query.isBlank()) handler.postDelayed({
            if (!audio.isMusicActive) key(context, KeyEvent.KEYCODE_MEDIA_PLAY)
        }, 8000L)
    }
}
