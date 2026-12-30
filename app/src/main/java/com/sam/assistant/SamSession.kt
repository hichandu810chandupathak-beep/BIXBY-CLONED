package com.sam.assistant

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.core.content.ContextCompat

class SamSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession = SamSession(this)
}

/** The window that holds the orb. */
class SamSession(context: Context) : VoiceInteractionSession(context) {
    override fun onCreate() {
        super.onCreate()
        // Sam never asks for what is on the screen.
        setDisabledShowContext(SHOW_WITH_ASSIST or SHOW_WITH_SCREENSHOT)
    }

    override fun onCreateContentView(): View {
        val content = LayoutInflater.from(context).inflate(R.layout.layout_floating_orb, null)
        content.setBackgroundColor(0xB3000000.toInt())
        content.keepScreenOn = true
        content.findViewById<View>(R.id.floatingOrbCore).setOnClickListener { hush() }
        view = content
        show(text, mode)
        return content
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        current = this
        window?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // Without our mark, the user called Sam with a button.
        if (args?.getBoolean(ORB) != true) wake()
    }

    override fun onBackPressed() { hush() }

    override fun onDestroy() {
        if (current === this) { current = null; view = null }
        super.onDestroy()
    }

    private fun wake() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            runCatching { startAssistantActivity(Intent(context, MainActivity::class.java)) }
            hide()
            return
        }
        context.getSharedPreferences("sam_setup", Context.MODE_PRIVATE).edit().putBoolean("voice_listening_enabled", true).apply()
        runCatching {
            ContextCompat.startForegroundService(context, Intent(context, WakeWordForegroundService::class.java)
                .setAction(WakeWordForegroundService.ACTION_ASSIST))
        }.onFailure { hide() }
    }

    private fun hush() {
        runCatching {
            context.startService(Intent(context, WakeWordForegroundService::class.java)
                .setAction(WakeWordForegroundService.ACTION_HUSH))
        }
        hide()
    }

    companion object {
        const val ORB = "orb"
        private var current: SamSession? = null
        var view: View? = null
            private set
        private var text = "…"
        private var mode: SamOrbView.Mode? = null

        /** Keeps the words and the orb's state, also for a window that is still being made. */
        fun show(words: String = text, state: SamOrbView.Mode? = mode) {
            text = words
            mode = state
            view?.findViewById<TextView>(R.id.orbTranscript)?.text = words
            if (state != null) view?.findViewById<SamOrbView>(R.id.floatingOrbCore)?.mode = state
        }

        fun close() { current?.hide() }
    }
}
