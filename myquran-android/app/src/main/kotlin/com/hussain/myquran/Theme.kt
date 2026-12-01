package com.hussain.myquran

import android.content.Context

/** ألوان ثيم القراءة: الشاشة، والشريط، والصفحة، والنص، والتظليل، والخفيف، والفاصل */
data class Palette(
    val name: String,
    val screen: String,
    val bar: String,
    val page: String,
    val ink: String,
    val highlight: String,
    val muted: String,
    val divider: String
)

object Theme {
    const val KEY = "theme"

    val ALL: List<Palette> = listOf(
        Palette("أخضر هادئ", "#FFF4F9F2", "#FF8FBFA0", "#FFF4F9F2", "#FF1B1B1B", "#FFE2EFDF", "#FF333333", "#FFE6F0E8"),
        Palette("ورقي", "#FFF7F0E1", "#FFA67C52", "#FFF7F0E1", "#FF3B2A1A", "#FFEAD9B8", "#FF6B4F32", "#FFE8DCC4"),
        Palette("ليلي", "#FF1C2420", "#FF2E4A3D", "#FF1C2420", "#FFE6EDE8", "#FF2F4A3D", "#FFB8C7BE", "#FF2A3530"),
        Palette("سماوي", "#FFEEF5FA", "#FF5B8DB8", "#FFEEF5FA", "#FF1B2A38", "#FFD5E6F3", "#FF34506A", "#FFD8E6F0"),
        Palette("ذهبي فاتح", "#FFFBF7EC", "#FFB8963E", "#FFFBF7EC", "#FF2B2110", "#FFF1E6C4", "#FF6B5A2E", "#FFEADFC4")
    )

    /** رقم الثيم المحفوظ (0 هو الافتراضي) */
    fun index(ctx: Context): Int =
        ctx.getSharedPreferences(FontScale.PREFS, Context.MODE_PRIVATE)
            .getInt(KEY, 0).coerceIn(0, ALL.size - 1)

    fun current(ctx: Context): Palette = ALL[index(ctx)]
}
