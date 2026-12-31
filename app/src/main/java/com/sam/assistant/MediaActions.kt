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
        Acted.media = true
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
        if (music.app.isNotEmpty()) { playIn(context, music, intent, respond); return }
        val installed = APPS.map { it.second }
            .filter { context.packageManager.getLaunchIntentForPackage(it) != null }
        // A spoken app wins, then the one chosen in Settings, otherwise any installed app.
        // YouTube Music is the most reliable at starting the exact song that was asked for.
        val youTube = "com.google.android.apps.youtube.music"
        val preferred = SamSettings.musicApp(context).ifBlank { if (music.query.isNotBlank()) youTube else "" }
        // Stop the old track first, so it is not mistaken for the new one.
        if (music.query.isNotBlank()) key(context, KeyEvent.KEYCODE_MEDIA_PAUSE)
        val order = installed.shuffled().sortedBy { if (it == preferred) 0 else 1 }
        val what = music.query.ifBlank { "music" }
        for (app in order + listOf<String?>(null)) {
            if (runCatching { context.startActivity(Intent(intent).setPackage(app)) }.isSuccess) {
                Acted.screen = true
                respond("$what chalane ke liye bhej diya.")
                if (app != null) ensurePlaying(context.applicationContext, music.query)
                return
            }
        }
        val web = Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(what))
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, web).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onSuccess { Acted.screen = true; respond("YouTube par $what search kiya.") }
            .onFailure { respond("Koi music app nahi mila.") }
    }

    private const val YOUTUBE = "com.google.android.youtube"

    /** Picked when no song or singer was said; YouTube needs something to search for. */
    private val SURPRISE = listOf("top hindi songs", "new bollywood songs", "arijit singh songs",
        "90s hindi hit songs", "lofi hindi songs", "punjabi hit songs")

    /** The user named an app, so only that app is used. */
    private fun playIn(context: Context, music: Phrases.Music, search: Intent, respond: (String) -> Unit) {
        val app = music.app
        val label = if (app == YOUTUBE) "YouTube" else APPS.firstOrNull { it.second == app }?.first ?: "Ye app"
        val open = context.packageManager.getLaunchIntentForPackage(app)
        if (open == null) { respond("$label phone me nahi mila."); return }
        val query = if (music.query.isBlank() && app == YOUTUBE) SURPRISE.random() else music.query
        key(context, KeyEvent.KEYCODE_MEDIA_PAUSE)
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(query)))
            .setPackage(YOUTUBE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val choices = listOfNotNull(Intent(search).putExtra(SearchManager.QUERY, query).setPackage(app),
            web.takeIf { app == YOUTUBE }, open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        if (choices.none { runCatching { context.startActivity(it) }.isSuccess }) { respond("$label nahi khul paya."); return }
        Acted.screen = true
        respond(if (app == YOUTUBE) "YouTube par $query khol diya. Na chale to video dabaiye."
            else "$label par ${query.ifBlank { "gaana" }} chala raha hoon.")
        ensurePlayingIn(context.applicationContext, app, music.query.isBlank())
    }

    /** With no song named, asks that app to play if it is still silent. */
    private fun ensurePlayingIn(context: Context, app: String, anything: Boolean) {
        if (!anything || app == YOUTUBE) return
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        Handler(Looper.getMainLooper()).postDelayed({
            if (!audio.isMusicActive) for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP))
                context.sendOrderedBroadcast(Intent(Intent.ACTION_MEDIA_BUTTON).setPackage(app)
                    .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(action, KeyEvent.KEYCODE_MEDIA_PLAY)), null)
        }, 5000L)
    }

    /** The media key resumes the previous track, so it is only right when no song was named. */
    private fun ensurePlaying(context: Context, query: String) {
        if (query.isNotBlank()) return
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        Handler(Looper.getMainLooper()).postDelayed({
            if (!audio.isMusicActive) key(context, KeyEvent.KEYCODE_MEDIA_PLAY)
        }, 8000L)
    }
}
