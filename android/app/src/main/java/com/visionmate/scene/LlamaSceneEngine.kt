package com.visionmate.scene

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import com.visionmate.model.AppLanguage
import com.visionmate.model.FrameMetrics
import com.visionmate.model.PackInstallState
import com.visionmate.model.SceneResult
import com.visionmate.pack.PackManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Primary offline SceneEngine backed by VisionPsy2-850M Q4_K_M-imat when installed.
 *
 * Key UX upgrades:
 * - Natural, conversational sighted-companion prompts (zero "Moderately lit view." filler!)
 * - Sentence-by-sentence streaming JNI callback (~5-7s time-to-first-speech!)
 * - KV-cached multi-turn follow-up Q&A on the active photo (~2-4s answers, no re-encoding!)
 * - Automatic offline EN->HI translation per sentence for Hindi users
 */
class LlamaSceneEngine(
    private val context: Context,
    private val packManager: PackManager,
    private val fallbackEngine: SceneEngine,
    private val hindiTranslator: HindiTranslator = HindiTranslator(),
    private val idleUnloadDelayMs: Long = DEFAULT_IDLE_UNLOAD_MS,
) : SceneEngine {

    override val engineName: String = "VisionPsy2-850M"

    private val engineLock = Mutex()
    private val timerScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private var nativeHandle: Long = 0L
    private var loadedPackId: String? = null
    private var idleUnloadJob: Job? = null

    override suspend fun describe(
        bitmap: Bitmap,
        language: AppLanguage,
        metrics: FrameMetrics,
    ): SceneResult = describeStream(
        requestId = 0L,
        bitmap = bitmap,
        language = language,
        metrics = metrics,
        isRequestActive = { true },
        onSentence = { _, _, _ -> },
    )

    override suspend fun describeWithRequestId(
        requestId: Long,
        bitmap: Bitmap,
        language: AppLanguage,
        metrics: FrameMetrics,
        isRequestActive: () -> Boolean,
    ): SceneResult = describeStream(
        requestId = requestId,
        bitmap = bitmap,
        language = language,
        metrics = metrics,
        isRequestActive = isRequestActive,
        onSentence = { _, _, _ -> },
    )

    override suspend fun describeStream(
        requestId: Long,
        bitmap: Bitmap,
        language: AppLanguage,
        metrics: FrameMetrics,
        isRequestActive: () -> Boolean,
        onSentence: (sentence: String, isFirst: Boolean, engineName: String) -> Unit,
    ): SceneResult {
        val activeFiles = packManager.getActivePackFiles()
        val activeState = packManager.state.value as? PackInstallState.Active
        val compat = com.visionmate.model.DeviceCompatibilityChecker.inspect(context)
        if (activeFiles == null || activeState == null || !compat.canLoadVlmNow || !LlamaCppBridge.ensureInitialized(context)) {
            val fb = fallbackEngine.describeWithRequestId(requestId, bitmap, language, metrics, isRequestActive)
            if (fb.description.isNotBlank() && isRequestActive()) {
                onSentence(fb.description, true, fb.engineName)
            }
            return fb
        }

        val (weightsFile, projectorFile) = activeFiles
        val startMs = SystemClock.elapsedRealtime()
        val lightingWarning = extremeLightingNoteOrNull(metrics.meanLuminance, language)
        val hindiModelReady = language == AppLanguage.HINDI && hindiTranslator.isModelDownloaded()
        val resolvedEngineName = if (language == AppLanguage.HINDI && hindiModelReady) {
            "VisionPsy2 AI • HI"
        } else if (language == AppLanguage.HINDI) {
            "VisionPsy2 AI (EN)"
        } else {
            "VisionPsy2 AI"
        }

        val streamedChunks = mutableListOf<String>()
        var firstEmitted = true

        val englishDescription: String? = withContext(Dispatchers.IO) {
            engineLock.withLock {
                idleUnloadJob?.cancel()
                ensureLoadedLocked(activeState.packId, weightsFile.absolutePath, projectorFile.absolutePath)
                val handle = nativeHandle
                if (handle == 0L) {
                    null
                } else {
                    LlamaCppBridge.describeSceneStream(
                        handle = handle,
                        requestId = requestId,
                        bitmap = bitmap,
                        systemPrompt = COMPANION_SYSTEM_PROMPT,
                        userPrompt = DESCRIBE_USER_PROMPT,
                        maxTokens = 128,
                        onSentence = { englishSentence ->
                            if (!isRequestActive()) return@describeSceneStream
                            val cleaned = englishSentence.trim()
                            if (cleaned.isEmpty()) return@describeSceneStream
                            val localized = if (language == AppLanguage.HINDI && hindiModelReady) {
                                runBlocking { hindiTranslator.translateOfflineOrNull(cleaned) } ?: cleaned
                            } else {
                                cleaned
                            }
                            streamedChunks.add(localized)
                            onSentence(localized, firstEmitted, resolvedEngineName)
                            firstEmitted = false
                        },
                    )?.let(::trimToLastCompleteSentence).also {
                        scheduleIdleUnloadLocked()
                    }
                }
            }
        }

        if (!isRequestActive()) {
            throw CancellationException("Scene inference cancelled.")
        }

        if (englishDescription.isNullOrBlank()) {
            val fb = fallbackEngine.describeWithRequestId(requestId, bitmap, language, metrics, isRequestActive)
            if (fb.description.isNotBlank() && isRequestActive()) {
                onSentence(fb.description, true, fb.engineName)
            }
            return fb
        }

        val finalBody = if (streamedChunks.isNotEmpty()) {
            streamedChunks.joinToString(" ").trim()
        } else if (language == AppLanguage.HINDI) {
            val translated = hindiTranslator.translateOfflineOrNull(englishDescription)
            if (!translated.isNullOrBlank()) {
                translated
            } else {
                "हिन्दी अनुवाद पैक अभी तैयार नहीं है। अंग्रेज़ी में: $englishDescription"
            }
        } else {
            englishDescription
        }

        val finalDescription = if (lightingWarning != null &&
            !finalBody.contains("dark", ignoreCase = true) &&
            !finalBody.contains("अंधेरा")
        ) {
            "$finalBody $lightingWarning"
        } else {
            finalBody
        }

        val elapsed = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)
        return SceneResult(
            description = finalDescription,
            detectedLabels = listOf(resolvedEngineName),
            visibleTextSnippets = emptyList(),
            lightingDescription = lightingWarning.orEmpty(),
            durationMs = elapsed,
            engineName = resolvedEngineName,
            metrics = metrics,
        )
    }

    override fun hasActiveScene(): Boolean {
        val handle = nativeHandle
        return handle != 0L && LlamaCppBridge.hasActiveScene(handle)
    }

    override suspend fun askFollowUpStream(
        requestId: Long,
        question: String,
        language: AppLanguage,
        isRequestActive: () -> Boolean,
        onSentence: (sentence: String, isFirst: Boolean) -> Unit,
    ): String? {
        val q = question.trim()
        if (q.isEmpty()) return null

        val hindiModelReady = language == AppLanguage.HINDI && hindiTranslator.isModelDownloaded()
        val streamedChunks = mutableListOf<String>()
        var firstEmitted = true

        val englishAnswer: String? = withContext(Dispatchers.IO) {
            engineLock.withLock {
                idleUnloadJob?.cancel()
                val handle = nativeHandle
                if (handle == 0L || !LlamaCppBridge.hasActiveScene(handle)) {
                    null
                } else {
                    val promptQ = "$q Answer briefly in 1 to 2 direct spoken sentences based only on what you see."
                    LlamaCppBridge.askFollowUpStream(
                        handle = handle,
                        requestId = requestId,
                        question = promptQ,
                        maxTokens = 96,
                        onSentence = { englishSentence ->
                            if (!isRequestActive()) return@askFollowUpStream
                            val cleaned = englishSentence.trim()
                            if (cleaned.isEmpty()) return@askFollowUpStream
                            val localized = if (language == AppLanguage.HINDI && hindiModelReady) {
                                runBlocking { hindiTranslator.translateOfflineOrNull(cleaned) } ?: cleaned
                            } else {
                                cleaned
                            }
                            streamedChunks.add(localized)
                            onSentence(localized, firstEmitted)
                            firstEmitted = false
                        },
                    )?.let(::trimToLastCompleteSentence).also {
                        scheduleIdleUnloadLocked()
                    }
                }
            }
        }

        if (!isRequestActive()) {
            throw CancellationException("Follow-up request cancelled.")
        }
        if (englishAnswer.isNullOrBlank()) return null

        return if (streamedChunks.isNotEmpty()) {
            streamedChunks.joinToString(" ").trim()
        } else if (language == AppLanguage.HINDI) {
            hindiTranslator.translateOfflineOrNull(englishAnswer) ?: englishAnswer
        } else {
            englishAnswer
        }
    }

    private fun ensureLoadedLocked(packId: String, weightsPath: String, projectorPath: String) {
        if (nativeHandle != 0L && loadedPackId != packId) {
            LlamaCppBridge.unloadEngine(nativeHandle)
            nativeHandle = 0L
            loadedPackId = null
        }
        if (nativeHandle == 0L) {
            nativeHandle = LlamaCppBridge.loadEngine(
                context = context,
                weightsPath = weightsPath,
                projectorPath = projectorPath,
                nCtx = 2048,
            )
            if (nativeHandle != 0L) {
                loadedPackId = packId
            }
        }
    }

    fun unloadModel() {
        idleUnloadJob?.cancel()
        idleUnloadJob = null
        timerScope.launch(Dispatchers.IO) {
            engineLock.withLock {
                if (nativeHandle != 0L) {
                    LlamaCppBridge.unloadEngine(nativeHandle)
                    nativeHandle = 0L
                    loadedPackId = null
                }
            }
        }
    }

    fun unloadModelBlocking() {
        idleUnloadJob?.cancel()
        idleUnloadJob = null
        runBlocking(Dispatchers.IO) {
            engineLock.withLock {
                if (nativeHandle != 0L) {
                    LlamaCppBridge.unloadEngine(nativeHandle)
                    nativeHandle = 0L
                    loadedPackId = null
                }
            }
        }
    }

    private fun scheduleIdleUnloadLocked() {
        idleUnloadJob?.cancel()
        idleUnloadJob = timerScope.launch(Dispatchers.IO) {
            delay(idleUnloadDelayMs)
            engineLock.withLock {
                if (nativeHandle != 0L) {
                    LlamaCppBridge.unloadEngine(nativeHandle)
                    nativeHandle = 0L
                    loadedPackId = null
                }
            }
        }
    }

    override fun close() {
        idleUnloadJob?.cancel()
        idleUnloadJob = null
        unloadModelBlocking()
        hindiTranslator.close()
        fallbackEngine.close()
    }

    private fun extremeLightingNoteOrNull(meanLuminance: Double, language: AppLanguage): String? =
        when {
            meanLuminance < 48.0 -> when (language) {
                AppLanguage.ENGLISH -> "It's pretty dark here, so turning on a light may help."
                AppLanguage.HINDI -> "यहाँ काफ़ी अंधेरा है, रोशनी चालू करने से बेहतर दिखेगा।"
            }
            meanLuminance > 235.0 -> when (language) {
                AppLanguage.ENGLISH -> "There's strong glare in this shot."
                AppLanguage.HINDI -> "इस तस्वीर में तेज़ चमक आ रही है।"
            }
            else -> null
        }

    companion object {
        const val DEFAULT_IDLE_UNLOAD_MS: Long = 120_000L

        const val COMPANION_SYSTEM_PROMPT: String =
            "You are VisionMate, a warm, natural sighted friend talking directly to a blind user. " +
                "Never say 'In front of me', 'This image shows', 'The image depicts', or 'In this photo'. " +
                "Lead immediately with what it is using plain everyday words, and read any clear text or brand name. " +
                "Only mention lighting if it's very dark or glaring, and only mention hazards if you actually see one."

        const val DESCRIBE_USER_PROMPT: String =
            "Tell me what I'm looking at in 2 crisp spoken sentences."

        internal fun trimToLastCompleteSentence(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return trimmed
            val lastChar = trimmed.last()
            if (lastChar == '.' || lastChar == '!' || lastChar == '?' || lastChar == '”' || lastChar == '"') {
                return trimmed
            }
            val lastSentenceEnd = maxOf(
                trimmed.lastIndexOf(". "),
                trimmed.lastIndexOf("! "),
                trimmed.lastIndexOf("? "),
                trimmed.lastIndexOf(".\""),
                trimmed.lastIndexOf(".”"),
            )
            return if (lastSentenceEnd >= (trimmed.length * 0.4).toInt()) {
                val endOffset = if (trimmed[lastSentenceEnd] == '.' &&
                    lastSentenceEnd + 1 < trimmed.length &&
                    (trimmed[lastSentenceEnd + 1] == '"' || trimmed[lastSentenceEnd + 1] == '”')
                ) {
                    lastSentenceEnd + 2
                } else {
                    lastSentenceEnd + 1
                }
                trimmed.substring(0, endOffset).trim()
            } else {
                trimmed
            }
        }
    }
}
