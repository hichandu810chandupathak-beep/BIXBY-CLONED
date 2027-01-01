package com.sam.assistant

import android.content.Context

/** Five free AI conversations a day for users without their own key. Kept on the phone only. */
object Quota {
    const val DAILY = 5

    /** How many of today's free conversations are left, given what was saved. */
    fun left(savedDay: String, savedCount: Int, today: String): Int =
        if (savedDay != today) DAILY else maxOf(0, DAILY - savedCount)

    private fun prefs(context: Context) = context.getSharedPreferences("sam_quota", Context.MODE_PRIVATE)
    private fun today() = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())

    fun left(context: Context): Int =
        left(prefs(context).getString("day", "").orEmpty(), prefs(context).getInt("count", 0), today())

    fun used(context: Context) {
        val count = DAILY - left(context) + 1
        prefs(context).edit().putString("day", today()).putInt("count", count).apply()
    }
}
