package com.ross.livemedia.media

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.service.notification.StatusBarNotification
import android.util.LruCache
import com.ross.livemedia.utils.Logger
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

data class CachedArtwork(
    val bitmap: Bitmap?,
    val accentColor: Int?
)

data class SourceMediaActions(
    val previousIntent: PendingIntent? = null,
    val playPauseIntent: PendingIntent? = null,
    val nextIntent: PendingIntent? = null,
    val rewindIntent: PendingIntent? = null,
    val fastForwardIntent: PendingIntent? = null,
)

/**
 * Memory-bounded artwork, source icon & trusted PendingIntent cache tuned for Android 18 MemoryLimiter.
 */
class AlbumArtCache(private val context: Context) {
    private val logger = Logger("AlbumArtCache")

    private val artworkCache = LruCache<String, CachedArtwork>(MAX_ARTWORK_ENTRIES)
    private val failedUris = Collections.synchronizedSet(LinkedHashSet<String>())
    private val sourceSmallIconCache = LruCache<String, Icon>(MAX_ICON_ENTRIES)
    private val sourceColorCache = LruCache<String, Int>(MAX_ICON_ENTRIES)
    private val sourceActionsCache = ConcurrentHashMap<String, SourceMediaActions>()

    fun getOrLoadArtwork(state: MusicState): CachedArtwork {
        val key = state.artCacheKey
        artworkCache.get(key)?.let { return it }

        val rawBitmap = state.albumArt ?: loadBitmapFromUri(state.albumArtUri)
        val scaledBitmap = rawBitmap?.let { downscaleBitmap(it, TARGET_ART_PX) }
        val accent = scaledBitmap?.let { extractAccentColor(it) }

        val entry = CachedArtwork(bitmap = scaledBitmap, accentColor = accent)
        if (scaledBitmap != null || state.albumArtUri == null) {
            artworkCache.put(key, entry)
        }
        return entry
    }

