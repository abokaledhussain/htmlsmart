package com.hussain.myquran

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

/**
 * نافذتان منبثقتان للتفسير:
 * 1) قائمة منسدلة لاختيار التفسير، وزر "عرض التفسير"، وصف فيه القراءة والعلامة جنبًا إلى جنب.
 * 2) نص تفسير الآية المختارة مع زر إغلاق.
 */
object TafsirDialog {

    private const val CREAM = "#FFFBF5"
    private const val GOLD = "#C9A84C"
    private const val GREEN_DARK = "#FF0E4F3F"
    private const val GREEN = "#FF2E6B4A"
    private const val TEXT = "#FF1B1B1B"
    private const val MUTED = "#FF6B6B6B"
    private const val AYAH_GREEN = "#FF1E8C3A"

    fun show(activity: AppCompatActivity, surah: Int, ayah: Int, page: Int, onPlay: (Int, Int) -> Unit) {
        val ctx: Context = activity
        val quranFont = try {
            Typeface.createFromAsset(activity.assets, "UthmanicHafs.ttf")
        } catch (e: Exception) {
            Typeface.DEFAULT
        }
        val ref = "سورة ${QuranData.SURAHS[surah - 1].name} · آية ${QuranData.arabicDigits(ayah)}"

        val root = panel(ctx)
        root.addView(label(ctx, "تفسير الآية", 22f, GREEN_DARK, Typeface.BOLD, quranFont))
        root.addView(label(ctx, ref, 14f, MUTED, Typeface.NORMAL, null).apply { setPadding(0, dp(ctx, 4f), 0, dp(ctx, 6f)) })
        root.addView(ornament(ctx))

        root.addView(TextView(ctx).apply {
            text = "اختر التفسير"
            textSize = 15f
            setTextColor(Color.parseColor(GREEN_DARK))
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.START
            setPadding(dp(ctx, 4f), dp(ctx, 8f), 0, dp(ctx, 6f))
        })

        val spinner = Spinner(ctx).apply {
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            adapter = ArrayAdapter(ctx, android.R.layout.simple_spinner_item, TafsirData.SOURCES.map { it.name }).apply {
                setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            }
            background = frame(ctx, "#FFFFFFFF", GREEN, 14f)
            setPadding(dp(ctx, 14f), dp(ctx, 12f), dp(ctx, 14f), dp(ctx, 12f))
        }
        root.addView(spinner, matchWrap())

        val dialog = AlertDialog.Builder(ctx).setView(root).create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        // العلامة والقراءة والمشاركة في صف واحد بثلاثة أزرار متساوية
        val actions = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        // إن كانت الآية محفوظة يظهر "إزالة العلامة" ويكون الضغط إزالةً
        val alreadySaved = Bookmarks.find(ctx, surah, ayah) != null
        actions.addView(actionButton(ctx, "🏷", if (alreadySaved) "إزالة العلامة" else "حفظ علامة") {
            if (Bookmarks.find(ctx, surah, ayah) != null) {
                Bookmarks.removeAyah(ctx, surah, ayah)
                Toast.makeText(ctx, "تمت إزالة العلامة", Toast.LENGTH_SHORT).show()
            } else {
                Bookmarks.add(ctx, surah, ayah, page)
                Toast.makeText(ctx, "تم حفظ العلامة", Toast.LENGTH_SHORT).show()
            }
            dialog.dismiss()
        }, weightParams(ctx))
        actions.addView(actionButton(ctx, "🔊", "قراءة") {
            dialog.dismiss()
            onPlay(surah, ayah)
        }, weightParams(ctx))
        actions.addView(actionButton(ctx, "📤", "مشاركة") {
            // مشاركة الآية وحدها: نصها ثم مرجعها، بدون التفسير
            shareText(activity, "${ayahPlainText(surah, ayah, page)}\n$ref", "مشاركة الآية")
        }, weightParams(ctx))
        root.addView(actions, matchWrap().apply { topMargin = dp(ctx, 14f) })

        root.addView(pill(ctx, "عرض التفسير", GREEN, "#FFFFFFFF", GREEN) {
            val src = TafsirData.SOURCES[spinner.selectedItemPosition]
            dialog.dismiss()
            showText(activity, src, surah, ayah, page, ref, quranFont)
        }, matchWrap().apply { topMargin = dp(ctx, 14f) })

        root.addView(label(ctx, "إلغاء", 16f, MUTED, Typeface.NORMAL, null).apply {
            setPadding(0, dp(ctx, 12f), 0, 0)
            setOnClickListener { dialog.dismiss() }
        })

        dialog.show()
        val w = (ctx.resources.displayMetrics.widthPixels * 0.9).toInt()
        dialog.window?.setLayout(w, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    /** نافذة نص التفسير: الآية بلون أخضر في الأعلى، ثم التفسير، ثم زرا النسخ والمشاركة */
    private fun showText(
        activity: AppCompatActivity,
        src: TafsirData.Source,
        surah: Int,
        ayah: Int,
        page: Int,
        ref: String,
        quranFont: Typeface
    ) {
        val ctx: Context = activity
        val ayahPlain = ayahPlainText(surah, ayah, page)

        val ayahView = TextView(ctx).apply {
            text = ayahPlain
            textSize = 22f
            typeface = quranFont
            gravity = Gravity.CENTER
            setLineSpacing(0f, 1.6f)
            setTextColor(Color.parseColor(AYAH_GREEN))
        }
        val ayahScroll = ScrollView(ctx).apply {
            addView(ayahView, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }

        val body = TextView(ctx).apply {
            text = "جارٍ التحميل…"
            textSize = 17f
            setLineSpacing(0f, 1.5f)
            setTextColor(Color.parseColor(TEXT))
            gravity = Gravity.START
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        val scroll = ScrollView(ctx).apply {
            addView(body, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            setPadding(dp(ctx, 4f), dp(ctx, 4f), dp(ctx, 4f), dp(ctx, 4f))
        }

        val root = panel(ctx)
        root.addView(label(ctx, src.name, 20f, GREEN_DARK, Typeface.BOLD, quranFont))
        root.addView(label(ctx, ref, 14f, MUTED, Typeface.NORMAL, null).apply { setPadding(0, dp(ctx, 4f), 0, dp(ctx, 4f)) })
        root.addView(ornament(ctx))
        root.addView(ayahScroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 0.4f).apply {
            topMargin = dp(ctx, 4f)
        })
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
            topMargin = dp(ctx, 8f)
        })

        val dialog = AlertDialog.Builder(ctx).setView(root).create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        // النص الكامل للنسخ والمشاركة: المرجع، ثم الآية، ثم التفسير المحمَّل
        var tafsirResult = ""
        fun fullText(): String = "$ref\n$ayahPlain\n\n$tafsirResult"

        val tools = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        tools.addView(iconButton(ctx, "📋", "نسخ") { copyToClipboard(ctx, fullText()) }, weightParams(ctx))
        tools.addView(iconButton(ctx, "📤", "مشاركة") { shareText(activity, fullText()) }, weightParams(ctx))
        root.addView(tools, matchWrap().apply { topMargin = dp(ctx, 12f) })

        root.addView(pill(ctx, "إغلاق", GREEN, "#FFFFFFFF", GREEN) { dialog.dismiss() },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(ctx, 12f)
            })

        dialog.show()
        val w = (ctx.resources.displayMetrics.widthPixels * 0.92).toInt()
        val h = (ctx.resources.displayMetrics.heightPixels * 0.8).toInt()
        dialog.window?.setLayout(w, h)

        Thread {
            val result = try {
                TafsirData.ayahText(ctx.applicationContext, src.id, surah, ayah)
                    ?: "لا يتوفر تفسير لهذه الآية في هذا الكتاب."
            } catch (t: Throwable) {
                "تعذّر تحميل التفسير.\nالملف: tafsir/${src.id.removePrefix("ar.")}/$surah.bin\nالخطأ: ${t.javaClass.name}\n${t.message ?: ""}"
            }
            activity.runOnUiThread {
                if (dialog.isShowing) {
                    tafsirResult = result
                    body.text = result
                }
            }
        }.start()
    }

    /** نص الآية كاملًا من الصفحة الحالية والمجاورتين (لأن الآية قد تمتد بين صفحتين) */
    private fun ayahPlainText(surah: Int, ayah: Int, page: Int): String {
        val parts = ArrayList<String>()
        for (p in (page - 1)..(page + 1)) {
            val qp = QuranData.page(p) ?: continue
            for (line in qp.lines) {
                for (t in line.tokens) {
                    if (t is Tok.W && t.surah == surah && t.ayah == ayah) parts.add(t.text)
                }
            }
        }
        return if (parts.isEmpty()) "" else parts.joinToString(" ") + " ﴿${QuranData.arabicDigits(ayah)}﴾"
    }

    /** زر أيقونة فقط، مع وصف للقارئ الصوتي */
    private fun iconButton(ctx: Context, icon: String, description: String, onTap: () -> Unit): TextView =
        TextView(ctx).apply {
            text = icon
            textSize = 22f
            gravity = Gravity.CENTER
            contentDescription = description
            background = frame(ctx, "#FFFFFFFF", GREEN, 14f)
            setPadding(0, dp(ctx, 10f), 0, dp(ctx, 10f))
            setOnClickListener { onTap() }
        }

    private fun copyToClipboard(ctx: Context, text: String) {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("tafsir", text))
        Toast.makeText(ctx, "تم النسخ", Toast.LENGTH_SHORT).show()
    }

