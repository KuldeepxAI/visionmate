package com.visionmate

import com.visionmate.model.ModelPackManifest
import com.visionmate.model.PackInstallState
import com.visionmate.pack.ChecksumMismatchException
import com.visionmate.pack.InvalidGgufFormatException
import com.visionmate.pack.ModelDownloader
import com.visionmate.pack.PackManager
import com.visionmate.pack.RangeNotSupportedException
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PackManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun createValidGgufBytes(payload: String, version: Int = 3): ByteArray {
        val header = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
        header.put('G'.code.toByte())
        header.put('G'.code.toByte())
        header.put('U'.code.toByte())
        header.put('F'.code.toByte())
        header.putInt(version)
        return header.array() + payload.toByteArray(Charsets.UTF_8)
    }

    @Test
    fun rejectsInvalidGgufMagicHeader() {
        val badFile = tempFolder.newFile("corrupt.gguf")
        badFile.writeBytes("NOT_GGUF_DATA".toByteArray())

        var threw = false
        try {
            ModelDownloader.validateGgufHeader(badFile)
        } catch (_: InvalidGgufFormatException) {
            threw = true
        }
        assertTrue("Expected InvalidGgufFormatException", threw)
    }

    @Test
    fun rejectsHttp200WhenResumingAndSucceedsOnHttp206() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val fullData = createValidGgufBytes("VISIONMATE_RESUMABLE_WEIGHTS_PAYLOAD")
            val dest = File(tempFolder.root, "partial.gguf")
            // Pre-seed first 10 bytes to trigger Range resume
            dest.writeBytes(fullData.copyOfRange(0, 10))

            // 1. Server mistakenly replies 200 OK instead of 206 Partial Content
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(Buffer().write(fullData)),
            )

            val downloader = ModelDownloader()
            var rejected200 = false
            try {
                downloader.downloadResumable(
                    url = server.url("/weights.gguf").toString(),
                    destinationFile = dest,
                    expectedBytes = fullData.size.toLong(),
                )
            } catch (_: RangeNotSupportedException) {
                rejected200 = true
            }
            assertTrue("Expected HTTP 200 on resume to throw RangeNotSupportedException", rejected200)

            // 2. Server properly replies 206 Partial Content with matching Content-Range
            val remaining = fullData.copyOfRange(10, fullData.size)
            server.enqueue(
                MockResponse()
                    .setResponseCode(206)
                    .setHeader("Content-Range", "bytes 10-${fullData.size - 1}/${fullData.size}")
                    .setBody(Buffer().write(remaining)),
            )

            val total = downloader.downloadResumable(
                url = server.url("/weights.gguf").toString(),
                destinationFile = dest,
                expectedBytes = fullData.size.toLong(),
            )
            assertEquals(fullData.size.toLong(), total)
            assertTrue(dest.readBytes().contentEquals(fullData))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun transactionalRollbackPreservesPreviousActivePackOnCorruptedSha256() = runTest {
        val packRoot = tempFolder.newFolder("packs_root")
        val manager = PackManager(packRoot)

        val goodWeights = tempFolder.newFile("good_weights.gguf").apply {
            writeBytes(createValidGgufBytes("GOOD_WEIGHTS_V1"))
        }
        val goodProjector = tempFolder.newFile("good_mmproj.gguf").apply {
            writeBytes(createValidGgufBytes("GOOD_PROJECTOR_V1"))
        }

        val firstInstall = manager.installFromLocalFiles(
            packId = "visionpsy2-850m",
            displayName = "VisionPsy2 V1",
            weightsFile = goodWeights,
            projectorFile = goodProjector,
        )
        assertTrue(firstInstall.isSuccess)
        val activeV1 = manager.state.value as PackInstallState.Active
        assertEquals("VisionPsy2 V1", activeV1.displayName)

        // Attempt replacement with mismatched SHA-256
        val badWeights = tempFolder.newFile("bad_weights.gguf").apply {
            writeBytes(createValidGgufBytes("TAMPERED_WEIGHTS_V2"))
        }
        val failedInstall = manager.installFromLocalFiles(
            packId = "visionpsy2-850m",
            displayName = "VisionPsy2 V2",
            weightsFile = badWeights,
            projectorFile = goodProjector,
            expectedWeightsSha256 = "0000000000000000000000000000000000000000000000000000000000000000",
        )
        assertTrue(failedInstall.isFailure)
        assertTrue(failedInstall.exceptionOrNull() is ChecksumMismatchException)

        // Verify previous active pack survived intact and reloads from atomic installed_pack.json
        val reloadedManager = PackManager(packRoot)
        val reloadedState = reloadedManager.state.value as PackInstallState.Active
        assertEquals("VisionPsy2 V1", reloadedState.displayName)
        assertEquals(activeV1.weightsSha256, reloadedState.weightsSha256)
    }

    @Test
    fun downloadsAndCommitsTransactionalManifestEndToEnd() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val weightsBytes = createValidGgufBytes("END_TO_END_MODEL_WEIGHTS")
            val projectorBytes = createValidGgufBytes("END_TO_END_MMPROJ_WEIGHTS")

            val wTmp = tempFolder.newFile("w_hash.gguf").apply { writeBytes(weightsBytes) }
            val pTmp = tempFolder.newFile("p_hash.gguf").apply { writeBytes(projectorBytes) }
            val expectedWSha = ModelDownloader.computeSha256(wTmp)
            val expectedPSha = ModelDownloader.computeSha256(pTmp)

            server.enqueue(MockResponse().setResponseCode(200).setBody(Buffer().write(weightsBytes)))
            server.enqueue(MockResponse().setResponseCode(200).setBody(Buffer().write(projectorBytes)))

            val manifest = ModelPackManifest(
                id = "test-vision-pack",
                displayName = "Test Vision Pack",
                version = "1.0",
                weightsFileName = "model.gguf",
                weightsBytes = weightsBytes.size.toLong(),
                weightsSha256 = expectedWSha,
                weightsUrl = server.url("/model.gguf").toString(),
                projectorFileName = "mmproj.gguf",
                projectorBytes = projectorBytes.size.toLong(),
                projectorSha256 = expectedPSha,
                projectorUrl = server.url("/mmproj.gguf").toString(),
                summary = "Test manifest",
            )

            val manager = PackManager(tempFolder.newFolder("e2e_packs"))
            val result = manager.downloadAndInstallPack(manifest)
            assertTrue("Expected success but got ${result.exceptionOrNull()}", result.isSuccess)
            val active = result.getOrThrow()
            assertEquals(expectedWSha, active.weightsSha256)
            assertEquals(expectedPSha, active.projectorSha256)
        } finally {
            server.shutdown()
        }
    }
}
