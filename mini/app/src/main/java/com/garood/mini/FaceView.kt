package com.garood.mini

import android.content.Context
import android.graphics.*
import android.view.View

// The small head with ears in the header. While flying (radius >= 0) it is a rounded blob.
class FaceView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    var radius = -1f
        set(value) { field = value; invalidate() }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        paint.color = Color.parseColor("#12AAFC")
        if (radius >= 0) c.drawRoundRect(0f, 0f, w, h, radius, radius, paint)
        else c.drawPath(Path().apply {
            moveTo(w * .05f, h); lineTo(w * .05f, h * .09f); lineTo(w * .3f, h * .39f)
            lineTo(w * .7f, h * .39f); lineTo(w * .95f, h * .09f); lineTo(w * .95f, h); close()
        }, paint)
        val y = if (radius >= 0) h * .5f else h * .7f
        for (x in floatArrayOf(w * .35f, w * .65f)) {
            paint.color = Color.WHITE
            c.drawCircle(x, y, w * .12f, paint)
            paint.color = Color.BLACK
            c.drawCircle(x, y, w * .055f, paint)
        }
    }
}
