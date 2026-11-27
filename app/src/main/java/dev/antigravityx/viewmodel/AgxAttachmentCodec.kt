package dev.antigravityx.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import dev.antigravityx.model.ImageAttachment
import kotlinx.coroutines.flow.map
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

internal fun decodeImageAttachment(context: Context, uri: Uri): ImageAttachment? {
    return runCatching {
        val resolver = context.contentResolver
        var displayName = uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "image"
        var rawSizeBytes = -1L

        runCatching {
            resolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0) {
                        cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                    }
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        rawSizeBytes = cursor.getLong(sizeIdx)
                    }
                }
            }
        }

        if (rawSizeBytes > MAX_IMAGE_RAW_BYTES) {
            return@runCatching null
        }

        val rawBytes = resolver.openInputStream(uri)?.use { stream ->
            readCappedBytes(stream, MAX_IMAGE_RAW_BYTES)
        } ?: return@runCatching null
        if (rawBytes.isEmpty()) {
            return@runCatching null
        }

        val boundsOptions = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, boundsOptions)

        if (boundsOptions.outWidth <= 0 || boundsOptions.outHeight <= 0) {
            return@runCatching null
        }

        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(
                width = boundsOptions.outWidth,
                height = boundsOptions.outHeight,
                maxDim = MAX_IMAGE_DIMENSION_PX,
            )
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }

        var bitmap = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOptions)
            ?: return@runCatching null

        val orientation = runCatching {
            ByteArrayInputStream(rawBytes).use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL
        bitmap = applyExifOrientation(bitmap, orientation)

        val maxDim = max(bitmap.width, bitmap.height)
        if (maxDim > MAX_IMAGE_DIMENSION_PX) {
            val scale = MAX_IMAGE_DIMENSION_PX.toFloat() / maxDim.toFloat()
            val targetW = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
            val targetH = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
            val scaled = Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
            if (scaled !== bitmap) {
                bitmap.recycle()
            }
            bitmap = scaled
        }

        val finalWidth = bitmap.width
        val finalHeight = bitmap.height
        var encodedBytes = ByteArray(0)
        for (quality in intArrayOf(IMAGE_JPEG_QUALITY, 68, 52)) {
            encodedBytes = ByteArrayOutputStream().use { baos ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality, baos)
                baos.toByteArray()
            }
            if (encodedBytes.size <= MAX_IMAGE_ENCODED_BYTES) break
        }
        bitmap.recycle()

        if (encodedBytes.isEmpty() || encodedBytes.size > MAX_IMAGE_ENCODED_BYTES) {
            return@runCatching null
        }

        ImageAttachment(
            id = "att-${UUID.randomUUID()}",
            displayName = displayName,
            mimeType = "image/jpeg",
            base64Data = Base64.encodeToString(encodedBytes, Base64.NO_WRAP),
            widthPx = finalWidth,
            heightPx = finalHeight,
            sizeBytes = encodedBytes.size,
        )
    }.getOrNull()
}

internal fun readCappedBytes(stream: java.io.InputStream, maxBytes: Long): ByteArray? {
    val out = ByteArrayOutputStream()
    val buf = ByteArray(16 * 1024)
    var total = 0L
    while (true) {
        val read = stream.read(buf)
        if (read <= 0) break
        total += read
        if (total > maxBytes) return null
        out.write(buf, 0, read)
    }
    return out.toByteArray()
}

internal fun calculateInSampleSize(width: Int, height: Int, maxDim: Int): Int {
    var sampleSize = 1
    while (width / (sampleSize * 2) >= maxDim || height / (sampleSize * 2) >= maxDim) {
        sampleSize *= 2
    }
    return sampleSize.coerceAtLeast(1)
}

internal fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
    val matrix = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> {
            matrix.postRotate(90f)
            matrix.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_TRANSVERSE -> {
            matrix.postRotate(270f)
            matrix.postScale(-1f, 1f)
        }
        else -> return bitmap
    }
    return runCatching {
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap) {
            bitmap.recycle()
        }
        rotated
    }.getOrDefault(bitmap)
}

internal fun capStoredToolOutput(raw: String): String {
    if (raw.length <= MAX_STORED_TOOL_OUTPUT_CHARS) return raw
    val omitted = raw.length - MAX_STORED_TOOL_OUTPUT_CHARS
    return raw.take(MAX_STORED_TOOL_OUTPUT_CHARS) + "\n...[truncated $omitted chars]"
}

private const val MAX_STORED_TOOL_OUTPUT_CHARS = 24_000
private const val MAX_IMAGE_DIMENSION_PX = 1280
private const val IMAGE_JPEG_QUALITY = 80
private const val MAX_IMAGE_RAW_BYTES = 48L * 1024L * 1024L
private const val MAX_IMAGE_ENCODED_BYTES = 950 * 1024
