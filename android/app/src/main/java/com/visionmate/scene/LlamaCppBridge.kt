package com.visionmate.scene

import android.content.Context
import android.graphics.Bitmap
import java.nio.charset.StandardCharsets
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Callback invoked by native llama.cpp as soon as each complete spoken sentence is generated.
 * Enables sub-7s time-to-first-speech while remaining sentences continue decoding.
 */
fun interface LlamaSentenceCallback {
    fun onSentence(utf8Bytes: ByteArray)
}

/**
 * Thin Kotlin-to-C++ JNI bridge for libllama + libmtmd.
 * Supports streaming sentence callbacks, KV-cached multi-turn follow-up questions on the
 * active photo (~2-4s latency without re-encoding), cooperative cancellation, and GGUF smoke testing.
 */
object LlamaCppBridge {

    @Volatile
    private var nativeLoaded: Boolean = false

    @Volatile
    private var loadAttempted: Boolean = false

    fun ensureInitialized(context: Context): Boolean {
        if (nativeLoaded) return true
        if (loadAttempted) return false
        synchronized(this) {
            if (nativeLoaded) return true
            if (loadAttempted) return false
            loadAttempted = true
            nativeLoaded = runCatching {
                System.loadLibrary("visionmate_native")
                val nativeLibDir = context.applicationInfo.nativeLibraryDir.orEmpty()
                nativeInitBackends(nativeLibDir)
                true
            }.getOrDefault(false)
            return nativeLoaded
        }
    }

    fun isAvailable(): Boolean = nativeLoaded

    fun detectBigCoreCount(context: Context): Int {
        if (!ensureInitialized(context)) return 2
        return runCatching { nativeDetectBigCoreCount().coerceIn(1, 4) }.getOrDefault(2)
    }

    fun smokeTestPack(context: Context, weightsPath: String, projectorPath: String): Boolean {
        if (!ensureInitialized(context)) return false
        return runCatching { nativeSmokeTestPack(weightsPath, projectorPath) }.getOrDefault(false)
    }

    fun loadEngine(
        context: Context,
        weightsPath: String,
        projectorPath: String,
        nCtx: Int = 2048,
        nThreads: Int = detectBigCoreCount(context),
        imageTokens: Int = 144,
    ): Long {
        if (!ensureInitialized(context)) return 0L
        return runCatching {
            nativeLoadEngine(weightsPath, projectorPath, nCtx, nThreads, imageTokens)
        }.getOrDefault(0L)
    }

    fun describeScene(
        handle: Long,
        requestId: Long,
        bitmap: Bitmap,
        prompt: String,
        maxTokens: Int = 140,
    ): String? {
        if (!nativeLoaded || handle == 0L) return null
        val (width, height, rgb) = bitmapToRgbBytes(bitmap, maxEdge = 768)
        val utf8Bytes = runCatching {
            nativeDescribeScene(handle, requestId, rgb, width, height, prompt, maxTokens)
        }.getOrNull()
        return decodeValidUtf8(utf8Bytes)
    }

    fun describeSceneStream(
        handle: Long,
        requestId: Long,
        bitmap: Bitmap,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int = 120,
        onSentence: (String) -> Unit,
    ): String? {
        if (!nativeLoaded || handle == 0L) return null
        val (width, height, rgb) = bitmapToRgbBytes(bitmap, maxEdge = 768)
        val callback = LlamaSentenceCallback { utf8 ->
            decodeValidUtf8(utf8)?.let(onSentence)
        }
        val utf8Bytes = runCatching {
            nativeDescribeSceneStream(handle, requestId, rgb, width, height, systemPrompt, userPrompt, maxTokens, callback)
        }.getOrNull()
        return decodeValidUtf8(utf8Bytes)
    }

    fun hasActiveScene(handle: Long): Boolean {
        if (!nativeLoaded || handle == 0L) return false
        return runCatching { nativeHasActiveScene(handle) }.getOrDefault(false)
    }

