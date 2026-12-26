package com.sam.assistant

import android.content.Context
import android.content.Intent

/** Cached list of launchable apps, so opening an app does not rescan the phone each time. */
object AppIndex {
    data class App(val packageName: String, val label: String)

    @Volatile private var cache: List<App> = emptyList()

    fun apps(context: Context, refresh: Boolean = false): List<App> {
        if (!refresh && cache.isNotEmpty()) return cache
        val pm = context.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        cache = pm.queryIntentActivities(launcher, 0)
            .map { App(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
            .distinctBy { it.packageName }
        return cache
    }
}
