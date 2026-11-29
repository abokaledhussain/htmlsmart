package com.hussain.myquran

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.View
import java.util.IdentityHashMap
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * عرض صفحة مصحف على Canvas باستخدام خطوط QCF4 الأصلية.
 * - كل رمز يُرسم بخطه (خط الصفحة، أو خط الترويسة QBSML)، والأسطر كما في المصحف.
 * - حجم الخط هو حجم الإعدادات، ويُصغَّر الجميع معًا إن لم يتسع أطول سطر.
 * - ألوان التجويد على مستوى الكلمة (الرمز الواحد لا يُقسَّم).
 * - الضغط على كلمة أو علامة آية يُبلغ الشاشة برقم الآية (onAyahTap).
 */
class QuranPageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private class Hit(val surah: Int, val ayah: Int, val rect: RectF)

    private val appContext = context.applicationContext

    private var quranPage: QuranPage? = null
    private val lines: List<QuranLine> get() = quranPage?.lines ?: emptyList()

    private var baseColor = Color.parseColor("#1B1B1B")
    private val hits = mutableListOf<Hit>()

    /** أول كلمة في كل آية تبدأ ربعًا أو حزبًا في هذه الصفحة: القيمة رقم الحزب * 10 + موضع الربع (انظر QuranMarks) */
    private val markerTokens = IdentityHashMap<Tok, Int>()
    private val markerFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = MARK_GOLD }
    private val markerEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = MARK_GOLD_DARK; strokeWidth = 0.8f
    }
    private val markerLabel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = MARK_LABEL; typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER
    }

    /** الآية المظللة (تُحدَّد من الشاشة الرئيسية لتبقى واحدة عبر كل الصفحات) */
    private var activeSurah = -1
    private var activeAyah = -1

    /** الآية الجاري تلاوتها (تُلوَّن بالأحمر) */
    private var playingSurah = -1
    private var playingAyah = -1

    /** يُستدعى عند الضغط على كلمة أو علامة آية: (رقم السورة، رقم الآية) */
    var onAyahTap: ((Int, Int) -> Unit)? = null

    /** يُستدعى عند الضغط المطوّل على آية: (رقم السورة، رقم الآية) */
    var onAyahLongPress: ((Int, Int) -> Unit)? = null

    /** يُستدعى عند كل ضغطة قصيرة على الصفحة، سواء على آية أو مكان فارغ (لإظهار الشريط وإخفائه) */
    var onPageTap: (() -> Unit)? = null

    /** الآية التي بدأ عليها الضغط، وهل تحقق الضغط المطوّل */
    private var pressedHit: Hit? = null
    private var longPressFired = false
    private val longPressRunnable = Runnable {
        val h = pressedHit ?: return@Runnable
        longPressFired = true
        onAyahLongPress?.invoke(h.surah, h.ayah)
    }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = baseColor
        textAlign = Paint.Align.LEFT
    }
    private val activePaint = Paint().apply { color = Color.parseColor("#E2EFDF") }

    private val pad = dp(8f)

    /** وضع التجويد: 0 إيقاف، 1 أخضر وأزرق فقط، 2 كامل */
    var tajweedMode: Int = 1
        set(value) {
            field = value
            invalidate()
        }

    /** الأسطر المعروضة بعد اللف عند الأحجام الأكبر من الملء */
    private var rows: List<QuranLine> = emptyList()
    private var cacheKey: String? = null

    /** حجم الصفحة الذي يملأ أطول سطر عرض الشاشة بالضبط (بالبكسل) */
    private var fitPx = 0f

    /** نسبة تصغير خاصة بسطر واحد حتى يتسع دون نزول كلمة */
    private val rowScale = java.util.IdentityHashMap<QuranLine, Float>()

    /** نسبة الحجم من حجم الملء (من FontScale.scaleFor) */
    var sizeScale: Float = 1f
        set(value) {
            field = value
            requestLayout()
            invalidate()
        }

    /** الحجم الفعلي للخط */
    private fun fontSize(): Float = fitPx * sizeScale

    /** عرض صفحة */
    fun setQuranPage(page: QuranPage) {
        quranPage = page
        markerTokens.clear()
        val seenAyahs = HashSet<Int>()
        for (line in page.lines) for (t in line.tokens) {
            if (t !is Tok.W) continue
            val key = t.surah * 1000 + t.ayah
            if (!seenAyahs.add(key)) continue
            QuranMarks.byKey[key]?.let { markerTokens[t] = it }
        }
        cacheKey = null
        requestLayout()
        invalidate()
    }

    /** تحديد الآية المظللة (surah = -1 لإلغاء التظليل) */
    fun setActive(surah: Int, ayah: Int) {
        activeSurah = surah
        activeAyah = ayah
        invalidate()
    }

    /** ألوان الثيم: لون النص الأساسي ولون تظليل الآية */
    fun setColors(ink: Int, highlight: Int) {
        baseColor = ink
        textPaint.color = ink
        activePaint.color = highlight
        invalidate()
    }

    /** تحديد الآية الجارية تلاوتها (-1 لإلغائها) */
    fun setPlaying(surah: Int, ayah: Int) {
        playingSurah = surah
        playingAyah = ayah
        invalidate()
    }

    /** رقم هذه الصفحة في المصحف */
    val pageNumber: Int get() = quranPage?.number ?: 0

    /** رقم سورة الصفحة الحالية */
    val surahNumber: Int get() = quranPage?.surah?.number ?: -1

    private fun dp(v: Float): Float = v * resources.displayMetrics.density

    /** ارتفاع السطر: يكفي لرموز QCF الطويلة */
    private fun lineHeight(): Float = fontSize() * 1.5f

    /** فراغ يُضاف فوق سطر الترويسة أو البسملة ليفصله عن الآية السابقة */
    private fun headerGap(): Float = lineHeight() * HEADER_GAP_RATIO

    /** موضع أعلى السطر ri: الشبكة العادية مع فراغ قبل كل سطر فيه ترويسة أو بسملة */
    private fun rowTop(ri: Int): Float {
        var gaps = 0
        for (k in 0..ri) if (rows[k].tokens.any { it is Tok.H }) gaps++
        return dp(6f) + ri * lineHeight() + gaps * headerGap()
    }

    /** ملف الخط: ترويسة السورة من QBSML، والباقي من خط الصفحة */
    private fun typefaceOf(name: String): Typeface {
        typeCache[name]?.let { return it }
        val file = if (name.contains("QBSML")) "fonts/$name.ttf" else "fonts/${name}_W.ttf"
        val face = try {
            Typeface.createFromAsset(appContext.assets, file)
        } catch (e: Exception) {
            Typeface.DEFAULT
        }
        typeCache[name] = face
        return face
    }

    companion object {
        /** لون الآية الجارية تلاوتها */
        private val PLAYING_COLOR = Color.parseColor("#C62828")
        /** لون الكلمات المطابقة لنتيجة البحث: نص أحمر بدون تظليل */
        private val SEARCH_RED = Color.parseColor("#D32F2F")

        /** ألوان علامات الحزب والربع (ذهبي كما في المصحف) */
        private val MARK_GOLD = Color.parseColor("#C9A24A")
        private val MARK_GOLD_DARK = Color.parseColor("#8A6A22")
        private val MARK_LABEL = Color.parseColor("#8A6A22")

        /** عرض الهامش المحجوز يمين السطر للتسمية، وأبعاد النجوم والمسافات والخط بالدِّيب */
        private const val MARK_GUTTER_DP = 30f
        private const val HIZB_RADIUS_DP = 7f
        private const val QUARTER_RADIUS_DP = 5f
        private const val MARK_SPACING_DP = 3f
        private const val LABEL_TEXT_DP = 8f
        private const val LABEL_LINE_DP = 9f

        /** نسبة نصف القطر الداخلي إلى الخارجي للنجمة الثمانية (كما في الشكل المعتمد) */
        private const val STAR_INNER_RATIO = 0.63f

        /** أقصى مسافة إضافية بين كلمتين في السطر الملفوف، بوحدة em */
        private const val SPREAD_CAP_EM = 0.12f

        /** أقصى تجاوز للعرض يُعالَج بتصغير السطر بدل نزول كلمة (5٪) */
        private const val FIT_TOLERANCE = 0.05f

        /** الفراغ قبل سطر الترويسة/البسملة، بوحدة ارتفاع السطر */
        private const val HEADER_GAP_RATIO = 0.35f

        /** ذاكرة خطوط مشتركة بين كل الصفحات، تحتفظ بأحدث 8 خطوط فقط لتوفير الذاكرة */
        private val typeCache = object : LinkedHashMap<String, Typeface>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Typeface>?): Boolean = size > 8
        }
    }

    private fun setFont(name: String, size: Float) {
        textPaint.typeface = typefaceOf(name)
        textPaint.textSize = size
    }

    private fun tokenWidth(t: Tok, size: Float): Float {
        val glyphW = when (t) {
            is Tok.W -> { setFont(t.font, size); textPaint.measureText(t.glyph) }
            is Tok.E -> { setFont(t.font, size); textPaint.measureText(t.glyph) }
            is Tok.H -> { setFont(t.font, size); textPaint.measureText(t.glyph) }
        }
        // الكلمة التي تبدأ ربعًا أو حزبًا تحمل فراغ نجمتها قبلها داخل السطر
        val mark = markerTokens[t] ?: return glyphW
        return glyphW + markerGap(mark)
    }

    private fun lineWidth(line: QuranLine, size: Float): Float =
        line.tokens.sumOf { tokenWidth(it, size).toDouble() }.toFloat()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        computeRows(w.toFloat())
        val h = (if (rows.isEmpty()) dp(6f) else rowTop(rows.size - 1) + lineHeight()).toInt() + 1
        setMeasuredDimension(w, h)
    }

    /** يحسب حجم الملء من أطول سطر، ثم يلفّ الكلمات التي تتجاوز العرض عند الحجم الحالي */
    private fun computeRows(w: Float) {
        val key = "${System.identityHashCode(quranPage)}|$w|$sizeScale"
        if (key == cacheKey) return
        fitPx = 0f
        val out = ArrayList<QuranLine>()
        if (w > 0f && lines.isNotEmpty()) {
            val avail = w - 2 * pad - markerGutter()
            var maxW = 0f
            for (line in lines) maxW = max(maxW, lineWidth(line, 100f))
            if (maxW > 0f) fitPx = avail * 100f / maxW
            val size = fontSize()
            rowScale.clear()
            for (line in lines) {
                val widths = line.tokens.map { tokenWidth(it, size) }
                val natural = widths.sum()
                if (natural <= avail) {
                    out.add(line)
                    continue
                }
                // الترويسة والبسملة رمز واحد لا يُلفّ، فنصغّر السطر كله ليبقى داخل الشاشة
                val hasHeader = line.tokens.any { it is Tok.H }
                // إذا تجاوز السطر العرض بقليل، نصغّره بنسبة بسيطة بدل نزول كلمة وحدها
                if (hasHeader || natural <= avail * (1f + FIT_TOLERANCE)) {
                    val fitted = QuranLine(line.tokens, wrapped = true)
                    rowScale[fitted] = avail / natural
                    out.add(fitted)
                    continue
                }
                // لفّ طبيعي: الكلمة التي لا تتسع تنزل إلى السطر التالي، والمسافات تبقى كما هي
                var cur = ArrayList<Tok>()
                var curW = 0f
                for (i in line.tokens.indices) {
                    val t = line.tokens[i]
                    val tw = widths[i]
                    if (t is Tok.E && curW + tw > avail && cur.isNotEmpty() && cur.last() is Tok.W) {
                        // نهاية الآية تنزل مع كلمتها
                        val word = cur.removeAt(cur.size - 1)
                        out.add(QuranLine(cur, wrapped = true))
                        cur = arrayListOf(word)
                        curW = tokenWidth(word, size)
                    } else if (t !is Tok.E && cur.isNotEmpty() && curW + tw > avail) {
                        out.add(QuranLine(cur, wrapped = true))
                        cur = ArrayList()
                        curW = 0f
                    }
                    cur.add(t)
                    curW += tw
                }
                if (cur.isNotEmpty()) out.add(QuranLine(cur, wrapped = true))
            }
        }
        rows = out
        cacheKey = key
    }

    /**
     * موضع أعلى السطر الذي فيه الكلمة المطابقة لبحث الكلمات من الآية المحددة (أو أول سطر فيها إن لم توجد)،
     * بالبكسل داخل هذه الصفحة. يعيد -1 إن لم تكن الصفحة مرسومة بعد أو لا تحتوي الآية.
     */
    fun matchLineTop(surah: Int, ayah: Int, occurrence: Int): Int {
        if (width <= 0 || quranPage == null) return -1
        computeRows(width.toFloat())
        var firstLine = -1
        var seen = 0
        for ((ri, line) in rows.withIndex()) {
            val y = rowTop(ri).toInt()
            val inAyah = line.tokens.filter { it.surahNo() == surah && it.ayahNo() == ayah }
            if (inAyah.isEmpty()) continue
            if (firstLine < 0) firstLine = y
            if (Search.wordQuery == null) continue
            val hits = inAyah.count { it is Tok.W && Search.wordHit(it.text) }
            // الظهور المطلوب يقع في هذا السطر إن كان ترتيبه بين ظهورات السطر
            if (occurrence >= seen && occurrence < seen + hits) return y
            seen += hits
        }
        return firstLine
    }

    /** هل الرمز من الآية الجارية تلاوتها */
    private fun isPlayingTok(t: Tok): Boolean =
        playingAyah > 0 && t.ayahNo() == playingAyah && t.surahNo() == playingSurah

    /** لون الكلمة حسب وضع التجويد: الوضع 1 يُظهر الغنة والقلقلة فقط */
    private fun wordColor(t: Tok.W): Int {
        if (tajweedMode == 0) return baseColor
        val span = t.spans.firstOrNull { sp ->
            tajweedMode == 2 || sp.color == Tajweed.GHUNNA || sp.color == Tajweed.QALQALA
        }
        return span?.color ?: baseColor
    }

    /** عرض الهامش الأيمن المحجوز لعلامات الحزب والربع (بالبكسل) */
    private fun markerGutter(): Float = dp(MARK_GUTTER_DP)

    /** نجمة ثمانية (كما في المصحف): رؤوسها الخارجية عند الزوايا الزوجية، والداخلية عند الفردية */
    private fun starPath(cx: Float, cy: Float, r: Float): Path {
        val p = Path()
        val inner = r * STAR_INNER_RATIO
        for (k in 0 until 16) {
            val rad = if (k % 2 == 0) r else inner
            val ang = Math.toRadians(k * 22.5)
            val x = cx + rad * cos(ang).toFloat()
            val y = cy + rad * sin(ang).toFloat()
            if (k == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        p.close()
        return p
    }

    /** الفراغ الذي تحتله النجمة قبل الكلمة: قطرها مع مسافة من كل جهة. النجمة الكبيرة للحزب فقط */
    private fun markerGap(mark: Int): Float =
        dp(if (markKind(mark) == 1) HIZB_RADIUS_DP else QUARTER_RADIUS_DP) * 2f + dp(MARK_SPACING_DP) * 2f

    /** نوع العلامة: 1 بداية الحزب، 2 ربع، 3 نصف، 4 ثلاثة أرباع */
    private fun markKind(mark: Int): Int = mark % 10

    /** رسم النجمة في وسط الفراغ المعطى، بدون رقم داخلها */
    private fun drawMarker(canvas: Canvas, cx: Float, cy: Float, mark: Int) {
        val r = dp(if (markKind(mark) == 1) HIZB_RADIUS_DP else QUARTER_RADIUS_DP)
        canvas.drawPath(starPath(cx, cy, r), markerFill)
        canvas.drawPath(starPath(cx, cy, r), markerEdge)
    }

    /** التسمية في الهامش الأيمن، كل كلمة في سطر تحت الأخرى، والرقم في آخرها (مثل: نصف / الحزب / ٣٨) */
    private fun drawMarkerLabel(canvas: Canvas, cx: Float, cy: Float, mark: Int) {
        val words = when (markKind(mark)) {
            1 -> listOf("الحزب")
            2 -> listOf("ربع", "الحزب")
            3 -> listOf("نصف", "الحزب")
            else -> listOf("ثلاثة", "أرباع", "الحزب")
        }
        val lines = words + QuranData.arabicDigits(mark / 10)
        markerLabel.textSize = dp(LABEL_TEXT_DP)
        val fm = markerLabel.fontMetrics
        val mid = cy - (fm.ascent + fm.descent) / 2f
        val step = dp(LABEL_LINE_DP)
        lines.forEachIndexed { i, s ->
            canvas.drawText(s, cx, mid + (i - (lines.size - 1) / 2f) * step, markerLabel)
        }
    }

    private fun drawLine(canvas: Canvas, line: QuranLine, top: Float, w: Float) {
        val size = fontSize() * (rowScale[line] ?: 1f)
        val lh = lineHeight()
        val toks = line.tokens
        val n = toks.size
        val widths = FloatArray(n) { tokenWidth(toks[it], size) }
        val natural = widths.sum()
        // الكتابة تتسع في المساحة قبل الهامش المحجوز لعلامات الحزب
        val cw = w - markerGutter()
        // السطر الملفوف عند التكبير: توزيع المساحة الباقية على المسافات بين الكلمات،
        // بشرط ألا تتجاوز كل مسافة 0.12em، وإلا يبقى السطر متمركزًا كما في المصحف
        val avail = cw - 2 * pad
        val extra = if (line.wrapped && n > 1) (avail - natural) / (n - 1) else -1f
        val spread = extra > 0f && extra <= SPREAD_CAP_EM * size
        val rects = Array(n) { RectF() }
        var x = if (spread) cw - pad else (cw + natural) / 2f
        for (i in 0 until n) {
            val left = x - widths[i]
            rects[i].set(left, top, x, top + lh)
            x = left - (if (spread) extra else 0f)
        }

        // تظليل الآية كاملة إذا كانت مختارة
        if (activeAyah > 0) {
            var l = Float.MAX_VALUE
            var r = -Float.MAX_VALUE
            var any = false
            toks.forEachIndexed { i, t ->
                val ayah = when (t) {
                    is Tok.W -> t.ayah
                    is Tok.E -> t.ayah
                    is Tok.H -> 0
                }
                if (ayah == activeAyah && t.surahNo() == activeSurah) {
                    l = minOf(l, rects[i].left)
                    r = max(r, rects[i].right)
                    any = true
                }
            }
            if (any) canvas.drawRect(l, top, r, top + lh, activePaint)
        }

        // تسجيل مناطق الضغط
        toks.forEachIndexed { i, t ->
            val ayah = when (t) {
                is Tok.W -> t.ayah
                is Tok.E -> t.ayah
                is Tok.H -> 0
            }
            if (ayah > 0) hits.add(Hit(t.surahNo(), ayah, RectF(rects[i])))
        }

        // رسم الرموز بخطوطها
        toks.forEachIndexed { i, t ->
            when (t) {
                is Tok.W -> drawGlyph(canvas, t.glyph, t.font, rects[i].left, top, lh, size,
                    if (isPlayingTok(t)) PLAYING_COLOR
                    else if (Search.wordHit(t.text)) SEARCH_RED
                    else wordColor(t))
                is Tok.E -> drawGlyph(canvas, t.glyph, t.font, rects[i].left, top, lh, size,
                    if (isPlayingTok(t)) PLAYING_COLOR else baseColor)
                is Tok.H -> drawGlyph(canvas, t.glyph, t.font, rects[i].left, top, lh, size, baseColor)
            }
        }

        // النجمة داخل السطر بعد نهاية الآية السابقة وقبل أول كلمة من الآية التي تبدأ الربع أو الحزب،
        // والتسمية في الهامش الأيمن
        toks.forEachIndexed { i, t ->
            val mark = markerTokens[t] ?: return@forEachIndexed
            drawMarker(canvas, rects[i].right - markerGap(mark) / 2f, top + lh / 2f, mark)
            drawMarkerLabel(canvas, w - markerGutter() / 2f, top + lh / 2f, mark)
        }
    }

    private fun drawGlyph(
        canvas: Canvas, glyph: String, font: String, left: Float,
        top: Float, lh: Float, size: Float, color: Int
    ) {
        setFont(font, size)
        textPaint.color = color
        val fm = textPaint.fontMetrics
        val baseline = top + lh / 2f - (fm.ascent + fm.descent) / 2f
        canvas.drawText(glyph, left, baseline, textPaint)
        textPaint.color = baseColor
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        computeRows(w)
        if (fontSize() <= 0f || rows.isEmpty()) return
        hits.clear()
        rows.forEachIndexed { ri, line ->
            drawLine(canvas, line, rowTop(ri), w)
        }
    }

    /** الآية تحت النقطة (بإحداثيات الصفحة)، من آخر رسم للصفحة */
    fun ayahAt(x: Float, y: Float): Pair<Int, Int>? =
        hits.firstOrNull { it.rect.contains(x, y) }?.let { it.surah to it.ayah }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pressedHit = hits.firstOrNull { it.rect.contains(event.x, event.y) }
                longPressFired = false
                removeCallbacks(longPressRunnable)
                if (pressedHit != null) {
                    postDelayed(longPressRunnable, ViewConfiguration.getLongPressTimeout().toLong())
                }
            }
            MotionEvent.ACTION_CANCEL -> removeCallbacks(longPressRunnable)
            MotionEvent.ACTION_UP -> {
                removeCallbacks(longPressRunnable)
                if (!longPressFired) {
                    pressedHit?.let { onAyahTap?.invoke(it.surah, it.ayah) }
                    onPageTap?.invoke()
                }
                performClick()
            }
        }
        return true
    }
}
