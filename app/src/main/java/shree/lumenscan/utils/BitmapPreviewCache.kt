package shree.lumenscan.utils

import android.graphics.Bitmap
import android.util.LruCache
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Bounded in-memory LRU cache for display-sized bitmaps handed between
 * Camera Capture, Crop Editor, and Filter Studio so screen transitions
 * render the document immediately on Frame 1 without disk-decode pop-in.
 */
object BitmapPreviewCache {

    //eng Size cache generously (~1/9th of app heap, clamped 18-36 MB) and never recycle evicted bitmaps Compose may still draw.
    private val maxCacheKb: Int = run {
        val maxKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt()
        (maxKb / 9).coerceIn(18 * 1024, 36 * 1024)
    }

    private val cache = object : LruCache<String, Bitmap>(maxCacheKb) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return if (value.isRecycled) 1 else (value.allocationByteCount / 1024).coerceAtLeast(1)
        }
    }

    private fun cacheKey(path: String, rotation: Int): String = "$path|$rotation"
    private fun thumbKey(path: String, maxDim: Int): String = "thumb|$maxDim|$path"

    //eng Retrieve cached display bitmap safely if still alive.
    fun get(path: String, rotation: Int = 0): Bitmap? {
        if (path.isBlank()) return null
        val bmp = cache.get(cacheKey(path, rotation))
        return if (bmp != null && !bmp.isRecycled) bmp else null
    }

    //eng Non-blocking memory-only thumbnail lookup for Composable initialValue (zero disk I/O on Main thread).
    fun getCachedThumb(path: String, maxDim: Int): Bitmap? {
        if (path.isBlank()) return null
        val bmp = cache.get(thumbKey(path, maxDim))
        return if (bmp != null && !bmp.isRecycled) bmp else null
    }

    //eng Retrieve a cached thumbnail or decode once off the main thread and retain in the LRU cache.
    fun getOrDecodeThumb(path: String, maxDim: Int): Bitmap? {
        if (path.isBlank()) return null
        val key = thumbKey(path, maxDim)
        val cached = cache.get(key)
        if (cached != null && !cached.isRecycled) return cached
        val decoded = ScanStorage.decodeSampledBitmap(path, maxDim) ?: return null
        if (!decoded.isRecycled) {
            cache.put(key, decoded)
            return decoded
        }
        return null
    }

    //eng Store a display-capped copy (<= 1600px) so transitions avoid main-thread disk decode without OOM or neighbor eviction.
    fun putDisplayBitmap(path: String, rotation: Int = 0, source: Bitmap?) {
        if (path.isBlank() || source == null || source.isRecycled) return
        val maxSide = max(source.width, source.height)
        val displayBmp = if (maxSide > 1600) {
            val scale = 1600f / maxSide.toFloat()
            Bitmap.createScaledBitmap(
                source,
                max(1, (source.width * scale).roundToInt()),
                max(1, (source.height * scale).roundToInt()),
                true
            )
        } else {
            val rawCfg = source.config ?: Bitmap.Config.ARGB_8888
            val cfg = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O && rawCfg == Bitmap.Config.HARDWARE) {
                Bitmap.Config.ARGB_8888
            } else {
                rawCfg
            }
            source.copy(cfg, false)
        }
        if (displayBmp != null && !displayBmp.isRecycled) {
            cache.put(cacheKey(path, rotation), displayBmp)
        }
    }

    //eng Remove stale cached display and thumbnail entries if a file is overwritten or deleted.
    fun invalidate(path: String) {
        if (path.isBlank()) return
        cache.snapshot().keys.forEach { key ->
            if (key.startsWith("$path|") || key.endsWith("|$path")) {
                cache.remove(key)
            }
        }
    }
}
