package com.sam.assistant

import android.accessibilityservice.AccessibilityService
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class AssistantAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() { super.onServiceConnected(); instance = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        if (!PaymentApps.isPaymentApp(event.packageName?.toString()) || !SamSettings.flag(this, "payment_safe")) return
        pauseForPayment()
    }

    /**
     * Stops listening, removes the orb and turns this accessibility service off. Android does not
     * let an app turn it on again by itself, so the notification takes the user there.
     */
    private fun pauseForPayment() {
        if (instance !== this) return
        instance = null
        getSharedPreferences("sam_setup", MODE_PRIVATE).edit().putBoolean("voice_listening_enabled", false).apply()
        runCatching { stopService(Intent(this, WakeWordForegroundService::class.java)) }
        runCatching { showPausedNotice() }
        disableSelf()
    }

    private fun showPausedNotice() {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(
            NotificationChannel("sam_payment", "Sam payment safe mode", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 5, Intent(this, PaymentActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
        manager.notify(4103, NotificationCompat.Builder(this, "sam_payment")
            .setSmallIcon(R.drawable.ic_mic).setContentTitle("Payment safe mode: Sam ruka hai")
            .setContentText("Payment ke baad tap karke Sam dobara chalu karein.")
            .setContentIntent(open).setAutoCancel(true).build())
    }
    override fun onInterrupt() = Unit
    fun goBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)
    fun splitScreen(): Boolean = performGlobalAction(GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN)

    /** Presses the Play button of the given app, only while that app is in front. */
    fun tapPlay(app: String): Boolean {
        val root = rootInActiveWindow ?: return false
        if (root.packageName?.toString() != app) return false
        val labels = setOf("play", "shuffle play", "play all", "play playlist", "play song")
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited++ < 600) {
            val node = queue.removeFirst()
            val label = (node.contentDescription ?: node.text)?.toString()?.trim()?.lowercase()
            if (label in labels) {
                var target: AccessibilityNodeInfo? = node
                while (target != null && !target.isClickable) target = target.parent
                if (target?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) return true
            }
            for (i in 0 until node.childCount) node.getChild(i)?.let { queue.add(it) }
        }
        return false
    }

    /** Taps the first row in the music app whose title contains the requested words. */
    fun tapResult(app: String, query: String): Boolean {
        val root = rootInActiveWindow ?: return false
        if (root.packageName?.toString() != app) return false
        val wanted = query.lowercase().split(' ').filter { it.length > 2 }
        if (wanted.isEmpty()) return false
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited++ < 600) {
            val node = queue.removeFirst()
            val label = (node.text ?: node.contentDescription)?.toString()?.lowercase().orEmpty()
            if (!node.isEditable && wanted.all { it in label }) {
                var target: AccessibilityNodeInfo? = node
                while (target != null && !target.isClickable) target = target.parent
                if (target?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) return true
            }
            for (i in 0 until node.childCount) node.getChild(i)?.let { queue.add(it) }
        }
        return false
    }

    /** Opens the first video in a result list; video rows describe themselves as "... play video". */
    fun tapVideo(app: String): Boolean {
        val root = rootInActiveWindow ?: return false
        if (root.packageName?.toString() != app) return false
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited++ < 600) {
            val node = queue.removeFirst()
            if (node.contentDescription?.toString()?.lowercase()?.contains("play video") == true) {
                var target: AccessibilityNodeInfo? = node
                while (target != null && !target.isClickable) target = target.parent
                if (target?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) return true
            }
            for (i in 0 until node.childCount) node.getChild(i)?.let { queue.add(it) }
        }
        return false
    }

    private fun find(app: String, match: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        val root = rootInActiveWindow ?: return null
        if (root.packageName?.toString() != app) return null
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited++ < 800) {
            val node = queue.removeFirst()
            if (match(node)) return node
            for (i in 0 until node.childCount) node.getChild(i)?.let { queue.add(it) }
        }
        return null
    }

    private fun click(node: AccessibilityNodeInfo?): Boolean {
        var target = node
        while (target != null && !target.isClickable) target = target.parent
        return target?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
    }

    private fun label(node: AccessibilityNodeInfo) =
        node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()

    /** Presses Send only while the text box holds exactly the confirmed message. */
    fun pressSend(app: String, body: String): Boolean {
        find(app) { it.isEditable && it.text?.toString()?.trim() == body.trim() } ?: return false
        return click(find(app) {
            label(it) in setOf("send", "send sms", "send message", "send mms", "भेजें") ||
                it.viewIdResourceName?.endsWith(":id/send") == true
        })
    }

    /** Switches the phone camera to the wanted side, if its button offers that. */
    fun cameraSide(app: String, front: Boolean): Boolean = click(find(app) {
        val name = label(it)
        name.contains("switch") && if (front) name.contains("front") else name.contains("rear") || name.contains("back")
    })

    fun shutter(app: String): Boolean = click(find(app) {
        val name = label(it)
        name in setOf("shutter", "take picture", "take photo", "capture", "shutter button", "take a photo") ||
            it.viewIdResourceName?.endsWith("shutter_button") == true
    })

    override fun onDestroy() { if (instance === this) instance = null; super.onDestroy() }
    companion object {
        @Volatile var instance: AssistantAccessibilityService? = null
            private set
    }
}
