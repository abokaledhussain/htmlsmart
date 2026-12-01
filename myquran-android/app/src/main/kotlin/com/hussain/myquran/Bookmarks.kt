package com.hussain.myquran

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * علامات القراءة: كل علامة تحفظ السورة والآية والصفحة ووقت الحفظ.
 * تُخزَّن في SharedPreferences بصيغة JSON، ويمكن أخذ نسخة احتياطية منها واستعادتها.
 */
object Bookmarks {

    private const val KEY = "bookmarks"
    private const val APP = "myquran"

    data class Mark(val surah: Int, val ayah: Int, val page: Int, val time: Long)

    /** نتيجة الاستعادة: عدد العلامات المضافة، أو رسالة خطأ */
    class ImportResult(val added: Int, val error: String?)

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(FontScale.PREFS, Context.MODE_PRIVATE)

    /** كل العلامات، الأحدث أولًا */
    fun all(ctx: Context): List<Mark> {
        val raw = prefs(ctx).getString(KEY, null) ?: return emptyList()
        return try {
            parseArray(JSONArray(raw)).sortedByDescending { it.time }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** يضيف علامة لآية؛ يعيد false إذا كانت الآية محفوظة مسبقًا */
    fun add(ctx: Context, surah: Int, ayah: Int, page: Int): Boolean {
        val current = all(ctx)
        if (current.any { it.surah == surah && it.ayah == ayah }) return false
        val list = current.toMutableList()
        list.add(Mark(surah, ayah, page, System.currentTimeMillis()))
        save(ctx, list)
        return true
    }

    /** يحذف علامة محددة */
    fun remove(ctx: Context, mark: Mark) {
        val list = all(ctx).filterNot { it.time == mark.time && it.surah == mark.surah && it.ayah == mark.ayah }
        save(ctx, list)
    }

    /** العلامة المحفوظة لآية، أو null إن لم تكن محفوظة */
    fun find(ctx: Context, surah: Int, ayah: Int): Mark? =
        all(ctx).firstOrNull { it.surah == surah && it.ayah == ayah }

    /** يحذف علامة الآية إن وُجدت */
    fun removeAyah(ctx: Context, surah: Int, ayah: Int) {
        save(ctx, all(ctx).filterNot { it.surah == surah && it.ayah == ayah })
    }

    /** نص النسخة الاحتياطية: اسم التطبيق والنسخة وقائمة العلامات */
    fun exportJson(ctx: Context): String {
        val root = JSONObject()
        root.put("app", APP)
        root.put("version", 1)
        root.put("bookmarks", toArray(all(ctx)))
        return root.toString(2)
    }

    /** يدمج العلامات من نسخة احتياطية، ويتخطى المكرر، ولا يحذف أي علامة حالية */
    fun importJson(ctx: Context, raw: String): ImportResult {
        val root = try {
            JSONObject(raw)
        } catch (e: Exception) {
            return ImportResult(0, "الملف ليس ملف علامات صالحًا.")
        }
        if (root.optString("app") != APP || !root.has("bookmarks")) {
            return ImportResult(0, "هذا الملف ليس نسخة علامات من هذا التطبيق.")
        }
        val incoming = try {
            parseArray(root.getJSONArray("bookmarks"))
        } catch (e: Exception) {
            return ImportResult(0, "محتوى الملف غير صالح.")
        }
        val list = all(ctx).toMutableList()
        var added = 0
        for (m in incoming) {
            if (list.any { it.surah == m.surah && it.ayah == m.ayah }) continue
            list.add(m)
            added++
        }
        save(ctx, list)
        return ImportResult(added, null)
    }

    private fun parseArray(arr: JSONArray): List<Mark> = (0 until arr.length()).mapNotNull { i ->
        try {
            val o = arr.getJSONObject(i)
            val m = Mark(o.getInt("surah"), o.getInt("ayah"), o.getInt("page"), o.getLong("time"))
            if (m.surah in 1..114 && m.ayah >= 1 && m.page in 1..QuranData.LAST_PAGE) m else null
        } catch (e: Exception) {
            null
        }
    }

    private fun toArray(list: List<Mark>): JSONArray {
        val arr = JSONArray()
        list.forEach { m ->
            arr.put(JSONObject().apply {
                put("surah", m.surah)
                put("ayah", m.ayah)
                put("page", m.page)
                put("time", m.time)
            })
        }
        return arr
    }

    private fun save(ctx: Context, list: List<Mark>) {
        prefs(ctx).edit().putString(KEY, toArray(list).toString()).apply()
    }
}
