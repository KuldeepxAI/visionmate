package com.visionmate.ocr

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.SystemClock
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.visionmate.model.AppLanguage
import com.visionmate.model.FrameMetrics
import com.visionmate.model.OcrResult
import kotlin.math.abs
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * 100% offline bundled ML Kit Text Recognition routed cleanly by language:
 * - English UI uses Latin-only recognition (sharper on small English packaging/medicine print).
 * - Hindi UI uses Devanagari v2 recognition (recognizes both Devanagari and Latin in a single pass).
 * Preserves paragraph breaks (\n\n) between TextBlocks for navigable multi-column TalkBack reading.
 */
class MlKitOcrEngine : OcrEngine {

    override val engineName: String = "ML Kit Offline OCR (Latin / Devanagari)"

    private val latinRecognizer = lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    private val devanagariRecognizer = lazy {
        TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
    }

    override suspend fun recognize(
        bitmap: Bitmap,
        language: AppLanguage,
        metrics: FrameMetrics,
    ): OcrResult = withContext(Dispatchers.Default) {
        val startMs = SystemClock.elapsedRealtime()
        val inputImage = InputImage.fromBitmap(bitmap, 0)

        val recognizer = when (language) {
            AppLanguage.ENGLISH -> latinRecognizer.value
            AppLanguage.HINDI -> devanagariRecognizer.value
        }

        val visionText = try {
            // Cancelling await() does not stop ML Kit's native read of the bitmap.
            withContext(NonCancellable) { recognizer.process(inputImage).await() }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (_: Exception) {
            null
        }
        val orderedBlocks = visionText?.let { extractOrderedBlocks(it) }.orEmpty()

        val detectedScripts = linkedSetOf<String>()
        var totalLines = 0
        val paragraphTexts = mutableListOf<String>()

        for (block in orderedBlocks) {
            val blockLines = block.lines.map { it.text.trim() }.filter { it.isNotEmpty() }
            if (blockLines.isEmpty()) continue
            totalLines += blockLines.size
            val blockBody = blockLines.joinToString(separator = "\n")
            if (containsDevanagari(blockBody)) detectedScripts.add("Devanagari")
            if (containsLatin(blockBody)) detectedScripts.add("Latin")
            paragraphTexts.add(blockBody)
        }

        val combinedText = paragraphTexts.joinToString(separator = "\n\n")
        val elapsed = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)

        OcrResult(
            text = combinedText,
            lineCount = totalLines,
            scriptsDetected = detectedScripts,
            durationMs = elapsed,
            metrics = metrics,
            labels = visionText?.textBlocks.orEmpty().flatMap { block ->
                block.lines.flatMap { line ->
                    line.elements.mapNotNull { word ->
                        val box = word.boundingBox ?: return@mapNotNull null
                        if (box.isEmpty || box.left <= 0 || box.right >= bitmap.width) return@mapNotNull null
                        com.visionmate.voice.PrintTargets.hit(word.text, box.exactCenterX() / bitmap.width)
                    }
                }
            },
        )
    }

    override fun close() {
        if (latinRecognizer.isInitialized()) latinRecognizer.value.close()
        if (devanagariRecognizer.isInitialized()) devanagariRecognizer.value.close()
    }

    private data class PositionedLine(
        val text: String,
        val box: Rect,
    )

    private data class PositionedBlock(
        val lines: List<PositionedLine>,
        val box: Rect,
    )

    private fun extractOrderedBlocks(visionText: Text): List<PositionedBlock> {
        val rawBlocks = visionText.textBlocks.mapNotNull { block ->
            val sortedLines = sortLinesReadingOrder(
                block.lines.mapNotNull { line ->
                    val cleaned = line.text.trim()
                    if (cleaned.isEmpty()) null else PositionedLine(cleaned, line.boundingBox ?: Rect())
                },
            )
            if (sortedLines.isEmpty()) {
                null
            } else {
                PositionedBlock(lines = sortedLines, box = block.boundingBox ?: sortedLines.first().box)
            }
        }
        return rawBlocks.sortedWith(compareBy<PositionedBlock> { it.box.top }.thenBy { it.box.left })
    }

    private fun sortLinesReadingOrder(lines: List<PositionedLine>): List<PositionedLine> {
        if (lines.size <= 1) return lines
        val sortedByTop = lines.sortedWith(compareBy<PositionedLine> { it.box.top }.thenBy { it.box.left })
        val rows = mutableListOf<MutableList<PositionedLine>>()

        for (line in sortedByTop) {
            val lineHeight = line.box.height().coerceAtLeast(16)
            val matchingRow = rows.lastOrNull { row ->
                val anchor = row.first()
                val verticalDelta = abs(anchor.box.centerY() - line.box.centerY())
                verticalDelta <= max(anchor.box.height(), lineHeight) * 0.6f
            }
            if (matchingRow != null) {
                matchingRow.add(line)
            } else {
                rows.add(mutableListOf(line))
            }
        }

        return rows.flatMap { row -> row.sortedBy { it.box.left } }
    }

    private fun containsDevanagari(text: String): Boolean =
        text.any { ch -> ch in '\u0900'..'\u097F' }

    private fun containsLatin(text: String): Boolean =
        text.any { ch -> ch in 'A'..'Z' || ch in 'a'..'z' }
}
