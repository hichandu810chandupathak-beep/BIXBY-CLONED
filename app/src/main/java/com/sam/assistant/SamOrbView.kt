package com.sam.assistant

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Sam's own orb: three layers of liquid light that swell and ripple with the voice. */
class SamOrbView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    enum class Mode { IDLE, LISTENING, THINKING, SPEAKING }

    var mode = Mode.IDLE

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val screen = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
    private val path = Path()
    private val colors = intArrayOf(0xFFFFC857.toInt(), 0xFFFF5D8F.toInt(), 0xFF2EE6A8.toInt())
    private var target = 0f
    private var level = 0f
    private var phase = 0f
    private var lastFrame = 0L

    init { contentDescription = "Live Bixby voice orb" }

    /** Loudness from 0 (silent) to 1 (loud). */
    fun voice(value: Float) { target = value.coerceIn(0f, 1f) }

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        val seconds = if (lastFrame == 0L) 0.016f else ((now - lastFrame) / 1000f).coerceAtMost(0.05f)
        lastFrame = now
        val time = now / 1000f
        val wanted = when (mode) {
            Mode.IDLE -> 0.08f
            Mode.LISTENING -> target
            Mode.THINKING -> 0.2f + 0.1f * sin(time * 6f)
            // Speech engines give no loudness, so talking is animated as a changing rhythm.
            Mode.SPEAKING -> 0.3f + 0.45f * kotlin.math.abs(sin(time * 7.3f) * sin(time * 2.9f))
        }
        // Rise quickly and fall gently.
        level += (wanted - level) * if (wanted > level) 0.45f else 0.12f
        phase += seconds * (if (mode == Mode.THINKING) 5f else 1.3f + level * 3.5f)

        val side = min(width, height).toFloat()
        val cx = width / 2f
        val cy = height / 2f
        val base = side * (0.26f + 0.07f * level)

        paint.xfermode = null
        paint.shader = RadialGradient(cx, cy, side / 2f, intArrayOf(0x66FF9E6D, 0x222EE6A8, 0),
            floatArrayOf(0.35f, 0.7f, 1f), Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, side / 2f, paint)

        colors.forEachIndexed { index, color ->
            val turn = phase * (if (index == 1) -0.8f else 1f) + index * 2.1f
            path.reset()
            for (step in 0..POINTS) {
                val angle = (2 * PI * step / POINTS).toFloat()
                val wobble = sin(angle * 3 + turn * 1.7f) * 0.6f + sin(angle * 5 - turn) * 0.4f
                val radius = base * (1f + wobble * (0.05f + 0.22f * level))
                val x = cx + cos(angle) * radius + cos(turn) * side * 0.025f
                val y = cy + sin(angle) * radius + sin(turn) * side * 0.025f
                if (step == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            paint.shader = RadialGradient(cx + cos(turn) * base * 0.6f, cy + sin(turn) * base * 0.6f, base * 1.8f,
                color, color and 0x55FFFFFF, Shader.TileMode.CLAMP)
            paint.xfermode = screen
            canvas.drawPath(path, paint)
        }
        paint.xfermode = null
        paint.shader = RadialGradient(cx, cy, base * 0.8f, 0xCCFFFFFF.toInt(), 0x00FFFFFF, Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, base * 0.8f, paint)
        paint.shader = null
        postInvalidateOnAnimation()
    }

    private companion object { const val POINTS = 72 }
}
