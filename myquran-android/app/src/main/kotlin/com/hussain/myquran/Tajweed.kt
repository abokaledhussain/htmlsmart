package com.hussain.myquran

/** مقطع من كلمة يُلوَّن بلون حكم التجويد (فهرسه في النص الأصلي للكلمة، والنهاية غير شاملة) */
data class Span(val start: Int, val end: Int, val color: Int)

/**
 * تلوين أحكام التجويد بقواعد على النص العثماني (تقريبي):
 * - الغنة: النون والميم المشددتان (أخضر)
 * - القلقلة: ق ط ب ج د الساكنة (أزرق)
 * - المدود: حرف المد الأصلي (برتقالي)، والمد الذي بعده همزة أو عليه مدّة (أحمر)
 * الإدغام والإخفاء والإقلاب موقوفة حتى تتوفر بيانات موثوقة لها.
 */
object Tajweed {
    const val GHUNNA = 0xFF1E8C3A.toInt()
    const val QALQALA = 0xFF1565C0.toInt()
    const val MADD = 0xFFE65100.toInt()
    const val MADD_STRONG = 0xFFC62828.toInt()

    private const val SHADDA = 'ّ'
    private const val SUKUN = 'ْ'
    private const val SUKUN_SMALL = 'ۡ'
    private const val FATHA = 'َ'
    private const val DAMMA = 'ُ'
    private const val KASRA = 'ِ'
    private const val MADDAH = 'ٓ'
    private const val SUPER_ALEF = 'ٰ'
    private const val HAMZA_LETTERS = "ءأإؤئآ"
    private const val QALQALA_LETTERS = "قطبجد"

    private class Letter(val pos: Int, val ch: Char, val end: Int, val marks: String)

    private fun isMark(c: Char): Boolean =
        c in 'ً'..'ٟ' || c == SUPER_ALEF || c in 'ۖ'..'ۭ'

    private fun parse(w: String): List<Letter> {
        val out = ArrayList<Letter>()
        var i = 0
        while (i < w.length) {
            if (isMark(w[i])) { i++; continue }
            val start = i
            val ch = w[i]
            i++
            val mb = StringBuilder()
            while (i < w.length && isMark(w[i])) { mb.append(w[i]); i++ }
            out.add(Letter(start, ch, i, mb.toString()))
        }
        return out
    }

    private fun hasSukun(m: String) = m.indexOf(SUKUN) >= 0 || m.indexOf(SUKUN_SMALL) >= 0
    private fun hasTanween(m: String) = m.any { it in 'ً'..'ٍ' }
    private fun has(m: String, c: Char) = m.indexOf(c) >= 0

    /** أول حرف بعد الحرف k: داخل الكلمة، أو أول حرف من الكلمة التالية */
    private fun nextLetter(words: List<String>, wi: Int, letters: List<Letter>, k: Int): Char? {
        if (k + 1 < letters.size) return letters[k + 1].ch
        if (wi + 1 < words.size) {
            val nl = parse(words[wi + 1])
            if (nl.isNotEmpty()) return nl[0].ch
        }
        return null
    }

    /** يعيد لكل كلمة قائمة مقاطع التلوين */
    fun compute(words: List<String>): List<List<Span>> {
        return words.mapIndexed { wi, w ->
            val letters = parse(w)
            val spans = ArrayList<Span>()
            for (k in letters.indices) {
                val l = letters[k]
                val m = l.marks

                // الغنة: نون أو ميم مشددة
                if ((l.ch == 'ن' || l.ch == 'م') && has(m, SHADDA)) {
                    spans.add(Span(l.pos, l.end, Tajweed.GHUNNA))
                }

                // القلقلة: حروفها الساكنة
                if (l.ch in QALQALA_LETTERS && hasSukun(m)) {
                    spans.add(Span(l.pos, l.end, QALQALA))
                }

                // المدود: الألف بعد فتحة، والواو بعد ضمة، والياء بعد كسرة (بلا حركة)
                val prev = if (k > 0) letters[k - 1] else null
                val isMaddLetter = when {
                    prev == null -> false
                    (l.ch == 'ا' || l.ch == 'ى') && (m.isEmpty() || m == SUPER_ALEF.toString()) ->
                        has(prev.marks, FATHA)
                    l.ch == 'و' && m.isEmpty() -> has(prev.marks, DAMMA)
                    l.ch == 'ي' && m.isEmpty() -> has(prev.marks, KASRA)
                    else -> false
                }
                // آلِف المد الممدودة "آ" في أول الكلمة
                val isAlefMaddah = l.ch == 'آ' || has(m, MADDAH)
                if (isMaddLetter || isAlefMaddah) {
                    val nextCh = nextLetter(words, wi, letters, k)
                    val strong = nextCh != null && nextCh in HAMZA_LETTERS || isAlefMaddah
                    spans.add(Span(l.pos, l.end, if (strong) MADD_STRONG else MADD))
                }
            }
            spans
        }
    }
}
