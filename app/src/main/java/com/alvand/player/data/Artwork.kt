package com.alvand.player.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** رنگ‌های استخراج‌شده از کاور (برای تم داینامیک) */
data class ArtColors(
    val vibrant: Int,
    val dark: Int,
    /** رنگ غالب تصویر — بهترین گزینه برای accent پس‌زمینه */
    val dominant: Int = vibrant,
    /** رنگ ملایم برای گرادیان */
    val muted: Int = dark,
    /** آیا کاور روشن است؟ (برای انتخاب رنگ متن روی آرت) */
    val isLight: Boolean = false
)

/** استخراج کاور امبدد آهنگ (با کش LRU بایتی + دان‌سمپل) */
object Artwork {

    // کش بایتی: ~1/8 حافظه اپ، مبنا بایت نه تعداد (۶۰ بیت‌مپ فول قبلاً OOM می‌داد)
    private val bitmapCache: LruCache<Long, Bitmap> = object : LruCache<Long, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 8).toInt().coerceAtMost(32 * 1024 * 1024)
    ) {
        override fun sizeOf(key: Long, value: Bitmap): Int = value.byteCount.coerceAtLeast(1)
    }
    private val colorCache: LruCache<Long, ArtColors> = object : LruCache<Long, ArtColors>(120) {
        override fun sizeOf(key: Long, value: ArtColors): Int = 1
    }
    // نسخهٔ تارِ کوچک برای بکگراند — یک‌بار ساخته و کش می‌شود تا Modifier.blur هر فریم روی GPU نچرخد
    private val blurCache: LruCache<Long, Bitmap> = object : LruCache<Long, Bitmap>(16) {
        override fun sizeOf(key: Long, value: Bitmap): Int = value.byteCount.coerceAtLeast(1)
    }
    // منفی‌کش با انقضا تا آهنگ بدون کاور هر بار retriever باز نکند
    private val negativeCache = LinkedHashMap<Long, Long>()
    private const val NEGATIVE_TTL_MS = 10 * 60 * 1000L
    private val mutex = Mutex()

    private fun isNegativeCached(id: Long): Boolean = synchronized(negativeCache) {
        val t = negativeCache[id] ?: return false
        if (System.currentTimeMillis() - t > NEGATIVE_TTL_MS) {
            negativeCache.remove(id)
            return false
        }
        true
    }

    suspend fun load(song: Song, ctx: Context, maxSizePx: Int = 512): Bitmap? = withContext(Dispatchers.IO) {
        mutex.withLock {
            bitmapCache.get(song.id)?.let { return@withContext it }
        }
        if (isNegativeCached(song.id)) return@withContext null
        if (song.isRemote) {
            // استریم https: کاور امبدد را یک‌بار از خود استریم می‌خوانیم (ID3/APIC)
            // با منفی‌کش ۱۰ دقیقه‌ای که لینک‌های بدون کاور هر بار شبکه باز نکنند
            val bmp = decodeRemote(song.uri, maxSizePx)
            mutex.withLock {
                if (bmp != null) bitmapCache.put(song.id, bmp)
                else synchronized(negativeCache) { negativeCache[song.id] = System.currentTimeMillis() }
            }
            return@withContext bmp
        }
        val bmp: Bitmap? = decodeEmbedded(ctx, song.uri, maxSizePx)
        mutex.withLock {
            if (bmp != null) bitmapCache.put(song.id, bmp)
            else synchronized(negativeCache) { negativeCache[song.id] = System.currentTimeMillis() }
        }
        bmp
    }

    /**
     * نسخهٔ تار و ریز کاور برای بکگراند سینمایی. به‌جای blur کردن هر فریم لایهٔ
     * فول‌اسکرین در کامپوز (که روی GPUهای ضعیف کل UI را لگ می‌داد)، بیت‌مپ کوچک
     * یک‌بار روی IO تار می‌شود و در UI فقط بزرگ‌نمایی می‌شود — نتیجهٔ بصری یکسان.
     */
    suspend fun loadBlurred(song: Song, ctx: Context, sizePx: Int = 96): Bitmap? {
        blurCache.get(song.id)?.let { return it }
        if (isNegativeCached(song.id)) return null
        return withContext(Dispatchers.IO) {
            val src = load(song, ctx, maxSizePx = sizePx)
                ?: return@withContext null
            val out = runCatching { blurSmall(src, radius = sizePx / 5f) }.getOrNull()
            if (out != null) blurCache.put(song.id, out)
            out
        }
    }

    /** تار کردن بیت‌مپ کوچک با BlurMaskFilter؛ کادر مقصد بزرگ‌تر از منبع است تا لبهٔ تیره نیفتد */
    private fun blurSmall(src: Bitmap, radius: Float): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val pad = radius
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            maskFilter = BlurMaskFilter(radius, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawBitmap(
            src, null,
            RectF(-pad, -pad, src.width + pad.toFloat(), src.height + pad.toFloat()),
            paint
        )
        return out
    }

    /** کاور امبدد از استریم https — فقط برای https (محدودیت منفی‌کش مانع اسپم شبکه می‌شود) */
    private fun decodeRemote(uri: Uri, maxSizePx: Int): Bitmap? = runCatching {
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "https") return null
        val mmr = MediaMetadataRetriever()
        try {
            mmr.setDataSource(uri.toString(), HashMap())
            val data = mmr.embeddedPicture ?: return null
            decodeDownsampled(data, maxSizePx)
        } finally {
            runCatching { mmr.release() }
        }
    }.getOrNull()

    /** دیکد بایت‌ها با دان‌سمپل تا بیت‌مپ بزرگ روی حافظه ننشیند */
    private fun decodeDownsampled(data: ByteArray, maxSizePx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxSizePx && bounds.outHeight / (sample * 2) >= maxSizePx) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(data, 0, data.size, opts)
    }

    /**
     * کاور امبدد یک URI خام — برای ویجت، که به‌جای Song فقط مسیر فایل را دارد.
     * عمداً بدون کش و فقط برای طرح‌های محلی: برای https عمداً null می‌دهد تا
     * باز کردن اتصال شبکه از مسیر ویجت ممکن نباشد.
     */
    suspend fun loadForWidget(uri: Uri?, ctx: Context, maxSizePx: Int = 200): Bitmap? {
        if (uri == null) return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "content" && scheme != "file" && scheme != "android.resource") return null
        return withContext(Dispatchers.IO) { decodeEmbedded(ctx, uri, maxSizePx) }
    }

    /**
     * کاور برای ویجت: برش مرکزی به نسبت ویجت + گردکردن گوشه‌های بیرونی.
     * گوشه‌ها داخل خود بیت‌مپ گرد می‌شوند چون `clipToOutline` در XML فقط API 31+ است
     * و ویجت روی API 23 به بالا اجرا می‌شود. [roundStart] برای RTL گوشه‌ها را
     * به سمت راست می‌برد تا با جای واقعی کاور در چیدمان آینه‌ای بخواند.
     */
    suspend fun widgetArt(
        uri: Uri?,
        ctx: Context,
        targetW: Int,
        targetH: Int,
        cornerRadiusPx: Int,
        roundStart: Boolean = false
    ): Bitmap? {
        val decoded = loadForWidget(uri, ctx, maxSizePx = 512) ?: return null
        val w = targetW.coerceAtLeast(1)
        val h = targetH.coerceAtLeast(1)
        return runCatching {
            // برش مرکزی به نسبت هدف
            val scale = maxOf(w.toFloat() / decoded.width, h.toFloat() / decoded.height)
            val srcW = (w / scale).toInt().coerceIn(1, decoded.width)
            val srcH = (h / scale).toInt().coerceIn(1, decoded.height)
            val srcLeft = ((decoded.width - srcW) / 2).coerceIn(0, decoded.width - srcW)
            val srcTop = ((decoded.height - srcH) / 2).coerceIn(0, decoded.height - srcH)
            val cropped = Bitmap.createBitmap(decoded, srcLeft, srcTop, srcW, srcH)

            // ماسک با addRoundRect و drawPath با پرچم ضدلبه‌دندانه ساخته می‌شود؛
            // clipPath لبهٔ پله‌ای می‌داد
            val r = cornerRadiusPx.toFloat().coerceAtMost(minOf(w, h) / 2f)
            val radii = if (roundStart) {
                // گوشه‌های سمت راست (چیدمان RTL)
                floatArrayOf(0f, 0f, r, r, r, r, 0f, 0f)
            } else {
                // گوشه‌های سمت چپ (چیدمان LTR)
                floatArrayOf(r, r, 0f, 0f, 0f, 0f, r, r)
            }
            val mask = Path().apply {
                addRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), radii, Path.Direction.CW)
            }

            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            canvas.drawPath(
                mask,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE }
            )
            canvas.drawBitmap(
                cropped,
                null,
                RectF(0f, 0f, w.toFloat(), h.toFloat()),
                Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
                }
            )
            if (cropped !== decoded) runCatching { cropped.recycle() }
            out
        }.getOrNull()
    }

    /** استخراج و دان‌سمپل کاور امبدد؛ همهٔ حالت‌های خطا را به null تبدیل می‌کند */
    private fun decodeEmbedded(ctx: Context, uri: Uri, maxSizePx: Int): Bitmap? = try {
        val mmr = MediaMetadataRetriever()
        try {
            mmr.setDataSource(ctx, uri)
            val raw = mmr.embeddedPicture ?: return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(raw, 0, raw.size, bounds)
            var sample = 1
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
            while (maxDim / (sample * 2) >= maxSizePx && sample < 8) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeByteArray(raw, 0, raw.size, opts)
        } finally {
            runCatching { mmr.release() }
        }
    } catch (e: OutOfMemoryError) {
        Log.w("Artwork", "OOM decoding cover", e)
        null
    } catch (e: Exception) {
        Log.d("Artwork", "load failed", e)
        null
    }

    /** پالت رنگی کاور (null اگر کاوری نباشد) — از همان بیت‌مپ کش استفاده می‌کند، دوباره دیکد نمی‌کند */
    suspend fun colors(song: Song, ctx: Context): ArtColors? = withContext(Dispatchers.IO) {
        mutex.withLock { colorCache.get(song.id)?.let { return@withContext it } }
        // load خودش کش دارد، پس فراخوانی دوگانه ArtImage + colors فقط یک‌بار دیکد می‌کند
        // برای پالت نسخه کوچک کافی است (سریع‌تر + کم‌حافظه)
        val bmp = load(song, ctx, maxSizePx = 256) ?: return@withContext null
        val c = try {
            // روی بیت‌مپ کوچک اسکیل‌شده پالت بگیر تا کند نشود
            val small = if (maxOf(bmp.width, bmp.height) > 256) {
                Bitmap.createScaledBitmap(bmp, 128, 128, true)
            } else bmp
            val p = androidx.palette.graphics.Palette.from(small).generate()
            if (small !== bmp) runCatching { small.recycle() }
            val black = android.graphics.Color.BLACK
            val vibrant = p.getVibrantColor(p.getDominantColor(black))
            val dark = p.getDarkVibrantColor(p.getDarkMutedColor(black))
            val dominant = p.getDominantColor(vibrant)
            val muted = p.getMutedColor(dark)
            val r = android.graphics.Color.red(dominant)
            val g = android.graphics.Color.green(dominant)
            val b = android.graphics.Color.blue(dominant)
            val luminance = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0
            ArtColors(
                vibrant = vibrant,
                dark = dark,
                dominant = dominant,
                muted = muted,
                isLight = luminance > 0.6
            )
        } catch (e: Exception) {
            Log.d("Artwork", "palette failed", e)
            null
        } catch (e: OutOfMemoryError) {
            null
        }
        if (c != null) mutex.withLock { colorCache.put(song.id, c) }
        c
    }

    fun clear() {
        runCatching { bitmapCache.evictAll() }
        runCatching { colorCache.evictAll() }
        runCatching { blurCache.evictAll() }
        synchronized(negativeCache) { negativeCache.clear() }
    }
}
