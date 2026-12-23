package com.visionmate.ocr

import android.graphics.Bitmap
import com.visionmate.model.AppLanguage
import com.visionmate.model.FrameMetrics
import com.visionmate.model.OcrResult

/**
 * Modular OCR abstraction allowing Day-1 bundled ML Kit Latin + Devanagari recognition
 * while keeping a clean seam for future open-source ONNX/PaddleOCR backends.
 */
interface OcrEngine {
    val engineName: String

    suspend fun recognize(
        bitmap: Bitmap,
        language: AppLanguage,
        metrics: FrameMetrics,
    ): OcrResult

    fun close()
}
