package com.hussain.myquran

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.View

/**
 * الطيّة بين الصفحتين في وضع الصفحتين: ظل ناعم يغمق عند المركز من الجهتين مع خط رفيع في الوسط، بدون إطار.
 */
class SpineView(context: Context) : View(context) {

    private var bgColor = Color.parseColor("#FFF4F9F2")
    private var lineColor = Color.parseColor("#FFC9A84C")
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var shader: Shader? = null
    private var shaderWidth = -1f

    fun setColors(background: Int, line: Int) {
        bgColor = background
        lineColor = line
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        shaderWidth = -1f // إعادة بناء التدرج عند تغيّر العرض
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // الخلفية نفس لون الصفحة
        paint.style = Paint.Style.FILL
        paint.shader = null
        paint.color = bgColor
        canvas.drawRect(0f, 0f, w, h, paint)

        // تدرج الظل: يغمق عند المركز من الجهتين ويكون فيه بريق خفيف
        if (shader == null || shaderWidth != w) {
            shader = LinearGradient(
                0f, 0f, w, 0f,
                intArrayOf(
                    Color.argb(0, 60, 50, 80),
                    Color.argb(26, 60, 50, 80),
                    Color.argb(72, 60, 50, 80),
                    Color.argb(140, 255, 255, 255),
                    Color.argb(56, 60, 50, 80),
                    Color.argb(16, 60, 50, 80),
                    Color.argb(0, 60, 50, 80)
                ),
                floatArrayOf(0f, 0.3f, 0.48f, 0.5f, 0.56f, 0.8f, 1f),
                Shader.TileMode.CLAMP
            )
            shaderWidth = w
        }
        paint.shader = shader
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.shader = null

    }

    private fun dp(v: Float): Float = v * resources.displayMetrics.density
}
