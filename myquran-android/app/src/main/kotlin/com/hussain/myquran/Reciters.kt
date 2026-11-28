package com.hussain.myquran

/**
 * قائمة القراء المعروضة في الإعدادات.
 * الاسم العربي يظهر للمستخدم، واسم المجلد هو المستعمل في رابط everyayah.com.
 */
object Reciters {

    data class Reciter(val nameAr: String, val folder: String)

    val ALL: List<Reciter> = listOf(
        Reciter("محمود خليل الحصري", "Husary_64kbps"),
        Reciter("مشاري راشد العفاسي", "Alafasy_64kbps"),
        Reciter("عبد الباسط عبد الصمد (مرتل)", "Abdul_Basit_Murattal_64kbps"),
        Reciter("عبد الباسط عبد الصمد (مجود)", "Abdul_Basit_Mujawwad_128kbps"),
        Reciter("ماهر المعيقلي", "Maher_AlMuaiqly_64kbps"),
        Reciter("سعد الغامدي", "Ghamadi_40kbps"),
        Reciter("سعود الشريم", "Shuraym_64kbps"),
        Reciter("عبد الرحمن السديس", "Abdurrahmaan_As-Sudais_64kbps"),
        Reciter("علي الحذيفي", "Hudhaify_64kbps"),
        Reciter("أيمن سويد", "Ayman_Sowaid_64kbps"),
        Reciter("محمد صديق المنشاوي", "Minshawy_Murattal_128kbps"),
        Reciter("محمد الطبلاوي", "Mohammad_al_Tablaway_64kbps"),
    )

    /** القارئ الافتراضي: الحصري */
    const val DEFAULT_FOLDER = "Husary_64kbps"
}
