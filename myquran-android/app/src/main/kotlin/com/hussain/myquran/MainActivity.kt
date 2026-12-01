package com.hussain.myquran

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import android.os.Bundle
import android.view.MotionEvent
import android.view.WindowManager
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.ColorUtils
import androidx.core.view.WindowCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.max
import kotlin.math.min

/**
 * المصحف كاملًا (604 صفحة).
 * - الطولي: قائمة متصلة بالتمرير العمودي.
 * - العرضي (التابلت فقط): صفحة صفحة بالسحب الأفقي من اليمين إلى اليسار، والصفحة الطويلة تُمرَّر داخلها.
 * - صفحة واحدة لكل عنصر، أو صفحتان متجاورتان على التابلت (اليمنى فردية، واليسرى زوجية).
 * الصفحات تُبنى عند الحاجة فقط بواسطة RecyclerView لتبقى سريعة.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var recycler: RecyclerView
    private lateinit var layoutManager: LinearLayoutManager
    private lateinit var titleText: TextView
    private lateinit var juzText: TextView
    private lateinit var adapter: PagesAdapter
    private lateinit var spreadBtn: Button

    /** الصفحة الظاهرة أعلى الشاشة (في وضع الصفحتين: اليمنى من الزوج) */
    private var visiblePage = 1
    private var shownPage = -1

    /** البيانات جاهزة وعُرضت الصفحات */
    private var dataReady = false
    /** أول عرض للمصحف: يُنتقل فيه إلى الصفحة المحفوظة */
    private var firstShow = true
    /** true بين onPause وonResume: لا نحدّث الموضع المحفوظ أثناء إعادة بناء الشاشة عند التدوير */
    private var paused = false
    /** الموضع الذي خرجنا منه (الصفحة وإزاحتها)، يُستعاد عند العودة من الخلفية */
    private var resumePage = -1
    private var resumeOffset = 0
    private lateinit var loadingText: TextView

    /** شريط التلاوة في الأسفل */
    private lateinit var audioBar: LinearLayout
    private lateinit var audioLabel: TextView
    private lateinit var playBtn: Button
    private lateinit var topBar: View
    private lateinit var scrollBar: LinearLayout
    private lateinit var scrollPlayBtn: Button
    private lateinit var scrollSpeedLabel: TextView

    /** حجم الخط ووضع التجويد من الإعدادات */
    private var scale = 1f
    private var tajweedMode = 1

    /** وضع صفحتين (التابلت فقط) */
    private var twoPage = false
    /** التصفح العرضي (التابلت فقط): صفحة صفحة بالسحب */
    private var readingHorizontal = false
    private lateinit var curl: CurlPageView
    /** يجعل الصفحة تتوقف عند حدودها في التصفح العرضي */
    private val pagerSnap = PagerSnapHelper()

    /** ألوان الثيم المختار */
    private var palette = Theme.ALL[0]

    /** الآية المظللة (واحدة عبر كل الصفحات) */
    private var activeSurah = -1
    private var activeAyah = -1

    private val isTablet: Boolean
        get() = resources.configuration.smallestScreenWidthDp >= 600

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        titleText = findViewById(R.id.titleText)
        juzText = findViewById(R.id.juzText)
        loadingText = findViewById(R.id.loadingText)
        recycler = findViewById(R.id.scroll)
        layoutManager = LinearLayoutManager(this)
        recycler.layoutManager = layoutManager
        // تقليب الورق في الوضع العرضي: طبقة فوق المصحف مباشرة
        curl = CurlPageView(this).apply {
            pageCount = QuranData.LAST_PAGE
            visibility = View.GONE
            pageProvider = { idx -> renderSpread(idx) }
            onPageChanged = { idx -> pagesAt(idx).firstOrNull()?.let { setVisible(it) } }
            // النقر على آية يفتحها ثم يبدّل الشريط كما في الصفحة العادية
            onCenterTap = { x, y ->
                ayahUnder(x, y)?.let { toggleAyah(it.first, it.second) }
                toggleChrome()
            }
            // الضغط المطوّل على آية يفتح قائمتها (الفسير والتلاوة والعلامة)
            onLongPressAt = { x, y ->
                ayahUnder(x, y)?.let { (s, a, pg) ->
                    TafsirDialog.show(this@MainActivity, s, a, pg) { s2, a2 ->
                        AyahPlayer.play(this@MainActivity, s2, a2)
                    }
                }
            }
        }
        (recycler.parent as ViewGroup).let { parent ->
            parent.addView(
                curl,
                parent.indexOfChild(recycler) + 1,
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            )
        }
        recycler.itemAnimator = null
        adapter = PagesAdapter()
        recycler.adapter = adapter
        recycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                if (!paused) currentReadingPosition()?.let { setVisible(it.first) }
                if (AyahPlayer.isActive) wakeAudioBar()
            }
        })

        findViewById<ImageButton>(R.id.searchBtn).setOnClickListener {
            SearchDialog.show(this) { result, _ ->
                // تلوين الكلمات المطابقة بالأحمر في الصفحات الظاهرة وغيرها عند الرسم
                adapter.notifyItemRangeChanged(0, adapter.itemCount)
                recycler.post { jumpToResult(result) }
            }
        }
        findViewById<ImageButton>(R.id.settingsBtn).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        findViewById<Button>(R.id.indexBtn).setOnClickListener {
            startActivity(Intent(this, IndexActivity::class.java))
        }
        spreadBtn = findViewById(R.id.spreadBtn)
        spreadBtn.setOnClickListener { toggleTwoPage() }

        topBar = findViewById(R.id.topBar)
        scrollBar = findViewById(R.id.scrollBar)
        scrollPlayBtn = findViewById(R.id.scrollPlayBtn)
        scrollSpeedLabel = findViewById(R.id.scrollSpeedLabel)
        findViewById<Button>(R.id.scrollSpeedMinus).setOnClickListener { changeScrollSpeed(-1) }
        findViewById<Button>(R.id.scrollSpeedPlus).setOnClickListener { changeScrollSpeed(+1) }
        scrollPlayBtn.setOnClickListener { if (autoScrolling) stopAutoScroll() else startAutoScroll() }
        findViewById<Button>(R.id.scrollCloseBtn).setOnClickListener {
            stopAutoScroll()
            setChrome(false)
        }

        audioBar = findViewById(R.id.audioBar)
        audioLabel = findViewById(R.id.audioLabel)
        playBtn = findViewById(R.id.playBtn)
        findViewById<Button>(R.id.prevAyahBtn).setOnClickListener { AyahPlayer.previous() }
        findViewById<Button>(R.id.nextAyahBtn).setOnClickListener { AyahPlayer.next() }
        findViewById<Button>(R.id.closeAudioBtn).setOnClickListener { AyahPlayer.stop() }
        playBtn.setOnClickListener { AyahPlayer.togglePause() }
        AyahPlayer.onChange = { onAudioChanged() }

        // قراءة البيانات في خيط خلفي حتى لا تتجمد الشاشة عند الفتح
        Thread {
            val ok = try {
                QuranData.load(applicationContext)
                true
            } catch (e: Exception) {
                false
            }
            runOnUiThread { onDataLoaded(ok) }
        }.start()
    }

    override fun onDestroy() {
        AyahPlayer.onChange = null
        autoScrolling = false
        recycler.removeCallbacks(autoTick)
        super.onDestroy()
    }

    private fun onDataLoaded(ok: Boolean) {
        if (!ok) {
            loadingText.text = "تعذّر تحميل بيانات المصحف"
            return
        }
        dataReady = true
        loadingText.visibility = View.GONE
        recycler.visibility = View.VISIBLE
        val prefs = getSharedPreferences(FontScale.PREFS, MODE_PRIVATE)
        val (page, offset) = if (prefs.getBoolean(ROT_PENDING_KEY, false)) {
            val snapPage = prefs.getInt(ROT_PAGE_KEY, 1).coerceIn(1, QuranData.LAST_PAGE)
            val snapOffset = prefs.getInt(ROT_OFFSET_KEY, 0)
            prefs.edit().putBoolean(ROT_PENDING_KEY, false).apply()
            snapPage to snapOffset
        } else {
            restorePosition()
        }
        android.util.Log.d(ROT_TAG, "onDataLoaded: restore page=$page offset=$offset curl=${curlMode()} twoPage=$twoPage")
        showAt(page, offset)
        firstShow = false
        updateAudio()
    }

    override fun onResume() {
        super.onResume()
        paused = false
        applySystemBars()
        applyKeepScreenOn()
        // أول عرض يتم بعد انتهاء التحميل في onDataLoaded
        if (dataReady && !firstShow) {
            val (page, offset) = restorePosition()
            showAt(page, offset)
        }
    }

    override fun onPause() {
        // نلتقط الموضع أولًا، ثم نمنع أي تحديث لاحق من إفساده (مثلاً إعادة التخطيط عند التدوير)
        captureReadingPosition()
        if (dataReady) {
            val snap = currentReadingPosition()
            android.util.Log.d(ROT_TAG, "onPause: visiblePage=$visiblePage snap=$snap curl=${curlMode()} twoPage=$twoPage")
            if (snap != null) {
                getSharedPreferences(FontScale.PREFS, MODE_PRIVATE).edit()
                    .putBoolean(ROT_PENDING_KEY, true)
                    .putInt(ROT_PAGE_KEY, snap.first)
                    .putInt(ROT_OFFSET_KEY, snap.second)
                    .apply()
            }
        }
        paused = true
        super.onPause()
    }

    // ---- Positions: pages, list items, and spreads ----

    /** عدد عناصر القائمة: صفحة لكل عنصر، أو صفحتان لكل عنصر */
    private fun itemTotal(): Int = if (twoPage) (QuranData.LAST_PAGE + 1) / 2 else QuranData.LAST_PAGE

    /** موضع عنصر القائمة الذي يحوي الصفحة n */
    private fun positionOf(n: Int): Int = if (twoPage) (n - 1) / 2 else n - 1

    /** أرقام الصفحات داخل عنصر القائمة: اليمنى أولًا ثم اليسرى إن وُجدت */
    private fun pagesAt(position: Int): List<Int> =
        if (twoPage) listOf(position * 2 + 1, position * 2 + 2).filter { it <= QuranData.LAST_PAGE }
        else listOf(position + 1)

    /** فهرس العمود داخل العنصر للصفحة n: اليمنى (0) للفردية، واليسرى (1) للزوجية */
    private fun columnIndexOf(n: Int): Int = if (twoPage) (n - 1) % 2 else 0

    /** الصفحة الأكبر ظهورًا مع موضعها: في الطولي أعلى العنصر، وفي العرضي العنصر الظاهر */
    private fun currentReadingPosition(): Pair<Int, Int>? {
        if (curlMode()) return visiblePage to 0
        if (readingHorizontal) {
            val pos = layoutManager.findFirstVisibleItemPosition()
            if (pos < 0) return null
            return pagesAt(pos).first() to 0
        }
        val viewportHeight = recycler.height
        var best: View? = null
        var bestVisible = -1
        for (i in 0 until recycler.childCount) {
            val child = recycler.getChildAt(i)
            val visible = minOf(child.bottom, viewportHeight) - maxOf(child.top, 0)
            if (visible > bestVisible) {
                bestVisible = visible
                best = child
            }
        }
        val child = best ?: return null
        val position = recycler.getChildAdapterPosition(child)
        if (position < 0) return null
        return pagesAt(position).first() to child.top
    }

    /** يحفظ الموضع الدقيق عند الخروج من التطبيق، ليُستعاد عند العودة */
    private fun captureReadingPosition() {
        if (!dataReady) return
        val (page, offset) = currentReadingPosition() ?: return
        resumePage = page
        resumeOffset = offset
        getSharedPreferences(FontScale.PREFS, MODE_PRIVATE).edit()
            .putInt(PAGE_KEY, page)
            .putInt(OFFSET_KEY, offset)
            .apply()
    }

    /** الصفحة التي يجب الانتقال إليها: من الفهرس، أو المحفوظة عند الفتح، أو الصفحة الظاهرة */
    private fun restorePosition(): Pair<Int, Int> {
        val prefs = getSharedPreferences(FontScale.PREFS, MODE_PRIVATE)
        val jump = prefs.getBoolean(JUMP_KEY, false)
        if (jump) {
            prefs.edit().putBoolean(JUMP_KEY, false).apply()
            return prefs.getInt(PAGE_KEY, 1).coerceIn(1, QuranData.LAST_PAGE) to 0
        }
        if (firstShow) {
            val page = prefs.getInt(PAGE_KEY, 1).coerceIn(1, QuranData.LAST_PAGE)
            return page to prefs.getInt(OFFSET_KEY, 0)
        }
        // عودة من الخلفية: الموضع الذي خرجنا منه بالضبط
        return if (resumePage > 0) resumePage to resumeOffset else visiblePage to 0
    }

    /** يعيد رسم الصفحات بالحجم والتجويد الحاليين، ثم ينتقل إلى الصفحة المطلوبة */
    private fun showAt(target: Int, offset: Int = 0) {
        readSettings()
        applyTheme()
        applyReadingLayout()
        shownPage = -1
        if (curlMode()) {
            curl.clearCache()
            curl.pageCount = itemTotal()
            curl.jumpTo(positionOf(target))
            setVisible(if (twoPage && target % 2 == 0) target - 1 else target)
            return
        }
        adapter.notifyDataSetChanged()
        recycler.post { jumpTo(target, offset) }
    }

    /** وضع التقليب: كل الوضع العرضي، صفحة أو صفحتان متجاورتان حسب الإعداد */
    private fun curlMode(): Boolean = readingHorizontal

    private val offPage by lazy { QuranPageView(this) }
    private val offPage2 by lazy { QuranPageView(this) }

    private fun configurePage(qp: QuranPageView, p: QuranPage) {
        qp.sizeScale = scale
        qp.tajweedMode = tajweedMode
        qp.setColors(Color.parseColor(palette.ink), Color.parseColor(palette.highlight))
        qp.setQuranPage(p)
        qp.setActive(activeSurah, activeAyah)
        qp.setPlaying(AyahPlayer.surah, AyahPlayer.ayah)
    }

    private val scratch by lazy {
        android.graphics.Canvas(android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888))
    }

    /** يقيس الصفحة بعرض العمود، ويرسمها على لوحة مؤقتة ليتحدّد موضع كل آية */
    private fun prepareSpreadPage(qp: QuranPageView, p: QuranPage, colW: Int): Int {
        configurePage(qp, p)
        qp.measure(
            View.MeasureSpec.makeMeasureSpec(colW, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val ph = max(1, qp.measuredHeight)
        qp.layout(0, 0, colW, ph)
        qp.draw(scratch)
        return ph
    }

    /** الآية تحت النقطة في طبقة التقليب: (السورة، الآية، رقم الصفحة) */
    private fun ayahUnder(x: Float, y: Float): Triple<Int, Int, Int>? {
        val w = curl.width
        val h = curl.height
        if (w <= 0 || h <= 0) return null
        val pages = pagesAt(curl.currentPage).mapNotNull { n -> QuranData.page(n)?.let { n to it } }
        if (pages.isEmpty()) return null
        val two = pages.size > 1
        val colW = if (two) w / 2 else w
        val views = listOf(offPage, offPage2)
        val heights = pages.mapIndexed { i, pair -> prepareSpreadPage(views[i], pair.second, colW) }
        val tallest = heights.fold(1) { acc, v -> max(acc, v) }
        val s = spreadScale(tallest, h)
        val i = if (two && x < w / 2f) 1 else 0
        val colX = if (two && i == 0) colW.toFloat() else 0f
        val lx = (x - colX - (colW - colW * s) / 2f) / s
        val ly = (y - spreadTopMargin()) / s
        val (surah, ayah) = views[i].ayahAt(lx, ly) ?: return null
        return Triple(surah, ayah, pages[i].first)
    }

    /** مساحة رقم الصفحة أسفل المحتوى في طبقة التقليب */
    private fun spreadNumberSpace(): Float = dpF(4f) + 16f * resources.displayMetrics.scaledDensity + dpF(8f)

    /** هامش علوي صغير أعلى كل صفحة في طبقة التقليب */
    private fun spreadTopMargin(): Float = dpF(24f)

    /** مقياس الصفحة في طبقة التقليب: لا تكبير، وتصغير إن لم يتسع الارتفاع مع الهامش العلوي ورقم الصفحة */
    private fun spreadScale(tallest: Int, h: Int): Float =
        min(1f, (h - spreadTopMargin() - spreadNumberSpace()) / tallest.toFloat())

    /** يرسم العنصر (صفحة أو صفحتين) صورةً بحجم طبقة التقليب، ويصغّره إن كان أطول من الشاشة */
    private fun renderSpread(position: Int): android.graphics.Bitmap? {
        val pages = pagesAt(position).mapNotNull { n -> QuranData.page(n)?.let { n to it } }
        val w = curl.width
        val h = curl.height
        if (pages.isEmpty() || w <= 0 || h <= 0) return null
        val two = pages.size > 1
        val colW = if (two) w / 2 else w
        val views = listOf(offPage, offPage2)
        val heights = pages.mapIndexed { i, pair ->
            val qp = views[i]
            configurePage(qp, pair.second)
            qp.measure(
                View.MeasureSpec.makeMeasureSpec(colW, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            )
            val ph = max(1, qp.measuredHeight)
            qp.layout(0, 0, colW, ph)
            ph
        }
        val tallest = heights.fold(1) { acc, v -> max(acc, v) }
        val s = spreadScale(tallest, h)
        val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        c.drawColor(Color.parseColor(palette.page))
        val numPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor(palette.muted)
            textSize = 16f * resources.displayMetrics.scaledDensity
            textAlign = android.graphics.Paint.Align.CENTER
            typeface = android.graphics.Typeface.DEFAULT
        }
        pages.indices.forEach { i ->
            // الصفحة الأولى (الفردية) على اليمين، والثانية (الزوجية) على اليسار
            val colX = if (two && i == 0) colW.toFloat() else 0f
            val left = colX + (colW - colW * s) / 2f
            val top = spreadTopMargin()
            c.save()
            c.translate(left, top)
            c.scale(s, s)
            views[i].draw(c)
            c.restore()
            // رقم الصفحة أسفل المحتوى مباشرة، في وسط عمود الصفحة
            val bottom = top + heights[i] * s
            val baseline = bottom + dpF(4f) + numPaint.textSize
            c.drawText(QuranData.arabicDigits(pages[i].first), colX + colW / 2f, baseline, numPaint)
        }
        if (two) {
            // الطيّة في المنتصف: تدرج ناعم بنفس شكل الصفحات العادية
            val d = resources.displayMetrics.density
            val foldW = (26 * d).toInt()
            val fx = (w / 2 - foldW / 2).toFloat()
            c.drawRect(fx, 0f, fx + foldW, h.toFloat(), android.graphics.Paint().apply {
                shader = android.graphics.LinearGradient(
                    fx, 0f, fx + foldW, 0f,
                    intArrayOf(
                        Color.argb(0, 60, 40, 20), Color.argb(26, 60, 40, 20), Color.argb(77, 60, 40, 20),
                        Color.argb(140, 255, 255, 255), Color.argb(61, 60, 40, 20),
                        Color.argb(15, 60, 40, 20), Color.argb(0, 60, 40, 20)
                    ),
                    floatArrayOf(0f, 0.32f, 0.48f, 0.5f, 0.56f, 0.8f, 1f),
                    android.graphics.Shader.TileMode.CLAMP
                )
            })
            // نهاية الصفحات على الحافتين الخارجيتين: أوراق مكدّسة
            val edge = (8 * d).toInt()
            val stripeW = edge / 8f
            val stripes = intArrayOf(
                0xFFE6DDC9.toInt(), 0xFFD2C6AA.toInt(), 0xFFE6DDC9.toInt(), 0xFFCDBF9F.toInt(),
                0xFFE6DDC9.toInt(), 0xFFC6B794.toInt(), 0xFFE0D6BE.toInt(), 0xFFBFB08C.toInt()
            )
            val paint = android.graphics.Paint()
            stripes.forEachIndexed { k, col ->
                paint.color = col
                val rx = w - edge + k * stripeW
                c.drawRect(rx, 0f, rx + stripeW, h.toFloat(), paint)
                val lx = k * stripeW
                c.drawRect(lx, 0f, lx + stripeW, h.toFloat(), paint)
            }
        }
        return bmp
    }

    /** يضبط اتجاه القائمة والسحب، وظهور زر الصفحة أو الصفحتين (التابلت فقط) */
    private fun applyReadingLayout() {
        if (::curl.isInitialized) {
            curl.visibility = if (curlMode()) View.VISIBLE else View.GONE
            curl.setPaper(Color.parseColor(palette.page))
            curl.rtl = true
        }
        val wanted = if (readingHorizontal) LinearLayoutManager.HORIZONTAL else LinearLayoutManager.VERTICAL
        if (layoutManager.orientation != wanted) {
            // مدير تخطيط جديد بالاتجاه الجديد، ومجمّع صفوف جديد حتى لا تبقى صفحات بتخطيط قديم
            layoutManager = LinearLayoutManager(this, wanted, false)
            recycler.layoutManager = layoutManager
            recycler.setRecycledViewPool(RecyclerView.RecycledViewPool())
        }
        pagerSnap.attachToRecyclerView(if (readingHorizontal) recycler else null)
        spreadBtn.visibility = if (isPhone()) View.GONE else View.VISIBLE
    }

    /** يقرأ حجم الخط ووضع التجويد وأوضاع التابلت من الإعدادات */
    /** لوحات بلون الورق فوق منطقة الشريط العلوي والسفلي، لأن أندرويد الحديث يتجاهل لون النافذة */
    private var barTop: View? = null
    private var barBottom: View? = null

    private fun ensureBarOverlays() {
        if (barTop != null) return
        val root = findViewById<FrameLayout>(android.R.id.content)
        barTop = View(this).also {
            root.addView(it, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, 0, Gravity.TOP))
        }
        barBottom = View(this).also {
            root.addView(it, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, 0, Gravity.BOTTOM))
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            setBarHeight(barTop, bars.top)
            setBarHeight(barBottom, bars.bottom)
            insets
        }
    }

    private fun setBarHeight(v: View?, h: Int) {
        val lp = v?.layoutParams ?: return
        if (lp.height != h) {
            lp.height = h
            v.layoutParams = lp
        }
    }

    /** شريطا الجهاز: 0 = إخفاء الشريطين أثناء القراءة، 1 = تلوين الشريطين بلون الورق */
    private fun applySystemBars() {
        val mode = getSharedPreferences(FontScale.PREFS, MODE_PRIVATE).getInt(SYSTEM_BARS_KEY, 0)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        if (mode == 1) {
            // لون ورق الثيم المختار، فيتغير مع الثيمات الخمسة
            val barColor = Color.parseColor(Theme.current(this).page)
            val light = ColorUtils.calculateLuminance(barColor) > 0.5
            window.statusBarColor = barColor
            window.navigationBarColor = barColor
            controller.isAppearanceLightStatusBars = light
            controller.isAppearanceLightNavigationBars = light
            controller.show(WindowInsetsCompat.Type.systemBars())
            ensureBarOverlays()
            barTop?.setBackgroundColor(barColor)
            barBottom?.setBackgroundColor(barColor)
        } else {
            // شريطا الجهاز يظهران مع الشريط العلوي فقط (بالنقر في وسط الشاشة)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
            if (chromeVisible) controller.show(WindowInsetsCompat.Type.systemBars())
            else controller.hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun readSettings() {
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        // حجم الخط لكل اتجاه: العرضي يبدأ من 50%، والطولي على اختيار المستخدم
        scale = FontScale.scaleFor(FontScale.savedPercentFor(this, landscape))
        val prefs = getSharedPreferences(FontScale.PREFS, MODE_PRIVATE)
        tajweedMode = prefs.getInt(TAJWEED_MODE_KEY, 1)
        // لكل اتجاه إعداده: الطولي صفحة واحدة وتمرير مستمر، والعرضي صفحتان وتقليب (الافتراضي)
        // ويبقى أي تغيير يُحفظ من الإعدادات أو زر الصفحة/الصفحتين لذلك الاتجاه فقط
        // الجوال: تمرير مستمر وصفحة واحدة في الاتجاهين، بلا تقليب ولا صفحتين
        readingHorizontal = if (isPhone()) false else prefs.getBoolean(navKey(landscape), landscape)
        twoPage = if (isPhone()) false else prefs.getBoolean(twoPageKey(landscape), landscape)
        palette = Theme.current(this)
    }

    /** إذا تغيّر الاتجاه والنشاط لم يُعَد إنشاؤه، نعيد الرسم بالإعدادات الجديدة */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (dataReady) showAt(visiblePage, 0)
    }

    /** الجوال: تمرير مستمر وصفحة واحدة في الاتجاهين دائمًا، والتابلت كما هو */
    private fun isPhone(): Boolean = resources.configuration.smallestScreenWidthDp < 600

    /** يبدّل بين صفحة واحدة وصفحتين، ويحفظ الاختيار، ويبقي الصفحة الظاهرة في مكانها */
    private fun toggleTwoPage() {
        if (isPhone()) return
        getSharedPreferences(FontScale.PREFS, MODE_PRIVATE).edit()
            .putBoolean(twoPageKey(resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE), !twoPage)
            .apply()
        showAt(visiblePage, 0)
    }

    /** تظليل آية أو إلغاؤه إن كانت مظللة */
    private fun toggleAyah(surah: Int, ayah: Int) {
        if (activeSurah == surah && activeAyah == ayah) {
            activeSurah = -1
            activeAyah = -1
        } else {
            activeSurah = surah
            activeAyah = ayah
        }
        refreshHighlights()
    }

    /**
     * يحدّث التظليل والتلاوة للصفحات الظاهرة فقط، دون طلب إعادة ترتيب من الـadapter،
     * فيبقى موضع التمرير كما هو. الصفحات غير الظاهرة تأخذ التظليل عند إعادة ربطها.
     */
    private fun refreshHighlights() {
        for (i in 0 until recycler.childCount) {
            val holder = recycler.getChildViewHolder(recycler.getChildAt(i)) as? PageHolder ?: continue
            for (col in holder.columns) {
                col.pageView.setActive(activeSurah, activeAyah)
                col.pageView.setPlaying(AyahPlayer.surah, AyahPlayer.ayah)
            }
        }
    }

    /** إظهار الشريط العلوي وشريط التمرير وإخفاؤهما بالضغط على الشاشة */
    private var chromeVisible = false

    private fun toggleChrome() = setChrome(!chromeVisible)

    private fun setChrome(show: Boolean) {
        chromeVisible = show
        topBar.visibility = if (show) View.VISIBLE else View.GONE
        scrollBar.visibility = if (show) View.VISIBLE else View.GONE
        scrollSpeedLabel.text = scrollLabel(scrollSpeed())
        // في وضع إخفاء الشريطين تظهر أشرطة الجهاز مع الشريط العلوي وتختفي معه
        if (getSharedPreferences(FontScale.PREFS, MODE_PRIVATE).getInt(SYSTEM_BARS_KEY, 0) == 0) {
            val controller = WindowInsetsControllerCompat(window, window.decorView)
            if (show) controller.show(WindowInsetsCompat.Type.systemBars())
            else controller.hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    /** سرعة التمرير (1 بطيء إلى 10 سريع)، تُضبط من شريط التمرير في صفحة القراءة */
    private fun scrollSpeed(): Int =
        getSharedPreferences(FontScale.PREFS, MODE_PRIVATE)
            .getInt(SCROLL_SPEED_KEY, DEFAULT_SCROLL_SPEED)
            .coerceIn(1, 10)

    /** نص شريط التمرير: العنوان ثم رقم السرعة */
    private fun scrollLabel(speed: Int): String =
        "شريط التمرير\nالسرعة ${QuranData.arabicDigits(speed)}"

    /** يزيد السرعة أو ينقصها بخطوة واحدة ويحفظ القيمة فورًا */
    private fun changeScrollSpeed(delta: Int) {
        val next = (scrollSpeed() + delta).coerceIn(1, 10)
        getSharedPreferences(FontScale.PREFS, MODE_PRIVATE).edit()
            .putInt(SCROLL_SPEED_KEY, next)
            .apply()
        scrollSpeedLabel.text = scrollLabel(next)
    }

    /** التمرير التلقائي: خطوة كل 16 ميلي ثانية، وينتهي عند آخر المصحف */
    private var autoScrolling = false
    private var scrollRemainder = 0f
    private val autoTick = object : Runnable {
        override fun run() {
            if (!autoScrolling) return
            val dpPerSec = 10f + (scrollSpeed() - 1) * 8f
            scrollRemainder += resources.displayMetrics.density * dpPerSec / 60f
            val dy = scrollRemainder.toInt()
            if (dy > 0) {
                scrollRemainder -= dy
                autoScrollBy(dy)
            }
            if (!canAutoScrollMore()) {
                stopAutoScroll()
                return
            }
            recycler.postDelayed(this, 16)
        }
    }

    /** الصفحة الظاهرة في التصفح العرضي: محتواها الداخلي القابل للتمرير */
    private fun currentScrollView(): ScrollView? {
        val pos = layoutManager.findFirstVisibleItemPosition()
        if (pos < 0) return null
        val holder = recycler.findViewHolderForAdapterPosition(pos) as? PageHolder ?: return null
        return holder.scroll
    }

    /** يحرّك الصفحة بمقدار dy، وفي العرضي ينتقل للصفحة التالية عند نهاية الصفحة الحالية */
    private fun autoScrollBy(dy: Int) {
        if (!readingHorizontal) {
            recycler.scrollBy(0, dy)
            return
        }
        val sv = currentScrollView() ?: return
        if (sv.canScrollVertically(1)) {
            val maxY = max(0, sv.getChildAt(0).height - sv.height)
            sv.scrollTo(0, min(sv.scrollY + dy, maxY))
        } else if (recycler.scrollState == RecyclerView.SCROLL_STATE_IDLE) {
            val pos = layoutManager.findFirstVisibleItemPosition()
            if (pos >= 0 && pos < adapter.itemCount - 1) recycler.smoothScrollToPosition(pos + 1)
        }
    }

    /** هل ما زال هناك ما يُمرَّر؟ */
    private fun canAutoScrollMore(): Boolean {
        if (!readingHorizontal) return recycler.canScrollVertically(1)
        val pos = layoutManager.findFirstVisibleItemPosition()
        val sv = currentScrollView()
        return (sv?.canScrollVertically(1) == true) || (pos >= 0 && pos < adapter.itemCount - 1)
    }

    /** إبقاء الشاشة مضاءة إذا فُعّل الخيار في الإعدادات، أو أثناء التمرير التلقائي */
    private fun applyKeepScreenOn() {
        val on = getSharedPreferences(FontScale.PREFS, MODE_PRIVATE).getBoolean(KEEP_SCREEN_KEY, false)
        if (on || autoScrolling) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun startAutoScroll() {
        autoScrolling = true
        scrollRemainder = 0f
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        recycler.removeCallbacks(autoTick)
        recycler.postDelayed(autoTick, 16)
        refreshAutoScrollUi()
    }

    private fun stopAutoScroll() {
        autoScrolling = false
        recycler.removeCallbacks(autoTick)
        applyKeepScreenOn()
        refreshAutoScrollUi()
    }

    private fun refreshAutoScrollUi() {
        scrollPlayBtn.text = if (autoScrolling) "❚❚" else "▶"
    }

    /** يُظهر شريط التلاوة واضحًا، ثم يخفّته بعد توقف اللمس */
    private val fadeRunnable = Runnable { audioBar.animate().alpha(0.35f).setDuration(400).start() }

    private fun wakeAudioBar() {
        audioBar.animate().cancel()
        audioBar.alpha = 1f
        audioBar.removeCallbacks(fadeRunnable)
        audioBar.postDelayed(fadeRunnable, 2500)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN && AyahPlayer.isActive) wakeAudioBar()
        return super.dispatchTouchEvent(ev)
    }

    /** يلوّن الشاشة والشريط العلوي وشريط التلاوة بألوان الثيم */
    private fun applyTheme() {
        // شريط الحالة وشريط التنقل بلون الثيم، وتكون الأيقونات فاتحة أو داكنة حسب سطوع اللون
        // شريط الحالة والتنقل بلون ورق الثيم المختار (page)
        val barColor = Color.parseColor(palette.page)
        window.statusBarColor = barColor
        window.navigationBarColor = barColor
        val lightBars = ColorUtils.calculateLuminance(barColor) > 0.5
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = lightBars
            isAppearanceLightNavigationBars = lightBars
        }

        findViewById<View>(R.id.rootLayout).setBackgroundColor(Color.parseColor(palette.screen))
        findViewById<View>(R.id.topBar).setBackgroundColor(Color.parseColor(palette.bar))
        audioBar.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(24f).toFloat()
            setColor(Color.parseColor(palette.bar))
            setStroke(dp(1f), Color.parseColor("#FFC9A84C"))
        }
        recycler.setBackgroundColor(Color.parseColor(palette.screen))
        scrollBar.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(24f).toFloat()
            setColor(Color.parseColor(palette.bar))
            setStroke(dp(1f), Color.parseColor("#FFC9A84C"))
        }
    }

    /** تغيّر حالة التلاوة: تحديث الشريط والتلوين، ثم الانتقال إلى صفحة الآية الجارية */
    private fun onAudioChanged() {
        if (curlMode()) curl.clearCache()
        updateAudio()
        if (AyahPlayer.isActive) {
            QuranData.pageOfAyah(AyahPlayer.surah, AyahPlayer.ayah)?.let { p ->
                if (positionOf(p) != positionOf(visiblePage)) jumpTo(p)
            }
        }
    }

    /** يعرض شريط التلاوة ويحدّث زر التشغيل والتلوين */
    private fun updateAudio() {
        if (AyahPlayer.isActive) {
            audioBar.visibility = View.VISIBLE
            val name = QuranData.SURAHS[AyahPlayer.surah - 1].name
            audioLabel.text = AyahPlayer.error
                ?: "$name · آية ${QuranData.arabicDigits(AyahPlayer.ayah)}"
            playBtn.text = if (AyahPlayer.isPlaying) "❚❚" else "▶"
            wakeAudioBar()
        } else {
            audioBar.visibility = View.GONE
        }
        refreshHighlights()
    }

    /** يحدّد الصفحة الظاهرة ويحدّث العنوان والحفظ */
    private fun setVisible(n: Int) {
        if (n == shownPage) return
        shownPage = n
        visiblePage = n
        val p = QuranData.page(n) ?: return
        // على الشاشات الضيقة نختصر النص حتى يبقى اسم السورة ظاهرًا كاملًا
        val narrow = resources.configuration.smallestScreenWidthDp < 600
        titleText.text = if (narrow) {
            "سورة ${p.surah.name}"
        } else {
            "صفحة ${QuranData.arabicDigits(n)}  ·  سورة ${p.surah.name}"
        }
        juzText.text = if (narrow) {
            "جزء ${QuranData.arabicDigits(p.juz)}"
        } else {
            "الجزء ${QuranData.arabicDigits(p.juz)}"
        }
        if (!paused) getSharedPreferences(FontScale.PREFS, MODE_PRIVATE).edit().putInt(PAGE_KEY, n).apply()
    }

    private fun jumpTo(n: Int, offset: Int = 0) {
        // في وضع الصفحتين الصفحة الزوجية تظهر مع فردية قبلها، فالعنوان يعرض الفردية
        val shown = if (twoPage && n % 2 == 0) n - 1 else n
        setVisible(shown)
        if (readingHorizontal) {
            layoutManager.scrollToPosition(positionOf(n))
        } else {
            layoutManager.scrollToPositionWithOffset(positionOf(n), offset)
        }
    }

    /** ينتقل إلى صفحة النتيجة، ثم ينزل إلى سطر الكلمة المطابقة داخلها ليظهر في أعلى الشاشة */
    private fun jumpToResult(r: Search.Result) {
        jumpTo(r.page)
        if (r.surah > 0) scrollToMatch(r, 0)
    }

    /** ينتظر رسم الصفحة (عدة محاولات قصيرة) ثم يمرّر إلى السطر المطلوب */
    private fun scrollToMatch(r: Search.Result, attempt: Int) {
        val holder = recycler.findViewHolderForAdapterPosition(positionOf(r.page)) as? PageHolder
        val col = holder?.columns?.getOrNull(columnIndexOf(r.page))
        val lineTop = col?.pageView?.matchLineTop(r.surah, r.ayah, r.occurrence) ?: -1
        if (holder == null || col == null || lineTop < 0) {
            if (attempt < 12) recycler.postDelayed({ scrollToMatch(r, attempt + 1) }, 30)
            return
        }
        // موضع السطر داخل الكتلة: موضع العمود + أعلى الصفحة داخله + موضع السطر
        val lineInBlock = col.container.top + col.pageView.top + lineTop
        if (readingHorizontal) {
            holder.scroll?.scrollTo(0, max(0, lineInBlock - dp(100f)))
        } else {
            recycler.scrollBy(0, holder.itemView.top + lineInBlock - dp(100f))
        }
    }

    private fun dp(v: Float): Int = (v * resources.displayMetrics.density).toInt()

    /** مثل dp لكن بقيمة عشرية، لحسابات الرسم */
    private fun dpF(v: Float): Float = v * resources.displayMetrics.density

    /** عمود صفحة واحدة: عنوان الجزء، والصفحة، ورقمها */
    class PageColumn(
        val container: LinearLayout,
        val juzLabel: TextView,
        val pageView: QuranPageView,
        val number: TextView
    )

    /** يبني عمود صفحة واحدة (تُعاد استخدامه عند التمرير) */
    private fun makeColumn(): PageColumn {
        val juzLabel = TextView(this).apply {
            gravity = Gravity.CENTER
            textSize = 13f
            setTextColor(Color.parseColor("#FF555555"))
            setPadding(0, 0, 0, dp(6f))
        }
        val pageView = QuranPageView(this).apply {
            onAyahTap = { surah, ayah -> toggleAyah(surah, ayah) }
            onPageTap = { this@MainActivity.toggleChrome() }
            onAyahLongPress = { surah, ayah ->
                TafsirDialog.show(this@MainActivity, surah, ayah, pageNumber) { s, a ->
                    AyahPlayer.play(this@MainActivity, s, a)
                }
            }
        }
        val number = TextView(this).apply {
            gravity = Gravity.CENTER
            textSize = 16f
            setTextColor(Color.parseColor("#FF333333"))
            setPadding(0, dp(4f), 0, dp(8f))
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(juzLabel)
            addView(pageView, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ))
            addView(number)
        }
        return PageColumn(container, juzLabel, pageView, number)
    }

    /**
     * يبني عنصرًا واحدًا: صفحة أو صفحتين مع الفاصل بينهما.
     * في العرضي يكون العنصر بحجم الشاشة كاملة، ومحتواه داخل ScrollView عمودي.
     */
    private fun makeHolder(horizontal: Boolean): PageHolder {
        val right = makeColumn()
        val left = makeColumn()
        val spine = SpineView(this).apply { visibility = View.GONE }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            addView(right.container, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(spine, LinearLayout.LayoutParams(dp(18f), ViewGroup.LayoutParams.MATCH_PARENT))
            addView(left.container, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        val divider = View(this)
        val block = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            addView(row, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ))
            addView(divider, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(10f)))
        }
        if (horizontal) {
            val scroll = ScrollView(this).apply {
                overScrollMode = View.OVER_SCROLL_NEVER
                layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                addView(block, FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ))
            }
            return PageHolder(scroll, block, listOf(right, left), spine, divider, scroll)
        }
        block.layoutParams = RecyclerView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        return PageHolder(block, block, listOf(right, left), spine, divider, null)
    }

    /** يملأ عنصرًا بمحتوى الصفحات التي تخصه (صفحة واحدة أو صفحتان) */
    private fun bind(h: PageHolder, position: Int) {
        val pages = pagesAt(position)
        h.root.setBackgroundColor(Color.parseColor(palette.page))
        h.block.setBackgroundColor(Color.parseColor(palette.page))
        h.divider.setBackgroundColor(Color.parseColor(palette.divider))
        h.spine.setColors(Color.parseColor(palette.page), Color.parseColor("#FFC9A84C"))
        h.spine.visibility = if (pages.size > 1) View.VISIBLE else View.GONE
        // كل صفحة جديدة في العرضي تبدأ من أعلاها
        h.scroll?.scrollTo(0, 0)
        h.columns.forEachIndexed { i, col ->
            val n = pages.getOrNull(i)
            if (n == null) {
                col.container.visibility = View.GONE
            } else {
                col.container.visibility = View.VISIBLE
                bindColumn(col, n)
                if (pages.size > 1) {
                    // في وضع الصفحتين: الحافة الخارجية فيها أوراق مكدّسة (يمين الصفحة اليمنى، ويسار اليسرى)
                    val outerRight = i == 0
                    val edge = dp(8f)
                    col.container.background = PageEdgeDrawable(Color.parseColor(palette.page), outerRight, edge)
                    if (outerRight) col.container.setPadding(0, 0, edge, 0)
                    else col.container.setPadding(edge, 0, 0, 0)
                }
            }
        }
    }

    /** يملأ عمودًا بالصفحة رقم n */
    private fun bindColumn(col: PageColumn, n: Int) {
        val p = QuranData.page(n) ?: return
        val prevJuz = if (n > 1) QuranData.page(n - 1)?.juz else null
        if (prevJuz != p.juz) {
            col.juzLabel.visibility = View.VISIBLE
            col.juzLabel.text = "الجزء ${QuranData.arabicDigits(p.juz)}"
        } else {
            col.juzLabel.visibility = View.GONE
        }
        // الصفحة بلون الثيم بدون إطار
        col.container.background = ColorDrawable(Color.parseColor(palette.page))
        col.container.setPadding(0, 0, 0, 0)
        col.pageView.sizeScale = scale
        col.pageView.tajweedMode = tajweedMode
        col.pageView.setColors(Color.parseColor(palette.ink), Color.parseColor(palette.highlight))
        col.juzLabel.setTextColor(Color.parseColor(palette.muted))
        col.number.setTextColor(Color.parseColor(palette.muted))
        col.pageView.setQuranPage(p)
        col.pageView.setActive(activeSurah, activeAyah)
        col.pageView.setPlaying(AyahPlayer.surah, AyahPlayer.ayah)
        col.number.text = QuranData.arabicDigits(n)
    }

    /**
     * root: الجذر الذي يضعه RecyclerView (الكتلة نفسها، أو ScrollView في العرضي).
     * scroll: الـScrollView في العرضي، وnull في الطولي.
     */
    class PageHolder(
        val root: View,
        val block: LinearLayout,
        val columns: List<PageColumn>,
        val spine: SpineView,
        val divider: View,
        val scroll: ScrollView?
    ) : RecyclerView.ViewHolder(root)

    private inner class PagesAdapter : RecyclerView.Adapter<PageHolder>() {
        override fun getItemCount(): Int = itemTotal()

        override fun getItemViewType(position: Int): Int = if (readingHorizontal) 1 else 0

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageHolder =
            makeHolder(viewType == 1)

        override fun onBindViewHolder(holder: PageHolder, position: Int) {
            bind(holder, position)
        }

        override fun onBindViewHolder(holder: PageHolder, position: Int, payloads: MutableList<Any>) {
            if (payloads.isNotEmpty()) {
                for (col in holder.columns) {
                    col.pageView.setActive(activeSurah, activeAyah)
                    col.pageView.setPlaying(AyahPlayer.surah, AyahPlayer.ayah)
                }
            } else {
                super.onBindViewHolder(holder, position, payloads)
            }
        }
    }

    companion object {
        const val PAGE_KEY = "page"
        /** يُضبط من الفهرس ليُنقل المصحف إلى الصفحة المحفوظة */
        const val JUMP_KEY = "jump"
        const val OFFSET_KEY = "pageOffset"
        /** موضع لحظة مغادرة الشاشة (للتدوير): صفحة + إزاحة + علامة وجود لقطة */
        const val ROT_PENDING_KEY = "rotPending"
        const val ROT_PAGE_KEY = "rotPage"
        const val ROT_OFFSET_KEY = "rotOffset"
        const val ROT_TAG = "MYQ_ROT"
        const val TAJWEED_MODE_KEY = "tajweedMode"
        /** مفاتيح الإعداد لكل اتجاه: صفحة/صفحتان، والتنقل (تمرير مستمر أو تقليب) */
        fun twoPageKey(landscape: Boolean): String = if (landscape) "twoPageLandscape" else "twoPagePortrait"
        fun navKey(landscape: Boolean): String = if (landscape) "navLandscape" else "navPortrait"
        const val SYSTEM_BARS_KEY = "systemBars"
        const val KEEP_SCREEN_KEY = "keepScreenOn"
        const val SCROLL_SPEED_KEY = "scrollSpeed"
        const val DEFAULT_SCROLL_SPEED = 3

        /** الافتراضي: صفحتان على التابلت في الوضع الأفقي فقط */
        fun defaultTwoPage(config: Configuration): Boolean =
            config.smallestScreenWidthDp >= 600 && config.orientation == Configuration.ORIENTATION_LANDSCAPE
    }
}
