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
import android.media.ExifInterface
import android.net.Uri
import com.fi.core.FiBridge
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.sqrt

/**
 * Optimized Android counterpart to `FiApp/Services/ImagePrepPipeline.swift`.
 * - Subsampled JPEG decode (`inSampleSize`) avoids allocating full 12–64 MP camera buffers
 * - Fast 160px luminance grid auto-crop detects receipt paper against darker desk surfaces
 * - 2-step adaptive JPEG compression targets Swift `ReceiptCore`'s byte budget
 * - Offline ML Kit text recognition with safe timeout fallback (uses Play Services so APK stays 16 KB aligned)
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
        val processingMs: Long,
        val previewBitmap: Bitmap
    ) {
        val savingsPercent: Int
            get() {
                if (originalBytes <= 0) return 0
                val saved = maxOf(0, originalBytes - compressedBytes)
                return ((saved.toDouble() / originalBytes.toDouble()) * 100.0).toInt()
            }
    }

    fun readBytes(context: Context, uri: Uri): ByteArray? =
        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }

    fun prepare(
        context: Context,
        rawBytes: ByteArray,
        filterMode: String = "document_bw",
        initialQuality: Int = 75,
        autoCrop: Boolean = true
    ): Result? {
        val startNs = System.nanoTime()

        // Ask Swift ReceiptCore for the target dimensions & byte budget
        val maxDim = FiBridge.recommendedMaxDimension().toInt()
        val targetMaxBytes = FiBridge.recommendedTargetMaxBytes().toInt()

        // 1. Subsampled decode (~2x maxDim) to keep memory & decode time low
        val decoded = decodeSubsampled(rawBytes, maxDim * 2) ?: return null
        val rotated = applyExifRotation(rawBytes, decoded)

        // 2. Fast optional bright-paper auto-crop on a tiny 160px grid
        var working = rotated
        var didCrop = false
        if (autoCrop) {
            val cropRect = detectBrightReceiptBounds(rotated)
            if (cropRect != null) {
                working = Bitmap.createBitmap(
                    rotated,
                    cropRect.left,
                    cropRect.top,
                    cropRect.width(),
                    cropRect.height()
                )
                didCrop = true
            }
        }

        // 3. Scale to Swift's recommended max dimension
        val targetW = FiBridge.scaledWidth(working.width.toLong(), working.height.toLong(), maxDim.toLong()).toInt()
        val targetH = FiBridge.scaledHeight(working.width.toLong(), working.height.toLong(), maxDim.toLong()).toInt()
        val resized = if (targetW < working.width || targetH < working.height) {
            Bitmap.createScaledBitmap(working, targetW, targetH, true)
        } else {
            working
        }

        // 4. Filter tuned for receipt legibility & smaller file sizes
        val filtered = applyFilter(resized, filterMode)

        // 5. Smart 2-step adaptive JPEG compression toward targetMaxBytes
        var quality = initialQuality.coerceIn(45, 95)
        var jpegBytes = compressJpeg(filtered, quality)
        if (jpegBytes.size > targetMaxBytes && quality > 45) {
            val ratio = targetMaxBytes.toDouble() / jpegBytes.size.toDouble()
            val estimated = (quality * sqrt(ratio) * 0.94).toInt().coerceIn(45, quality - 6)
            quality = estimated
            jpegBytes = compressJpeg(filtered, quality)
            if (jpegBytes.size > targetMaxBytes && quality > 45) {
                quality = 45
                jpegBytes = compressJpeg(filtered, quality)
            }
        }

        val shaPrefix = MessageDigest.getInstance("SHA-256")
            .digest(jpegBytes)
            .take(8)
            .joinToString("") { "%02x".format(it) }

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
            filter = filterMode,
            sha256 = shaPrefix,
            didAutoCrop = didCrop,
            processingMs = elapsedMs,
            previewBitmap = filtered
        )
    }

    /**
     * Runs offline on-device OCR via Play Services ML Kit and returns a JSON array of
     * normalized top-left bounding boxes for Swift `ReceiptQuickParser.reconstructLines(from:)`.
     */
    fun recognizeTextBoxesBlocking(bitmap: Bitmap): String {
        val w = maxOf(1, bitmap.width).toFloat()
        val h = maxOf(1, bitmap.height).toFloat()
        return try {
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            val input = InputImage.fromBitmap(bitmap, 0)
            val latch = CountDownLatch(1)
            val out = JSONArray()
            recognizer.process(input)
                .addOnSuccessListener { result ->
                    for (block in result.textBlocks) {
                        for (line in block.lines) {
                            val box = line.boundingBox ?: continue
                            val text = line.text.trim()
                            if (text.isEmpty()) continue
                            out.put(
                                JSONObject().apply {
                                    put("text", text)
                                    put("minX", (box.left / w).toDouble().coerceIn(0.0, 1.0))
                                    put("minY", (box.top / h).toDouble().coerceIn(0.0, 1.0))
                                    put("maxX", (box.right / w).toDouble().coerceIn(0.0, 1.0))
                                    put("maxY", (box.bottom / h).toDouble().coerceIn(0.0, 1.0))
                                    put("confidence", (line.confidence ?: 0.85f).toDouble().coerceIn(0.0, 1.0))
                                }
                            )
                        }
                    }
                    latch.countDown()
                }
                .addOnFailureListener {
                    latch.countDown()
                }
            latch.await(2800, TimeUnit.MILLISECONDS)
            recognizer.close()
            out.toString()
        } catch (_: Throwable) {
            "[]"
        }
    }

    /** Generates a crisp QR code bitmap using ZXing for team invites & device linking. */
    fun generateQRBitmap(payload: String, sizePx: Int = 512): Bitmap? {
        return try {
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
    }

    /**
     * Runs offline on-device OCR via Play Services ML Kit with a 2.5s timeout.
     * Safe to call on a background thread; returns "" if Play Services or OCR is unavailable.
     */
    fun recognizeTextBlocking(bitmap: Bitmap): String {
        return try {
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            val input = InputImage.fromBitmap(bitmap, 0)
            val latch = CountDownLatch(1)
            var extracted = ""
            recognizer.process(input)
                .addOnSuccessListener { result ->
                    extracted = result.text ?: ""
                    latch.countDown()
                }
                .addOnFailureListener {
                    latch.countDown()
                }
            latch.await(2500, TimeUnit.MILLISECONDS)
            recognizer.close()
            extracted.trim()
        } catch (_: Throwable) {
            ""
        }
    }

    private fun decodeSubsampled(rawBytes: ByteArray, reqMaxDim: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (longest / sample > reqMaxDim) {
            sample *= 2
        }
        return BitmapFactory.decodeByteArray(
            rawBytes,
            0,
            rawBytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample }
        )
    }

    /**
     * Detects a bright paper receipt surrounded by a darker surface using a tiny 160px luminance grid.
     * Returns null if the image is already tightly cropped or contrast is too low.
     */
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
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                val l = (r * 3 + g * 6 + b) / 10
                lum[y * gridW + x] = l
                lumSum += l
                if (x < 6 || x >= gridW - 6 || y < 6 || y >= gridH - 6) {
                    edgeSum += l
                    edgeCount++
                }
            }
        }
        val avgEdge = if (edgeCount > 0) edgeSum.toDouble() / edgeCount else 0.0
        val avgAll = lumSum.toDouble() / pixels.size
        // Only trim when borders are noticeably darker than the paper interior
        if (avgAll - avgEdge < 16.0) return null

        val threshold = (avgEdge + 24.0).coerceAtLeast(135.0)
        var minX = gridW
        var maxX = 0
        var minY = gridH
        var maxY = 0
        var bright = 0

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
        val left = ((maxOf(0, minX - pad)).toFloat() / gridW * w).toInt()
        val top = ((maxOf(0, minY - pad)).toFloat() / gridH * h).toInt()
        val right = ((minOf(gridW, maxX + pad)).toFloat() / gridW * w).toInt()
        val bottom = ((minOf(gridH, maxY + pad)).toFloat() / gridH * h).toInt()

        val areaRatio = ((right - left).toDouble() * (bottom - top).toDouble()) / (w.toDouble() * h.toDouble())
        if (areaRatio < 0.35 || areaRatio > 0.94) return null
        return Rect(left, top, right, bottom)
    }

    private fun compressJpeg(bitmap: Bitmap, quality: Int): ByteArray {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
        return out.toByteArray()
    }

    private fun applyFilter(source: Bitmap, filterMode: String): Bitmap {
        if (filterMode == "original") return source

        val cm = when (filterMode) {
            "document_bw" -> {
                val sat = ColorMatrix().apply { setSaturation(0f) }
                val contrast = 1.35f
                val translate = (-0.5f * contrast + 0.5f) * 255f + 12f
                val boost = ColorMatrix(
                    floatArrayOf(
                        contrast, 0f, 0f, 0f, translate,
                        0f, contrast, 0f, 0f, translate,
                        0f, 0f, contrast, 0f, translate,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                sat.postConcat(boost)
                sat
            }
            "enhanced" -> {
                val contrast = 1.18f
                val translate = (-0.5f * contrast + 0.5f) * 255f + 6f
                ColorMatrix(
                    floatArrayOf(
                        contrast, 0f, 0f, 0f, translate,
                        0f, contrast, 0f, 0f, translate,
                        0f, 0f, contrast, 0f, translate,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            }
            else -> return source
        }

        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(cm)
        }
        canvas.drawBitmap(source, 0f, 0f, paint)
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
        val matrix = Matrix().apply { postRotate(degrees) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    fun formatBytes(bytes: Int): String =
        if (bytes >= 1_000_000) "%.1f MB".format(bytes / 1_000_000.0)
        else "${maxOf(1, (bytes / 1_000.0).toInt())} KB"
}
