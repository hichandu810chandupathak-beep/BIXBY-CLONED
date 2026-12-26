package com.sam.assistant

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class AssistantAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() { super.onServiceConnected(); instance = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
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

    override fun onDestroy() { if (instance === this) instance = null; super.onDestroy() }
    companion object {
        @Volatile var instance: AssistantAccessibilityService? = null
            private set
    }
}
