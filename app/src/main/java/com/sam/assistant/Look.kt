package com.sam.assistant

import android.content.Context
import android.content.res.Configuration

/** Light or dark mode: follow the phone, or the choice made in Settings. */
object Look {
    fun mode(context: Context): String =
        context.getSharedPreferences("sam_setup", Context.MODE_PRIVATE).getString("theme", "system") ?: "system"

    fun wrap(base: Context): Context {
        val night = when (mode(base)) {
            "light" -> Configuration.UI_MODE_NIGHT_NO
            "dark" -> Configuration.UI_MODE_NIGHT_YES
            else -> return base
        }
        val config = Configuration(base.resources.configuration)
        config.uiMode = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or night
        return base.createConfigurationContext(config)
    }
}
