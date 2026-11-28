package com.hussain.myquran

import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Handler
import android.os.Looper
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** نافذة البحث: بطاقة مستديرة بنقش إسلامي، وحقل بحث، وقائمة نتائج، والضغط على نتيجة يفتح موضعها */
object SearchDialog {

    /** مدة توقف الكتابة قبل بدء البحث، حتى لا يعمل مع كل حرف */
    private const val DEBOUNCE_MS = 250L

    fun show(context: Context, onPick: (result: Search.Result, outcome: Search.Outcome) -> Unit) {
        val density = context.resources.displayMetrics.density
        fun dp(v: Float) = (v * density).toInt()
        fun fdp(v: Float) = v * density
        val narrow = context.resources.configuration.smallestScreenWidthDp < 600
        val titleSp = if (narrow) 16f else 18f
        val subSp = if (narrow) 13f else 14f

        // الألوان من ثيم القراءة الحالي حتى تتناسق النافذة مع الصفحة
        val pal = Theme.current(context)
        val gold = Color.parseColor("#FFC9A84C")
        val bar = Color.parseColor(pal.bar)
        val pageColor = Color.parseColor(pal.page)
        val screenColor = Color.parseColor(pal.screen)
        val ink = Color.parseColor(pal.ink)
        val muted = Color.parseColor(pal.muted)

        val results = ArrayList<Search.Result>()
        var lastOutcome = Search.Outcome(emptyList(), null)
        val mainHandler = Handler(Looper.getMainLooper())
        /** رقم آخر بحث بدأ، ونتائج البحوث القديمة تُهمل */
        var seq = 0
        /** هل النافذة ما زالت مفتوحة */
        var open = true

        // ---- الإطار: بطاقة مستديرة بحدود ذهبية، تُقصّ الزوايا معها الترويسة ----
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = roundRect(pageColor, fdp(24f), gold, fdp(1f))
            clipToOutline = true
        }

