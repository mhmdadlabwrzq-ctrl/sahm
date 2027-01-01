package com.sahm.live

import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.widget.ImageView

// سهم بخلفية شفافة تمر عليه لمعة خفيفة (داخل شكل السهم فقط)
class ShineArrow(context: Context) : ImageView(context) {
    private val paint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP) }

    init { setImageResource(R.drawable.arrow) }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val layer = canvas.saveLayer(0f, 0f, w, h, null)
        super.onDraw(canvas)
        val t = SystemClock.uptimeMillis() % 2600
        if (t < 900) {
            val x = -w + 2.5f * w * t / 900
            paint.shader = LinearGradient(x, 0f, x + w * .6f, h * .3f,
                intArrayOf(0x00FFFFFF, 0xAAFFFFFF.toInt(), 0x00FFFFFF), null, Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, w, h, paint)
        }
        canvas.restoreToCount(layer)
        postInvalidateDelayed(if (t < 900) 16L else 2600 - t)
    }
}
