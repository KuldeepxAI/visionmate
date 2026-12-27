package com.visionmate.scene

import android.graphics.Bitmap
import android.os.SystemClock
import com.visionmate.model.AppLanguage
import com.visionmate.model.DetectedSceneObject
import com.visionmate.model.FrameMetrics
import com.visionmate.model.HorizontalZone
import com.visionmate.model.SceneResult
import com.visionmate.ocr.OcrEngine
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.objects.ObjectDetection
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * 100% offline bundled scene analyzer combining ML Kit Image Labeling,
 * ML Kit Object Detection (with spatial left/center/right positioning),
 * visible sign OCR, and luminance lighting context in English and Hindi.
 * Strictly grounded: never fabricates objects or claims a path is safe/clear.
 */
class OfflineSceneEngine(
    private val ocrEngine: OcrEngine,
) : SceneEngine {

    override val engineName: String = "Offline Scene Analyzer (ML Kit Vision)"

    private val imageLabeler = lazy {
        val options = ImageLabelerOptions.Builder()
            .setConfidenceThreshold(0.62f)
            .build()
        ImageLabeling.getClient(options)
    }

    private val objectDetector = lazy {
        val options = ObjectDetectorOptions.Builder()
            .setDetectorMode(ObjectDetectorOptions.SINGLE_IMAGE_MODE)
            .enableMultipleObjects()
            .enableClassification()
            .build()
        ObjectDetection.getClient(options)
    }

    override suspend fun describe(
        bitmap: Bitmap,
        language: AppLanguage,
        metrics: FrameMetrics,
    ): SceneResult = withContext(Dispatchers.Default) {
        val startMs = SystemClock.elapsedRealtime()
        val inputImage = InputImage.fromBitmap(bitmap, 0)

        // Keep the source alive until all uncancellable native readers finish.
        val (labels, objects, ocrResult) = withContext(NonCancellable) {
            val labels = try {
                imageLabeler.value.process(inputImage).await()
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (_: Exception) { emptyList() }
            val objects = try {
                objectDetector.value.process(inputImage).await()
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (_: Exception) { emptyList() }
            Triple(labels, objects, ocrEngine.recognize(bitmap, language, metrics))
        }

        val topLabels = labels
            .sortedByDescending { it.confidence }
            .map { it.text.trim() }
            .filter {
                it.isNotEmpty() &&
                    it.lowercase() !in setOf("home good", "fashion good", "object", "good", "product", "room")
            }
            .distinctBy { it.lowercase() }
            .take(4)

        val imageArea = (bitmap.width.toFloat() * bitmap.height.toFloat()).coerceAtLeast(1f)
        val detectedObjects = objects.mapNotNull { obj ->
            val box = obj.boundingBox
            val centerRatio = box.exactCenterX() / bitmap.width.toFloat().coerceAtLeast(1f)
            val zone = when {
                centerRatio < 0.36f -> HorizontalZone.LEFT
                centerRatio > 0.64f -> HorizontalZone.RIGHT
                else -> HorizontalZone.CENTER
            }
            val areaFrac = (box.width().toFloat() * box.height().toFloat()) / imageArea
            val bestCategory = obj.labels.maxByOrNull { it.confidence }
            val labelText = bestCategory?.text?.takeIf { it.isNotBlank() } ?: "Object"
            DetectedSceneObject(
                label = labelText,
                horizontalZone = zone,
                areaFraction = areaFrac,
                confidence = bestCategory?.confidence ?: 0.5f,
            )
        }.sortedByDescending { it.areaFraction }.take(3)

        val visibleSnippets = ocrResult.text
            .lines()
            .map { it.trim() }
            .filter { it.length >= 2 }
            .take(3)

        val lighting = describeLighting(metrics.meanLuminance, language)
        val narrative = buildDescription(
            language = language,
            lighting = lighting,
            labels = topLabels,
            objects = detectedObjects,
            visibleSnippets = visibleSnippets,
        )

        val elapsed = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)
        SceneResult(
            description = narrative,
            detectedLabels = topLabels,
            visibleTextSnippets = visibleSnippets,
            lightingDescription = lighting,
            durationMs = elapsed,
            engineName = engineName,
            metrics = metrics,
        )
    }

    override fun close() {
        if (imageLabeler.isInitialized()) imageLabeler.value.close()
        if (objectDetector.isInitialized()) objectDetector.value.close()
    }

    private fun describeLighting(meanLuminance: Double, language: AppLanguage): String =
        when {
            meanLuminance < 48.0 -> when (language) {
                AppLanguage.ENGLISH -> "It's quite dark"
                AppLanguage.HINDI -> "काफ़ी अंधेरा है"
            }
            meanLuminance > 235.0 -> when (language) {
                AppLanguage.ENGLISH -> "Strong glare in this view"
                AppLanguage.HINDI -> "तेज़ चमक आ रही है"
            }
            else -> ""
        }

    private fun buildDescription(
        language: AppLanguage,
        lighting: String,
        labels: List<String>,
        objects: List<DetectedSceneObject>,
        visibleSnippets: List<String>,
    ): String {
        val parts = mutableListOf<String>()

        if (language == AppLanguage.ENGLISH) {
            if (labels.isNotEmpty()) {
                val friendlyLabels = labels.take(3).joinToString(", ") { it.lowercase() }
                parts.add("I spot $friendlyLabels right here.")
            } else if (objects.isNotEmpty()) {
                val spatialPhrases = objects.map { obj ->
                    val zoneText = when (obj.horizontalZone) {
                        HorizontalZone.LEFT -> "on the left"
                        HorizontalZone.CENTER -> "in front of you"
                        HorizontalZone.RIGHT -> "on the right"
                    }
                    "${obj.label.lowercase()} $zoneText"
                }
                parts.add("There's ${spatialPhrases.joinToString(" and ")}.")
            }
            if (visibleSnippets.isNotEmpty()) {
                parts.add("Text reads: ${visibleSnippets.joinToString(", ")}.")
            }
            if (lighting.isNotEmpty()) {
                parts.add("$lighting, so try turning on a light for clearer detail.")
            }
            if (parts.isEmpty()) {
                return "I couldn't make out clear objects or text yet. Try shifting the angle slightly and tap again."
            }
        } else {
            if (labels.isNotEmpty()) {
                val hindiLabels = labels.take(3).map { translateLabelToHindi(it) }
                parts.add("यहाँ ${hindiLabels.joinToString(", ")} दिख रहा है।")
            } else if (objects.isNotEmpty()) {
                val spatialPhrases = objects.map { obj ->
                    val zoneText = when (obj.horizontalZone) {
                        HorizontalZone.LEFT -> "बाईं ओर"
                        HorizontalZone.CENTER -> "ठीक सामने"
                        HorizontalZone.RIGHT -> "दाईं ओर"
                    }
                    "$zoneText ${translateLabelToHindi(obj.label)}"
                }
                parts.add("${spatialPhrases.joinToString(" और ")} है।")
            }
            if (visibleSnippets.isNotEmpty()) {
                parts.add("लिखा है: ${visibleSnippets.joinToString(", ")}।")
            }
            if (lighting.isNotEmpty()) {
                parts.add("$lighting।")
            }
            if (parts.isEmpty()) {
                return "अभी कोई साफ़ वस्तु या टेक्स्ट नहीं दिखा। कोण थोड़ा बदलकर फिर कोशिश करें।"
            }
        }

        return parts.joinToString(" ")
    }

    private fun translateLabelToHindi(label: String): String {
        val key = label.trim().lowercase()
        return HINDI_LABEL_MAP[key] ?: label
    }

    companion object {
        private val HINDI_LABEL_MAP = mapOf(
            "home good" to "घरेलू सामान",
            "fashion good" to "कपड़े या फैशन वस्तु",
            "food" to "खाद्य सामग्री",
            "place" to "स्थान",
            "plant" to "पौधा",
            "object" to "वस्तु",
            "table" to "मेज़",
            "desk" to "डेस्क",
            "chair" to "कुर्सी",
            "furniture" to "फ़र्नीचर",
            "room" to "कमरा",
            "door" to "दरवाज़ा",
            "window" to "खिड़की",
            "wall" to "दीवार",
            "floor" to "फ़र्श",
            "bottle" to "बोतल",
            "cup" to "कप",
            "mug" to "मग",
            "glass" to "गिलास",
            "book" to "किताब",
            "paper" to "कागज़",
            "laptop" to "लैपटॉप",
            "computer" to "कंप्यूटर",
            "keyboard" to "कीबोर्ड",
            "phone" to "फ़ोन",
            "mobile phone" to "मोबाइल फ़ोन",
            "screen" to "स्क्रीन",
            "electronics" to "इलेक्ट्रॉनिक उपकरण",
            "person" to "व्यक्ति",
            "hand" to "हाथ",
            "face" to "चेहरा",
            "bag" to "बैग",
            "shoe" to "जूता",
            "car" to "कार",
            "vehicle" to "वाहन",
            "street" to "सड़क",
            "building" to "इमारत",
            "tree" to "पेड़",
            "sky" to "आसमान",
            "light" to "रोशनी",
            "lamp" to "लैंप",
            "medicine" to "दवा",
            "box" to "डिब्बा",
            "packaging" to "पैकेट",
            "sign" to "साइनबोर्ड",
            "text" to "टेक्स्ट",
            "clock" to "घड़ी",
            "watch" to "कलाई घड़ी",
            "glasses" to "चश्मा",
            "key" to "चाबी",
            "pen" to "पेन",
            "plate" to "प्लेट",
            "bowl" to "कटोरा",
            "fruit" to "फल",
            "vegetable" to "सब्ज़ी",
            "water" to "पानी",
            "staircase" to "सीढ़ियाँ",
            "stairs" to "सीढ़ियाँ",
            "bed" to "बिस्तर",
            "sofa" to "सोफ़ा",
            "couch" to "सोफ़ा",
            "shelf" to "शेल्फ़",
            "mirror" to "आईना",
            "fan" to "पंखा",
        )
    }
}
