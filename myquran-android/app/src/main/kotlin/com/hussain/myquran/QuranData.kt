package com.hussain.myquran

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * عنصر داخل السطر، كما في الخط الأصلي QCF4:
 * - W: كلمة برمز واحد في الخط (glyph)، ومعها نصها وخطها ورقم آيتها ومقاطع التجويد.
 * - E: علامة نهاية الآية (الزخرفة) برمزها.
 * - H: ترويسة السورة أو البسملة (من خط QBSML أو خط الصفحة).
 */
sealed class Tok {
    data class W(val glyph: String, val font: String, val ayah: Int, val text: String, val spans: List<Span> = emptyList(), val surah: Int = 0) : Tok()
    data class E(val glyph: String, val font: String, val ayah: Int, val surah: Int = 0) : Tok()
    data class H(val glyph: String, val font: String) : Tok()
}

/** رقم السورة للرمز (0 للترويسة) */
fun Tok.surahNo(): Int = when (this) { is Tok.W -> this.surah; is Tok.E -> this.surah; is Tok.H -> 0 }

/** رقم الآية للرمز (0 للترويسة) */
fun Tok.ayahNo(): Int = when (this) { is Tok.W -> this.ayah; is Tok.E -> this.ayah; is Tok.H -> 0 }

/** سطر من المصحف كما هو في الخط الأصلي */
data class QuranLine(val tokens: List<Tok>, val wrapped: Boolean = false)

/** سورة في الفهرس */
data class Surah(val number: Int, val name: String)

/** صفحة من المصحف (15 سطرًا) */
data class QuranPage(
    val number: Int,
    val surah: Surah,
    val juz: Int,
    val startsSurah: Boolean,
    val lines: List<QuranLine>
)

object QuranData {

    /** آخر صفحة في المصحف */
    const val LAST_PAGE = 604

    private const val NAMES =
        "الفاتحة|البقرة|آل عمران|النساء|المائدة|الأنعام|الأعراف|الأنفال|التوبة|يونس|هود|يوسف|الرعد|إبراهيم|الحجر|النحل|الإسراء|الكهف|مريم|طه|الأنبياء|الحج|المؤمنون|النور|الفرقان|الشعراء|النمل|القصص|العنكبوت|الروم|لقمان|السجدة|الأحزاب|سبإ|فاطر|يس|الصافات|ص|الزمر|غافر|فصلت|الشورى|الزخرف|الدخان|الجاثية|الأحقاف|محمد|الفتح|الحجرات|ق|الذاريات|الطور|النجم|القمر|الرحمن|الواقعة|الحديد|المجادلة|الحشر|الممتحنة|الصف|الجمعة|المنافقون|التغابن|الطلاق|التحريم|الملك|القلم|الحاقة|المعارج|نوح|الجن|المزمل|المدثر|القيامة|الإنسان|المرسلات|النبأ|النازعات|عبس|التكوير|الانفطار|المطففين|الانشقاق|البروج|الطارق|الأعلى|الغاشية|الفجر|البلد|الشمس|الليل|الضحى|الشرح|التين|العلق|القدر|البينة|الزلزلة|العاديات|القارعة|التكاثر|العصر|الهمزة|الفيل|قريش|الماعون|الكوثر|الكافرون|النصر|المسد|الإخلاص|الفلق|الناس"

    /** أسماء السور الـ 114 بالترتيب */
    val SURAHS: List<Surah> = NAMES.split("|").mapIndexed { i, n -> Surah(i + 1, n) }

    private var pages: Map<Int, QuranPage> = emptyMap()

    /** صفحة بداية كل سورة (من بيانات الملف) */
    private var starts: Map<Int, Int> = emptyMap()

    /** أول صفحة لكل آية، المفتاح: السورة * 1000 + الآية */
    private val ayahPage = HashMap<Int, Int>()

    /** عدد آيات كل سورة */
    private val ayahCounts = IntArray(115)

    private fun jsonSurah(a: JSONArray): Int = if (a.length() > 5) a.getInt(5) else 0

