package com.sam.assistant

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Stops and restarts Sam around a payment. */
class PaymentActivity : Activity() {
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val space = (20 * resources.displayMetrics.density).toInt()
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(space, space * 2, space, space)
        }
        status = TextView(this).apply { textSize = 16f; setPadding(0, 0, 0, space) }
        column.addView(TextView(this).apply { text = "Payment se pehle"; textSize = 22f })
        column.addView(status)
        fun button(label: String, action: () -> Unit) = column.addView(Button(this).apply {
            text = label
            isAllCaps = false
            setOnClickListener { runCatching(action) }
        })
        button("Bixby ki listening Stop karo") {
            getSharedPreferences("sam_setup", MODE_PRIVATE).edit().putBoolean("voice_listening_enabled", false).apply()
            startService(Intent(this, WakeWordForegroundService::class.java)
                .setAction(WakeWordForegroundService.ACTION_STOP))
            status.postDelayed({ refresh() }, 300L)
        }
        button("Default assistant settings") { startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) }
        button("App info kholo") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }
        button("Payment ke baad: Bixby dobara chalu karo") {
            startActivity(Intent(this, AssistActivity::class.java))
            finish()
        }
        setContentView(ScrollView(this).apply { addView(column) })
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val listening = getSharedPreferences("sam_setup", MODE_PRIVATE).getBoolean("voice_listening_enabled", false)
        status.text = "Listening: ${if (listening) "ON" else "OFF"}\n" +
            "Digital assistant: ${if (SamInteractionService.instance != null) "Bixby" else "Bixby nahi"}"
    }
}
