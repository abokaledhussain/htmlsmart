package com.hussain.myquran

import android.content.Context
import org.json.JSONArray
import java.util.zip.GZIPInputStream

/**
 * التفاسير السبعة. كل تفسير مُقسَّم في assets/tafsir/<اسم بلا نقاط>/<رقم السورة>.bin
 * وفيه مصفوفة نصوص: عنصر لكل آية (الآية n في الموضع n-1).
 */
object TafsirData {

    class Source(val id: String, val name: String)

    val SOURCES: List<Source> = listOf(
        Source("ar.muyassar", "التفسير الميسر"),
        Source("ar.jalalayn", "تفسير الجلالين"),
        Source("ar.saddi", "تفسير السعدي"),
        Source("ar.baghawi", "تفسير البغوي"),
        Source("ar.qurtubi", "تفسير القرطبي"),
        Source("ar.waseet", "التفسير الوسيط"),
        Source("ar.tanweer", "التحرير والتنوير")
    )

    /** اسم المجلد في الحزمة: بلا نقاط ولا امتداد، حتى تقبله أدوات البناء على الجهاز */
    private fun folderOf(sourceId: String): String = sourceId.removePrefix("ar.")

    /** نص تفسير آية معينة، أو null إن لم يتوفر */
    fun ayahText(context: Context, sourceId: String, surah: Int, ayah: Int): String? {
        val file = "tafsir/${folderOf(sourceId)}/$surah.bin"
        val json = GZIPInputStream(context.assets.open(file)).bufferedReader(Charsets.UTF_8).use { it.readText() }
        val arr = JSONArray(json)
        if (ayah < 1 || ayah > arr.length()) return null
        return arr.optString(ayah - 1).ifBlank { null }
    }
}
