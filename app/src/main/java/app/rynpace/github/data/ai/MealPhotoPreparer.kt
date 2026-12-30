package app.rynpace.github.data.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import android.net.Uri
import android.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.ByteArrayOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Bounded, EXIF-aware meal photo decoder and compressor for AI vision analysis (#160).
 *
 * Design guarantees:
 * - Never buffers the entire raw photo file into heap (`readBytes()` is never used).
 * - Pass 1 reads only image bounds (`inJustDecodeBounds = true`) through a byte-capped stream.
 * - Pass 2 reads EXIF orientation via AndroidX ExifInterface.
 * - Pass 3 decodes with a power-of-2 `inSampleSize` so decoded pixels stay within [MAX_DECODED_PIXELS].
 * - Applies EXIF rotation & mirroring + exact resize to <= [MAX_OUTPUT_DIMENSION_PX] in a single matrix pass.
 * - Recycles all intermediate bitmaps in `try/finally` blocks and checks coroutine cancellation throughout.
 */
object MealPhotoPreparer {
    const val MAX_OUTPUT_DIMENSION_PX = 1024
    const val MAX_DECODED_PIXELS = 4_194_304 // 2048 x 2048 ceiling pre-transform
    const val MAX_SOURCE_BYTES = 25L * 1024L * 1024L // 25 MiB source stream cap
    const val JPEG_QUALITY = 82

    data class PreparedMealPhoto(
        val base64Jpeg: String,
        val width: Int,
        val height: Int,
        val sourceWidth: Int,
        val sourceHeight: Int,
        val sampleSize: Int,
        val exifOrientation: Int,
        val jpegBytesCount: Int
    )

    class SourceTooLargeException(message: String) : IOException(message)

    /**
     * Prepares a meal photo from an Android content/file [Uri] with bounded memory and EXIF correction.
     */
    suspend fun prepareFromUri(
        context: Context,
        imageUri: Uri,
        maxDimensionPx: Int = MAX_OUTPUT_DIMENSION_PX,
        maxDecodedPixels: Int = MAX_DECODED_PIXELS,
        maxSourceBytes: Long = MAX_SOURCE_BYTES,
        exifOrientationOverride: Int? = null
    ): Result<PreparedMealPhoto> {
        return prepareFromStreamOpener(
            openStream = {
                runCatching { context.contentResolver.openInputStream(imageUri) }.getOrNull()
            },
            maxDimensionPx = maxDimensionPx,
            maxDecodedPixels = maxDecodedPixels,
            maxSourceBytes = maxSourceBytes,
            exifOrientationOverride = exifOrientationOverride
        )
    }

    /**
     * Directly unit-testable entry point accepting a repeatable stream opener.
     */
    suspend fun prepareFromStreamOpener(
        openStream: () -> InputStream?,
        maxDimensionPx: Int = MAX_OUTPUT_DIMENSION_PX,
        maxDecodedPixels: Int = MAX_DECODED_PIXELS,
        maxSourceBytes: Long = MAX_SOURCE_BYTES,
        exifOrientationOverride: Int? = null
    ): Result<PreparedMealPhoto> {
        return try {
            currentCoroutineContext().ensureActive()

            // Pass 1: Bounds-only decode via streaming InputStream (zero full-file byte array copy)
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            val boundsStream = openStream()
                ?: return Result.failure(
                    IllegalArgumentException("Could not open the selected meal photo. Please choose it again or take a new photo.")
                )
            val hasValidImageHeader = boundsStream.use { raw ->
                BoundedInputStream(raw, maxSourceBytes).use { bounded ->
                    val buffered = java.io.BufferedInputStream(bounded, 64)
                    buffered.mark(32)
                    val header = ByteArray(16)
                    val headerRead = readHeaderBytes(buffered, header)
                    if (!looksLikeSupportedImageHeader(header, headerRead)) {
                        false
                    } else {
                        buffered.reset()
                        BitmapFactory.decodeStream(buffered, null, boundsOpts)
                        true
                    }
                }
            }

            currentCoroutineContext().ensureActive()

            val sourceWidth = boundsOpts.outWidth
            val sourceHeight = boundsOpts.outHeight
            if (!hasValidImageHeader || sourceWidth <= 0 || sourceHeight <= 0) {
                return Result.failure(
                    IllegalArgumentException("Unsupported or unreadable image format. Choose a valid JPEG, PNG, or WebP meal photo and try again.")
                )
            }

            // Pass 2: Read EXIF orientation from a fresh stream (gracefully defaults to NORMAL if absent/non-JPEG)
            val orientation = exifOrientationOverride ?: readExifOrientation(openStream, maxSourceBytes)

            currentCoroutineContext().ensureActive()

            // Pass 3: Subsampled decode bounded by target dimension AND total pixel memory budget
            val sampleSize = computeInSampleSize(
                sourceWidth = sourceWidth,
                sourceHeight = sourceHeight,
                maxDimensionPx = maxDimensionPx,
                maxDecodedPixels = maxDecodedPixels
            )
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decodeStream = openStream()
                ?: return Result.failure(
                    IllegalArgumentException("The selected meal photo became unavailable before analysis. Please retry.")
                )
            val decoded = decodeStream.use { raw ->
                BoundedInputStream(raw, maxSourceBytes).use { bounded ->
                    BitmapFactory.decodeStream(bounded, null, decodeOpts)
                }
            } ?: return Result.failure(
                IllegalArgumentException("Could not decode the selected meal photo. Try a smaller or standard JPEG/PNG photo.")
            )

            currentCoroutineContext().ensureActive()

            var transformed: Bitmap? = null
            try {
                val matrix = buildOrientationAndScaleMatrix(
                    decodedWidth = decoded.width,
                    decodedHeight = decoded.height,
                    exifOrientation = orientation,
                    maxDimensionPx = maxDimensionPx
                )
                val needsTransform = !matrix.isIdentity
                val outputBitmap = if (needsTransform) {
                    Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true).also {
                        transformed = it
                    }
                } else {
                    decoded
                }

                currentCoroutineContext().ensureActive()

                val out = ByteArrayOutputStream()
                val compressed = outputBitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                if (!compressed || out.size() == 0) {
                    return Result.failure(
                        IllegalStateException("Could not prepare meal photo for analysis. Please try another photo.")
                    )
                }

                val jpegBytes = out.toByteArray()
                val base64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)

                Result.success(
                    PreparedMealPhoto(
                        base64Jpeg = base64,
                        width = outputBitmap.width,
                        height = outputBitmap.height,
                        sourceWidth = sourceWidth,
                        sourceHeight = sourceHeight,
                        sampleSize = sampleSize,
                        exifOrientation = orientation,
                        jpegBytesCount = jpegBytes.size
                    )
                )
            } finally {
                val created = transformed
                if (created != null && created !== decoded && !created.isRecycled) {
                    created.recycle()
                }
                if (!decoded.isRecycled) {
                    decoded.recycle()
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: SourceTooLargeException) {
            Result.failure(
                IllegalArgumentException(
                    e.message ?: "Selected meal photo is too large to process safely. Choose a smaller photo and try again."
                )
            )
        } catch (oom: OutOfMemoryError) {
            Result.failure(
                IllegalStateException("Photo was too large for device memory. Try a lower-resolution image or retake the photo.", oom)
            )
        } catch (e: Exception) {
            Result.failure(
                IllegalArgumentException(
                    "Could not prepare meal photo: ${e.localizedMessage ?: "unreadable image"}. Please select another photo and try again.",
                    e
                )
            )
        }
    }

    /**
     * Computes a power-of-2 [BitmapFactory.Options.inSampleSize] so decoded dimensions approach
     * [maxDimensionPx] without shrinking below target when avoidable, while strictly enforcing
     * that `decodedWidth * decodedHeight <= maxDecodedPixels`.
     */
    fun computeInSampleSize(
        sourceWidth: Int,
        sourceHeight: Int,
        maxDimensionPx: Int = MAX_OUTPUT_DIMENSION_PX,
        maxDecodedPixels: Int = MAX_DECODED_PIXELS
    ): Int {
        if (sourceWidth <= 0 || sourceHeight <= 0) return 1
        var sample = 1
        val targetMax = maxDimensionPx.coerceAtLeast(64)
        val pixelBudget = maxDecodedPixels.toLong().coerceAtLeast(64L * 64L)

        // Halve while BOTH keeping >= targetMax (to preserve sharpness before final matrix scale)
        // or while total decoded pixels exceed the strict memory ceiling.
        while (true) {
            val nextSample = sample * 2
            val nextW = (sourceWidth / nextSample).coerceAtLeast(1)
            val nextH = (sourceHeight / nextSample).coerceAtLeast(1)
            val currentW = (sourceWidth / sample).coerceAtLeast(1)
            val currentH = (sourceHeight / sample).coerceAtLeast(1)
            val currentPixels = currentW.toLong() * currentH.toLong()
            val exceedsPixelBudget = currentPixels > pixelBudget
            val stillAboveTargetAfterHalving = max(nextW, nextH) >= targetMax
            if (exceedsPixelBudget || stillAboveTargetAfterHalving) {
                sample = nextSample
                if (nextW == 1 && nextH == 1) break
            } else {
                break
            }
        }
        return sample
    }

    /**
     * Builds a single [Matrix] that applies EXIF orientation (all 8 standard rotation/mirror cases)
     * and scales down (never up) so the resulting upright image fits within [maxDimensionPx].
     */
    fun buildOrientationAndScaleMatrix(
        decodedWidth: Int,
        decodedHeight: Int,
        exifOrientation: Int,
        maxDimensionPx: Int = MAX_OUTPUT_DIMENSION_PX
    ): Matrix {
        val matrix = Matrix()
        val swapsAxes = when (exifOrientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> {
                matrix.postRotate(90f)
                true
            }
            ExifInterface.ORIENTATION_ROTATE_180 -> {
                matrix.postRotate(180f)
                false
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> {
                matrix.postRotate(270f)
                true
            }
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> {
                matrix.postScale(-1f, 1f)
                false
            }
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
                matrix.postScale(1f, -1f)
                false
            }
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
                true
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
                true
            }
            else -> false
        }

        val orientedWidth = if (swapsAxes) decodedHeight else decodedWidth
        val orientedHeight = if (swapsAxes) decodedWidth else decodedHeight
        val maxSide = max(orientedWidth, orientedHeight)
        if (maxSide > maxDimensionPx && maxDimensionPx > 0) {
            val scale = min(1.0f, maxDimensionPx.toFloat() / maxSide.toFloat())
            // Keep target dimensions strictly <= maxDimensionPx even under float rounding
            val expectedW = (orientedWidth * scale).roundToInt()
            val expectedH = (orientedHeight * scale).roundToInt()
            val safeScale = if (max(expectedW, expectedH) > maxDimensionPx) {
                (maxDimensionPx - 0.5f) / maxSide.toFloat()
            } else {
                scale
            }
            matrix.postScale(safeScale, safeScale)
        }
        return matrix
    }

    private fun readHeaderBytes(input: InputStream, buffer: ByteArray): Int {
        var total = 0
        while (total < buffer.size) {
            val read = input.read(buffer, total, buffer.size - total)
            if (read <= 0) break
            total += read
        }
        return total
    }

    private fun looksLikeSupportedImageHeader(bytes: ByteArray, length: Int): Boolean {
        if (length < 3) return false
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        val b2 = bytes[2].toInt() and 0xFF
        // JPEG: FF D8 FF
        if (b0 == 0xFF && b1 == 0xD8 && b2 == 0xFF) return true
        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if (length >= 8 && b0 == 0x89 && b1 == 0x50 && b2 == 0x4E &&
            (bytes[3].toInt() and 0xFF) == 0x47 &&
            (bytes[4].toInt() and 0xFF) == 0x0D &&
            (bytes[5].toInt() and 0xFF) == 0x0A &&
            (bytes[6].toInt() and 0xFF) == 0x1A &&
            (bytes[7].toInt() and 0xFF) == 0x0A
        ) return true
        // WebP: RIFF....WEBP
        if (length >= 12 &&
            b0 == 'R'.code && b1 == 'I'.code && b2 == 'F'.code && (bytes[3].toInt() and 0xFF) == 'F'.code &&
            (bytes[8].toInt() and 0xFF) == 'W'.code && (bytes[9].toInt() and 0xFF) == 'E'.code &&
            (bytes[10].toInt() and 0xFF) == 'B'.code && (bytes[11].toInt() and 0xFF) == 'P'.code
        ) return true
        // GIF: GIF87a / GIF89a
        if (length >= 6 &&
            b0 == 'G'.code && b1 == 'I'.code && b2 == 'F'.code && (bytes[3].toInt() and 0xFF) == '8'.code
        ) return true
        // BMP: BM
        if (b0 == 'B'.code && b1 == 'M'.code) return true
        // HEIF / HEIC / AVIF ISO BMFF: ....ftyp
        if (length >= 12 &&
            (bytes[4].toInt() and 0xFF) == 'f'.code && (bytes[5].toInt() and 0xFF) == 't'.code &&
            (bytes[6].toInt() and 0xFF) == 'y'.code && (bytes[7].toInt() and 0xFF) == 'p'.code
        ) return true
        return false
    }

    private fun readExifOrientation(openStream: () -> InputStream?, maxSourceBytes: Long): Int {
        return runCatching {
            val stream = openStream() ?: return ExifInterface.ORIENTATION_NORMAL
            stream.use { raw ->
                BoundedInputStream(raw, maxSourceBytes).use { bounded ->
                    ExifInterface(bounded).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                }
            }
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    }

    private class BoundedInputStream(
        input: InputStream,
        private val maxBytes: Long
    ) : FilterInputStream(input) {
        private var bytesRead: Long = 0L

        override fun read(): Int {
            val b = super.read()
            if (b != -1) {
                bytesRead += 1
                checkLimit()
            }
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val n = super.read(b, off, len)
            if (n > 0) {
                bytesRead += n
                checkLimit()
            }
            return n
        }

        private fun checkLimit() {
            if (bytesRead > maxBytes) {
                throw SourceTooLargeException(
                    "Selected meal photo exceeds the ${maxBytes / (1024 * 1024)} MB safety limit. Choose a smaller photo and try again."
                )
            }
        }
    }
}
