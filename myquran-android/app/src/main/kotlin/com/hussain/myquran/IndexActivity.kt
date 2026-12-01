package com.hussain.myquran

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

/**
 * الفهرس: التبويبات الثلاثة:
 * - سورة: قائمة السور، والضغط على سورة ينقل إلى بدايتها.
 * - الجزء: قائمة الأجزاء الثلاثين، والضغط على جزء ينقل إلى بدايته.
 * - اذهب إلى: إدخال رقم صفحة والانتقال إليها.
 * زر العلامات (بجانب التبويبات) يفتح قائمة علامات القراءة.
 */
class IndexActivity : AppCompatActivity() {

    /** السورة الموجودة في الصفحة المحفوظة (لإبرازها في الفهرس) */
    private var currentSurah = 1

    /** نص النسخة الاحتياطية الجاهز للحفظ */
    private var pendingBackup: String = ""

    /** اختيار مكان حفظ النسخة الاحتياطية (لا يحتاج صلاحيات تخزين) */
    private val backupLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            try {
                contentResolver.openOutputStream(uri)?.use { it.write(pendingBackup.toByteArray(Charsets.UTF_8)) }
                Toast.makeText(this, "تم حفظ النسخة الاحتياطية", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this, "تعذّر حفظ النسخة الاحتياطية", Toast.LENGTH_SHORT).show()
            }
        }
    }

    /** اختيار ملف نسخة احتياطية للاستعادة */
    private val restoreLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val raw = try {
                contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            } catch (e: Exception) {
                null
            }
            if (raw == null) {
                Toast.makeText(this, "تعذّر قراءة الملف", Toast.LENGTH_SHORT).show()
            } else {
                val result = Bookmarks.importJson(this, raw)
                val title = if (result.error == null) "تمت الاستعادة" else "تعذّرت الاستعادة"
                val message = result.error ?: "تمت إضافة ${result.added} علامة جديدة، والمكررة لم تُضَف."
                AlertDialog.Builder(this)
                    .setTitle(title)
                    .setMessage(message)
                    .setPositiveButton("حسنًا") { _, _ -> showBookmarks() }
                    .show()
            }
        }
    }

    private lateinit var quranFont: Typeface
    private lateinit var tabJuz: TextView
    private lateinit var tabSurah: TextView
    private lateinit var tabGoto: TextView
    private lateinit var list: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_index)

        quranFont = try {
            Typeface.createFromAsset(assets, "UthmanicHafs.ttf")
        } catch (e: Exception) {
            Typeface.DEFAULT
        }

        val savedPage = getSharedPreferences(FontScale.PREFS, MODE_PRIVATE)
            .getInt(MainActivity.PAGE_KEY, 1)
        currentSurah = QuranData.page(savedPage)?.surah?.number ?: 1

        list = findViewById(R.id.surahList)
        tabJuz = findViewById(R.id.tabJuz)
        tabSurah = findViewById(R.id.tabSurah)
        tabGoto = findViewById(R.id.tabGoto)

        findViewById<ImageButton>(R.id.backBtn).setOnClickListener { finish() }
        findViewById<ImageButton>(R.id.bookmarkBtn).setOnClickListener { showBookmarks() }
        tabSurah.setOnClickListener { showSurahs() }
        tabJuz.setOnClickListener { showJuz() }
        tabGoto.setOnClickListener { showGotoDialog() }

        showSurahs()
    }

    /** يلوّن التبويب المختار بالذهبي ويزيل التلوين عن الباقي */
    private fun selectTab(selected: TextView?) {
        for (t in listOf(tabJuz, tabSurah)) {
            val on = t === selected
            t.setBackgroundResource(if (on) R.drawable.bg_tab_gold else 0)
            t.setTextColor(if (on) Color.parseColor("#FF2B2110") else Color.parseColor("#FFE9F1EC"))
            t.setTypeface(Typeface.DEFAULT, if (on) Typeface.BOLD else Typeface.NORMAL)
        }
    }

    private fun showSurahs() {
        selectTab(tabSurah)
        list.removeAllViews()
        QuranData.SURAHS.forEach { list.addView(makeSurahCard(it)) }
    }

    private fun showJuz() {
        selectTab(tabJuz)
        list.removeAllViews()
        for (j in 1..30) {
            val page = QuranData.juzStartPage(j) ?: continue
            list.addView(makeJuzCard(j, page))
        }
    }

    /** ينقل المصحف إلى الصفحة المطلوبة ثم يعود إليه */
    private fun openPage(page: Int) {
        getSharedPreferences(FontScale.PREFS, MODE_PRIVATE).edit()
            .putInt(MainActivity.PAGE_KEY, page)
            .putBoolean(MainActivity.JUMP_KEY, true)
            .apply()
        finish()
    }

    /** نافذة علامات القراءة: انتقال، حذف، نسخ احتياطي، واستعادة */
    private fun showBookmarks() {
        BookmarksDialog.show(
            this,
            onOpen = { page -> openPage(page) },
            onBackup = {
                pendingBackup = Bookmarks.exportJson(this)
                backupLauncher.launch("myquran-bookmarks.json")
            },
            onRestore = { restoreLauncher.launch(arrayOf("*/*")) }
        )
    }

    private fun showGotoDialog() {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            hint = "من 1 إلى ${QuranData.arabicDigits(QuranData.LAST_PAGE)}"
            gravity = Gravity.CENTER
            setPadding(dp(16f).toInt(), dp(12f).toInt(), dp(16f).toInt(), dp(12f).toInt())
        }
        AlertDialog.Builder(this)
            .setTitle("اذهب إلى صفحة")
            .setView(input)
            .setPositiveButton("ذهاب") { _, _ ->
                val n = input.text.toString().toIntOrNull()
                if (n == null || n !in 1..QuranData.LAST_PAGE) {
                    Toast.makeText(this, "أدخل رقمًا من 1 إلى ${QuranData.LAST_PAGE}", Toast.LENGTH_SHORT).show()
                } else {
                    openPage(n)
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun box(fill: Int, stroke: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(16f)
        setColor(fill)
        setStroke(dp(1.5f).toInt(), stroke)
    }

    private fun dp(v: Float): Float = v * resources.displayMetrics.density

    /** بطاقة كريمية بإطار ذهبي؛ الحالية بلون أدفأ */
    private fun card(isCurrent: Boolean, onTap: () -> Unit): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        setPadding(dp(12f).toInt(), dp(12f).toInt(), dp(14f).toInt(), dp(12f).toInt())
        background = box(
            if (isCurrent) Color.parseColor("#FFFFF1CF") else Color.parseColor("#FFFFFBF2"),
            Color.parseColor("#FFC9A84C")
        )
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12f).toInt() }
        setOnClickListener { onTap() }
    }

    /** النجمة الذهبية بالرقم داخلها */
    private fun medal(number: String): FrameLayout {
        val size = dp(44f).toInt()
        return FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(size, size)
            addView(ImageView(this@IndexActivity).apply { setImageResource(R.drawable.ic_star_medal) },
                FrameLayout.LayoutParams(size, size))
            addView(TextView(this@IndexActivity).apply {
                text = number
                gravity = Gravity.CENTER
                textSize = 14f
                setTextColor(Color.parseColor("#FF0E4F3F"))
                setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            }, FrameLayout.LayoutParams(size, size))
        }
    }

    /** شارة رقم الصفحة */
    private fun pill(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 12f
        setTextColor(Color.parseColor("#FF0E4F3F"))
        setTypeface(Typeface.DEFAULT, Typeface.BOLD)
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(10f)
            setColor(Color.parseColor("#FFEAF3EC"))
        }
        setPadding(dp(8f).toInt(), dp(5f).toInt(), dp(8f).toInt(), dp(5f).toInt())
    }

    /** العمود الوسطي: عنوان وتفصيل */
    private fun textBlock(title: String, titleFont: Typeface?, titleSize: Float, subtitle: String): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(12f).toInt()
                marginEnd = dp(12f).toInt()
            }
            addView(TextView(this@IndexActivity).apply {
                text = title
                textSize = titleSize
                setTextColor(Color.parseColor("#FF1B1B1B"))
                if (titleFont != null) typeface = titleFont else setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            })
            addView(TextView(this@IndexActivity).apply {
                text = subtitle
                textSize = 13f
                setTextColor(Color.parseColor("#FF7A6A3E"))
            })
        }

    private fun makeSurahCard(surah: Surah): View {
        val isCurrent = surah.number == currentSurah
        val c = card(isCurrent) {
            val start = QuranData.startPageOf(surah.number)
            if (start == null) Toast.makeText(this, "قريباً", Toast.LENGTH_SHORT).show() else openPage(start)
        }
        c.addView(medal(QuranData.arabicDigits(surah.number)))
        c.addView(textBlock(
            title = surah.name,
            titleFont = quranFont,
            titleSize = 24f,
            subtitle = "${QuranData.arabicDigits(QuranData.ayahCount(surah.number))} آية"
        ))
        QuranData.startPageOf(surah.number)?.let { c.addView(pill("ص ${QuranData.arabicDigits(it)}")) }
        return c
    }

    private fun makeJuzCard(juz: Int, page: Int): View {
        val c = card(false) { openPage(page) }
        c.addView(medal(QuranData.arabicDigits(juz)))
        c.addView(textBlock(
            title = "الجزء ${QuranData.arabicDigits(juz)}",
            titleFont = null,
            titleSize = 18f,
            subtitle = QuranData.JUZ_NAMES[juz - 1]
        ))
        c.addView(pill("ص ${QuranData.arabicDigits(page)}"))
        return c
    }
}
