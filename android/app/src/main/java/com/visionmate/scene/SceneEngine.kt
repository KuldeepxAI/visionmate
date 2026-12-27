package com.visionmate.scene

import android.graphics.Bitmap
import com.visionmate.model.AppLanguage
import com.visionmate.model.FrameMetrics
import com.visionmate.model.SceneResult
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Clean contract for offline scene description backends.
 * Ships with OfflineSceneEngine (bundled ML Kit Vision) Day 1, and serves as the
 * integration seam for native llama.cpp/libmtmd VLM engines once a GGUF pack is active.
 */
interface SceneEngine {
    val engineName: String

    suspend fun describe(
        bitmap: Bitmap,
        language: AppLanguage,
        metrics: FrameMetrics,
    ): SceneResult

    suspend fun describeWithRequestId(
        requestId: Long,
        bitmap: Bitmap,
        language: AppLanguage,
        metrics: FrameMetrics,
        isRequestActive: () -> Boolean = { true },
    ): SceneResult = describe(bitmap, language, metrics)

    suspend fun describeStream(
        requestId: Long,
        bitmap: Bitmap,
        language: AppLanguage,
        metrics: FrameMetrics,
        isRequestActive: () -> Boolean = { true },
        question: String? = null,
        onSentence: (sentence: String, isFirst: Boolean, engineName: String) -> Unit = { _, _, _ -> },
    ): SceneResult {
        val result = describeWithRequestId(requestId, bitmap, language, metrics, isRequestActive)
        if (result.description.isNotBlank() && isRequestActive()) {
            onSentence(result.description, true, result.engineName)
        }
        return result
    }

    fun hasActiveScene(): Boolean = false

    suspend fun askFollowUpStream(
        requestId: Long,
        question: String,
        language: AppLanguage,
        isRequestActive: () -> Boolean = { true },
        onSentence: (sentence: String, isFirst: Boolean) -> Unit = { _, _ -> },
    ): String? = null

    fun close()
}

/**
 * Enforces single-worker serialized inference with monotonic request IDs and
 * instant cooperative cancellation so stale captures never speak over newer ones.
 */
class VisionModelManager(
    private val sceneEngine: SceneEngine,
    private val onCancelUpTo: (Long) -> Unit = { LlamaCppBridge.cancelUpToRequest(it) },
) {
    // JNI's cancellation watermark survives Activity / ViewModel recreation.
    // A new manager must never reuse an ID already cancelled in this process.
    private companion object { val sequence = AtomicLong(0L) }

    private val inferenceMutex = Mutex()
    private val activeRequestId = AtomicLong(0L)

    @Synchronized fun nextRequestId(): Long {
        val next = sequence.incrementAndGet().also(activeRequestId::set)
        onCancelUpTo(next - 1)
        return next
    }

    @Synchronized fun cancelActiveRequests(): Long {
        val cancelledUpTo = sequence.incrementAndGet().also(activeRequestId::set)
        onCancelUpTo(cancelledUpTo)
        return cancelledUpTo
    }

    fun isRequestCurrent(requestId: Long): Boolean = activeRequestId.get() == requestId

    fun hasActiveScene(): Boolean = sceneEngine.hasActiveScene()

    suspend fun describeScene(
        requestId: Long,
        bitmap: Bitmap,
        language: AppLanguage,
        metrics: FrameMetrics,
    ): SceneResult {
        return inferenceMutex.withLock {
            if (!isRequestCurrent(requestId)) {
                throw CancellationException("Superseded by a newer VisionMate request.")
            }
            val result = sceneEngine.describeWithRequestId(
                requestId = requestId,
                bitmap = bitmap,
                language = language,
                metrics = metrics,
                isRequestActive = { isRequestCurrent(requestId) },
            )
            if (!isRequestCurrent(requestId)) {
                throw CancellationException("Superseded before delivering scene result.")
            }
            result
        }
    }

    suspend fun describeSceneStream(
        requestId: Long,
        bitmap: Bitmap,
        language: AppLanguage,
        metrics: FrameMetrics,
        question: String? = null,
        onSentence: (sentence: String, isFirst: Boolean, engineName: String) -> Unit,
    ): SceneResult {
        return inferenceMutex.withLock {
            if (!isRequestCurrent(requestId)) {
                throw CancellationException("Superseded by a newer VisionMate request.")
            }
            val result = sceneEngine.describeStream(
                question = question,
                requestId = requestId,
                bitmap = bitmap,
                language = language,
                metrics = metrics,
                isRequestActive = { isRequestCurrent(requestId) },
                onSentence = { s, isFirst, eng ->
                    if (isRequestCurrent(requestId)) {
                        onSentence(s, isFirst, eng)
                    }
                },
            )
            if (!isRequestCurrent(requestId)) {
                throw CancellationException("Superseded before delivering scene result.")
            }
            result
        }
    }

    suspend fun askFollowUpStream(
        requestId: Long,
        question: String,
        language: AppLanguage,
        onSentence: (sentence: String, isFirst: Boolean) -> Unit,
    ): String? {
        return inferenceMutex.withLock {
            if (!isRequestCurrent(requestId)) {
                throw CancellationException("Superseded by a newer VisionMate request.")
            }
            val answer = sceneEngine.askFollowUpStream(
                requestId = requestId,
                question = question,
                language = language,
                isRequestActive = { isRequestCurrent(requestId) },
                onSentence = { s, isFirst ->
                    if (isRequestCurrent(requestId)) {
                        onSentence(s, isFirst)
                    }
                },
            )
            if (!isRequestCurrent(requestId)) {
                throw CancellationException("Superseded before delivering follow-up answer.")
            }
            answer
        }
    }

    fun close() {
        sceneEngine.close()
    }
}
