package app.rynpace.github.ui.components

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * Bounded off-main-thread bitmap decoder & LruCache for photographic hero drawables.
 *
 * Ensures large density-neutral (`drawable-nodpi`) raster images are decoded with a
 * power-of-two [BitmapFactory.Options.inSampleSize] matching the rendered container
 * dimensions, avoiding 3x–4x density upscaling and unbounded heap allocations.
 */
object BoundedBitmapDecoder {
    const val MAX_DECODE_DIMENSION_PX = 1440
    const val MAX_CACHE_BYTES = 12 * 1024 * 1024 // 12 MiB cap
    private const val BUCKET_PX = 64

    data class CacheKey(
        @DrawableRes val resId: Int,
        val bucketWidthPx: Int,
        val bucketHeightPx: Int,
        val preferRgb565: Boolean
    )

    private val cacheLock = Any()
    private val bitmapCache = object : LruCache<CacheKey, Bitmap>(MAX_CACHE_BYTES) {
        override fun sizeOf(key: CacheKey, value: Bitmap): Int {
            return value.allocationByteCount.coerceAtLeast(1)
        }
    }

    /**
     * Rounds target pixels up to a 64px bucket and clamps to [MAX_DECODE_DIMENSION_PX]
     * so nearby container sizes share one decoded bitmap cleanly.
     */
    fun normalizeTargetPx(requestedPx: Int, fallbackPx: Int = 512): Int {
        val positive = if (requestedPx > 0) requestedPx else fallbackPx
        val bucketed = ceil(positive.toDouble() / BUCKET_PX).toInt() * BUCKET_PX
        return bucketed.coerceIn(BUCKET_PX, MAX_DECODE_DIMENSION_PX)
    }

    /**
     * Computes the largest power-of-two [BitmapFactory.Options.inSampleSize] that keeps
     * decoded image dimensions at or above the bounded target (without upscaling), while
     * guaranteeing neither dimension exceeds [MAX_DECODE_DIMENSION_PX] when possible.
     */
    fun calculateInSampleSize(
        rawWidth: Int,
        rawHeight: Int,
        reqWidth: Int,
        reqHeight: Int
    ): Int {
        if (rawWidth <= 0 || rawHeight <= 0) return 1
        val targetW = reqWidth.coerceIn(1, MAX_DECODE_DIMENSION_PX)
        val targetH = reqHeight.coerceIn(1, MAX_DECODE_DIMENSION_PX)

        var inSampleSize = 1
        if (rawHeight > targetH || rawWidth > targetW) {
            val halfHeight = rawHeight / 2
            val halfWidth = rawWidth / 2
            while ((halfHeight / inSampleSize) >= targetH && (halfWidth / inSampleSize) >= targetW) {
                inSampleSize *= 2
            }
        }
        // Hard safety ceiling: never decode a photographic asset larger than MAX_DECODE_DIMENSION_PX on its longest side
        while (max(rawWidth / inSampleSize, rawHeight / inSampleSize) > MAX_DECODE_DIMENSION_PX) {
            inSampleSize *= 2
        }
        return inSampleSize.coerceAtLeast(1)
    }

    fun getCached(
        @DrawableRes resId: Int,
        reqWidthPx: Int,
        reqHeightPx: Int,
        preferRgb565: Boolean = true
    ): Bitmap? {
        val key = CacheKey(
            resId = resId,
            bucketWidthPx = normalizeTargetPx(reqWidthPx),
            bucketHeightPx = normalizeTargetPx(reqHeightPx),
            preferRgb565 = preferRgb565
        )
        return synchronized(cacheLock) {
            bitmapCache.get(key)?.takeUnless { it.isRecycled }
        }
    }

    fun decodeBoundedDrawable(
        resources: Resources,
        @DrawableRes resId: Int,
        reqWidthPx: Int,
        reqHeightPx: Int,
        preferRgb565: Boolean = true
    ): Bitmap? {
        val boundedW = normalizeTargetPx(reqWidthPx)
        val boundedH = normalizeTargetPx(reqHeightPx)
        val key = CacheKey(resId, boundedW, boundedH, preferRgb565)

        synchronized(cacheLock) {
            bitmapCache.get(key)?.takeUnless { it.isRecycled }?.let { return it }
        }

        val boundsOpts = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
            inScaled = false
        }
        BitmapFactory.decodeResource(resources, resId, boundsOpts)
        if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null

