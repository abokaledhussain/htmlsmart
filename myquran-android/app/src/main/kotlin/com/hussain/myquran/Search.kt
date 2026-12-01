package com.hussain.myquran

/**
 * البحث في المصحف:
 * - رقم واحد: صفحة، مثل "255".
 * - رقمان: سورة وآية، مثل "2 255".
 * - اسم سورة: مثل "الكهف".
 * - كلمة من النص: تظهر نتائجها، وتُلوَّن كلماتها المطابقة بالأحمر في الصفحات.
 */
object Search {

    /** نتيجة واحدة: الصفحة التي تُفتح، والعنوان، والتفاصيل، وآيتها إن كانت لآية (0 لغيرها) */
    data class Result(
        val page: Int,
        val title: String,
        val subtitle: String,
        val surah: Int = 0,
        val ayah: Int = 0,
        /** ترتيب الظهور داخل الآية في هذه الصفحة (لبحث الكلمات) */
        val occurrence: Int = 0,
        /** موضع الكلمة المطابقة داخل العنوان (-1 إن لم يوجد) */
        val hitStart: Int = -1,
        val hitEnd: Int = -1
    )

    /** نتيجة البحث: القائمة، وإن كان بحثًا بالكلمة فالنص المطبّع لتلوينه */
    data class Outcome(val results: List<Result>, val wordQuery: String?)

    /** الكلمة المبحوث عنها الآن للتلوين بالأحمر، أو null */
    @Volatile
    var wordQuery: String? = null

    private const val MAX_RESULTS = 100
    private val DIACRITICS = Regex("[\\u064B-\\u065F\\u0670\\u06D6-\\u06ED\\u0640]")
    private val PAIR = Regex("^(\\d{1,3})\\s+(\\d{1,3})$")
    private val SINGLE = Regex("^\\d{1,3}$")
    private val ALEF_VARIANTS = Regex("[أإآٱ]")

    /** كلمة واحدة من المصحف مع صفحتها وآيتها ونصها المطبّع، تُبنى مرة واحدة عند أول بحث بالكلمة */
    private class IndexWord(val page: Int, val surah: Int, val ayah: Int, val text: String, val norm: String)

    private val wordIndex: List<IndexWord> by lazy {
        val out = ArrayList<IndexWord>()
        for (n in 1..QuranData.LAST_PAGE) {
            val page = QuranData.page(n) ?: continue
            for (line in page.lines) {
                for (t in line.tokens) {
                    if (t is Tok.W) out.add(IndexWord(n, t.surah, t.ayah, t.text, normalize(t.text)))
                }
            }
        }
        out
    }

    /** تطبيع للمقارنة: بدون تشكيل وتطويل، وتوحيد الألف والياء والتاء المربوطة */
    fun normalize(s: String): String = s
        .replace(DIACRITICS, "")
        .replace(ALEF_VARIANTS, "ا")
        .replace('ى', 'ي')
        .replace('ة', 'ه')
        .replace('ؤ', 'و')
        .replace('ئ', 'ي')
        .trim()

    /** هل الكلمة مطابقة لبحث الكلمات الجاري؟ */
    fun wordHit(text: String): Boolean {
        val q = wordQuery ?: return false
        return normalize(text).contains(q)
    }

    /** الأرقام العربية-الهندية إلى غربية، حتى تُفهم الأرقام المكتوبة بأي لوحة مفاتيح */
    private fun toWestern(s: String): String = s.map { c ->
        if (c in '٠'..'٩') ('0' + (c - '٠')) else c
    }.joinToString("")

    /** عدد الكلمات المعروضة قبل الكلمة المطابقة وبعدها في الجزء من الآية */
    private const val SNIPPET_WORDS = 6

    /** جزء من الآية حول الكلمة في الفهرس، مع موضع الكلمة فيه */
    private fun snippetAt(i: Int): Triple<String, Int, Int> {
        val w = wordIndex[i]
        var s = i
        while (s > 0 && wordIndex[s - 1].surah == w.surah && wordIndex[s - 1].ayah == w.ayah) s--
        var e = i
        while (e < wordIndex.size - 1 && wordIndex[e + 1].surah == w.surah && wordIndex[e + 1].ayah == w.ayah) e++
        val from = maxOf(s, i - SNIPPET_WORDS)
        val to = minOf(e, i + SNIPPET_WORDS)
        val sb = StringBuilder()
        if (from > s) sb.append("… ")
        var hitStart = -1
        var hitEnd = -1
        for (j in from..to) {
            if (j > from) sb.append(' ')
            if (j == i) hitStart = sb.length
            sb.append(wordIndex[j].text)
            if (j == i) hitEnd = sb.length
        }
        if (to < e) sb.append(" …")
        return Triple(sb.toString(), hitStart, hitEnd)
    }

    fun search(query: String): Outcome {
        val q = toWestern(query.trim())
        if (q.isEmpty()) return Outcome(emptyList(), null)

        PAIR.find(q)?.let { m ->
            val s = m.groupValues[1].toInt()
            val a = m.groupValues[2].toInt()
            if (s !in 1..114 || a !in 1..QuranData.ayahCount(s)) return Outcome(emptyList(), null)
            val p = QuranData.pageOfAyah(s, a) ?: return Outcome(emptyList(), null)
            val r = Result(p, "سورة ${QuranData.SURAHS[s - 1].name} · آية ${QuranData.arabicDigits(a)}", "صفحة ${QuranData.arabicDigits(p)}", s, a)
            return Outcome(listOf(r), null)
        }

        if (SINGLE.matches(q)) {
            val n = q.toInt()
            QuranData.page(n)?.let { page ->
                val r = Result(n, "صفحة ${QuranData.arabicDigits(n)}", "سورة ${page.surah.name}")
                return Outcome(listOf(r), null)
            }
        }

        val nq = normalize(q)

        val surahs = QuranData.SURAHS
            .filter { normalize(it.name).contains(nq) }
            .mapNotNull { s ->
                QuranData.startPageOf(s.number)?.let { p ->
                    Result(p, "سورة ${s.name}", "تبدأ من صفحة ${QuranData.arabicDigits(p)}")
                }
            }
        if (surahs.isNotEmpty()) return Outcome(surahs, null)

        // بحث بالكلمة: آية واحدة لكل نتيجة، ومعها أول صفحة تظهر فيها
        // كل ظهور للكلمة نتيجة مستقلة، مع جزء من الآية حوله حتى يختار المستخدم المطلوب
        val out = ArrayList<Result>()
        var key = -1
        var keyPage = -1
        var occ = 0
        for (i in wordIndex.indices) {
            val w = wordIndex[i]
            val k = w.surah * 1000 + w.ayah
            if (k != key || w.page != keyPage) {
                key = k
                keyPage = w.page
                occ = 0
            }
            if (!w.norm.contains(nq)) continue
            val (snippet, hs, he) = snippetAt(i)
            out.add(Result(
                w.page, snippet,
                "سورة ${QuranData.SURAHS[w.surah - 1].name} · آية ${QuranData.arabicDigits(w.ayah)}",
                w.surah, w.ayah, occ, hs, he
            ))
            occ++
            if (out.size >= MAX_RESULTS) return Outcome(out, nq)
        }
        return Outcome(out, nq)
    }
}
