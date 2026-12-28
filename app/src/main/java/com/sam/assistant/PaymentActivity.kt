package com.sam.assistant

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Payment safe mode switch, and the settings used before a UPI payment, in one place. */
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
        lateinit var auto: Button
        fun autoLabel() = "Auto-pause: " + if (SamSettings.flag(this, "payment_safe")) "ON" else "OFF"
        auto = Button(this).apply {
            text = autoLabel()
            isAllCaps = false
            setOnClickListener {
                SamSettings.put(context, "payment_safe", !SamSettings.flag(context, "payment_safe"))
                auto.text = autoLabel()
            }
        }
        column.addView(auto)
        button("1. Sam ki listening Stop karo") {
            getSharedPreferences("sam_setup", MODE_PRIVATE).edit().putBoolean("voice_listening_enabled", false).apply()
            startService(Intent(this, WakeWordForegroundService::class.java)
                .setAction(WakeWordForegroundService.ACTION_STOP))
            status.postDelayed({ refresh(listeningStopped = true) }, 300L)
        }
        button("2. Accessibility settings kholo") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        button("3. Display over other apps kholo") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        button("App info kholo") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }
        button("Payment ke baad: Sam dobara chalu karo") {
            startActivity(Intent(this, AssistActivity::class.java))
            finish()
        }
        setContentView(ScrollView(this).apply { addView(column) })
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh(listeningStopped: Boolean = false) {
        val me = ComponentName(this, AssistantAccessibilityService::class.java)
        val accessibility = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            .orEmpty().split(':').any { ComponentName.unflattenFromString(it) == me }
        val listening = !listeningStopped &&
            getSharedPreferences("sam_setup", MODE_PRIVATE).getBoolean("voice_listening_enabled", false)
        fun word(on: Boolean) = if (on) "ON" else "OFF"
        status.text = "Listening: ${word(listening)}\nAccessibility: ${word(accessibility)}\n" +
            "Display over other apps: ${word(Settings.canDrawOverlays(this))}\n\n" +
            "Auto-pause ON ho aur Accessibility chalu ho, to UPI ya bank app khulte hi Sam ruk jata hai aur " +
            "Accessibility khud band karta hai. Payment ke baad Accessibility dobara haath se ON karni hogi. " +
            "Isse payment chalne ki guarantee nahi hai."
    }
}