    fun askFollowUpStream(
        handle: Long,
        requestId: Long,
        question: String,
        maxTokens: Int = 110,
        onSentence: (String) -> Unit,
    ): String? {
        if (!nativeLoaded || handle == 0L) return null
        val callback = LlamaSentenceCallback { utf8 ->
            decodeValidUtf8(utf8)?.let(onSentence)
        }
        val utf8Bytes = runCatching {
            nativeAskFollowUpStream(handle, requestId, question, maxTokens, callback)
        }.getOrNull()
        return decodeValidUtf8(utf8Bytes)
    }

    fun cancelUpToRequest(minCancelledId: Long) {
        if (!nativeLoaded) return
        runCatching { nativeCancelRequest(minCancelledId) }
    }

    fun unloadEngine(handle: Long) {
        if (!nativeLoaded || handle == 0L) return
        runCatching { nativeUnloadEngine(handle) }
    }

    internal fun decodeValidUtf8(bytes: ByteArray?): String? {
        if (bytes == null || bytes.isEmpty()) return null
        return String(bytes, StandardCharsets.UTF_8).trim().takeIf { it.isNotEmpty() }
    }

    internal fun bitmapToRgbBytes(bitmap: Bitmap, maxEdge: Int = 768): Triple<Int, Int, ByteArray> {
        val srcW = bitmap.width.coerceAtLeast(1)
        val srcH = bitmap.height.coerceAtLeast(1)
        val longest = max(srcW, srcH)
        val scaledBitmap: Bitmap
        val createdScaled: Boolean
        if (longest > maxEdge) {
            val scale = maxEdge.toFloat() / longest.toFloat()
            val targetW = (srcW * scale).roundToInt().coerceAtLeast(1)
            val targetH = (srcH * scale).roundToInt().coerceAtLeast(1)
            scaledBitmap = Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
            createdScaled = scaledBitmap !== bitmap
        } else {
            scaledBitmap = bitmap
            createdScaled = false
        }

        val w = scaledBitmap.width
        val h = scaledBitmap.height
        val pixels = IntArray(w * h)
        scaledBitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        if (createdScaled && !scaledBitmap.isRecycled) {
            scaledBitmap.recycle()
        }

        val rgb = ByteArray(w * h * 3)
        var j = 0
        for (px in pixels) {
            rgb[j++] = ((px shr 16) and 0xFF).toByte()
            rgb[j++] = ((px shr 8) and 0xFF).toByte()
            rgb[j++] = (px and 0xFF).toByte()
        }
        return Triple(w, h, rgb)
    }

    @JvmStatic
    private external fun nativeInitBackends(nativeLibDir: String)

    @JvmStatic
    private external fun nativeDetectBigCoreCount(): Int

    @JvmStatic
    private external fun nativeSmokeTestPack(weightsPath: String, projectorPath: String): Boolean

    @JvmStatic
    private external fun nativeLoadEngine(
        weightsPath: String,
        projectorPath: String,
        nCtx: Int,
        nThreads: Int,
        imageTokens: Int,
    ): Long

    @JvmStatic
    private external fun nativeDescribeScene(
        handle: Long,
        requestId: Long,
        rgbBytes: ByteArray,
        width: Int,
        height: Int,
        prompt: String,
        maxTokens: Int,
    ): ByteArray?

    @JvmStatic
    private external fun nativeDescribeSceneStream(
        handle: Long,
        requestId: Long,
        rgbBytes: ByteArray,
        width: Int,
        height: Int,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int,
        callback: LlamaSentenceCallback,
    ): ByteArray?

    @JvmStatic
    private external fun nativeHasActiveScene(handle: Long): Boolean

    @JvmStatic
    private external fun nativeAskFollowUpStream(
        handle: Long,
        requestId: Long,
        question: String,
        maxTokens: Int,
        callback: LlamaSentenceCallback,
    ): ByteArray?

    @JvmStatic
    private external fun nativeCancelRequest(minCancelledId: Long)

    @JvmStatic
    private external fun nativeUnloadEngine(handle: Long)
}