    /**
     * يقرأ assets/qcf_pages.json مرة واحدة (الصفحات 1 إلى 604) ويحسب ألوان التجويد على كلمات كل الصفحات.
     * بنية الصفحة: font، surah، juz، lines، وفي كل سطر "t": [النوع، الرمز، الخط، رقم_الآية، النص].
     * النوع: w كلمة، e نهاية آية، h ترويسة سورة، b بسملة.
     */
    fun load(context: Context) {
        if (pages.isNotEmpty()) return
        val text = context.assets.open("qcf_pages.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        val root = JSONObject(text)
        val pagesJson = root.getJSONObject("pages")
        val startsJson = root.getJSONObject("surahStart")

        // أولًا: نصوص الكلمات بالترتيب لحساب التجويد الذي يحتاج الكلمة التالية
        val words = ArrayList<String>()
        for (n in 1..LAST_PAGE) {
            val lines = pagesJson.getJSONObject(n.toString()).getJSONArray("lines")
            for (li in 0 until lines.length()) {
                val items = lines.getJSONObject(li).getJSONArray("t")
                for (ti in 0 until items.length()) {
                    val it = items.getJSONArray(ti)
                    if (it.getString(0) == "w") words.add(it.getString(4))
                }
            }
        }
        val spans = Tajweed.compute(words)

        // ثانيًا: بناء الصفحات
        val map = HashMap<Int, QuranPage>(LAST_PAGE * 2)
        var idx = 0
        for (n in 1..LAST_PAGE) {
            val p = pagesJson.getJSONObject(n.toString())
            val linesJson = p.getJSONArray("lines")
            val lines = (0 until linesJson.length()).map { li ->
                val items = linesJson.getJSONObject(li).getJSONArray("t")
                QuranLine((0 until items.length()).map { ti ->
                    val it = items.getJSONArray(ti)
                    val glyph = it.getString(1)
                    val font = it.getString(2)
                    when (it.getString(0)) {
                        "w" -> Tok.W(glyph, font, it.getInt(3), it.getString(4), spans[idx++], jsonSurah(it))
                        "e" -> Tok.E(glyph, font, it.getInt(3), jsonSurah(it))
                        else -> Tok.H(glyph, font)
                    }
                })
            }
            val surah = SURAHS[p.getInt("surah") - 1]
            val startsSurah = lines.any { l -> l.tokens.any { t -> t is Tok.H && t.font.contains("QBSML") } }
            map[n] = QuranPage(n, surah, p.getInt("juz"), startsSurah, lines)
            for (line in lines) for (t in line.tokens) {
                val s = t.surahNo()
                val a = t.ayahNo()
                if (s in 1..114 && a > 0) {
                    val key = s * 1000 + a
                    if (!ayahPage.containsKey(key)) ayahPage[key] = n
                    if (a > ayahCounts[s]) ayahCounts[s] = a
                }
            }
        }

        val st = HashMap<Int, Int>()
        val keys = startsJson.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            st[k.toInt()] = startsJson.getInt(k)
        }
        starts = st
        pages = map
    }

    /** صفحة بداية الآية، أو null إذا لم تتوفر */
    fun pageOfAyah(surah: Int, ayah: Int): Int? = ayahPage[surah * 1000 + ayah]

    /** عدد آيات السورة، أو 0 إذا لم تتوفر */
    fun ayahCount(surah: Int): Int = if (surah in 1..114) ayahCounts[surah] else 0

    /** الصفحة المطلوبة، أو null إذا لم تتوفر */
    fun page(n: Int): QuranPage? = pages[n]

    /** الصفحة التي تبدأ عندها السورة في الفهرس، أو null إذا لم تتوفر */
    fun startPageOf(surahNumber: Int): Int? = starts[surahNumber]

    /** أسماء الأجزاء الثلاثين */
    val JUZ_NAMES: List<String> = listOf(
        "الأول", "الثاني", "الثالث", "الرابع", "الخامس", "السادس", "السابع", "الثامن", "التاسع", "العاشر",
        "الحادي عشر", "الثاني عشر", "الثالث عشر", "الرابع عشر", "الخامس عشر", "السادس عشر", "السابع عشر",
        "الثامن عشر", "التاسع عشر", "العشرون", "الحادي والعشرون", "الثاني والعشرون", "الثالث والعشرون",
        "الرابع والعشرون", "الخامس والعشرون", "السادس والعشرون", "السابع والعشرون", "الثامن والعشرون",
        "التاسع والعشرون", "الثلاثون"
    )

    /** أول صفحة في الجزء المطلوب، أو null إذا لم تتوفر */
    fun juzStartPage(juz: Int): Int? = (1..LAST_PAGE).firstOrNull { pages[it]?.juz == juz }

    fun arabicDigits(n: Int): String = n.toString().map { '٠' + (it - '0') }.joinToString("")
}
