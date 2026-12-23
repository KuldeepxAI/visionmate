package com.visionmate

import com.visionmate.model.CompatibilityTier
import com.visionmate.model.DeviceCompatibility
import com.visionmate.model.DeviceCompatibilityChecker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceCompatibilityTest {

    private val gb = 1024L * 1024L * 1024L

    @Test
    fun blocks32BitAndLowRamPhonesToPreventCrashes() {
        val arm32 = DeviceCompatibilityChecker.evaluate(
            isArm64 = false,
            totalRamBytes = 6 * gb,
            availRamBytes = 3 * gb,
            isLowRamDevice = false,
            freeStorageBytes = 5 * gb,
        )
        assertEquals(CompatibilityTier.READER_ONLY, arm32.tier)
        assertFalse(arm32.canDownloadVlm)
        assertFalse(arm32.canLoadVlmNow)

        val lowRam = DeviceCompatibilityChecker.evaluate(
            isArm64 = true,
            totalRamBytes = 3 * gb,
            availRamBytes = 1 * gb,
            isLowRamDevice = false,
            freeStorageBytes = 5 * gb,
        )
        assertEquals(CompatibilityTier.READER_ONLY, lowRam.tier)
        assertFalse(lowRam.canDownloadVlm)
        assertTrue(lowRam.summaryEn.contains("prevent crashes"))
    }

    @Test
    fun marksMidRangeAsTightFitAndBlocksLowStorageDownloads() {
        val tight = DeviceCompatibilityChecker.evaluate(
            isArm64 = true,
            totalRamBytes = 4 * gb,
            availRamBytes = 2 * gb,
            isLowRamDevice = false,
            freeStorageBytes = 4 * gb,
        )
        assertEquals(CompatibilityTier.TIGHT_FIT, tight.tier)
        assertTrue(tight.canDownloadVlm)
        assertTrue(tight.canLoadVlmNow)

        val noSpace = DeviceCompatibilityChecker.evaluate(
            isArm64 = true,
            totalRamBytes = 8 * gb,
            availRamBytes = 4 * gb,
            isLowRamDevice = false,
            freeStorageBytes = 400L * 1024L * 1024L,
        )
        assertEquals(CompatibilityTier.RECOMMENDED, noSpace.tier)
        assertFalse(noSpace.hasEnoughStorageForPack)
        assertFalse(noSpace.canDownloadVlm)
    }

    @Test
    fun approvesPocoClassDeviceAndBlocksLoadWhenCurrentAvailRamTooLow() {
        val poco = DeviceCompatibilityChecker.evaluate(
            isArm64 = true,
            totalRamBytes = (7.26 * gb).toLong(),
            availRamBytes = (3.2 * gb).toLong(),
            isLowRamDevice = false,
            freeStorageBytes = (6.3 * gb).toLong(),
        )
        assertEquals(CompatibilityTier.RECOMMENDED, poco.tier)
        assertTrue(poco.canDownloadVlm)
        assertTrue(poco.canLoadVlmNow)

        val memoryPressure = DeviceCompatibilityChecker.evaluate(
            isArm64 = true,
            totalRamBytes = (6.0 * gb).toLong(),
            availRamBytes = (0.7 * gb).toLong(),
            isLowRamDevice = false,
            freeStorageBytes = 5 * gb,
        )
        assertTrue(memoryPressure.canDownloadVlm)
        assertFalse(memoryPressure.canLoadVlmNow)
    }
}
