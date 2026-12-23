package com.visionmate

import com.visionmate.camera.FrameQualityGate
import com.visionmate.model.FrameQualityVerdict
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameQualityGateTest {

    private val gate = FrameQualityGate()

    @Test
    fun coveredLensOrDarkFrameIsRejectedAsTooDark() {
        val width = 40
        val height = 40
        val darkPixels = IntArray(width * height) { 8 }

        val verdict = gate.evaluateGrayscale(darkPixels, width, height)
        assertTrue("Expected TooDark but got $verdict", verdict is FrameQualityVerdict.TooDark)
    }

    @Test
    fun uniformBrightBlurryFrameIsRejectedAsTooBlurry() {
        val width = 40
        val height = 40
        val smoothBright = IntArray(width * height) { 140 }

        val verdict = gate.evaluateGrayscale(smoothBright, width, height)
        assertTrue("Expected TooBlurry but got $verdict", verdict is FrameQualityVerdict.TooBlurry)
    }

    @Test
    fun highContrastSharpFramePassesQualityGate() {
        val width = 40
        val height = 40
        val sharpGrid = IntArray(width * height) { idx ->
            val x = idx % width
            val y = idx / width
            if (((x / 4) + (y / 4)) % 2 == 0) 210 else 45
        }

        val verdict = gate.evaluateGrayscale(sharpGrid, width, height)
        assertTrue("Expected Good but got $verdict", verdict is FrameQualityVerdict.Good)
    }
}
