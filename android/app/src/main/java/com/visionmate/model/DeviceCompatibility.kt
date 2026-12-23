package com.visionmate.model

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.StatFs
import java.io.File

enum class CompatibilityTier {
    RECOMMENDED,   // arm64-v8a + >= 5.3 GiB RAM + enough storage
    TIGHT_FIT,     // arm64-v8a + 3.6..5.3 GiB RAM (may need other apps closed)
    READER_ONLY,   // non-arm64, isLowRamDevice, or < 3.6 GiB RAM (blocks VLM to prevent OOM crash)
}

data class DeviceCompatibility(
    val tier: CompatibilityTier,
    val isArm64: Boolean,
    val totalRamGb: Double,
    val availRamGb: Double,
    val freeStorageGb: Double,
    val hasEnoughStorageForPack: Boolean,
    val summaryEn: String,
    val summaryHi: String,
) {
    val canDownloadVlm: Boolean
        get() = tier != CompatibilityTier.READER_ONLY && hasEnoughStorageForPack

    val canLoadVlmNow: Boolean
        get() = tier != CompatibilityTier.READER_ONLY && availRamGb >= MIN_FREE_RAM_TO_LOAD_GB

    companion object {
        const val RECOMMENDED_RAM_BYTES: Long = (5.3 * 1024 * 1024 * 1024).toLong()
        const val MIN_VLM_RAM_BYTES: Long = (3.6 * 1024 * 1024 * 1024).toLong()
        const val MIN_FREE_RAM_TO_LOAD_GB: Double = 1.05
        const val MIN_FREE_STORAGE_BYTES: Long = 900L * 1024L * 1024L // ~578 MB pack + safe headroom
    }
}

/**
 * Checks CPU architecture, RAM, Android low-RAM flag, and free storage before downloading
 * or loading the ~578 MB offline AI brain, preventing crashes on low-end phones.
 */
object DeviceCompatibilityChecker {

    fun inspect(context: Context, storageDir: File = context.filesDir): DeviceCompatibility {
        val isArm64 = Build.SUPPORTED_ABIS.any { it.equals("arm64-v8a", ignoreCase = true) }
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        val hasMemInfo = am != null
        if (am != null) {
            am.getMemoryInfo(memInfo)
        }
        val totalMem = if (hasMemInfo) memInfo.totalMem else 0L
        val availMem = if (hasMemInfo) memInfo.availMem else 0L
        val isLowRam = am?.isLowRamDevice == true
        val freeBytes = runCatching { StatFs(storageDir.absolutePath).availableBytes }.getOrDefault(0L)

        return evaluate(
            isArm64 = isArm64,
            totalRamBytes = totalMem,
            availRamBytes = availMem,
            isLowRamDevice = isLowRam,
            freeStorageBytes = freeBytes,
        )
    }

    internal fun evaluate(
        isArm64: Boolean,
        totalRamBytes: Long,
        availRamBytes: Long,
        isLowRamDevice: Boolean,
        freeStorageBytes: Long,
    ): DeviceCompatibility {
        val gb = 1024.0 * 1024.0 * 1024.0
        val totalGb = totalRamBytes / gb
        val availGb = availRamBytes / gb
        val freeGb = freeStorageBytes / gb
        val hasStorage = freeStorageBytes >= DeviceCompatibility.MIN_FREE_STORAGE_BYTES

        val tier = when {
            !isArm64 || isLowRamDevice || (totalRamBytes in 1 until DeviceCompatibility.MIN_VLM_RAM_BYTES) ->
                CompatibilityTier.READER_ONLY
            totalRamBytes >= DeviceCompatibility.RECOMMENDED_RAM_BYTES ->
                CompatibilityTier.RECOMMENDED
            else ->
                CompatibilityTier.TIGHT_FIT
        }

        val (en, hi) = when {
            !isArm64 -> Pair(
                "32-bit phone detected: Read Text works offline, but the AI Brain needs a 64-bit phone.",
                "यह 32-बिट फ़ोन है: टेक्स्ट पढ़ना ऑफ़लाइन काम करता है, पर AI ब्रेन के लिए 64-बिट फ़ोन चाहिए।",
            )
            tier == CompatibilityTier.READER_ONLY -> Pair(
                String.format(
                    java.util.Locale.US,
                    "Limited memory (%.1f GB RAM). Read Text & voice work great; AI Brain is disabled to prevent crashes.",
                    totalGb,
                ),
                String.format(
                    java.util.Locale.US,
                    "कम मेमोरी (%.1f GB RAM)। टेक्स्ट पढ़ना और आवाज़ बढ़िया काम करते हैं; क्रैश रोकने के लिए AI ब्रेन बंद है।",
                    totalGb,
                ),
            )
            !hasStorage -> Pair(
                String.format(
                    java.util.Locale.US,
                    "Not enough storage (%.1f GB free). Free up at least 0.9 GB to download the AI Brain.",
                    freeGb,
                ),
                String.format(
                    java.util.Locale.US,
                    "पर्याप्त स्टोरेज नहीं (%.1f GB खाली)। AI ब्रेन डाउनलोड करने के लिए कम से कम 0.9 GB खाली करें।",
                    freeGb,
                ),
            )
            tier == CompatibilityTier.TIGHT_FIT -> Pair(
                String.format(
                    java.util.Locale.US,
                    "Compatible with care (%.1f GB RAM, %.1f GB free). Close heavy apps before using AI Scene.",
                    totalGb,
                    freeGb,
                ),
                String.format(
                    java.util.Locale.US,
                    "चल सकता है (%.1f GB RAM, %.1f GB खाली)। AI सीन से पहले अन्य बड़े ऐप बंद रखें।",
                    totalGb,
                    freeGb,
                ),
            )
            else -> Pair(
                String.format(
                    java.util.Locale.US,
                    "Compatible (%.1f GB RAM • %.1f GB free • 64-bit ARM)",
                    totalGb,
                    freeGb,
                ),
                String.format(
                    java.util.Locale.US,
                    "सपोर्टेड (%.1f GB RAM • %.1f GB खाली • 64-bit ARM)",
                    totalGb,
                    freeGb,
                ),
            )
        }

        return DeviceCompatibility(
            tier = tier,
            isArm64 = isArm64,
            totalRamGb = totalGb,
            availRamGb = availGb,
            freeStorageGb = freeGb,
            hasEnoughStorageForPack = hasStorage,
            summaryEn = en,
            summaryHi = hi,
        )
    }
}
