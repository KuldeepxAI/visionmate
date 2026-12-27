package com.visionmate

import android.graphics.Bitmap
import android.graphics.Color
import com.visionmate.model.AppLanguage
import com.visionmate.model.FrameMetrics
import com.visionmate.model.PackInstallState
import com.visionmate.model.SceneResult
import com.visionmate.pack.ModelDownloader
import com.visionmate.pack.PackManager
import com.visionmate.scene.LlamaCppBridge
import com.visionmate.scene.LlamaSceneEngine
import com.visionmate.scene.SceneEngine
import com.visionmate.scene.VisionModelManager
import java.io.File
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LlamaSceneIntegrationTest {

    private val sampleMetrics = FrameMetrics(
        meanLuminance = 128.0,
        laplacianVariance = 240.0,
        evaluationTimeMs = 12L,
    )

    @Test
    fun decodeValidUtf8HandlesEnglishDevanagariAndBlankBytes() {
        val devanagari = "सामने एक मेज़ और किताब रखी है।"
        val bytes = devanagari.toByteArray(StandardCharsets.UTF_8)
        assertEquals(devanagari, LlamaCppBridge.decodeValidUtf8(bytes))
        assertNull(LlamaCppBridge.decodeValidUtf8(null))
        assertNull(LlamaCppBridge.decodeValidUtf8(ByteArray(0)))
        assertNull(LlamaCppBridge.decodeValidUtf8("   \n ".toByteArray(StandardCharsets.UTF_8)))
    }

    @Test
    fun bitmapToRgbBytesResizesProportionallyAndPacksRgb() {
        val src = Bitmap.createBitmap(1536, 768, Bitmap.Config.ARGB_8888)
        src.eraseColor(Color.rgb(12, 34, 56))
        val (w, h, rgb) = LlamaCppBridge.bitmapToRgbBytes(src, maxEdge = 768)
        assertEquals(768, w)
        assertEquals(384, h)
        assertEquals(w * h * 3, rgb.size)
        assertEquals(12.toByte(), rgb[0])
        assertEquals(34.toByte(), rgb[1])
        assertEquals(56.toByte(), rgb[2])
        src.recycle()
    }

    @Test
    fun trimToLastCompleteSentenceDropsDanglingFragment() {
        val cut = "This image shows a front page. Another headline says Eagle Has Landed. The paper's aged tone"
        assertEquals(
            "This image shows a front page. Another headline says Eagle Has Landed.",
            LlamaSceneEngine.trimToLastCompleteSentence(cut),
        )
        val complete = "A wooden table sits in front of you."
        assertEquals(complete, LlamaSceneEngine.trimToLastCompleteSentence(complete))
    }

    @Test
    fun visionModelManagerSupportsRequestACancelBThenRequestC() = runBlocking {
        val gateA = CompletableDeferred<Unit>()
        val startedA = CompletableDeferred<Unit>()
        val cancelCalls = mutableListOf<Long>()

        val fakeEngine = object : SceneEngine {
            override val engineName: String = "FakeNative"
            override suspend fun describe(
                bitmap: Bitmap,
                language: AppLanguage,
                metrics: FrameMetrics,
            ): SceneResult = throw UnsupportedOperationException()

            override suspend fun describeWithRequestId(
                requestId: Long,
                bitmap: Bitmap,
                language: AppLanguage,
                metrics: FrameMetrics,
                isRequestActive: () -> Boolean,
            ): SceneResult {
                if (requestId == 1L) {
                    startedA.complete(Unit)
                    gateA.await()
                }
                return SceneResult(
                    description = "Scene for request $requestId",
                    detectedLabels = listOf("Chair"),
                    visibleTextSnippets = emptyList(),
                    lightingDescription = "Bright",
                    durationMs = 15L,
                    engineName = engineName,
                    metrics = metrics,
                )
            }

            override fun close() = Unit
        }

        val manager = VisionModelManager(fakeEngine) { cancelledUpTo ->
            cancelCalls.add(cancelledUpTo)
        }
        val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)

        val idA = manager.nextRequestId() // 1
        assertTrue(idA > 0)
        val jobA = async { manager.describeScene(idA, bmp, AppLanguage.ENGLISH, sampleMetrics) }
        startedA.await()

        val cancelledUpTo = manager.cancelActiveRequests() // 2
        assertTrue(cancelledUpTo > idA)
        assertFalse(manager.isRequestCurrent(idA))
        gateA.complete(Unit)

        val aFailedWithCancel = try {
            jobA.await()
            false
        } catch (_: CancellationException) {
            true
        }
        assertTrue(aFailedWithCancel)

        val idC = manager.nextRequestId() // 3
        assertTrue(idC > cancelledUpTo)
        assertTrue(manager.isRequestCurrent(idC))
        val resultC = manager.describeScene(idC, bmp, AppLanguage.ENGLISH, sampleMetrics)
        assertEquals("Scene for request $idC", resultC.description)
        assertTrue(cancelCalls.containsAll(listOf(idA - 1, cancelledUpTo)))
        val recreated = VisionModelManager(fakeEngine) { cancelCalls.add(it) }
        assertTrue(recreated.nextRequestId() > idC)
        bmp.recycle()
    }

    @Test
    fun packManagerRejectsNativeSmokeFailureAndUnloadsBeforeValidSwap() = runBlocking {
        val tempDir = createTempDir("packmgr_smoke_test")
        try {
            var unloadCalls = 0
            var smokeShouldPass = true
            val manager = PackManager(
                rootDir = tempDir,
                downloader = ModelDownloader(),
                beforeCommitOrRemove = { unloadCalls++ },
                nativeSmokeTester = { _, _ -> smokeShouldPass },
            )

            val w1 = File(tempDir, "w1.gguf").apply {
                writeBytes(byteArrayOf('G'.code.toByte(), 'G'.code.toByte(), 'U'.code.toByte(), 'F'.code.toByte(), 3, 0, 0, 0, 1, 2))
            }
            val p1 = File(tempDir, "p1.gguf").apply {
                writeBytes(byteArrayOf('G'.code.toByte(), 'G'.code.toByte(), 'U'.code.toByte(), 'F'.code.toByte(), 3, 0, 0, 0, 3, 4))
            }

            val firstInstall = manager.installFromLocalFiles("pack-v1", "Pack V1", w1, p1)
            assertTrue(firstInstall.isSuccess)
            assertEquals(1, unloadCalls)
            assertTrue(manager.state.value is PackInstallState.Active)

            // Reject invalid new pack without corrupting active Pack V1
            smokeShouldPass = false
            val badInstall = manager.installFromLocalFiles("pack-v2", "Pack V2 Bad", w1, p1)
            assertTrue(badInstall.isFailure)
            val current = manager.state.value as PackInstallState.Active
            assertEquals("pack-v1", current.packId)
            assertEquals(1, unloadCalls)
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
