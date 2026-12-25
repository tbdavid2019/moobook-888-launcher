// molauncher contributors: added Kaleido 3 R3 luminance-only enhancement & monochrome E-Ink bitmap processor, 2026-12-19. SPDX-License-Identifier: AGPL-3.0-or-later
package com.saranomy.nolauncher

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import kotlin.math.roundToInt

enum class MonoDitherMode(val id: String, val label: String) {
    GRAYSCALE_16("grayscale16", "16 階灰階"),
    ATKINSON_1BIT("atkinson", "Atkinson 1-bit 點陣");

    companion object {
        fun resolve(id: String?): MonoDitherMode =
            entries.firstOrNull { it.id == id } ?: GRAYSCALE_16
    }
}

object EinkImageProcessor {
    /**
     * Applies the Kaleido 3 R3 recipe to an ARGB pixel buffer in-place:
     * contrast 1.20, brightness 0.985, and luminance-only 1.8x sharpening.
     * Cb/Cr chroma channels remain untouched and Y=0 black stays 0 (zero black-level lift).
     */
    fun applyKaleido3R3Pixels(
        pixels: IntArray,
        width: Int,
        height: Int,
        contrast: Float = 1.20f,
        brightness: Float = 0.985f,
        lumaSharpen: Float = 1.8f
    ) {
        val count = width * height
        if (count <= 0 || pixels.size < count) return

        val yArr = FloatArray(count)
        val cbArr = FloatArray(count)
        val crArr = FloatArray(count)
        val wasPureBlack = BooleanArray(count)

        var ySum = 0.0
        for (i in 0 until count) {
            val c = pixels[i]
            val r = (c ushr 16) and 0xFF
            val g = (c ushr 8) and 0xFF
            val b = c and 0xFF
            val y = 0.299f * r + 0.587f * g + 0.114f * b
            val cb = 128f - 0.168736f * r - 0.331264f * g + 0.5f * b
            val cr = 128f + 0.5f * r - 0.418688f * g - 0.081312f * b
            yArr[i] = y
            cbArr[i] = cb
            crArr[i] = cr
            if (r == 0 && g == 0 && b == 0) wasPureBlack[i] = true
            ySum += y
        }

        val meanY = (ySum / count).toFloat()
        val tonedY = FloatArray(count)
        for (i in 0 until count) {
            if (wasPureBlack[i]) {
                tonedY[i] = 0f
                continue
            }
            val contrasted = (meanY + contrast * (yArr[i] - meanY)).coerceIn(0f, 255f)
            tonedY[i] = (contrasted * brightness).coerceIn(0f, 255f)
        }

        // 3x3 SMOOTH kernel matching Pillow ImageFilter.SMOOTH: [1,1,1; 1,5,1; 1,1,1] / 13
        for (row in 0 until height) {
            val rPrev = (row - 1).coerceAtLeast(0)
            val rNext = (row + 1).coerceAtMost(height - 1)
            val rowOff = row * width
            val prevOff = rPrev * width
            val nextOff = rNext * width
            for (col in 0 until width) {
                val idx = rowOff + col
                if (wasPureBlack[idx]) {
                    pixels[idx] = -0x1000000
                    continue
                }
                val cPrev = (col - 1).coerceAtLeast(0)
                val cNext = (col + 1).coerceAtMost(width - 1)
                val smooth = (
                    tonedY[prevOff + cPrev] + tonedY[prevOff + col] + tonedY[prevOff + cNext] +
                        tonedY[rowOff + cPrev] + 5f * tonedY[idx] + tonedY[rowOff + cNext] +
                        tonedY[nextOff + cPrev] + tonedY[nextOff + col] + tonedY[nextOff + cNext]
                    ) / 13f
                val finalY = (smooth + lumaSharpen * (tonedY[idx] - smooth)).coerceIn(0f, 255f)
                val cb = cbArr[idx] - 128f
                val cr = crArr[idx] - 128f
                val r = (finalY + 1.402f * cr).roundToInt().coerceIn(0, 255)
                val g = (finalY - 0.344136f * cb - 0.714136f * cr).roundToInt().coerceIn(0, 255)
                val b = (finalY + 1.772f * cb).roundToInt().coerceIn(0, 255)
                val alpha = pixels[idx] and -0x1000000
                pixels[idx] = alpha or (r shl 16) or (g shl 8) or b
            }
        }
    }