        // ---- الترويسة: شريط بلون الثيم، عليه نقش النجوم الثمانية والعنوان ----
        val header = FrameLayout(context).apply {
            setBackgroundColor(bar)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56f))
        }
        header.addView(
            IslamicPattern(context, fdp(22f), gold),
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        header.addView(
            TextView(context).apply {
                text = "بحث في المصحف"
                textSize = titleSp + 2f
                setTextColor(Color.WHITE)
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
            },
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        root.addView(header)

        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(14f), dp(16f), dp(10f))
        }

        // ---- حقل البحث: حواف مستديرة كاملة، وأيقونة بحث، وحدّ يتغيّر لونه عند التركيز ----
        val inputRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14f), 0, dp(14f), 0)
            background = roundRect(screenColor, fdp(28f), gold, fdp(1.5f))
        }
        val icon = ImageView(context).apply {
            setImageResource(R.drawable.ic_search)
            setColorFilter(bar)
        }
        inputRow.addView(icon, LinearLayout.LayoutParams(dp(22f), dp(22f)).apply { setMargins(0, 0, dp(8f), 0) })
        val input = EditText(context).apply {
            hint = "سورة، أو صفحة، أو السورة والآية، أو كلمة"
            textSize = titleSp
            setTextColor(ink)
            setHintTextColor(muted)
            setSingleLine(true)
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setBackgroundColor(Color.TRANSPARENT)
            setPadding(0, dp(12f), 0, dp(12f))
        }
        inputRow.addView(input, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        input.setOnFocusChangeListener { _, hasFocus ->
            inputRow.background = roundRect(screenColor, fdp(28f), if (hasFocus) bar else gold, fdp(if (hasFocus) 2f else 1.5f))
        }
        body.addView(inputRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52f)))

        // ---- عدد النتائج ----
        val status = TextView(context).apply {
            textSize = subSp
            setTextColor(muted)
            gravity = Gravity.CENTER
            setPadding(0, dp(8f), 0, dp(4f))
        }
        body.addView(status, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // ---- قائمة النتائج: بطاقات مستديرة بمسافة بينها، وتأثير ضغط بلون ذهبي ----
        val list = ListView(context).apply {
            divider = ColorDrawable(Color.TRANSPARENT)
            dividerHeight = dp(8f)
            selector = ColorDrawable(Color.TRANSPARENT)
            clipToPadding = false
            setPadding(0, dp(4f), 0, dp(4f))
            minimumHeight = dp(120f)
        }
        body.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(340f)))
        root.addView(body)

        val adapter = object : BaseAdapter() {
            override fun getCount() = results.size
            override fun getItem(position: Int) = results[position]
            override fun getItemId(position: Int) = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val card = (convertView as? LinearLayout) ?: LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(14f), dp(10f), dp(14f), dp(10f))
                    background = RippleDrawable(
                        ColorStateList.valueOf(Color.parseColor("#33C9A84C")),
                        roundRect(pageColor, fdp(16f), gold, fdp(1f)),
                        null
                    )
                    addView(TextView(context).apply { typeface = Typeface.DEFAULT_BOLD; setTextColor(ink) })
                    addView(TextView(context).apply { setTextColor(muted) })
                }
                val r = results[position]
                (card.getChildAt(0) as TextView).apply { text = titleText(r); textSize = titleSp; maxLines = 2 }
                (card.getChildAt(1) as TextView).apply { text = r.subtitle; textSize = subSp }
                return card
            }
        }
        list.adapter = adapter

        fun showOutcome(q: String, out: Search.Outcome) {
            lastOutcome = out
            Search.wordQuery = out.wordQuery
            results.clear()
            results.addAll(out.results)
            adapter.notifyDataSetChanged()
            status.text = when {
                q.isBlank() -> ""
                results.isEmpty() -> "لا توجد نتائج"
                results.size >= 100 -> "أول 100 نتيجة"
                else -> "عدد النتائج: ${QuranData.arabicDigits(results.size)}"
            }
        }

        // البحث يعمل في خيط خلفي، ولا تُعرض إلا نتيجة آخر كتابة
        fun startSearch() {
            val q = input.text.toString()
            val id = ++seq
            Thread {
                val out = Search.search(q)
                mainHandler.post {
                    if (id == seq && open) showOutcome(q, out)
                }
            }.start()
        }

        val searchTask = Runnable { startSearch() }

        /** بعد توقف الكتابة قليلًا، أو فورًا عند ضغط زر البحث في لوحة المفاتيح */
        fun scheduleSearch(immediate: Boolean) {
            mainHandler.removeCallbacks(searchTask)
            if (immediate) startSearch() else mainHandler.postDelayed(searchTask, DEBOUNCE_MS)
        }

        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) { scheduleSearch(true); true } else false
        }
        input.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { scheduleSearch(false) }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })

        val dialog = AlertDialog.Builder(context)
            .setView(root)
            .setNegativeButton("إغلاق", null)
            .create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.setOnDismissListener {
            open = false
            mainHandler.removeCallbacks(searchTask)
        }

        list.setOnItemClickListener { _, _, position, _ ->
            onPick(results[position], lastOutcome)
            dialog.dismiss()
        }

        dialog.show()
    }

    /** عنوان النتيجة: الجزء من الآية مع الكلمة المطابقة بالأحمر وبخط عريض */
    private fun titleText(r: Search.Result): CharSequence {
        if (r.hitStart < 0 || r.hitEnd > r.title.length) return r.title
        return SpannableString(r.title).apply {
            setSpan(ForegroundColorSpan(Color.parseColor("#D32F2F")), r.hitStart, r.hitEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSpan(StyleSpan(Typeface.BOLD), r.hitStart, r.hitEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    /** بطاقة مستطيلة بحواف مستديرة، بلون تعبئة وحدّ اختياري */
    private fun roundRect(fill: Int, radius: Float, stroke: Int? = null, strokeWidth: Float = 0f): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radius
            setColor(fill)
            if (stroke != null && strokeWidth > 0f) setStroke(Math.round(strokeWidth).coerceAtLeast(1), stroke)
        }
}

/** نقش إسلامي متكرر: نجوم ثمانية بخطوط ذهبية خفيفة، تُرسم بالكود دون صور */
private class IslamicPattern(context: Context, private val tile: Float, gold: Int) : View(context) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * context.resources.displayMetrics.density
        color = gold
        alpha = 90
    }
    private val path = Path()

    override fun onDraw(canvas: Canvas) {
        val r = tile * 0.42f
        var row = 0
        var cy = tile / 2f
        while (cy - tile / 2f < height) {
            // كل صف مزاح نصف خطوة، فتتشابك النجوم كالنقش الحقيقي
            var cx = if (row % 2 == 0) tile / 2f else tile
            while (cx - tile / 2f < width) {
                drawStar(canvas, cx, cy, r)
                cx += tile
            }
            cy += tile
            row++
        }
    }

    /** نجمة ثمانية: 16 رأسًا متناوبًا بين الطول الكامل والداخلي */
    private fun drawStar(canvas: Canvas, cx: Float, cy: Float, r: Float) {
        val inner = r * 0.5f
        path.reset()
        for (i in 0 until 16) {
            val rad = if (i % 2 == 0) r else inner
            val angle = i * PI / 8 - PI / 2
            val x = cx + (rad * cos(angle)).toFloat()
            val y = cy + (rad * sin(angle)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        canvas.drawPath(path, paint)
    }
}
