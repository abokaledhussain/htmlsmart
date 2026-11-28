package com.hussain.myquran

import android.content.Context
import android.util.TypedValue

/**
 * يحوّل النسبة المئوية (1% إلى 200%) إلى حجم الخط.
 * 50% هي الحجم العادي (ملء عرض الشاشة)، و200% أكبر أربع مرات منه.
 */
object FontScale {
    const val MIN_PERCENT = 1
    const val MAX_PERCENT = 200
    const val DEFAULT_PERCENT = 50
    const val PHONE_DEFAULT_PERCENT = 40
    private const val MIN_SP = 14f
    private const val MAX_SP = 56f
    const val PREFS = "myquran"
    const val KEY = "fontPercent"
    /** حجم الاتجاه العرضي له مفتاح منفصل، والطولي يحتفظ بالمفتاح القديم */
    const val LANDSCAPE_KEY = "fontPercentLandscape"

    fun spFor(percent: Int): Float {
        val p = percent.coerceIn(MIN_PERCENT, MAX_PERCENT)
        return MIN_SP + (MAX_SP - MIN_SP) * (p - MIN_PERCENT) / (MAX_PERCENT - MIN_PERCENT)
    }

    /**
     * نسبة الحجم من حجم الملء: 1% = 0.3، 50% = 1 (ملء الصفحة)، 200% = 4.
     * من 1% إلى 50% يرتفع الحجم بخطوة 0.7، ومن 50% إلى 200% بخطوة 3.
     */
    fun scaleFor(percent: Int): Float {
        val p = percent.coerceIn(MIN_PERCENT, MAX_PERCENT)
        return if (p <= DEFAULT_PERCENT) {
            0.3f + 0.7f * (p - MIN_PERCENT).toFloat() / (DEFAULT_PERCENT - MIN_PERCENT)
        } else {
            1f + 3f * (p - DEFAULT_PERCENT).toFloat() / (MAX_PERCENT - DEFAULT_PERCENT)
        }
    }

    fun pxFor(context: Context, percent: Int): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, spFor(percent), context.resources.displayMetrics)

    /** الافتراضي حسب الشاشة: الجوال أصغر قليلًا، والجهاز اللوحي 50٪ */
    fun defaultPercent(context: Context): Int =
        if (context.resources.configuration.smallestScreenWidthDp >= 600) DEFAULT_PERCENT else PHONE_DEFAULT_PERCENT

    fun savedPercent(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getInt(KEY, defaultPercent(context)).coerceIn(MIN_PERCENT, MAX_PERCENT)

    /** مفتاح حجم الخط للاتجاه المعطى */
    fun keyFor(landscape: Boolean): String = if (landscape) LANDSCAPE_KEY else KEY

    /**
     * حجم الاتجاه: العرضي يبدأ من 50% (ملء عمود الصفحة في وضع صفحتين)،
     * والطولي يبقى على الحجم الذي اختاره المستخدم.
     */
    fun savedPercentFor(context: Context, landscape: Boolean): Int =
        if (landscape) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getInt(LANDSCAPE_KEY, DEFAULT_PERCENT).coerceIn(MIN_PERCENT, MAX_PERCENT)
        } else {
            savedPercent(context)
        }
}