        val sampleSize = calculateInSampleSize(
            rawWidth = boundsOpts.outWidth,
            rawHeight = boundsOpts.outHeight,
            reqWidth = boundedW,
            reqHeight = boundedH
        )

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inScaled = false
            inPreferredConfig = if (preferRgb565) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
        }
        val rawDecoded = runCatching {
            BitmapFactory.decodeResource(resources, resId, decodeOpts)
        }.getOrNull() ?: return null

        val targetW = (boundsOpts.outWidth / sampleSize).coerceAtLeast(1)
        val targetH = (boundsOpts.outHeight / sampleSize).coerceAtLeast(1)
        val decoded = if (sampleSize > 1 && (rawDecoded.width > targetW + 2 || rawDecoded.height > targetH + 2)) {
            Bitmap.createScaledBitmap(rawDecoded, targetW, targetH, true).also { scaled ->
                if (scaled !== rawDecoded) rawDecoded.recycle()
            }
        } else {
            rawDecoded
        }

        synchronized(cacheLock) {
            bitmapCache.put(key, decoded)
        }
        return decoded
    }

    fun trimMemory(level: Int) {
        synchronized(cacheLock) {
            if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
                bitmapCache.evictAll()
            } else {
                bitmapCache.trimToSize(MAX_CACHE_BYTES / 2)
            }
        }
    }

    internal fun cacheSizeBytes(): Int = synchronized(cacheLock) { bitmapCache.size() }
    internal fun cacheEntryCount(): Int = synchronized(cacheLock) { bitmapCache.snapshot().size }
    internal fun clearCacheForTest() = synchronized(cacheLock) { bitmapCache.evictAll() }
}

/**
 * Container-aware, density-neutral image composable that decodes large raster drawables
 * off the main thread at the exact bounded pixel size needed for the card/banner.
 */
@Composable
fun BoundedDrawableImage(
    @DrawableRes resId: Int,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    preferRgb565: Boolean = true,
    placeholderColor: Color = Color(0xFF0A0D14)
) {
    val contextLabels = androidx.compose.ui.platform.LocalResources.current
    val density = LocalDensity.current

    BoxWithConstraints(modifier = modifier) {
        val targetWidthPx = remember(constraints.maxWidth, maxWidth, density) {
            val raw = if (constraints.hasBoundedWidth) {
                constraints.maxWidth
            } else {
                with(density) { min(maxWidth.value, 420f).dp.roundToPx() }
            }
            BoundedBitmapDecoder.normalizeTargetPx(raw, fallbackPx = 640)
        }
        val targetHeightPx = remember(constraints.maxHeight, maxHeight, density) {
            val raw = if (constraints.hasBoundedHeight) {
                constraints.maxHeight
            } else {
                with(density) { min(maxHeight.value, 260f).dp.roundToPx() }
            }
            BoundedBitmapDecoder.normalizeTargetPx(raw, fallbackPx = 384)
        }

        val isInspection = androidx.compose.ui.platform.LocalInspectionMode.current
        var decodedBitmap by remember(resId, targetWidthPx, targetHeightPx, preferRgb565, isInspection) {
            mutableStateOf(
                BoundedBitmapDecoder.getCached(
                    resId = resId,
                    reqWidthPx = targetWidthPx,
                    reqHeightPx = targetHeightPx,
                    preferRgb565 = preferRgb565
                ) ?: if (isInspection) {
                    BoundedBitmapDecoder.decodeBoundedDrawable(
                        resources = contextLabels,
                        resId = resId,
                        reqWidthPx = targetWidthPx,
                        reqHeightPx = targetHeightPx,
                        preferRgb565 = preferRgb565
                    )
                } else {
                    null
                }
            )
        }

        LaunchedEffect(resId, targetWidthPx, targetHeightPx, preferRgb565) {
            if (decodedBitmap == null || decodedBitmap?.isRecycled == true) {
                decodedBitmap = withContext(Dispatchers.IO) {
                    BoundedBitmapDecoder.decodeBoundedDrawable(
                        resources = contextLabels,
                        resId = resId,
                        reqWidthPx = targetWidthPx,
                        reqHeightPx = targetHeightPx,
                        preferRgb565 = preferRgb565
                    )
                }
            }
        }

        val bitmap = decodedBitmap
        if (bitmap != null && !bitmap.isRecycled) {
            val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
            Image(
                bitmap = imageBitmap,
                contentDescription = contentDescription,
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(placeholderColor)
            )
        }
    }
}
