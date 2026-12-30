package com.sam.assistant

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.service.voice.VoiceInteractionService
import androidx.core.content.ContextCompat

/**
 * Makes Sam the phone's digital assistant when the user chooses it. Android then lets Sam show
 * its orb over other apps and open apps, with no accessibility service.
 */
class SamInteractionService : VoiceInteractionService() {
    override fun onReady() {
        super.onReady()
        instance = this
        // Carry on listening after a restart, if it was on before.
        val wanted = getSharedPreferences("sam_setup", MODE_PRIVATE).getBoolean("voice_listening_enabled", false)
        if (wanted && ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED) runCatching {
            ContextCompat.startForegroundService(this, Intent(this, WakeWordForegroundService::class.java)
                .setAction(WakeWordForegroundService.ACTION_START))
        }
    }

    override fun onShutdown() { instance = null; super.onShutdown() }

    companion object {
        /** Set only while Sam is the chosen digital assistant. */
        @Volatile var instance: SamInteractionService? = null
            private set
    }
}
