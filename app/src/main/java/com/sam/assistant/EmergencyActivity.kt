package com.sam.assistant

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** India's helpline numbers. A tap only fills the dialer, so nothing is called by mistake. */
class EmergencyActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (20 * resources.displayMetrics.density).toInt()
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad * 3, pad, pad) }
        page.addView(TextView(this).apply {
            text = "Emergency numbers (India)\nTap karein, phir call button dabayein."
            textSize = 18f
        })
        NUMBERS.forEach { (number, name) ->
            page.addView(Button(this).apply {
                text = "$number  •  $name"; textSize = 16f; isAllCaps = false
                setOnClickListener {
                    runCatching { startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number"))) }
                }
            })
        }
        setContentView(ScrollView(this).apply { addView(page) })
    }

    private companion object {
        val NUMBERS = listOf(
            "112" to "Emergency (police, fire, ambulance)", "100" to "Police", "101" to "Fire",
            "102" to "Ambulance", "108" to "Emergency ambulance", "181" to "Women helpline",
            "1098" to "Child helpline", "14567" to "Senior citizen helpline", "1930" to "Cyber fraud",
            "14416" to "Mental health (Tele-MANAS)"
        )
    }
}
