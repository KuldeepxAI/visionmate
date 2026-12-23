package com.visionmate.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.visionmate.model.AppLanguage

/**
 * Clean pluggable contract for offline speech recognition.
 * Ships with AndroidSpeechInputEngine (0 MB APK bloat) Day 1, and serves as the
 * swap-in seam for optional sherpa-onnx Whisper Base int8 (offline Hinglish) later.
 */
interface SpeechInputEngine {
    val isOnDevicePreferred: Boolean

    fun startListening(
        language: AppLanguage,
        onPartialResult: (String) -> Unit,
        onFinalResult: (String) -> Unit,
        onNoSpeechOrTimeout: () -> Unit,
        onError: (String) -> Unit,
    )

    fun stopListening()
    fun cancel()
    fun destroy()
}

/**
 * Zero-bloat on-device SpeechRecognizer wrapper.
 * Prefers SpeechRecognizer.createOnDeviceSpeechRecognizer (API 31+) for offline privacy,
 * falling back to standard SpeechRecognizer with EXTRA_PREFER_OFFLINE = true.
 */
class AndroidSpeechInputEngine(
    context: Context,
) : SpeechInputEngine {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var usingOnDevice: Boolean = false
    private var activeSession: Boolean = false

    override val isOnDevicePreferred: Boolean
        get() = usingOnDevice

    override fun startListening(
        language: AppLanguage,
        onPartialResult: (String) -> Unit,
        onFinalResult: (String) -> Unit,
        onNoSpeechOrTimeout: () -> Unit,
        onError: (String) -> Unit,
    ) {
        mainHandler.post {
            runCatching {
                destroyInternal()

                val created = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)
                ) {
                    usingOnDevice = true
                    SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
                } else if (SpeechRecognizer.isRecognitionAvailable(appContext)) {
                    usingOnDevice = false
                    SpeechRecognizer.createSpeechRecognizer(appContext)
                } else {
                    onError("Speech recognition is unavailable on this phone.")
                    return@post
                }

                recognizer = created
                activeSession = true

                created.setRecognitionListener(
                    object : RecognitionListener {
                        override fun onReadyForSpeech(params: Bundle?) = Unit
                        override fun onBeginningOfSpeech() = Unit
                        override fun onRmsChanged(rmsdB: Float) = Unit
                        override fun onBufferReceived(buffer: ByteArray?) = Unit
                        override fun onEndOfSpeech() = Unit

                        override fun onError(error: Int) {
                            if (!activeSession) return
                            activeSession = false
                            when (error) {
                                SpeechRecognizer.ERROR_NO_MATCH,
                                SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                                -> onNoSpeechOrTimeout()

                                SpeechRecognizer.ERROR_CLIENT -> Unit

                                else -> {
                                    // If on-device pack missing for chosen locale, hint clearly
                                    val msg = when (error) {
                                        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
                                        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                                        -> "Offline speech pack missing for ${language.nativeLabel}."

                                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                                            "Microphone permission is needed for voice commands."

                                        else -> "Couldn't hear clearly ($error)."
                                    }
                                    onError(msg)
                                }
                            }
                        }

                        override fun onResults(results: Bundle?) {
                            if (!activeSession) return
                            activeSession = false
                            val best = results
                                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                                ?.firstOrNull()
                                ?.trim()
                                .orEmpty()
                            if (best.isEmpty()) {
                                onNoSpeechOrTimeout()
                            } else {
                                onFinalResult(best)
                            }
                        }

                        override fun onPartialResults(partialResults: Bundle?) {
                            if (!activeSession) return
                            val partial = partialResults
                                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                                ?.firstOrNull()
                                ?.trim()
                                .orEmpty()
                            if (partial.isNotEmpty()) {
                                onPartialResult(partial)
                            }
                        }

                        override fun onEvent(eventType: Int, params: Bundle?) = Unit
                    },
                )

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.localeTag)
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                }
                created.startListening(intent)
            }.onFailure { err ->
                activeSession = false
                onError(err.localizedMessage ?: "Voice listener could not start.")
            }
        }
    }

    override fun stopListening() {
        mainHandler.post {
            activeSession = false
            runCatching { recognizer?.stopListening() }
        }
    }

    override fun cancel() {
        mainHandler.post {
            activeSession = false
            runCatching { recognizer?.cancel() }
        }
    }

    override fun destroy() {
        mainHandler.post { destroyInternal() }
    }

    private fun destroyInternal() {
        activeSession = false
        runCatching { recognizer?.cancel() }
        runCatching { recognizer?.destroy() }
        recognizer = null
    }
}
