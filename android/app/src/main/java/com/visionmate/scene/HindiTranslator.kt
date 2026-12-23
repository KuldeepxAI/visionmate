package com.visionmate.scene

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Offline English-to-Hindi translator powered by Google ML Kit (~30 MB on-device NMT model).
 * Ensures VisionPsy2-850M can stay in its highest-accuracy English mode on-device while
 * delivering natural Hindi spoken descriptions without hallucinations or cloud uploads.
 */
class HindiTranslator {

    private val translator: Translator by lazy {
        val options = TranslatorOptions.Builder()
            .setSourceLanguage(TranslateLanguage.ENGLISH)
            .setTargetLanguage(TranslateLanguage.HINDI)
            .build()
        Translation.getClient(options)
    }

    suspend fun isModelDownloaded(): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val hindiModel = TranslateRemoteModel.Builder(TranslateLanguage.HINDI).build()
            RemoteModelManager.getInstance().isModelDownloaded(hindiModel).await()
        }.getOrDefault(false)
    }

    /**
     * Downloads the ~30 MB Hindi NMT translation model only when requested or during online setup.
     */
    suspend fun ensureOfflineModelDownloaded(): Boolean = withContext(Dispatchers.IO) {
        if (isModelDownloaded()) return@withContext true
        runCatching {
            val conditions = DownloadConditions.Builder().build()
            translator.downloadModelIfNeeded(conditions).await()
            true
        }.getOrDefault(false)
    }

    /**
     * Translates [englishText] strictly offline if the Hindi NMT model is already cached.
     * Never attempts a network fetch during Airplane Mode / blind capture inference.
     */
    suspend fun translateOfflineOrNull(englishText: String): String? = withContext(Dispatchers.IO) {
        val trimmed = englishText.trim()
        if (trimmed.isEmpty()) return@withContext null
        if (!isModelDownloaded()) return@withContext null
        runCatching {
            translator.translate(trimmed).await().trim().takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    fun close() {
        runCatching { translator.close() }
    }
}
