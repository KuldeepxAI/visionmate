package com.visionmate.model

enum class AppLanguage(
    val code: String,
    val localeTag: String,
    val englishLabel: String,
    val nativeLabel: String,
) {
    ENGLISH("en", "en-IN", "English (India)", "English"),
    HINDI("hi", "hi-IN", "Hindi", "हिन्दी");

    companion object {
        fun fromCode(code: String?): AppLanguage =
            entries.firstOrNull { it.code == code } ?: ENGLISH
    }
}

enum class CaptureMode {
    READ_TEXT,
    DESCRIBE_SCENE,
}

enum class VisionScreen {
    CAPTURE,
    RESULT,
    SETUP,
}

data class FrameMetrics(
    val meanLuminance: Double,
    val laplacianVariance: Double,
    val evaluationTimeMs: Long,
)

sealed interface FrameQualityVerdict {
    val metrics: FrameMetrics

    data class Good(override val metrics: FrameMetrics) : FrameQualityVerdict
    data class TooDark(override val metrics: FrameMetrics) : FrameQualityVerdict
    data class TooBlurry(override val metrics: FrameMetrics) : FrameQualityVerdict
}

data class LabelHit(val term: String, val zone: HorizontalZone)

data class OcrResult(
    val text: String,
    val lineCount: Int,
    val scriptsDetected: Set<String>,
    val durationMs: Long,
    val metrics: FrameMetrics,
    val labels: List<LabelHit> = emptyList(),
)

enum class HorizontalZone {
    LEFT,
    CENTER,
    RIGHT,
}

data class DetectedSceneObject(
    val label: String,
    val horizontalZone: HorizontalZone,
    val areaFraction: Float,
    val confidence: Float,
)

data class SceneResult(
    val description: String,
    val detectedLabels: List<String>,
    val visibleTextSnippets: List<String>,
    val lightingDescription: String,
    val durationMs: Long,
    val engineName: String,
    val metrics: FrameMetrics,
)

data class ModelPackManifest(
    val id: String,
    val displayName: String,
    val version: String,
    val weightsFileName: String,
    val weightsBytes: Long,
    val weightsSha256: String,
    val weightsUrl: String,
    val projectorFileName: String,
    val projectorBytes: Long,
    val projectorSha256: String,
    val projectorUrl: String,
    val summary: String,
) {
    val totalBytes: Long get() = weightsBytes + projectorBytes

    companion object {
        val VISION_PSY2_850M = ModelPackManifest(
            id = "visionpsy2-850m-q4km-imat",
            displayName = "VisionPsy2-850M (Q4_K_M-imat)",
            version = "v2.0",
            weightsFileName = "VisionPsy2-850M-q4_k_m-imat.gguf",
            weightsBytes = 463_741_120L,
            weightsSha256 = "099b4eb34a15721bcc30f0213b8e46de86b2a7a4408b9d3c27cb1770233b4c46",
            weightsUrl = "https://huggingface.co/qvac/VisionPsy2-850M-GGUF/resolve/main/VisionPsy2-850M-q4_k_m-imat.gguf",
            projectorFileName = "mmproj-VisionPsy2-850M-q8.gguf",
            projectorBytes = 113_564_288L,
            projectorSha256 = "fb80f1cd24bc14b359cc19e5507bcd27b002b52bf82efe9e2810fed435cbc5d8",
            projectorUrl = "https://huggingface.co/qvac/VisionPsy2-850M-GGUF/resolve/main/mmproj-VisionPsy2-850M-q8.gguf",
            summary = "Optional local GGUF multimodal weights (~551 MiB / ~578 MB) with transactional SHA-256 verification and offline sideloading.",
        )
    }
}

enum class PackInstallSource {
    ONLINE_DOWNLOAD,
    LOCAL_SIDELOAD,
}

sealed interface PackInstallState {
    data object NotInstalled : PackInstallState
    data class Downloading(
        val bytesDownloaded: Long,
        val totalBytes: Long,
        val currentFileName: String,
    ) : PackInstallState {
        val progressFraction: Float
            get() = if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
    }

    data class Verifying(val stepMessage: String) : PackInstallState
    data object SmokeTesting : PackInstallState
    data class Active(
        val packId: String,
        val displayName: String,
        val weightsFileName: String,
        val projectorFileName: String,
        val weightsSha256: String,
        val projectorSha256: String,
        val totalInstalledBytes: Long,
        val installedAtEpochMs: Long,
        val source: PackInstallSource,
    ) : PackInstallState

    data class Error(
        val message: String,
        val canResume: Boolean,
    ) : PackInstallState
}

data class VoiceAvailability(
    val ttsReady: Boolean = false,
    val englishAvailable: Boolean = false,
    val hindiAvailable: Boolean = false,
)

data class ConversationMessage(
    val isUser: Boolean,
    val text: String,
)

data class CaptureResultItem(
    val requestId: Long,
    val mode: CaptureMode,
    val language: AppLanguage,
    val text: String,
    val engineBadge: String,
    val durationMs: Long,
    val qualityNotice: String? = null,
    val isEmptyResult: Boolean = false,
    val isStreaming: Boolean = false,
    val isAnsweringFollowUp: Boolean = false,
    val canAskFollowUp: Boolean = false,
    val followUpHistory: List<ConversationMessage> = emptyList(),
    val timestampMs: Long = System.currentTimeMillis(),
)

data class VisionMateUiState(
    val currentScreen: VisionScreen = VisionScreen.CAPTURE,
    val selectedLanguage: AppLanguage = AppLanguage.ENGLISH,
    val activeMode: CaptureMode = CaptureMode.READ_TEXT,
    val isProcessing: Boolean = false,
    val processingMessage: String = "",
    val isSpeaking: Boolean = false,
    val isTorchEnabled: Boolean = false,
    val hasTorchUnit: Boolean = false,
    val hasCameraPermission: Boolean = false,
    val safetyNoticeAcknowledged: Boolean = false,
    val autoStart: Boolean = false,
    val autoSpeakResults: Boolean = true,
    val sonarFeedbackEnabled: Boolean = true,
    val volumeShutterEnabled: Boolean = true,
    val tapShutterEnabled: Boolean = false,
    val isTalkBackActive: Boolean = false,
    val voiceAvailability: VoiceAvailability = VoiceAvailability(),
    val latestResult: CaptureResultItem? = null,
    val statusBanner: String? = null,
    val statusIsWarning: Boolean = false,
    val canOverrideQualityGate: Boolean = false,
    val packState: PackInstallState = PackInstallState.NotInstalled,
    val selectedSideloadWeightsName: String? = null,
    val selectedSideloadProjectorName: String? = null,
    val voiceState: com.visionmate.voice.VoiceUiState = com.visionmate.voice.VoiceUiState(),
    val deviceCompatibility: DeviceCompatibility? = null,
)
