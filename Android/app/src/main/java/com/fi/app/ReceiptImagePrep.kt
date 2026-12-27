package com.fi.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.fi.app.core.RecognizedTextBox
import com.fi.app.model.CompressionPreset
import com.fi.app.model.ImageFilterMode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Pure-Kotlin Android image prep & ML Kit OCR pipeline:
 * - Zero JNI / NDK bridge dependencies
 * - Subsampled JPEG decode avoids full 12–64 MP camera allocations
 * - Automatic colored/ballpoint pen ink detection switches `document_bw` -> `enhanced` so handwriting isn't washed out
 * - Fast 160px bright-paper auto-crop & 2-step adaptive JPEG compression
 */
object ReceiptImagePrep {

    data class Result(
        val file: File,
        val filename: String,
        val originalBytes: Int,
        val compressedBytes: Int,
        val width: Int,
        val height: Int,
        val qualityUsed: Int,
        val filter: String,
        val sha256: String,
        val didAutoCrop: Boolean,
        val isLikelyHandwritten: Boolean,
        val processingMs: Long,
        val previewBitmap: Bitmap,
        val isBlurry: Boolean = false,
        val hasGlare: Boolean = false,
        val qualityWarning: String? = null
    )

    data class QualityAnalysis(
        val sharpnessVariance: Double,
        val glareRatio: Double,
        val isBlurry: Boolean,
        val hasGlare: Boolean,
        val warning: String?
    )

