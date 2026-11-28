package com.hussain.myquran

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import java.util.Locale

/**
 * تلاوة آية بآية من everyayah.com.
 * كل آية ملف مستقل بالرابط: https://everyayah.com/data/<القارئ>/SSSAAA.mp3
 * عند انتهاء الآية تنتقل تلقائيًا إلى التالية، ثم إلى أول آية في السورة التالية.
 */
object AyahPlayer {

    /** اسم مجلد القارئ الافتراضي في everyayah.com (الحصري) */
    const val DEFAULT_RECITER = Reciters.DEFAULT_FOLDER
    const val RECITER_KEY = "reciter"

    /** السورة والآية الحاليتان، أو -1 إن لم تكن هناك تلاوة */
    var surah = -1
        private set
    var ayah = -1
        private set

    var isPlaying = false
        private set

    /** رسالة الخطأ الأخيرة، أو null */
    var error: String? = null
        private set

    /** يُستدعى عند كل تغيّر: آية جديدة، تشغيل، إيقاف مؤقت، خطأ */
    var onChange: (() -> Unit)? = null

    val isActive: Boolean get() = surah > 0

    private var player: MediaPlayer? = null
    private var prepared = false
    private var appCtx: Context? = null

    /** رقم الطلب الحالي؛ أي رد من مشغل قديم يُتجاهل */
    private var token = 0

    /** القارئ المحفوظ في الإعدادات، أو الافتراضي */
    fun reciter(context: Context): String =
        context.getSharedPreferences(FontScale.PREFS, Context.MODE_PRIVATE)
            .getString(RECITER_KEY, null)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: DEFAULT_RECITER

    /** تشغيل الآية المحددة */
    fun play(context: Context, surah: Int, ayah: Int) {
        appCtx = context.applicationContext
        this.surah = surah
        this.ayah = ayah
        load()
    }

    /** إيقاف مؤقت أو استئناف */
    fun togglePause() {
        val mp = player ?: return
        if (!prepared) return
        try {
            if (mp.isPlaying) mp.pause() else mp.start()
            isPlaying = mp.isPlaying
        } catch (e: IllegalStateException) {
            // المشغل في حالة لا تسمح بالتغيير، نتجاهله
        }
        notifyChange()
    }

    /** الآية التالية (وتنتقل إلى السورة التالية عند نهاية السورة) */
    fun next() {
        if (!isActive) return
        val count = QuranData.ayahCount(surah)
        when {
            ayah < count -> ayah++
            surah < 114 && QuranData.ayahCount(surah + 1) > 0 -> {
                surah++
                ayah = 1
            }
            else -> {
                stop()
                return
            }
        }
        load()
    }

    /** الآية السابقة */
    fun previous() {
        if (!isActive) return
        when {
            ayah > 1 -> ayah--
            surah > 1 -> {
                surah--
                ayah = QuranData.ayahCount(surah).coerceAtLeast(1)
            }
            else -> return
        }
        load()
    }

    /** إيقاف التلاوة وإخفاء الشريط */
    fun stop() {
        release()
        token++
        surah = -1
        ayah = -1
        error = null
        notifyChange()
    }

    private fun load() {
        val ctx = appCtx ?: return
        release()
        val mine = ++token
        error = null
        val url = String.format(
            Locale.ROOT, "https://everyayah.com/data/%s/%03d%03d.mp3", reciter(ctx), surah, ayah
        )
        val mp = MediaPlayer()
        player = mp
        try {
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            mp.setOnPreparedListener { p ->
                if (mine != token) return@setOnPreparedListener
                prepared = true
                p.start()
                isPlaying = true
                notifyChange()
            }
            mp.setOnCompletionListener {
                if (mine == token) {
                    isPlaying = false
                    next()
                }
            }
            mp.setOnErrorListener { _, _, _ ->
                if (mine == token) fail()
                true
            }
            mp.setDataSource(url)
            mp.prepareAsync()
        } catch (e: Exception) {
            if (mine == token) fail()
        }
        notifyChange()
    }

    private fun fail() {
        release()
        error = "تعذّر تشغيل الآية، تأكد من الاتصال بالإنترنت أو من اسم القارئ في الإعدادات"
        notifyChange()
    }

    private fun release() {
        player?.let {
            try {
                it.reset()
                it.release()
            } catch (e: Exception) {
                // المشغل تالف أصلًا
            }
        }
        player = null
        prepared = false
        isPlaying = false
    }

    private fun notifyChange() {
        onChange?.invoke()
    }
}
