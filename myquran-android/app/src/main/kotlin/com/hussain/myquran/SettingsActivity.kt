package com.hussain.myquran

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.ArrayAdapter
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class SettingsActivity : AppCompatActivity() {

    /** الثيم المختار في هذه الشاشة (يُحفظ عند الضغط على حفظ) */
    private var selectedTheme = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        val prefs = getSharedPreferences(FontScale.PREFS, MODE_PRIVATE)
        val seek = findViewById<SeekBar>(R.id.fontSeek)
        val label = findViewById<TextView>(R.id.fontLabel)
        // الإعدادات تخص الاتجاه الحالي للجهاز (حجم الخط والتنقل وعدد الصفحات)
        val landscape = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE

        // شريط السحب: التقدم 0..199 يقابل النسبة 1%..200%
        seek.max = FontScale.MAX_PERCENT - FontScale.MIN_PERCENT
        seek.progress = FontScale.savedPercentFor(this, landscape) - FontScale.MIN_PERCENT
        fun show(percent: Int) {
            label.text = "الحجم: $percent% (${if (landscape) "عرضي" else "طولي"})"
        }
        show(seek.progress + FontScale.MIN_PERCENT)

        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                show(progress + FontScale.MIN_PERCENT)
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

        // 0 = إيقاف، 1 = أخضر وأزرق، 2 = كامل
        val group = findViewById<RadioGroup>(R.id.tajweedGroup)
        val options = listOf(R.id.tajOff, R.id.tajBasic, R.id.tajFull)
        val savedMode = prefs.getInt(MainActivity.TAJWEED_MODE_KEY, 1).coerceIn(0, 2)
        group.check(options[savedMode])

        // التصفح وعرض الصفحات: متاحان على كل الأجهزة
        // الجوال: التمرير المستمر وصفحة واحدة فقط، فتُخفى البطاقتان. التابلت يراهما كما هو
        val phone = resources.configuration.smallestScreenWidthDp < 600
        findViewById<View>(R.id.tabletNavCard).visibility = if (phone) View.GONE else View.VISIBLE
        findViewById<View>(R.id.tabletSpreadCard).visibility = if (phone) View.GONE else View.VISIBLE
        val navGroup = findViewById<RadioGroup>(R.id.navGroup)
        navGroup.check(
            if (prefs.getBoolean(MainActivity.navKey(landscape), landscape)) R.id.navHorizontal else R.id.navVertical
        )
        val spreadGroup = findViewById<RadioGroup>(R.id.spreadGroup)
        val twoOn = prefs.getBoolean(MainActivity.twoPageKey(landscape), landscape)
        spreadGroup.check(if (twoOn) R.id.spreadTwo else R.id.spreadOne)

        // شريطا الجهاز: إخفاء أثناء القراءة (الافتراضي) أو تلوينهما بلون الورق
        val barsGroup = findViewById<RadioGroup>(R.id.barsGroup)
        barsGroup.check(
            if (prefs.getInt(MainActivity.SYSTEM_BARS_KEY, 0) == 1) R.id.barsPaper else R.id.barsImmersive
        )

        // إبقاء الشاشة مضاءة أثناء القراءة (مغلق افتراضيًا)
        findViewById<android.widget.Switch>(R.id.keepScreenSwitch).isChecked =
            prefs.getBoolean(MainActivity.KEEP_SCREEN_KEY, false)

        // الثيمات: بطاقة لكل ثيم، والمختار بإطار غامق
        selectedTheme = Theme.index(this)
        renderThemes()

        // توقيع البرمجة بخط المصحف، مع الكلمة الثانية بلون ذهبي
        val creditName = findViewById<TextView>(R.id.creditName)
        creditName.typeface = try {
            Typeface.createFromAsset(assets, "UthmanicHafs.ttf")
        } catch (e: Exception) {
            Typeface.DEFAULT
        }
        creditName.text = SpannableString("حسين العرياني").apply {
            setSpan(ForegroundColorSpan(Color.parseColor("#FFC9A84C")), 6, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }

        // رقم الإصدار من حزمة التطبيق نفسها، فيتحدّث تلقائيًا
        val versionName = try {
            packageManager.getPackageInfo(packageName, 0).versionName
        } catch (e: Exception) {
            null
        }
        findViewById<TextView>(R.id.appVersion).text = "الإصدار ${versionName ?: "—"}"

        // قائمة القراء: الاسم العربي يُعرض، والمجلد الإنجليزي يُحفظ
        val reciterSpinner = findViewById<Spinner>(R.id.reciterSpinner)
        reciterSpinner.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_item, Reciters.ALL.map { it.nameAr }
        ).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
        val currentFolder = AyahPlayer.reciter(this)
        reciterSpinner.setSelection(
            Reciters.ALL.indexOfFirst { it.folder == currentFolder }.coerceAtLeast(0)
        )

        findViewById<Button>(R.id.saveBtn).setOnClickListener {
            val editor = prefs.edit()
                .putInt(FontScale.keyFor(landscape), seek.progress + FontScale.MIN_PERCENT)
                .putInt(MainActivity.TAJWEED_MODE_KEY, options.indexOf(group.checkedRadioButtonId).coerceAtLeast(0))
                .putInt(Theme.KEY, selectedTheme)
                .putString(AyahPlayer.RECITER_KEY, Reciters.ALL[reciterSpinner.selectedItemPosition].folder)
                .putInt(MainActivity.SYSTEM_BARS_KEY, if (barsGroup.checkedRadioButtonId == R.id.barsPaper) 1 else 0)
                .putBoolean(MainActivity.KEEP_SCREEN_KEY, findViewById<android.widget.Switch>(R.id.keepScreenSwitch).isChecked)
            editor.putBoolean(MainActivity.navKey(landscape), navGroup.checkedRadioButtonId == R.id.navHorizontal)
            editor.putBoolean(MainActivity.twoPageKey(landscape), spreadGroup.checkedRadioButtonId == R.id.spreadTwo)
            editor.apply()
            finish()
        }
        findViewById<Button>(R.id.cancelBtn).setOnClickListener { finish() }
        findViewById<ImageButton>(R.id.backBtn).setOnClickListener { finish() }
    }

    /** يرسم صف الثيمات من جديد مع إبراز المختار */
    private fun renderThemes() {
        val row = findViewById<LinearLayout>(R.id.themeRow)
        row.removeAllViews()
        Theme.ALL.forEachIndexed { i, p ->
            val selected = i == selectedTheme
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setOnClickListener {
                    selectedTheme = i
                    renderThemes()
                }
            }
            val swatch = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(12f).toFloat()
                    setColor(Color.parseColor(p.bar))
                    setStroke(
                        dp(if (selected) 3f else 1f),
                        Color.parseColor(if (selected) "#FF0E4F3F" else "#FFBFCFC4")
                    )
                }
            }
            item.addView(swatch, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(44f)))
            item.addView(
                TextView(this).apply {
                    text = p.name
                    textSize = 12f
                    gravity = Gravity.CENTER
                    setTextColor(Color.parseColor("#FF1B1B1B"))
                    setTypeface(Typeface.DEFAULT, if (selected) Typeface.BOLD else Typeface.NORMAL)
                },
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(6f) }
            )
            row.addView(item, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(3f)
                marginEnd = dp(3f)
            })
        }
    }

    private fun dp(v: Float): Int = (v * resources.displayMetrics.density).toInt()

}