    fun analyzeQuality(bitmap: Bitmap): QualityAnalysis {
        val sample = Bitmap.createScaledBitmap(bitmap, 256, maxOf(1, (256.0 * bitmap.height / maxOf(1, bitmap.width)).roundToInt()), true)
        val w = sample.width
        val h = sample.height
        val pixels = IntArray(w * h)
        sample.getPixels(pixels, 0, w, 0, 0, w, h)
        val luma = DoubleArray(w * h)
        var glareCount = 0
        for (i in pixels.indices) {
            val p = pixels[i]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            val y = 0.299 * r + 0.587 * g + 0.114 * b
            luma[i] = y
            if (y > 248.0) glareCount++
        }
        var sum = 0.0
        var sumSq = 0.0
        var count = 0
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val idx = y * w + x
                val lap = 4.0 * luma[idx] - luma[idx - 1] - luma[idx + 1] - luma[idx - w] - luma[idx + w]
                sum += lap
                sumSq += lap * lap
                count++
            }
        }
        val mean = if (count > 0) sum / count else 0.0
        val variance = if (count > 0) (sumSq / count) - (mean * mean) else 0.0
        val glareRatio = glareCount.toDouble() / maxOf(1, pixels.size).toDouble()
        val isBlurry = variance < 110.0
        val hasGlare = glareRatio > 0.35
        val warning = when {
            isBlurry && hasGlare -> "Looks blurry with glare — hold steady and tilt away from light."
            isBlurry -> "Shot looks slightly blurry — hold steady for sharper totals."
            hasGlare -> "Bright glare detected — tilt slightly away from overhead light."
            else -> null
        }
        return QualityAnalysis(variance, glareRatio, isBlurry, hasGlare, warning)
    }

    fun renderPdfToJpegBytes(context: Context, uri: Uri, maxPages: Int = 3): ByteArray? {
        return try {
            val pfd: ParcelFileDescriptor = context.contentResolver.openFileDescriptor(uri, "r") ?: return null
            pfd.use {
                PdfRenderer(it).use { renderer ->
                    val pageCount = minOf(maxPages, renderer.pageCount)
                    if (pageCount <= 0) return null
                    val bitmaps = mutableListOf<Bitmap>()
                    for (i in 0 until pageCount) {
                        renderer.openPage(i).use { page ->
                            val scale = 1400.0 / maxOf(1, page.width)
                            val w = maxOf(1, (page.width * scale).roundToInt())
                            val h = maxOf(1, (page.height * scale).roundToInt())
                            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            Canvas(bmp).drawColor(android.graphics.Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            bitmaps.add(bmp)
                        }
                    }
                    if (bitmaps.size == 1) {
                        compressJpeg(bitmaps[0], 85)
                    } else {
                        val totalW = bitmaps.maxOf { it.width }
                        val totalH = bitmaps.sumOf { it.height }
                        val out = Bitmap.createBitmap(totalW, totalH, Bitmap.Config.ARGB_8888)
                        val canvas = Canvas(out)
                        canvas.drawColor(android.graphics.Color.WHITE)
                        var y = 0f
                        for (b in bitmaps) {
                            canvas.drawBitmap(b, 0f, y, null)
                            y += b.height.toFloat()
                        }
                        compressJpeg(out, 85)
                    }
                }
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun readBytes(context: Context, uri: Uri): ByteArray? =
        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }

    fun prepare(
        context: Context,
        rawBytes: ByteArray,
        filterMode: String = ImageFilterMode.DOCUMENT_BW.rawValue,
        preset: CompressionPreset = CompressionPreset.BALANCED,
        autoCrop: Boolean = true
    ): Result? {
        val startNs = System.nanoTime()
        val maxDim = preset.maxDimension
        val targetMaxBytes = preset.targetMaxBytes

        val decoded = decodeSubsampled(rawBytes, maxDim * 2) ?: return null
        val rotated = applyExifRotation(rawBytes, decoded)

        var working = rotated
        var didCrop = false
        if (autoCrop) {
            detectBrightReceiptBounds(rotated)?.let { r ->
                working = Bitmap.createBitmap(rotated, r.left, r.top, r.width(), r.height())
                didCrop = true
            }
        }

        val (targetW, targetH) = scaledDimensions(working.width, working.height, maxDim)
        val resized = if (targetW < working.width || targetH < working.height) {
            Bitmap.createScaledBitmap(working, targetW, targetH, true)
        } else working

        // Auto-preserve handwritten/colored pen ink instead of washing it out with B&W thresholding.
        val inkDetected = detectColoredInkOnPaper(resized)
        val effectiveFilter = if (filterMode == ImageFilterMode.DOCUMENT_BW.rawValue && inkDetected) {
            ImageFilterMode.ENHANCED.rawValue
        } else filterMode

        val filtered = applyFilter(resized, effectiveFilter)
        val qa = analyzeQuality(resized)

        var quality = preset.initialQuality.coerceIn(45, 95)
        var jpegBytes = compressJpeg(filtered, quality)
        if (jpegBytes.size > targetMaxBytes && quality > 45) {
            val ratio = targetMaxBytes.toDouble() / jpegBytes.size.toDouble()
            quality = (quality * sqrt(ratio) * 0.94).toInt().coerceIn(45, quality - 6)
            jpegBytes = compressJpeg(filtered, quality)
            if (jpegBytes.size > targetMaxBytes && quality > 45) {
                quality = 45
                jpegBytes = compressJpeg(filtered, quality)
            }
        }

        val shaPrefix = MessageDigest.getInstance("SHA-256")
            .digest(jpegBytes).take(8).joinToString("") { "%02x".format(it) }

        val dir = File(context.filesDir, "receipts").apply { mkdirs() }
        val filename = "receipt_${UUID.randomUUID().toString().take(8).lowercase()}.jpg"
        val outFile = File(dir, filename)
        outFile.writeBytes(jpegBytes)
        val elapsedMs = maxOf(1L, (System.nanoTime() - startNs) / 1_000_000L)

        return Result(
            file = outFile,
            filename = filename,
            originalBytes = maxOf(rawBytes.size, jpegBytes.size),
            compressedBytes = jpegBytes.size,
            width = filtered.width,
            height = filtered.height,
            qualityUsed = quality,
            filter = effectiveFilter,
            sha256 = shaPrefix,
            didAutoCrop = didCrop,
            isLikelyHandwritten = inkDetected,
            processingMs = elapsedMs,
            previewBitmap = filtered,
            isBlurry = qa.isBlurry,
            hasGlare = qa.hasGlare,
            qualityWarning = qa.warning
        )
    }

    fun recognizeTextBoxesBlocking(bitmap: Bitmap): List<RecognizedTextBox> {
        val w = maxOf(1, bitmap.width).toDouble()
        val h = maxOf(1, bitmap.height).toDouble()
        return try {
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            val input = InputImage.fromBitmap(bitmap, 0)
            val latch = CountDownLatch(1)
            val out = mutableListOf<RecognizedTextBox>()
            recognizer.process(input)
                .addOnSuccessListener { result ->
                    for (block in result.textBlocks) {
                        for (line in block.lines) {
                            val box = line.boundingBox ?: continue
                            val text = line.text.trim()
                            if (text.isEmpty()) continue
                            out.add(
                                RecognizedTextBox(
                                    text = text,
                                    minX = (box.left / w).coerceIn(0.0, 1.0),
                                    minY = (box.top / h).coerceIn(0.0, 1.0),
                                    maxX = (box.right / w).coerceIn(0.0, 1.0),
                                    maxY = (box.bottom / h).coerceIn(0.0, 1.0),
                                    confidence = (line.confidence ?: 0.82f).toDouble().coerceIn(0.0, 1.0)
                                )
                            )
                        }
                    }
                    latch.countDown()
                }
                .addOnFailureListener { latch.countDown() }
            latch.await(3000, TimeUnit.MILLISECONDS)
            recognizer.close()
            out
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun sha256Hex(bytes: ByteArray): String =
        java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    /**
     * Stitches multiple scanned receipt/invoice pages vertically into one continuous JPEG.
     */
    fun stitchPagesVertically(pages: List<ByteArray>, maxWidth: Int = 1400): ByteArray? {
        if (pages.isEmpty()) return null
        if (pages.size == 1) return pages.first()
        val bitmaps = pages.mapNotNull { decodeSubsampled(it, maxWidth) }
        if (bitmaps.isEmpty()) return null
        if (bitmaps.size == 1) return compressJpeg(bitmaps.first(), 80)

        val separator = 12
        val scaled = bitmaps.map { bmp ->
            if (bmp.width > maxWidth) {
                val h = maxOf(1, (bmp.height.toDouble() * maxWidth.toDouble() / bmp.width.toDouble()).roundToInt())
                Bitmap.createScaledBitmap(bmp, maxWidth, h, true)
            } else bmp
        }
        val canvasWidth = scaled.maxOf { it.width }
        val totalHeight = scaled.sumOf { it.height } + separator * (scaled.size - 1)
        val out = Bitmap.createBitmap(canvasWidth, totalHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(android.graphics.Color.WHITE)
        var y = 0f
        for (bmp in scaled) {
            val x = (canvasWidth - bmp.width) / 2f
            canvas.drawBitmap(bmp, x, y, null)
            y += bmp.height + separator
        }
        return compressJpeg(out, 80)
    }

    fun generateQRBitmap(payload: String, sizePx: Int = 512): Bitmap? = try {
        val matrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, sizePx, sizePx)
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        for (x in 0 until sizePx) {
            for (y in 0 until sizePx) {
                bmp.setPixel(x, y, if (matrix.get(x, y)) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
            }
        }
        bmp
    } catch (_: Throwable) {
        null
    }

    private fun scaledDimensions(width: Int, height: Int, maxDim: Int): Pair<Int, Int> {
        val longest = maxOf(width, height)
        if (longest <= maxDim || longest <= 0) return width to height
        val scale = maxDim.toDouble() / longest.toDouble()
        return maxOf(1, (width * scale).roundToInt()) to maxOf(1, (height * scale).roundToInt())
    }

    private fun detectColoredInkOnPaper(bitmap: Bitmap): Boolean {
        if (bitmap.width < 80 || bitmap.height < 80) return false
        val w = 96
        val h = maxOf(1, (bitmap.height.toFloat() / bitmap.width.toFloat() * w).toInt())
        val tiny = Bitmap.createScaledBitmap(bitmap, w, h, false)
        val pixels = IntArray(w * h)
        tiny.getPixels(pixels, 0, w, 0, 0, w, h)
        var paper = 0
        var coloredInk = 0
        for (p in pixels) {
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            val maxC = maxOf(r, g, b)
            val minC = minOf(r, g, b)
            val lum = (r * 3 + g * 6 + b) / 10
            if (lum >= 175 && (maxC - minC) < 28) paper++
            else if (lum in 35..205 && (maxC - minC) >= 38 && (b > r + 22 || r > g + 35)) coloredInk++
        }
        val total = maxOf(1, pixels.size).toDouble()
        return (paper / total) >= 0.35 && (coloredInk / total) in 0.008..0.30
    }

    private fun decodeSubsampled(rawBytes: ByteArray, reqMaxDim: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (longest / sample > reqMaxDim) sample *= 2
        return BitmapFactory.decodeByteArray(
            rawBytes, 0, rawBytes.size, BitmapFactory.Options().apply { inSampleSize = sample }
        )
    }

    private fun detectBrightReceiptBounds(bitmap: Bitmap): Rect? {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 200 || h < 200) return null
        val gridW = 160
        val gridH = maxOf(1, (h.toFloat() / w.toFloat() * gridW).toInt())
        val tiny = Bitmap.createScaledBitmap(bitmap, gridW, gridH, false)
        val pixels = IntArray(gridW * gridH)
        tiny.getPixels(pixels, 0, gridW, 0, 0, gridW, gridH)
        var lumSum = 0L
        var edgeSum = 0L
        var edgeCount = 0L
        val lum = IntArray(pixels.size)
        for (y in 0 until gridH) {
            for (x in 0 until gridW) {
                val p = pixels[y * gridW + x]
                val l = (((p shr 16) and 0xFF) * 3 + ((p shr 8) and 0xFF) * 6 + (p and 0xFF)) / 10
                lum[y * gridW + x] = l
                lumSum += l
                if (x < 6 || x >= gridW - 6 || y < 6 || y >= gridH - 6) {
                    edgeSum += l; edgeCount++
                }
            }
        }
        val avgEdge = if (edgeCount > 0) edgeSum.toDouble() / edgeCount else 0.0
        val avgAll = lumSum.toDouble() / pixels.size
        if (avgAll - avgEdge < 16.0) return null
        val threshold = (avgEdge + 24.0).coerceAtLeast(135.0)
        var minX = gridW; var maxX = 0; var minY = gridH; var maxY = 0; var bright = 0
        for (y in 0 until gridH) {
            for (x in 0 until gridW) {
                if (lum[y * gridW + x] >= threshold) {
                    bright++
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (bright < (pixels.size * 0.18).toInt() || minX >= maxX || minY >= maxY) return null
        val pad = 4
        val left = (maxOf(0, minX - pad).toFloat() / gridW * w).toInt()
        val top = (maxOf(0, minY - pad).toFloat() / gridH * h).toInt()
        val right = (minOf(gridW, maxX + pad).toFloat() / gridW * w).toInt()
        val bottom = (minOf(gridH, maxY + pad).toFloat() / gridH * h).toInt()
        val areaRatio = ((right - left).toDouble() * (bottom - top).toDouble()) / (w.toDouble() * h.toDouble())
        if (areaRatio < 0.35 || areaRatio > 0.94) return null
        return Rect(left, top, right, bottom)
    }

    private fun compressJpeg(bitmap: Bitmap, quality: Int): ByteArray =
        ByteArrayOutputStream().apply { bitmap.compress(Bitmap.CompressFormat.JPEG, quality, this) }.toByteArray()

    private fun applyFilter(source: Bitmap, filterMode: String): Bitmap {
        if (filterMode == ImageFilterMode.ORIGINAL.rawValue) return source
        val cm = when (filterMode) {
            ImageFilterMode.DOCUMENT_BW.rawValue -> {
                val sat = ColorMatrix().apply { setSaturation(0f) }
                val c = 1.35f
                val t = (-0.5f * c + 0.5f) * 255f + 12f
                sat.postConcat(ColorMatrix(floatArrayOf(c, 0f, 0f, 0f, t, 0f, c, 0f, 0f, t, 0f, 0f, c, 0f, t, 0f, 0f, 0f, 1f, 0f)))
                sat
            }
            ImageFilterMode.ENHANCED.rawValue -> {
                val c = 1.18f
                val t = (-0.5f * c + 0.5f) * 255f + 6f
                ColorMatrix(floatArrayOf(c, 0f, 0f, 0f, t, 0f, c, 0f, 0f, t, 0f, 0f, c, 0f, t, 0f, 0f, 0f, 1f, 0f))
            }
            else -> return source
        }
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(source, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG).apply { colorFilter = ColorMatrixColorFilter(cm) })
        return out
    }

    private fun applyExifRotation(rawBytes: ByteArray, bitmap: Bitmap): Bitmap {
        val orientation = try {
            ExifInterface(ByteArrayInputStream(rawBytes))
                .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (degrees == 0f) return bitmap
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(degrees) }, true)
    }
}
