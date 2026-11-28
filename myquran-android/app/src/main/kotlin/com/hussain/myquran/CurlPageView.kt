package com.hussain.myquran

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.util.LruCache
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * تقليب الورقة في الوضع العرضي للمصحف، منقول من PageCurlView في تطبيق مكتبة أكسفورد.
 * الصفحات تأتي من pageProvider كصور جاهزة، والتقليب بالسحب أو بالنقر على الأطراف.
 * rtl = true: القراءة من اليمين، فالتقدم بسحب الإصبع نحو اليمين، والنقر على الطرف الأيسر.
 */
class CurlPageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0
) : View(context, attrs, defStyle) {

    /** يُستدعى بعد اكتمال تقليب، ومعه فهرس الصفحة الجديدة من 0 */
    var onPageChanged: ((Int) -> Unit)? = null

    /** يعطي صورة الصفحة للفهرس المطلوب من 0 */
    var pageProvider: ((Int) -> Bitmap?)? = null

    /** نقرة في الوسط (ليست في الأطراف)، وتُستعمل لإظهار الشريط العلوي وإخفائه */
    var onCenterTap: ((Float, Float) -> Unit)? = null

    /** ضغطة مطوّلة في نقطة (بإحداثيات الطبقة) */
    var onLongPressAt: ((Float, Float) -> Unit)? = null

    private var longFired = false
    private val longPressRunnable = Runnable {
        if (drag == null && !busy) {
            longFired = true
            onLongPressAt?.invoke(downX, downY)
        }
    }

    var pageCount = 0
    var currentPage = 0
        private set

    var flipDurationMs = 600L
    var rtl = true

    private val density = resources.displayMetrics.density
    private val touchSlop = 10f * density
    private val fastSwipe = 40f * density

    private val cache = LruCache<Int, Bitmap>(4)
    private val bgPaint = Paint().apply { color = Color.WHITE }
    private val whitePaint = Paint().apply { color = Color.WHITE }
    private val pagePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private var drawing = false
    private var busy = false
    private var topBmp: Bitmap? = null
    private var underBmp: Bitmap? = null
    private var curT = 0f
    private var curLift: Float? = null
    private var animator: ValueAnimator? = null

    private class Drag(val fwd: Boolean, val right: Boolean, val target: Int, var t: Float) {
        var lift: Float? = null
    }
    private var drag: Drag? = null
    private var downX = 0f
    private var downY = 0f
    private var downTime = 0L

    /** لون الورق خلف الصفحة، ويتبع الثيم المختار */
    fun setPaper(color: Int) {
        bgPaint.color = color
        invalidate()
    }

    /** يفرغ الصور المخزنة، عند تغيّر الخط أو الثيم أو التلوين */
    fun clearCache() {
        cache.evictAll()
        invalidate()
    }

    /** ينتقل إلى صفحة مباشرة بدون تقليب ولا إشعار */
    fun jumpTo(index: Int) {
        animator?.cancel()
        animator = null
        drawing = false
        busy = false
        drag = null
        currentPage = index.coerceIn(0, max(0, pageCount - 1))
        invalidate()
    }

    /** ينتقل إلى صفحة مجاورة بتقليب، وغير المجاورة بقفزة مباشرة */
    fun goPage(target: Int) {
        if (pageCount == 0 || busy) return
        val t = target.coerceIn(0, pageCount - 1)
        if (t == currentPage) return
        if (abs(t - currentPage) == 1) {
            animateFlip(t)
        } else {
            jumpTo(t)
            onPageChanged?.invoke(currentPage)
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        cache.evictAll()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        animator?.cancel()
        animator = null
    }

    private fun pageBitmap(index: Int): Bitmap? {
        if (index < 0 || index >= pageCount) return null
        cache.get(index)?.let { return it }
        val bmp = pageProvider?.invoke(index) ?: return null
        cache.put(index, bmp)
        return bmp
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)
        if (width == 0 || height == 0) return
        if (drawing) {
            drawCurlCore(canvas, width.toFloat(), height.toFloat(), topBmp, underBmp, curT, curLift)
        } else {
            pageBitmap(currentPage)?.let { canvas.drawBitmap(it, 0f, 0f, pagePaint) }
        }
    }

    // ===================== الرسم: منقول من drawCurlCore في أكسفورد =====================

    private fun drawCurlCore(c: Canvas, w: Float, h: Float, top: Bitmap?, under: Bitmap?, t: Float, lift: Float?) {
        val full = RectF(0f, 0f, w, h)
        c.drawRect(full, whitePaint)
        under?.let { c.drawBitmap(it, null, full, pagePaint) }
        if (t <= 0f) {
            top?.let { c.drawBitmap(it, null, full, pagePaint) }
            return
        }
        if (t >= 1f) return

        val cx = max(1f, 2f * w * t)
        val factor = if (lift == null) 1f else 0.7f
        val cy = h - max(0f, min(0.6f * h, min(0.5f * h, cx * 0.9f) * factor + (lift ?: 0f)))
        val mx = cx / 2f
        val my = (h + cy) / 2f
        var dx = cx
        var dy = cy - h
        val len = hypot(dx, dy)
        dx /= len
        dy /= len
        val px = -dy
        val py = dx
        val big = 3f * w + h

        fun half(s: Float): Path = Path().apply {
            moveTo(mx - px * big, my - py * big)
            lineTo(mx + px * big, my + py * big)
            lineTo(mx + px * big + s * dx * big, my + py * big + s * dy * big)
            lineTo(mx - px * big + s * dx * big, my - py * big + s * dy * big)
            close()
        }

        // 1) ظل الورقة المنحنية على الصفحة التي تحتها
        c.save()
        c.clipPath(half(-1f))
        c.drawRect(full, Paint().apply {
            shader = LinearGradient(mx, my, mx - dx * 55f, my - dy * 55f, 0x61000000, 0x00000000, Shader.TileMode.CLAMP)
        })
        c.restore()

        // 2) الجزء الباقي من الصفحة العلوية
        c.save()
        c.clipPath(half(1f))
        top?.let { c.drawBitmap(it, null, full, pagePaint) }
        c.restore()

        // 3) الجزء المطوي: ظهر الورقة مع انعكاسه
        c.save()
        c.clipPath(half(-1f))
        val dm = dx * mx + dy * my
        c.concat(Matrix().apply {
            setValues(floatArrayOf(
                1 - 2 * dx * dx, -2 * dx * dy, 2 * dx * dm,
                -2 * dx * dy, 1 - 2 * dy * dy, 2 * dy * dm,
                0f, 0f, 1f
            ))
        })
        c.drawRect(full, Paint().apply { color = 0xFFF4F1EA.toInt() })
        top?.let { c.drawBitmap(it, null, full, Paint(pagePaint).apply { alpha = 56 }) }
        c.drawRect(-w, -h, 2 * w, 2 * h, Paint().apply {
            shader = LinearGradient(
                mx, my, mx - dx * 90f, my - dy * 90f,
                intArrayOf(0x6B000000, 0x14000000, 0x47FFFFFF),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
        })
        c.restore()
    }

    // ===================== اللمس والتقليب =====================

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (pageCount == 0) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (busy) return true
                downX = e.x
                downY = e.y
                downTime = e.eventTime
                drag = null
                longFired = false
                removeCallbacks(longPressRunnable)
                postDelayed(longPressRunnable, ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_MOVE -> {
                if (busy) return true
                val dx = e.x - downX
                val dy = e.y - downY
                if (abs(dx) > touchSlop || abs(dy) > touchSlop) removeCallbacks(longPressRunnable)
                if (drag == null) {
                    if (abs(dx) < touchSlop || abs(dx) < abs(dy)) return true
                    // التقليب يبدأ من الأطراف فقط (30% من كل جهة)، والسحب من الوسط لا يقلّب
                    val startRatio = downX / width
                    if (startRatio > 0.3f && startRatio < 0.7f) return true
                    val right = dx > 0
                    val fwd = if (rtl) right else !right
                    if (if (fwd) currentPage >= pageCount - 1 else currentPage <= 0) return true
                    val target = if (fwd) currentPage + 1 else currentPage - 1
                    val d = Drag(fwd, right, target, if (fwd) 0f else 1f)
                    d.lift = 0f
                    drag = d
                    val cur = pageBitmap(currentPage)
                    val other = pageBitmap(target)
                    topBmp = if (fwd) cur else other
                    underBmp = if (fwd) other else cur
                    drawing = true
                }
                val d = drag ?: return true
                val span = max(if (d.right) width - downX else downX, width * 0.5f)
                val u = ((if (d.right) e.x - downX else downX - e.x) / span).coerceIn(0f, 1f)
                d.t = if (d.fwd) u else 1f - u
                d.lift = downY - e.y
                curT = d.t
                curLift = d.lift
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longPressRunnable)
                if (busy) return true
                val d = drag
                if (d != null) {
                    drag = null
                    val fast = e.eventTime - downTime < 350 && abs(e.x - downX) > fastSwipe
                    val commit = fast || (if (d.fwd) d.t > 0.5f else d.t < 0.5f)
                    val to = if (commit) (if (d.fwd) 1f else 0f) else (if (d.fwd) 0f else 1f)
                    settle(d, to, commit)
                } else if (e.actionMasked == MotionEvent.ACTION_UP && !longFired &&
                    abs(e.x - downX) < touchSlop && abs(e.y - downY) < touchSlop
                ) {
                    handleTap(e.x, e.y)
                }
            }
        }
        return true
    }

    /** النقر على 30% من الطرف يقلّب الصفحة، والباقي لا يفعل شيئاً */
    private fun handleTap(x: Float, y: Float) {
        val xr = x / width
        val nextZone = if (rtl) xr < 0.3f else xr > 0.7f
        val prevZone = if (rtl) xr > 0.7f else xr < 0.3f
        when {
            nextZone -> goPage(currentPage + 1)
            prevZone -> goPage(currentPage - 1)
            else -> onCenterTap?.invoke(x, y)
        }
    }

    /** تقليب بالنقر إلى صفحة مجاورة */
    private fun animateFlip(target: Int) {
        val fwd = target > currentPage
        val cur = pageBitmap(currentPage)
        val other = pageBitmap(target) ?: return
        topBmp = if (fwd) cur else other
        underBmp = if (fwd) other else cur
        val d = Drag(fwd, fwd, target, if (fwd) 0f else 1f)
        d.lift = null
        settle(d, if (fwd) 1f else 0f, true)
    }

    /** يكمل الحركة من موضعها الحالي إلى الهدف بمنحنى ناعم */
    private fun settle(d: Drag, to: Float, commit: Boolean) {
        busy = true
        drawing = true
        val from = d.t
        val startLift = d.lift
        val duration = max(100L, (flipDurationMs * abs(to - from)).toLong())
        animator?.cancel()
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            this.duration = duration
            addUpdateListener { a ->
                val k = a.animatedValue as Float
                val ease = k * k * (3 - 2 * k)
                curT = from + (to - from) * ease
                curLift = startLift?.let { it * (1 - ease) }
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    finishFlip(d, commit)
                }
            })
            start()
        }
    }

    private fun finishFlip(d: Drag, commit: Boolean) {
        drawing = false
        busy = false
        topBmp = null
        underBmp = null
        animator = null
        if (commit) {
            currentPage = d.target
            onPageChanged?.invoke(currentPage)
            pageBitmap(currentPage + 1)
            pageBitmap(currentPage - 1)
        }
        invalidate()
    }
}