    /**
     * 1-bit Atkinson error diffusion (diffuses 6/8 of quantization error for crisp
     * monochrome E-Ink contrast and pure-white highlights). Values >= [whiteClip] snap
     * directly to 255 without diffusing error so white-bg illustrations blend seamlessly.
     */
    fun atkinsonDitherPixels(
        grayPixels: IntArray,
        width: Int,
        height: Int,
        threshold: Int = 128,
        whiteClip: Int = 250
    ): IntArray {
        val count = width * height
        if (count <= 0 || grayPixels.size < count) return IntArray(0)
        val buf = FloatArray(count) { grayPixels[it].coerceIn(0, 255).toFloat() }
        val out = IntArray(count)
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                val idx = row + x
                if (grayPixels[idx] >= whiteClip) {
                    out[idx] = 255
                    continue
                }
                val oldVal = buf[idx]
                val newVal = if (oldVal >= threshold) 255 else 0
                out[idx] = newVal
                val err = (oldVal - newVal) / 8f
                if (err == 0f) continue
                if (x + 1 < width) buf[idx + 1] += err
                if (x + 2 < width) buf[idx + 2] += err
                if (y + 1 < height) {
                    val nextRow = idx + width
                    if (x - 1 >= 0) buf[nextRow - 1] += err
                    buf[nextRow] += err
                    if (x + 1 < width) buf[nextRow + 1] += err
                }
                if (y + 2 < height) {
                    buf[idx + width * 2] += err
                }
            }
        }
        return out
    }

    /**
     * 16-level (4-bit) Floyd-Steinberg error diffusion matching 16-gray E-Ink panels.
     */
    fun grayscale16DitherPixels(
        grayPixels: IntArray,
        width: Int,
        height: Int,
        levels: Int = 16,
        whiteClip: Int = 256
    ): IntArray {
        val count = width * height
        if (count <= 0 || grayPixels.size < count) return IntArray(0)
        val buf = FloatArray(count) { grayPixels[it].coerceIn(0, 255).toFloat() }
        val out = IntArray(count)
        val step = 255f / (levels - 1).coerceAtLeast(1)
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                val idx = row + x
                if (grayPixels[idx] >= whiteClip) {
                    out[idx] = 255
                    continue
                }
                val oldVal = buf[idx].coerceIn(0f, 255f)
                val newVal = ((oldVal / step).roundToInt() * step).roundToInt().coerceIn(0, 255)
                out[idx] = newVal
                val err = oldVal - newVal
                if (err == 0f) continue
                if (x + 1 < width) buf[idx + 1] += err * 7f / 16f
                if (y + 1 < height) {
                    val nextRow = idx + width
                    if (x - 1 >= 0) buf[nextRow - 1] += err * 3f / 16f
                    buf[nextRow] += err * 5f / 16f
                    if (x + 1 < width) buf[nextRow + 1] += err * 1f / 16f
                }
            }
        }
        return out
    }

    /**
     * Converts an ARGB [pixels] buffer in-place to monochrome E-Ink dithered ARGB pixels.
     */
    fun applyMonoDitherToPixels(
        pixels: IntArray,
        width: Int,
        height: Int,
        mode: MonoDitherMode = MonoDitherMode.GRAYSCALE_16,
        contrast: Float = 1.06f,
        whiteClip: Int = 250
    ) {
        val count = width * height
        if (count <= 0 || pixels.size < count) return
        val gray = IntArray(count)
        for (i in 0 until count) {
            val c = pixels[i]
            val r = (c ushr 16) and 0xFF
            val g = (c ushr 8) and 0xFF
            val b = c and 0xFF
            val lum = 0.299f * r + 0.587f * g + 0.114f * b
            val adjusted = if (contrast != 1f) {
                (128f + contrast * (lum - 128f)).roundToInt().coerceIn(0, 255)
            } else {
                lum.roundToInt().coerceIn(0, 255)
            }
            gray[i] = adjusted
        }
        val dithered = when (mode) {
            MonoDitherMode.ATKINSON_1BIT -> atkinsonDitherPixels(gray, width, height, whiteClip = whiteClip)
            MonoDitherMode.GRAYSCALE_16 -> grayscale16DitherPixels(
                gray,
                width,
                height,
                whiteClip = if (whiteClip < 255) whiteClip else 256
            )
        }
        for (i in 0 until count) {
            val v = dithered[i]
            pixels[i] = -0x1000000 or (v shl 16) or (v shl 8) or v
        }
    }

    fun applyMonoDither(
        bitmap: Bitmap,
        mode: MonoDitherMode = MonoDitherMode.GRAYSCALE_16,
        contrast: Float = 1.06f,
        whiteClip: Int = 250,
        dotScale: Int = 1
    ): Bitmap {
        val safeScale = if (dotScale >= 2) 2 else 1
        val workW = (bitmap.width / safeScale).coerceAtLeast(1)
        val workH = (bitmap.height / safeScale).coerceAtLeast(1)
        val workBmp = if (safeScale > 1) {
            Bitmap.createScaledBitmap(bitmap, workW, workH, true)
        } else if (bitmap.isMutable && bitmap.config == Bitmap.Config.ARGB_8888) {
            bitmap
        } else {
            bitmap.copy(Bitmap.Config.ARGB_8888, true)
        }
        val pixels = IntArray(workW * workH)
        workBmp.getPixels(pixels, 0, workW, 0, 0, workW, workH)
        applyMonoDitherToPixels(pixels, workW, workH, mode = mode, contrast = contrast, whiteClip = whiteClip)
        workBmp.setPixels(pixels, 0, workW, 0, 0, workW, workH)
        if (safeScale > 1) {
            val scaled = Bitmap.createScaledBitmap(workBmp, bitmap.width, bitmap.height, false)
            if (workBmp !== bitmap && !workBmp.isRecycled) workBmp.recycle()
            return scaled
        }
        return workBmp
    }

    fun applyKaleido3R3(bitmap: Bitmap): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        val mutable = if (bitmap.isMutable && bitmap.config == Bitmap.Config.ARGB_8888) {
            bitmap
        } else {
            bitmap.copy(Bitmap.Config.ARGB_8888, true)
        }
        val pixels = IntArray(w * h)
        mutable.getPixels(pixels, 0, w, 0, 0, w, h)
        applyKaleido3R3Pixels(pixels, w, h)
        mutable.setPixels(pixels, 0, w, 0, 0, w, h)
        return mutable
    }

    fun toGrayscaleBitmap(bitmap: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
        }
        canvas.drawBitmap(bitmap, 0f, 0f, paint)
        return out
    }
}
