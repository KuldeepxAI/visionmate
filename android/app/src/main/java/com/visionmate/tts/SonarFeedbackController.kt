package com.visionmate.tts

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Eliminates the "silence gap" during capture and processing via an immediate shutter haptic
 * followed by a gentle periodic sonar pulse every 1.5 seconds until speech or cancellation.
 */
class SonarFeedbackController(
    context: Context,
) {
    private val appContext = context.applicationContext
    private var pulseJob: Job? = null
    private var toneGenerator: ToneGenerator? = null

    private fun getVibrator(): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            manager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    fun playShutterTick(soundEnabled: Boolean) {
        vibratePulse(durationMs = 35L, amplitude = 160)
        if (soundEnabled) {
            playTone(ToneGenerator.TONE_PROP_ACK, durationMs = 60, volume = 42)
        }
    }

    fun playWakeChime(soundEnabled: Boolean) {
        vibratePulse(durationMs = 22L, amplitude = 120)
        if (soundEnabled) {
            playTone(ToneGenerator.TONE_SUP_CONFIRM, durationMs = 85, volume = 40)
        }
    }

    fun playErrorPulse(soundEnabled: Boolean) {
        vibratePulse(durationMs = 75L, amplitude = 210)
        if (soundEnabled) {
            playTone(ToneGenerator.TONE_PROP_NACK, durationMs = 110, volume = 48)
        }
    }

    fun startProcessingSonar(scope: CoroutineScope, enabled: Boolean) {
        stopProcessingSonar()
        if (!enabled) return

        pulseJob = scope.launch {
            delay(1400L)
            while (isActive) {
                vibratePulse(durationMs = 20L, amplitude = 100)
                playTone(ToneGenerator.TONE_PROP_BEEP, durationMs = 45, volume = 28)
                delay(1500L)
            }
        }
    }

    fun stopProcessingSonar() {
        pulseJob?.cancel()
        pulseJob = null
    }

    fun release() {
        stopProcessingSonar()
        runCatching { toneGenerator?.release() }
        toneGenerator = null
    }

    private fun vibratePulse(durationMs: Long, amplitude: Int) {
        runCatching {
            val vibrator = getVibrator() ?: return
            if (!vibrator.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(durationMs, amplitude))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(durationMs)
            }
        }
    }

    private fun playTone(toneType: Int, durationMs: Int, volume: Int) {
        runCatching {
            if (toneGenerator == null) {
                toneGenerator = ToneGenerator(AudioManager.STREAM_MUSIC, volume)
            }
            toneGenerator?.startTone(toneType, durationMs)
        }
    }
}