    private fun shareText(activity: AppCompatActivity, text: String, title: String = "مشاركة التفسير") {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        activity.startActivity(Intent.createChooser(intent, title))
    }

    private fun dp(ctx: Context, v: Float): Int = (v * ctx.resources.displayMetrics.density).toInt()

    private fun matchWrap(): LinearLayout.LayoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    )

    /** نصف العرض لكل زر في صف الإجراءات، مع مسافة بينهما */
    private fun weightParams(ctx: Context): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = dp(ctx, 5f)
            marginEnd = dp(ctx, 5f)
        }

    /** زر إجراء: أيقونة فوق نص، داخل إطار أبيض */
    private fun actionButton(ctx: Context, icon: String, caption: String, onTap: () -> Unit): LinearLayout =
        LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = frame(ctx, "#FFFFFFFF", GREEN, 14f)
            setPadding(dp(ctx, 4f), dp(ctx, 12f), dp(ctx, 4f), dp(ctx, 12f))
            addView(TextView(ctx).apply {
                text = icon
                textSize = 24f
                gravity = Gravity.CENTER
            })
            addView(TextView(ctx).apply {
                text = caption
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(Color.parseColor(GREEN_DARK))
                setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            })
            setOnClickListener { onTap() }
        }

    /** الإطار الكريمي المستدير لكل نافذة */
    private fun panel(ctx: Context): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(ctx, 20f), dp(ctx, 22f), dp(ctx, 20f), dp(ctx, 18f))
        background = frame(ctx, CREAM, GOLD, 24f)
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

    private fun ornament(ctx: Context): TextView = TextView(ctx).apply {
        text = "━━━━━  ۞  ━━━━━"
        textSize = 14f
        gravity = Gravity.CENTER
        setTextColor(Color.parseColor(GOLD))
        setPadding(0, dp(ctx, 6f), 0, dp(ctx, 6f))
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
