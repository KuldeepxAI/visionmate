package com.visionmate.camera

import android.graphics.Bitmap
import android.os.SystemClock
import com.visionmate.model.FrameMetrics
import com.visionmate.model.FrameQualityVerdict
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Fast (< 20 ms) pre-inference frame quality gate checking for covered/dark lenses
 * and motion blur using a discrete 3x3 Laplacian variance filter on a downsampled
 * luminance buffer.
 */
class FrameQualityGate(
    private val minLuminanceThreshold: Double = DEFAULT_MIN_LUMINANCE,
    private val minLaplacianVariance: Double = DEFAULT_MIN_LAPLACIAN_VARIANCE,
    private val sampleMaxEdge: Int = DEFAULT_SAMPLE_EDGE,
) {

    fun evaluate(bitmap: Bitmap): FrameQualityVerdict {
        val startMs = SystemClock.elapsedRealtime()
        val (sampleWidth, sampleHeight) = computeSampleDimensions(bitmap.width, bitmap.height)
        val scaled = if (bitmap.width != sampleWidth || bitmap.height != sampleHeight) {
            Bitmap.createScaledBitmap(bitmap, sampleWidth, sampleHeight, true)
        } else {
            bitmap
        }

        val pixelCount = sampleWidth * sampleHeight
        val pixels = IntArray(pixelCount)
        scaled.getPixels(pixels, 0, sampleWidth, 0, 0, sampleWidth, sampleHeight)
        if (scaled !== bitmap) {
            scaled.recycle()
        }

        val luma = IntArray(pixelCount)
        for (i in 0 until pixelCount) {
            val argb = pixels[i]
            val r = (argb shr 16) and 0xFF
            val g = (argb shr 8) and 0xFF
            val b = argb and 0xFF
            // ITU-R BT.601 integer luminance approximation
            luma[i] = (77 * r + 150 * g + 29 * b) shr 8
        }

        val elapsed = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)
        return evaluateGrayscale(luma, sampleWidth, sampleHeight, elapsed)
    }

    /**
     * Pure JVM-testable luminance + Laplacian variance evaluation on an 8-bit grayscale array.
     */
    fun evaluateGrayscale(
        luma: IntArray,
        width: Int,
        height: Int,
        elapsedMs: Long = 1L,
    ): FrameQualityVerdict {
        if (width < 3 || height < 3 || luma.size < width * height) {
            val metrics = FrameMetrics(0.0, 0.0, elapsedMs)
            return FrameQualityVerdict.TooDark(metrics)
        }

        var lumaSum = 0L
        val total = width * height
        for (i in 0 until total) {
            lumaSum += luma[i].coerceIn(0, 255)
        }
        val meanLuma = lumaSum.toDouble() / total.toDouble()

        // Compute discrete 3x3 Laplacian variance over interior pixels
        var lapSum = 0.0
        var lapSqSum = 0.0
        var count = 0
        for (y in 1 until height - 1) {
            val rowOffset = y * width
            val topOffset = (y - 1) * width
            val bottomOffset = (y + 1) * width
            for (x in 1 until width - 1) {
                val center = luma[rowOffset + x]
                val lap = (
                    luma[topOffset + x] +
                        luma[bottomOffset + x] +
                        luma[rowOffset + x - 1] +
                        luma[rowOffset + x + 1] -
                        4 * center
                    ).toDouble()
                lapSum += lap
                lapSqSum += lap * lap
                count++
            }
        }

        val meanLap = if (count > 0) lapSum / count else 0.0
        val variance = if (count > 0) (lapSqSum / count) - (meanLap * meanLap) else 0.0
        val safeVariance = variance.coerceAtLeast(0.0)
        val metrics = FrameMetrics(
            meanLuminance = meanLuma,
            laplacianVariance = safeVariance,
            evaluationTimeMs = elapsedMs,
        )

        return when {
            meanLuma < minLuminanceThreshold -> FrameQualityVerdict.TooDark(metrics)
            safeVariance < minLaplacianVariance -> FrameQualityVerdict.TooBlurry(metrics)
            else -> FrameQualityVerdict.Good(metrics)
        }
    }

    private fun computeSampleDimensions(width: Int, height: Int): Pair<Int, Int> {
        val longest = max(width, height).coerceAtLeast(1)
        if (longest <= sampleMaxEdge) return width.coerceAtLeast(3) to height.coerceAtLeast(3)
        val scale = sampleMaxEdge.toFloat() / longest.toFloat()
        val w = (width * scale).roundToInt().coerceAtLeast(3)
        val h = (height * scale).roundToInt().coerceAtLeast(3)
        return w to h
    }

    companion object {
        const val DEFAULT_MIN_LUMINANCE = 24.0
        const val DEFAULT_MIN_LAPLACIAN_VARIANCE = 32.0
        const val DEFAULT_SAMPLE_EDGE = 160
    }
}
