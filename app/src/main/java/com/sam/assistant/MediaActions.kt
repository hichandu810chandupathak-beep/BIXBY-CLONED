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
        val preferred = if (music.preferYouTube) "com.google.android.apps.youtube.music"
            else SamSettings.musicApp(context)
        val order = installed.shuffled().sortedBy { if (it == preferred) 0 else 1 }
        val what = music.query.ifBlank { "music" }
        for (app in order + listOf<String?>(null)) {
            if (runCatching { context.startActivity(Intent(intent).setPackage(app)) }.isSuccess) {
                respond("$what chalane ke liye bhej diya.")
                if (app != null) ensurePlaying(context.applicationContext, app)
                return
            }
        }
        val web = Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(what))
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, web).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onSuccess { respond("YouTube par $what search kiya.") }
            .onFailure { respond("Koi music app nahi mila.") }
    }

    /** If nothing is playing after a while, press Play on screen, then fall back to the media key. */
    private fun ensurePlaying(context: Context, app: String) {
        val handler = Handler(Looper.getMainLooper())
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        handler.postDelayed({
            if (!audio.isMusicActive) AssistantAccessibilityService.instance?.tapPlay(app)
        }, 5000L)
        handler.postDelayed({
            if (!audio.isMusicActive) {
                audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY))
                audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY))
            }
        }, 8000L)
    }
}
