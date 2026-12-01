package com.hussain.myquran

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * نافذة علامات القراءة من الفهرس:
 * - الضغط على علامة ينقل إليها، وزر حذف لكل علامة مع تحذير.
 * - أسفل النافذة: نسخ احتياطي واستعادة.
 */
object BookmarksDialog {

    private const val CREAM = "#FFFBF5"
    private const val GOLD = "#C9A84C"
    private const val GREEN_DARK = "#FF0E4F3F"
    private const val GREEN = "#FF2E6B4A"
    private const val TEXT = "#FF1B1B1B"
    private const val MUTED = "#FF6B6B6B"
    private const val RED = "#FFC62828"

    fun show(activity: AppCompatActivity, onOpen: (Int) -> Unit, onBackup: () -> Unit, onRestore: () -> Unit) {
        val ctx: Context = activity
        val quranFont = try {
            Typeface.createFromAsset(activity.assets, "UthmanicHafs.ttf")
        } catch (e: Exception) {
            Typeface.DEFAULT
        }

        val root = panel(ctx)
        root.addView(label(ctx, "علامات القراءة", 22f, GREEN_DARK, Typeface.BOLD, quranFont))
        root.addView(label(ctx, "اضغط على علامة للانتقال إليها", 14f, MUTED, Typeface.NORMAL, null).apply {
            setPadding(0, dp(ctx, 4f), 0, dp(ctx, 4f))
        })
        root.addView(ornament(ctx))

        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        val scroll = ScrollView(ctx).apply {
            addView(container, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
            topMargin = dp(ctx, 8f)
        })

        val dialog = AlertDialog.Builder(ctx).setView(root).create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        fun rebuild() {
            container.removeAllViews()
            val marks = Bookmarks.all(ctx)
            if (marks.isEmpty()) {
                container.addView(label(ctx, "لا توجد علامات محفوظة بعد.", 16f, MUTED, Typeface.NORMAL, null).apply {
                    setPadding(0, dp(ctx, 24f), 0, dp(ctx, 24f))
                })
                return
            }
            for (m in marks) {
                container.addView(markRow(ctx, m, onTap = {
                    dialog.dismiss()
                    onOpen(m.page)
                }, onDelete = {
                    AlertDialog.Builder(ctx)
                        .setTitle("تحذير: حذف العلامة")
                        .setMessage("سيتم حذف علامة سورة ${QuranData.SURAHS[m.surah - 1].name} · آية ${QuranData.arabicDigits(m.ayah)} نهائيًا، ولا يمكن التراجع عن ذلك.")
                        .setPositiveButton("حذف") { _, _ ->
                            Bookmarks.remove(ctx, m)
                            Toast.makeText(ctx, "تم حذف العلامة", Toast.LENGTH_SHORT).show()
                            rebuild()
                        }
                        .setNegativeButton("إلغاء", null)
                        .show()
                }))
            }
        }
        rebuild()

        // أزرار النسخ الاحتياطي والاستعادة
        val actions = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        actions.addView(pill(ctx, "نسخ احتياطي", "#FFFFFFFF", GREEN_DARK, GREEN) {
            dialog.dismiss()
            onBackup()
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(ctx, 6f) })
        actions.addView(pill(ctx, "استعادة", "#FFFFFFFF", GREEN_DARK, GREEN) {
            dialog.dismiss()
            onRestore()
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(ctx, 6f) })
        root.addView(actions, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(ctx, 12f)
        })

        root.addView(pill(ctx, "إغلاق", GREEN, "#FFFFFFFF", GREEN) { dialog.dismiss() },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(ctx, 10f)
            })

        dialog.show()
        dialog.window?.setLayout(
            (ctx.resources.displayMetrics.widthPixels * 0.92).toInt(),
            (ctx.resources.displayMetrics.heightPixels * 0.8).toInt()
        )
    }

    /** صف علامة: معلوماتها، ثم زر حذف */
    private fun markRow(ctx: Context, m: Bookmarks.Mark, onTap: () -> Unit, onDelete: () -> Unit): LinearLayout {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(ctx, 14f), dp(ctx, 12f), dp(ctx, 10f), dp(ctx, 12f))
            background = frame(ctx, "#FFFFFFFF", GREEN, 14f)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(ctx, 10f) }
            setOnClickListener { onTap() }
        }
        val info = TextView(ctx).apply {
            text = "سورة ${QuranData.SURAHS[m.surah - 1].name} · آية ${QuranData.arabicDigits(m.ayah)}\n" +
                "صفحة ${QuranData.arabicDigits(m.page)} · ${dateOf(m.time)}"
            textSize = 15f
            setTextColor(Color.parseColor(TEXT))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val del = TextView(ctx).apply {
            text = "حذف"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            background = frame(ctx, RED, RED, 10f)
            setPadding(dp(ctx, 12f), dp(ctx, 8f), dp(ctx, 12f), dp(ctx, 8f))
            setOnClickListener { onDelete() }
        }
        row.addView(info)
        row.addView(del)
        return row
    }

    private fun dateOf(time: Long): String =
        SimpleDateFormat("d/M/yyyy HH:mm", Locale.ENGLISH).format(Date(time))

    private fun dp(ctx: Context, v: Float): Int = (v * ctx.resources.displayMetrics.density).toInt()

    private fun panel(ctx: Context): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(ctx, 20f), dp(ctx, 22f), dp(ctx, 20f), dp(ctx, 18f))
        background = frame(ctx, CREAM, GOLD, 24f)
    }

    private fun ornament(ctx: Context): TextView = TextView(ctx).apply {
        text = "━━━━━  ۞  ━━━━━"
        textSize = 14f
        gravity = Gravity.CENTER
        setTextColor(Color.parseColor(GOLD))
        setPadding(0, dp(ctx, 6f), 0, dp(ctx, 6f))
    }

    private fun pill(ctx: Context, labelText: String, fill: String, textColor: String, stroke: String, onTap: () -> Unit): TextView =
        TextView(ctx).apply {
            text = labelText
            textSize = 16f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor(textColor))
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            background = frame(ctx, fill, stroke, 14f)
            setPadding(0, dp(ctx, 12f), 0, dp(ctx, 12f))
            setOnClickListener { onTap() }
        }

    private fun label(ctx: Context, value: String, size: Float, color: String, style: Int, font: Typeface?): TextView =
        TextView(ctx).apply {
            text = value
            textSize = size
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor(color))
            setTypeface(font ?: Typeface.DEFAULT, style)
        }

    private fun frame(ctx: Context, fill: String, stroke: String, radiusDp: Float): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(ctx, radiusDp).toFloat()
            setColor(Color.parseColor(fill))
            setStroke(dp(ctx, 1.5f), Color.parseColor(stroke))
        }
}
