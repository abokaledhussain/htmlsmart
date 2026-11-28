package com.hussain.myquran

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable

/**
 * خلفية الصفحة في وضع الصفحتين: لون الورق مع حافة خارجية فيها أوراق مكدّسة.
 * outerRight: true للصفحة اليمنى فتكون الحافة على يمينها، وfalse لليسرى فتكون على يسارها.
 * edgePx: عرض الحافة بالبكسل، وتقع داخل هامش الصفحة الخارجي.
 */
class PageEdgeDrawable(
    private val paperColor: Int,
    private val outerRight: Boolean,
    private val edgePx: Int
) : Drawable() {

    private val paint = Paint()
    private val stripes = intArrayOf(
        0xFFE6DDC9.toInt(), 0xFFD2C6AA.toInt(), 0xFFE6DDC9.toInt(), 0xFFCDBF9F.toInt(),
        0xFFE6DDC9.toInt(), 0xFFC6B794.toInt(), 0xFFE0D6BE.toInt(), 0xFFBFB08C.toInt()
    )

    override fun draw(canvas: Canvas) {
        val b = bounds
        paint.style = Paint.Style.FILL
        paint.color = paperColor
        canvas.drawRect(b, paint)
        if (edgePx <= 0 || b.width() <= edgePx) return
        val stripeW = edgePx.toFloat() / stripes.size
        for (k in stripes.indices) {
            paint.color = stripes[k]
            val x0 = if (outerRight) b.right - edgePx + k * stripeW else b.left + k * stripeW
            canvas.drawRect(x0, b.top.toFloat(), x0 + stripeW, b.bottom.toFloat(), paint)
        }
    }

    override fun setAlpha(alpha: Int) {}

    override fun setColorFilter(colorFilter: ColorFilter?) {}

    override fun getOpacity(): Int = PixelFormat.OPAQUE
}
