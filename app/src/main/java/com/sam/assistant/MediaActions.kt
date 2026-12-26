package com.sam.assistant

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore

/** Asks a music app to search and play. */
object MediaActions {
    private const val SPOTIFY = "com.spotify.music"
    private const val YT_MUSIC = "com.google.android.apps.youtube.music"

    fun play(context: Context, music: Phrases.Music, respond: (String) -> Unit) {
        val intent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(SearchManager.QUERY, music.query)
        if (music.playlist && music.query.isNotBlank()) {
            intent.putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/playlist")
                .putExtra("android.intent.extra.playlist", music.query)
        }
        val order = if (music.preferYouTube) listOf(YT_MUSIC, SPOTIFY) else listOf(SPOTIFY, YT_MUSIC)
        val what = music.query.ifBlank { "music" }
        for (app in order + listOf<String?>(null)) {
            val target = Intent(intent).setPackage(app)
            if (runCatching { context.startActivity(target) }.isSuccess) {
                respond("$what chalane ke liye bhej diya."); return
            }
        }
        val web = Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(what))
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, web).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onSuccess { respond("YouTube par $what search kiya.") }
            .onFailure { respond("Koi music app nahi mila.") }
    }
}
