package com.garood.mini

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

// Yellow dome mascot: the eyes blink and follow your finger. Tapping it starts listening.
class MascotView(context: Context) : View(context) {
    var label = "Get started"
    private val dp = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val yellow = Color.parseColor("#12AAFC")
    private var lookX = 0f
    private var lookY = 0f
    private var open = 1f

    private val blink = object : Runnable {
        override fun run() {
            open = if (open == 1f) 0.08f else 1f
            invalidate()
            postDelayed(this, if (open == 1f) 3000L else 140L)
        }
    }

    init { isClickable = true; contentDescription = "Get started" }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); postDelayed(blink, 2000) }
    override fun onDetachedFromWindow() { removeCallbacks(blink); super.onDetachedFromWindow() }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val a = atan2(event.y - 140 * dp, event.x - width / 2f)
        lookX = cos(a) * 15 * dp
        lookY = sin(a) * 15 * dp
        invalidate()
        return super.onTouchEvent(event)
    }

    private fun shape(c: Canvas, r: RectF, vararg radii: Float) =
        c.drawPath(Path().apply { addRoundRect(r, radii, Path.Direction.CW) }, paint)

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val mid = w / 2
        paint.style = Paint.Style.FILL
        paint.color = yellow
        val big = 56 * dp
        val small = 12 * dp
        shape(c, RectF(w * .09f, 8 * dp, w * .09f + 80 * dp, 88 * dp), big, big, small, small, big, big, small, small)
        shape(c, RectF(w * .91f - 80 * dp, 8 * dp, w * .91f, 88 * dp), small, small, big, big, small, small, big, big)
        val top = 90 * dp
        val end = 28 * dp
        shape(c, RectF(0f, 38 * dp, w, height.toFloat()), mid, top, mid, top, end, end, end, end)

        for (x in floatArrayOf(mid - 45 * dp, mid + 45 * dp)) {
            paint.color = Color.WHITE
            c.drawOval(x - 42 * dp, (130 - 42 * open) * dp, x + 42 * dp, (130 + 42 * open) * dp, paint)
            paint.color = Color.BLACK
            if (open == 1f) c.drawCircle(x + lookX, 130 * dp + lookY, 19 * dp, paint)
        }

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 6 * dp
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = Color.BLACK
        c.drawPath(Path().apply {
            moveTo(mid - 24 * dp, 186 * dp)
            quadTo(mid - 12 * dp, 204 * dp, mid, 186 * dp)
            quadTo(mid + 12 * dp, 204 * dp, mid + 24 * dp, 186 * dp)
        }, paint)

        paint.style = Paint.Style.FILL
        c.drawRoundRect(24 * dp, 226 * dp, w - 24 * dp, 280 * dp, 30 * dp, 30 * dp, paint)
        paint.color = Color.WHITE
        paint.textSize = 18 * dp
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = Typeface.create("sans-serif", Typeface.BOLD)
        c.drawText(label, mid, 259 * dp, paint)
    }
}