    /**
     * Call on a background (IO) thread to avoid cross-package resource loading on the Main thread.
     */
    fun cacheSourceNotificationInfo(sbn: StatusBarNotification): Boolean {
        val packageName = sbn.packageName
        val notification = sbn.notification ?: return false

        if (notification.color != 0) {
            sourceColorCache.put(packageName, notification.color)
        }

        val smallIcon = notification.smallIcon
        if (smallIcon != null && sourceSmallIconCache.get(packageName) == null) {
            try {
                val pkgContext = context.createPackageContext(packageName, 0)
                val drawable = smallIcon.loadDrawable(pkgContext)?.mutate()
                if (drawable != null) {
                    val size = SMALL_ICON_PX
                    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bitmap)
                    val iw = drawable.intrinsicWidth
                    val ih = drawable.intrinsicHeight
                    if (iw > 0 && ih > 0 && iw != ih) {
                        val scale = minOf(size.toFloat() / iw, size.toFloat() / ih)
                        val drawW = (iw * scale).toInt().coerceAtLeast(1)
                        val drawH = (ih * scale).toInt().coerceAtLeast(1)
                        val left = (size - drawW) / 2
                        val top = (size - drawH) / 2
                        drawable.setBounds(left, top, left + drawW, top + drawH)
                    } else {
                        drawable.setBounds(0, 0, size, size)
                    }
                    drawable.colorFilter = PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN)
                    drawable.draw(canvas)
                    sourceSmallIconCache.put(packageName, Icon.createWithBitmap(bitmap))
                }
            } catch (e: Exception) {
                logger.info("Fallback to built-in icon for $packageName: ${e.message}")
            }
        }

        val extractedActions = extractSourceMediaActions(notification)
        val previous = sourceActionsCache.put(packageName, extractedActions)
        return previous != extractedActions
    }

    fun clearPackageActions(packageName: String) {
        sourceActionsCache.remove(packageName)
    }

    fun getSourceSmallIcon(packageName: String): Icon? = sourceSmallIconCache.get(packageName)

    fun getSourceColor(packageName: String): Int? = sourceColorCache.get(packageName)

    fun getSourceActions(packageName: String): SourceMediaActions? = sourceActionsCache[packageName]

    fun clearArtwork() {
        artworkCache.evictAll()
        failedUris.clear()
    }

    fun clearAll() {
        clearArtwork()
        sourceSmallIconCache.evictAll()
        sourceColorCache.evictAll()
        sourceActionsCache.clear()
    }

    private fun rememberFailedUri(uri: String) {
        synchronized(failedUris) {
            if (failedUris.size >= MAX_FAILED_URIS) {
                failedUris.iterator().let { if (it.hasNext()) { it.next(); it.remove() } }
            }
            failedUris.add(uri)
        }
    }

    private fun extractSourceMediaActions(notification: Notification): SourceMediaActions {
        val actions = notification.actions ?: return SourceMediaActions()
        if (actions.isEmpty()) return SourceMediaActions()

        var prev: PendingIntent? = null
        var playPause: PendingIntent? = null
        var next: PendingIntent? = null
        var rewind: PendingIntent? = null
        var fastForward: PendingIntent? = null

        for (action in actions) {
            val pi = action.actionIntent ?: continue
            val semantic = action.semanticAction
            if (semantic == Notification.Action.SEMANTIC_ACTION_PLAY ||
                semantic == Notification.Action.SEMANTIC_ACTION_PAUSE
            ) {
                if (playPause == null) playPause = pi
                continue
            }

            val title = action.title?.toString()?.lowercase()?.trim().orEmpty()
            when {
                isPlayPauseTitle(title) -> if (playPause == null) playPause = pi
                isPreviousTitle(title) -> if (prev == null) prev = pi
                isNextTitle(title) -> if (next == null) next = pi
                isRewindTitle(title) -> if (rewind == null) rewind = pi
                isFastForwardTitle(title) -> if (fastForward == null) fastForward = pi
            }
        }

        val compact = notification.extras?.getIntArray(Notification.EXTRA_COMPACT_ACTIONS)
        if (compact != null && compact.size == 3) {
            if (prev == null) prev = actions.getOrNull(compact[0])?.actionIntent
            if (playPause == null) playPause = actions.getOrNull(compact[1])?.actionIntent
            if (next == null) next = actions.getOrNull(compact[2])?.actionIntent
        }

        return SourceMediaActions(
            previousIntent = prev,
            playPauseIntent = playPause,
            nextIntent = next,
            rewindIntent = rewind,
            fastForwardIntent = fastForward,
        )
    }

    private fun isPlayPauseTitle(t: String): Boolean =
        t.contains("pause") || t.contains("play") || t.contains("resume") ||
            t.contains("пауз") || t.contains("игра") || t.contains("воспр") ||
            t.contains("wiederg") || t.contains("lire") || t.contains("reproduc")

    private fun isPreviousTitle(t: String): Boolean =
        t.contains("prev") || t.contains("назад") || t.contains("предыдущ") ||
            t.contains("précéd") || t.contains("zurück") || t.contains("anterior")

    private fun isNextTitle(t: String): Boolean =
        t.contains("next") || t.contains("впер") || t.contains("следующ") ||
            t.contains("suiv") || t.contains("weiter") || t.contains("siguien")

    private fun isRewindTitle(t: String): Boolean =
        t.contains("rewind") || t.contains("replay") || t.contains("backward") ||
            t.contains("перемот")

    private fun isFastForwardTitle(t: String): Boolean =
        t.contains("forward") || t.contains("fast")

    private fun loadBitmapFromUri(uri: Uri?): Bitmap? {
        if (uri == null) return null
        val uriString = uri.toString()
        if (failedUris.contains(uriString)) return null

        return try {
            when (uri.scheme?.lowercase()) {
                "content", "file", "android.resource" -> {
                    val source = ImageDecoder.createSource(context.contentResolver, uri)
                    ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                        val maxDim = maxOf(info.size.width, info.size.height)
                        if (maxDim > TARGET_ART_PX) {
                            val scale = TARGET_ART_PX.toFloat() / maxDim.toFloat()
                            decoder.setTargetSize(
                                (info.size.width * scale).toInt().coerceAtLeast(1),
                                (info.size.height * scale).toInt().coerceAtLeast(1)
                            )
                        }
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    }
                }
                "http", "https" -> downloadBitmapBounded(uriString)
                else -> null
            }
        } catch (e: SecurityException) {
            rememberFailedUri(uriString)
            logger.info("No URI read permission for $uriString")
            null
        } catch (e: Exception) {
            logger.e("Failed decoding album art $uriString", e)
            null
        }
    }

    private fun downloadBitmapBounded(urlStr: String): Bitmap? {
        val connection = (URL(urlStr).openConnection() as? HttpURLConnection) ?: return null
        return try {
            connection.connectTimeout = 3500
            connection.readTimeout = 3500
            connection.instanceFollowRedirects = true
            connection.connect()
            if (connection.responseCode !in 200..299) return null
            if (connection.contentLengthLong > MAX_DOWNLOAD_BYTES) return null

            val bytes = connection.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_DOWNLOAD_BYTES) return null
                    out.write(buf, 0, read)
                }
                out.toByteArray()
            }

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val sampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, TARGET_ART_PX)
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        } finally {
            connection.disconnect()
        }
    }

    private fun downscaleBitmap(source: Bitmap, maxDim: Int): Bitmap {
        if (source.isRecycled) return source
        // Hardware bitmaps cannot be drawn on a software Canvas or sampled via getPixels()
        val softwareSource = if (source.config == Bitmap.Config.HARDWARE) {
            source.copy(Bitmap.Config.ARGB_8888, false) ?: return source
        } else {
            source
        }

        val w = softwareSource.width
        val h = softwareSource.height
        if (w <= maxDim && h <= maxDim) {
            return if (softwareSource.config == Bitmap.Config.ARGB_8888) {
                softwareSource
            } else {
                val converted = softwareSource.copy(Bitmap.Config.ARGB_8888, false)
                if (softwareSource !== source) softwareSource.recycle()
                converted
            }
        }
        val ratio = minOf(maxDim.toFloat() / w.coerceAtLeast(1), maxDim.toFloat() / h.coerceAtLeast(1))
        val targetW = (w * ratio).toInt().coerceAtLeast(1)
        val targetH = (h * ratio).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(softwareSource, targetW, targetH, true)
        if (softwareSource !== source && softwareSource !== scaled) {
            softwareSource.recycle()
        }
        return if (scaled.config != Bitmap.Config.ARGB_8888) {
            val converted = scaled.copy(Bitmap.Config.ARGB_8888, false)
            if (scaled !== source) scaled.recycle()
            converted
        } else {
            scaled
        }
    }

    private fun computeInSampleSize(width: Int, height: Int, reqSize: Int): Int {
        var inSampleSize = 1
        val maxSide = maxOf(width, height)
        while ((maxSide / inSampleSize) > reqSize * 2) {
            inSampleSize *= 2
        }
        return inSampleSize
    }

    private fun extractAccentColor(bitmap: Bitmap): Int? {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return null
        val thumb = Bitmap.createScaledBitmap(bitmap, 24, 24, true)
        val pixels = IntArray(24 * 24)
        thumb.getPixels(pixels, 0, 24, 0, 0, 24, 24)
        if (thumb !== bitmap) thumb.recycle()

        val hsv = FloatArray(3)
        val bucketWeight = FloatArray(36)
        val bucketHueSum = FloatArray(36)
        val bucketSatSum = FloatArray(36)
        val bucketValSum = FloatArray(36)

        for (px in pixels) {
            if (Color.alpha(px) < 180) continue
            Color.colorToHSV(px, hsv)
            val sat = hsv[1]
            val value = hsv[2]
            if (sat < 0.18f || value < 0.18f || value > 0.96f) continue

            val bucket = ((hsv[0] / 10f).toInt()).coerceIn(0, 35)
            val score = (sat * sat) * (1f - kotlin.math.abs(value - 0.62f))
            bucketWeight[bucket] += score
            bucketHueSum[bucket] += hsv[0] * score
            bucketSatSum[bucket] += sat * score
            bucketValSum[bucket] += value * score
        }

        var bestBucket = -1
        var bestWeight = 0f
        for (i in 0 until 36) {
            if (bucketWeight[i] > bestWeight) {
                bestWeight = bucketWeight[i]
                bestBucket = i
            }
        }
        if (bestBucket == -1 || bestWeight <= 0.1f) return null

        val hue = (bucketHueSum[bestBucket] / bestWeight).coerceIn(0f, 360f)
        val sat = (bucketSatSum[bestBucket] / bestWeight).coerceIn(0.45f, 0.85f)
        val value = (bucketValSum[bestBucket] / bestWeight).coerceIn(0.62f, 0.88f)
        return Color.HSVToColor(floatArrayOf(hue, sat, value))
    }

    companion object {
        // 144px matches 48dp @ 3x density while cutting per-notify() Binder parcel size by 3.1x vs 256px
        private const val TARGET_ART_PX = 144
        private const val SMALL_ICON_PX = 64
        private const val MAX_ARTWORK_ENTRIES = 3
        private const val MAX_ICON_ENTRIES = 16
        private const val MAX_FAILED_URIS = 64
        private const val MAX_DOWNLOAD_BYTES = 4 * 1024 * 1024 // 4 MB safety cap
    }
}
