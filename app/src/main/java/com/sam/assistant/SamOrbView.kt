package com.sam.assistant

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Sam's own look: a halo of sound bars around a dark core with a live wave. */
class SamOrbView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val colors = intArrayOf(Color.parseColor("#2DD4BF"), Color.parseColor("#FBBF24"), Color.parseColor("#FB7185"))
    private var phase = 0f
    private val animator = ValueAnimator.ofFloat(0f, (2 * PI).toFloat()).apply {
        duration = 2400L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { phase = it.animatedValue as Float; invalidate() }
    }

    init { contentDescription = "Animated Sam voice halo" }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); animator.start() }
    override fun onDetachedFromWindow() { animator.cancel(); super.onDetachedFromWindow() }

    override fun onDraw(canvas: Canvas) {
        val side = min(width, height).toFloat()
        val cx = width / 2f
        val cy = height / 2f
        paint.style = Paint.Style.FILL
        paint.color = Color.parseColor("#102027")
        canvas.drawCircle(cx, cy, side * 0.27f, paint)

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = side * 0.022f
        for (i in 0 until BARS) {
            val angle = (2 * PI * i / BARS).toFloat()
            val level = 0.5f + 0.5f * sin(phase * 2 + i * 0.7f) * cos(phase + i * 0.23f)
            val inner = side * 0.32f
            val outer = inner + side * (0.03f + 0.13f * level)
            paint.color = colors[(i * colors.size / BARS) % colors.size]
            canvas.drawLine(cx + cos(angle) * inner, cy + sin(angle) * inner,
                cx + cos(angle) * outer, cy + sin(angle) * outer, paint)
        }

        paint.color = colors[0]
        paint.strokeWidth = side * 0.035f
        for (i in -3..3) {
            val half = side * (0.02f + 0.09f * (1 - kotlin.math.abs(i) / 4f) * (0.6f + 0.4f * sin(phase * 3 + i)))
            val x = cx + i * side * 0.055f
            canvas.drawLine(x, cy - half, x, cy + half, paint)
        }
    }

    private companion object { const val BARS = 36 }
}
