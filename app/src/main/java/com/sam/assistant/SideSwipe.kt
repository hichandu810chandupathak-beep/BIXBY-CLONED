package com.sam.assistant

import android.content.Context
import android.graphics.Rect
import android.view.MotionEvent
import android.view.View

/** Notices a clear sideways swipe, without taking over taps or up and down scrolling. */
class SideSwipe(context: Context) {
    private val needed = 72 * context.resources.displayMetrics.density
    private var x = 0f
    private var y = 0f
    private var watching = false

    /** True once, when the finger has moved far enough to the left or right. */
    fun detect(event: MotionEvent, except: List<View>, toLeft: Boolean): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                x = event.rawX
                y = event.rawY
                val box = Rect()
                watching = except.none { it.getGlobalVisibleRect(box) && box.contains(event.x.toInt(), event.y.toInt()) }
            }
            MotionEvent.ACTION_POINTER_DOWN -> watching = false
            MotionEvent.ACTION_MOVE -> if (watching) {
                val across = event.rawX - x
                val down = kotlin.math.abs(event.rawY - y)
                if (down > needed / 2 && down > kotlin.math.abs(across)) watching = false
                else if ((if (toLeft) -across else across) > needed && kotlin.math.abs(across) > down * 2) {
                    watching = false
                    return true
                }
            }
        }
        return false
    }

    /** Lets whatever was touched know that this was not a tap. */
    fun cancel(event: MotionEvent, send: (MotionEvent) -> Unit) {
        val copy = MotionEvent.obtain(event)
        copy.action = MotionEvent.ACTION_CANCEL
        send(copy)
        copy.recycle()
    }
}
