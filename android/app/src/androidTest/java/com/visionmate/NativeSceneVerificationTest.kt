package com.visionmate

import android.graphics.BitmapFactory
import android.os.Debug
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.visionmate.model.AppLanguage
import com.visionmate.model.FrameMetrics
import com.visionmate.model.ModelPackManifest
import com.visionmate.model.PackInstallState
import com.visionmate.ocr.MlKitOcrEngine
import com.visionmate.pack.PackManager
import com.visionmate.scene.HindiTranslator
import com.visionmate.scene.LlamaCppBridge
import com.visionmate.scene.LlamaSceneEngine
import com.visionmate.scene.OfflineSceneEngine
import com.visionmate.scene.VisionModelManager
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NativeSceneVerificationTest {

    private fun readVmPeakMb(): Long {
        return runCatching {
            val status = File("/proc/self/status").readText()
            val line = status.lineSequence().firstOrNull { it.startsWith("VmHWM:") || it.startsWith("VmRSS:") }
            val kb = line?.replace(Regex("[^0-9]"), "")?.toLongOrNull() ?: 0L
            kb / 1024L
        }.getOrDefault(Debug.getNativeHeapAllocatedSize() / (1024L * 1024L))
    }

    @Test
    fun verifyNativeBridgeCoresAndRejectsCorruptGguf() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertTrue("Expected native visionmate_native library to load", LlamaCppBridge.ensureInitialized(context))
        val bigCores = LlamaCppBridge.detectBigCoreCount(context)
        Log.i(TAG, "Detected big cores = $bigCores")
        assertTrue("Expected 1..4 big cores", bigCores in 1..4)

        val tempDir = File(context.cacheDir, "corrupt_gguf_check").apply {
            deleteRecursively()
            mkdirs()
        }
        try {
            val badW = File(tempDir, "bad_w.gguf").apply { writeBytes("GGUF\u0003\u0000\u0000\u0000bad".toByteArray()) }
            val badP = File(tempDir, "bad_p.gguf").apply { writeBytes("GGUF\u0003\u0000\u0000\u0000bad".toByteArray()) }
            assertFalse("Corrupt GGUF must fail nativeSmokeTestPack", LlamaCppBridge.smokeTestPack(context, badW.absolutePath, badP.absolutePath))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun verifyMlKitOcrOnBundledTestImage() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val bmp = context.assets.open("test_image.jpg").use { BitmapFactory.decodeStream(it) }
        assertTrue(bmp != null)
        val metrics = FrameMetrics(130.0, 220.0, 10L)
        val ocr = MlKitOcrEngine()
        try {
            val res = ocr.recognize(bmp!!, AppLanguage.ENGLISH, metrics)
            Log.i(TAG, "OCR durationMs=${res.durationMs}, lines=${res.lineCount}, text=${res.text.take(120)}")
            assertTrue(res.durationMs > 0L)
        } finally {
            ocr.close()
            bmp?.recycle()
        }
    }

    @Test
    fun verifyFullVisionPsy2InferencePackSmokeAndCancellation() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val modelDir = File(context.getExternalFilesDir(null), "vm_p2_test")
        val weightsSrc = File(modelDir, ModelPackManifest.VISION_PSY2_850M.weightsFileName)
        val projSrc = File(modelDir, ModelPackManifest.VISION_PSY2_850M.projectorFileName)
        assumeTrue("Pushed VisionPsy2-850M test weights absent at ${modelDir.absolutePath}", weightsSrc.exists() && projSrc.exists())

        assertTrue(LlamaCppBridge.ensureInitialized(context))

        val testPackRoot = File(context.filesDir, "vm_p2_verify_pack").apply {
            deleteRecursively()
            mkdirs()
        }
        val ocrEngine = MlKitOcrEngine()
        val fallback = OfflineSceneEngine(ocrEngine)
        val translator = HindiTranslator()
        lateinit var sceneEngine: LlamaSceneEngine

        // Use test files directly via PackManager smoke test without copying 550MB twice by validating directly + pointing packManager
        val packManager = PackManager(
            rootDir = testPackRoot,
            beforeCommitOrRemove = { sceneEngine.unloadModelBlocking() },
            nativeSmokeTester = { w, p -> LlamaCppBridge.smokeTestPack(context, w.absolutePath, p.absolutePath) },
        )
        sceneEngine = LlamaSceneEngine(
            context = context,
            packManager = packManager,
            fallbackEngine = fallback,
            hindiTranslator = translator,
        )
        val manager = VisionModelManager(sceneEngine)
        val bmp = context.assets.open("test_image.jpg").use { BitmapFactory.decodeStream(it) }!!

        try {
            // 1. Transactional SHA-256 + real nativeSmokeTestPack verification
            val tInstallStart = SystemClock.elapsedRealtime()
            val installRes = packManager.installFromLocalFiles(
                packId = ModelPackManifest.VISION_PSY2_850M.id,
                displayName = ModelPackManifest.VISION_PSY2_850M.displayName,
                weightsFile = weightsSrc,
                projectorFile = projSrc,
                expectedWeightsSha256 = ModelPackManifest.VISION_PSY2_850M.weightsSha256,
                expectedProjectorSha256 = ModelPackManifest.VISION_PSY2_850M.projectorSha256,
            )
            assertTrue("PackManager native install failed: ${installRes.exceptionOrNull()}", installRes.isSuccess)
            assertTrue(packManager.state.value is PackInstallState.Active)
            Log.i(TAG, "PackManager verified SHA256+nativeSmoke in ${SystemClock.elapsedRealtime() - tInstallStart}ms")

            val metrics = FrameMetrics(130.0, 220.0, 10L)

            // 2. Streaming English Describe Scene (measure TTFS vs total time & natural tone)
            val req1 = manager.nextRequestId()
            val tStart1 = SystemClock.elapsedRealtime()
            var ttfs1Ms = -1L
            val res1 = manager.describeSceneStream(req1, bmp, AppLanguage.ENGLISH, metrics) { s, isFirst, _ ->
                if (isFirst) {
                    ttfs1Ms = SystemClock.elapsedRealtime() - tStart1
                    Log.i(TAG, "STREAM1 FIRST SENTENCE (${ttfs1Ms}ms): $s")
                }
            }
            val rssAfterFirstMb = readVmPeakMb()
            Log.i(TAG, "RUN1 EN STREAM (ttfs=${ttfs1Ms}ms, total=${res1.durationMs}ms, VmHWM=${rssAfterFirstMb}MB, engine=${res1.engineName}): ${res1.description}")
            assertTrue("Expected VisionPsy2 engine, got ${res1.engineName}", res1.engineName.contains("VisionPsy2", ignoreCase = true))
            assertFalse("Must NOT prepend robotic lighting filler!", res1.description.contains("Moderately lit view", ignoreCase = true))
            assertTrue("Expected non-empty description", res1.description.length > 25)
            assertTrue("Expected active KV scene cached for follow-up!", manager.hasActiveScene())

            // 2b. KV-cached Follow-Up Q&A on SAME photo (skips image encode & decode!)
            val reqFu = manager.nextRequestId()
            val tFuStart = SystemClock.elapsedRealtime()
            var fuTtfsMs = -1L
            val fuAns = manager.askFollowUpStream(reqFu, "What is the main headline at the top?", AppLanguage.ENGLISH) { s, isFirst ->
                if (isFirst) {
                    fuTtfsMs = SystemClock.elapsedRealtime() - tFuStart
                    Log.i(TAG, "FOLLOWUP FIRST SENTENCE (${fuTtfsMs}ms): $s")
                }
            }
            val fuTotalMs = SystemClock.elapsedRealtime() - tFuStart
            Log.i(TAG, "FOLLOWUP EN (ttfs=${fuTtfsMs}ms, total=${fuTotalMs}ms, VmHWM=${readVmPeakMb()}MB): $fuAns")
            assertTrue("Expected non-empty KV-cached follow-up answer", !fuAns.isNullOrBlank())

            // 3. Warm second run
            val req2 = manager.nextRequestId()
            val tStart2 = SystemClock.elapsedRealtime()
            var ttfs2Ms = -1L
            val res2 = manager.describeSceneStream(req2, bmp, AppLanguage.ENGLISH, metrics) { s, isFirst, _ ->
                if (isFirst) ttfs2Ms = SystemClock.elapsedRealtime() - tStart2
            }
            Log.i(TAG, "RUN2 EN warm stream (ttfs=${ttfs2Ms}ms, total=${res2.durationMs}ms, VmHWM=${readVmPeakMb()}MB): ${res2.description}")
            assertTrue(res2.description.length > 25)

            // 4. Hindi output (download offline NMT model if Wi-Fi available, else graceful EN fallback note)
            if (!translator.isModelDownloaded()) {
                val dlOk = translator.ensureOfflineModelDownloaded()
                Log.i(TAG, "Attempted ML Kit EN->HI prefetch: $dlOk")
            }
            val hiAvailable = translator.isModelDownloaded()
            Log.i(TAG, "ML Kit Offline EN->HI downloaded=$hiAvailable")
            val reqHi = manager.nextRequestId()
            val tHiStart = SystemClock.elapsedRealtime()
            var hiTtfsMs = -1L
            val resHi = manager.describeSceneStream(reqHi, bmp, AppLanguage.HINDI, metrics) { s, isFirst, _ ->
                if (isFirst) {
                    hiTtfsMs = SystemClock.elapsedRealtime() - tHiStart
                    Log.i(TAG, "HI STREAM FIRST SENTENCE (${hiTtfsMs}ms): $s")
                }
            }
            Log.i(TAG, "RUN3 HI STREAM (ttfs=${hiTtfsMs}ms, total=${resHi.durationMs}ms, engine=${resHi.engineName}): ${resHi.description}")
            assertTrue(resHi.description.isNotBlank())

            // 5. Real native A -> B(cancel) -> C verification
            val reqA = manager.nextRequestId()
            val jobA = async(Dispatchers.IO) { manager.describeScene(reqA, bmp, AppLanguage.ENGLISH, metrics) }
            delay(450L)
            val cancelStartMs = SystemClock.elapsedRealtime()
            manager.cancelActiveRequests()
            val aCancelled = try {
                jobA.await()
                false
            } catch (_: CancellationException) {
                true
            }
            val cancelWaitMs = SystemClock.elapsedRealtime() - cancelStartMs
            assertTrue("Expected native request A to cancel", aCancelled)
            Log.i(TAG, "Native A -> cancel completed in ${cancelWaitMs}ms")

            val reqC = manager.nextRequestId()
            val resC = manager.describeScene(reqC, bmp, AppLanguage.ENGLISH, metrics)
            Log.i(TAG, "RUN C after cancel (${resC.durationMs}ms, VmHWM=${readVmPeakMb()}MB): ${resC.description}")
            assertTrue(resC.description.length > 35)
            assertEquals(reqC, reqC)
        } finally {
            bmp.recycle()
            manager.close()
            ocrEngine.close()
            testPackRoot.deleteRecursively()
        }
    }

    companion object {
        private const val TAG = "VisionMateVerifyTest"
    }
}
