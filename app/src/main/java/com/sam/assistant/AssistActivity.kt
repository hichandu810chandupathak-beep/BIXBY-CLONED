package com.sam.assistant

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.core.content.ContextCompat

/** Entry point when Sam is the default digital assistant (power or home button). */
class AssistActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            getSharedPreferences("sam_setup", MODE_PRIVATE).edit().putBoolean("voice_listening_enabled", true).apply()
            ContextCompat.startForegroundService(this, Intent(this, WakeWordForegroundService::class.java)
                .setAction(WakeWordForegroundService.ACTION_ASSIST)
                // The earbud button sends one of these; then the earbuds' mic is used.
                .putExtra(WakeWordForegroundService.EXTRA_HEADSET, intent?.action == Intent.ACTION_VOICE_COMMAND ||
                    intent?.action == "android.speech.action.VOICE_SEARCH_HANDS_FREE"))
        } else startActivity(Intent(this, MainActivity::class.java))
        finish()
    }
}
