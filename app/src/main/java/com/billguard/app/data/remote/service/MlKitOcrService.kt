package com.billguard.app.data.remote.service

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import com.billguard.app.domain.service.OcrService
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class OcrBoundingBox(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
)

data class OcrSegment(
    val text: String,
    val box: OcrBoundingBox
)

class MlKitOcrService @Inject constructor(
    @ApplicationContext private val context: Context
) : OcrService {

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    override suspend fun recognizeTextFromUri(imageUri: Uri): Result<String> = withContext(Dispatchers.IO) {
        try {
            val enhanced = buildShadowNormalizedBitmap(imageUri)
            val inputImage = if (enhanced != null) {
                InputImage.fromBitmap(enhanced, 0)
            } else {
                InputImage.fromFilePath(context, imageUri)
            }
            suspendCancellableCoroutine { continuation ->
                recognizer.process(inputImage)
                    .addOnSuccessListener { visionText ->
                        val spatialText = reconstructSpatialText(visionText)
                        enhanced?.recycle()
                        continuation.resume(Result.success(spatialText))
                    }
                    .addOnFailureListener { exception ->
                        enhanced?.recycle()
                        continuation.resume(Result.failure(exception))
                    }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Reads the scanned/gallery receipt image, fixes EXIF rotation, scales to optimal OCR
     * resolution (~1600px wide), and applies local background illumination normalization
     * to lift dark shadows over thermal POS receipts (improving digit & GST table accuracy).
     */
    private fun buildShadowNormalizedBitmap(imageUri: Uri): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(imageUri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sampleSize = 1
            while (bounds.outWidth / sampleSize > 2400 || bounds.outHeight / sampleSize > 3200) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            var bitmap = context.contentResolver.openInputStream(imageUri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return null

            // Apply EXIF orientation so bounding boxes match visual reading order
            val rotationDegrees = readExifRotation(imageUri)
            if (rotationDegrees != 0) {
                val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
                val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
                if (rotated != bitmap) bitmap.recycle()
                bitmap = rotated
            }

            // Ensure minimum 1400px width (or cap at 1800px) so decimal dots & 5.00 digits stay crisp
            val targetWidth = bitmap.width.coerceIn(1400, 1800)
            if (bitmap.width < 1200 || bitmap.width > 2000) {
                val scale = targetWidth.toFloat() / bitmap.width.toFloat()
                val targetHeight = (bitmap.height * scale).toInt().coerceAtLeast(1)
                val scaled = Bitmap.createScaledBitmap(bitmap, targetWidth, targetHeight, true)
                if (scaled != bitmap) bitmap.recycle()
                bitmap = scaled
            }

            normalizeLocalIllumination(bitmap)
        } catch (_: Exception) {
            null
        }
    }

    private fun readExifRotation(imageUri: Uri): Int {
        return try {
            context.contentResolver.openInputStream(imageUri)?.use { stream ->
                val exif = ExifInterface(stream)
                when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270
                    else -> 0
                }
            } ?: 0
        } catch (_: Exception) {
            0
        }
    }

    /**
     * Local block-based illumination normalization: estimates paper white level per 48x48 tile
     * and stretches local contrast so shadowed thermal print becomes sharp dark-on-light text.
     */
    private fun normalizeLocalIllumination(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)

        val luma = IntArray(w * h)
        for (i in pixels.indices) {
            val p = pixels[i]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            luma[i] = (r * 77 + g * 150 + b * 29) shr 8
        }

        val tileSize = 48
        val cols = (w + tileSize - 1) / tileSize
        val rows = (h + tileSize - 1) / tileSize
        val bgGrid = IntArray(cols * rows)

        for (ty in 0 until rows) {
            val yStart = ty * tileSize
            val yEnd = min(h, yStart + tileSize)
            for (tx in 0 until cols) {
                val xStart = tx * tileSize
                val xEnd = min(w, xStart + tileSize)
                var maxBg = 80
                var y = yStart
                while (y < yEnd) {
                    val rowOffset = y * w
                    var x = xStart
                    while (x < xEnd) {
                        val v = luma[rowOffset + x]
                        if (v > maxBg) maxBg = v
                        x += 2
                    }
                    y += 2
                }
                bgGrid[ty * cols + tx] = maxBg.coerceIn(70, 255)
            }
        }

        val outPixels = IntArray(w * h)
        for (y in 0 until h) {
            val ty = min(rows - 1, y / tileSize)
            val rowOffset = y * w
            val gridRowOffset = ty * cols
            for (x in 0 until w) {
                val tx = min(cols - 1, x / tileSize)
                val bg = bgGrid[gridRowOffset + tx]
                val lum = luma[rowOffset + x]
                // Map relative reflectance [0.42*bg .. 0.94*bg] -> [0 .. 255]
                val ratio = (lum shl 8) / bg
                val stretched = ((ratio - 105) * 255 / 135).coerceIn(0, 255)
                outPixels[rowOffset + x] = (0xFF shl 24) or (stretched shl 16) or (stretched shl 8) or stretched
            }
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPixels, 0, w, 0, 0, w, h)
        src.recycle()
        return out
    }

    /**
     * Reconstructs true left-to-right horizontal lines from ML Kit TextBlocks.
     */
    private fun reconstructSpatialText(visionText: Text): String {
        val segments = mutableListOf<OcrSegment>()
        for (block in visionText.textBlocks) {
            for (line in block.lines) {
                val box = line.boundingBox
                val trimmed = line.text.trim()
                if (box != null && trimmed.isNotEmpty()) {
                    segments.add(
                        OcrSegment(
                            text = trimmed,
                            box = OcrBoundingBox(box.left, box.top, box.right, box.bottom)
                        )
                    )
                }
            }
        }
        if (segments.isEmpty()) return visionText.text
        return clusterSegmentsIntoRows(segments)
    }

    companion object {
        internal fun clusterSegmentsIntoRows(segments: List<OcrSegment>): String {
            if (segments.isEmpty()) return ""

            val sorted = segments.sortedBy { (it.box.top + it.box.bottom) / 2f }
            val rows = mutableListOf<MutableList<OcrSegment>>()

            for (seg in sorted) {
                val segCenterY = (seg.box.top + seg.box.bottom) / 2f
                val segHeight = max(1, seg.box.bottom - seg.box.top).toFloat()
                val segWidth = max(1, seg.box.right - seg.box.left).toFloat()

                var bestRowIndex = -1
                var bestDistance = Float.MAX_VALUE

                for (rIdx in rows.indices) {
                    val row = rows[rIdx]
                    // Anchor against the row's average centerY and height (never expand bounds transitively)
                    val rowCenterY = row.map { (it.box.top + it.box.bottom) / 2f }.average().toFloat()
                    val rowHeight = row.map { max(1, it.box.bottom - it.box.top) }.average().toFloat()

                    val minH = min(rowHeight, segHeight)
                    val yDist = abs(segCenterY - rowCenterY)

                    // Stacked lines in the same column overlap horizontally -> do NOT merge!
                    val overlapsHorizontallyWithAny = row.any { existing ->
                        val exWidth = max(1, existing.box.right - existing.box.left).toFloat()
                        val hOverlap = (min(existing.box.right, seg.box.right) - max(existing.box.left, seg.box.left)).toFloat()
                        hOverlap > min(exWidth, segWidth) * 0.25f
                    }

                    if (!overlapsHorizontallyWithAny && yDist <= minH * 0.55f && yDist < bestDistance) {
                        bestDistance = yDist
                        bestRowIndex = rIdx
                    }
                }

                if (bestRowIndex >= 0) {
                    rows[bestRowIndex].add(seg)
                } else {
                    rows.add(mutableListOf(seg))
                }
            }

            return rows
                .sortedBy { row -> row.map { (it.box.top + it.box.bottom) / 2f }.average() }
                .joinToString("\n") { row ->
                    row.sortedBy { it.box.left }
                        .joinToString(" ") { it.text }
                        .replace(Regex("\\s+"), " ")
                        .trim()
                }
        }
    }
}
