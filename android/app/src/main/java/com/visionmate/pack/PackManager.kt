package com.visionmate.pack

import android.content.Context
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import com.visionmate.model.ModelPackManifest
import com.visionmate.model.PackInstallSource
import com.visionmate.model.PackInstallState
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Transactional model pack installer implementing:
 * NOT_INSTALLED -> DOWNLOADING -> VERIFYING -> SMOKE_TESTING -> ACTIVE
 * with staging isolation, SHA-256 & GGUF verification, local SAF sideloading,
 * atomic installed_pack.json swap, and safe rollback on failure.
 */
class PackManager(
    private val rootDir: File,
    private val downloader: ModelDownloader = ModelDownloader(),
    private val beforeCommitOrRemove: () -> Unit = {},
    private val nativeSmokeTester: (weights: File, projector: File) -> Boolean = { _, _ -> true },
    private val onPackActivated: suspend () -> Unit = {},
) {
    private val operationMutex = Mutex()
    private val stagingDir = File(rootDir, "staging")
    private val activePacksDir = File(rootDir, "active")
    private val pointerFile = File(rootDir, "installed_pack.json")

    private val _state = MutableStateFlow<PackInstallState>(PackInstallState.NotInstalled)
    val state: StateFlow<PackInstallState> = _state.asStateFlow()

    init {
        rootDir.mkdirs()
        stagingDir.mkdirs()
        activePacksDir.mkdirs()
        loadActivePackFromDisk()
    }

    fun loadActivePackFromDisk() {
        val loaded = readPointerFile()
        if (loaded != null) {
            val packFolder = File(activePacksDir, loaded.packId)
            val weights = File(packFolder, loaded.weightsFileName)
            val projector = File(packFolder, loaded.projectorFileName)
            if (weights.exists() && projector.exists()) {
                _state.value = loaded
                return
            }
        }
        _state.value = PackInstallState.NotInstalled
    }

    fun getActivePackFiles(): Pair<File, File>? {
        val active = _state.value as? PackInstallState.Active ?: return null
        val packFolder = File(activePacksDir, active.packId)
        val weights = File(packFolder, active.weightsFileName)
        val projector = File(packFolder, active.projectorFileName)
        return if (weights.exists() && projector.exists()) weights to projector else null
    }

    private fun checkFreeStorage(requiredBytes: Long) {
        val avail = runCatching { StatFs(rootDir.absolutePath).availableBytes }.getOrDefault(Long.MAX_VALUE)
        if (avail < requiredBytes) {
            val needMb = requiredBytes / (1024L * 1024L)
            val availMb = avail / (1024L * 1024L)
            throw IOException("Not enough storage space. Need about $needMb MB free, only $availMb MB available.")
        }
    }

    /**
     * Downloads [manifest] weights and projector into staging, validates integrity,
     * runs smoke test, and atomically swaps installed_pack.json.
     */
    suspend fun downloadAndInstallPack(
        manifest: ModelPackManifest = ModelPackManifest.VISION_PSY2_850M,
    ): Result<PackInstallState.Active> = operationMutex.withLock {
        val previousActive = readPointerFile()
        val packStageDir = File(stagingDir, manifest.id).apply { mkdirs() }
        val stagedWeights = File(packStageDir, manifest.weightsFileName)
        val stagedProjector = File(packStageDir, manifest.projectorFileName)

        try {
            val weightsAlready = if (stagedWeights.exists()) stagedWeights.length() else 0L
            val projectorAlready = if (stagedProjector.exists()) stagedProjector.length() else 0L
            val totalExpected = manifest.totalBytes
            val remaining = (totalExpected - weightsAlready - projectorAlready).coerceAtLeast(0L)
            checkFreeStorage(remaining + 150L * 1024L * 1024L)

            _state.value = PackInstallState.Downloading(
                bytesDownloaded = weightsAlready + projectorAlready,
                totalBytes = totalExpected,
                currentFileName = manifest.weightsFileName,
            )

            downloader.downloadResumable(
                url = manifest.weightsUrl,
                destinationFile = stagedWeights,
                expectedBytes = manifest.weightsBytes,
            ) { fileBytes, _ ->
                _state.value = PackInstallState.Downloading(
                    bytesDownloaded = fileBytes + projectorAlready,
                    totalBytes = totalExpected,
                    currentFileName = manifest.weightsFileName,
                )
            }

            val finalWeightsLen = stagedWeights.length()
            downloader.downloadResumable(
                url = manifest.projectorUrl,
                destinationFile = stagedProjector,
                expectedBytes = manifest.projectorBytes,
            ) { fileBytes, _ ->
                _state.value = PackInstallState.Downloading(
                    bytesDownloaded = finalWeightsLen + fileBytes,
                    totalBytes = totalExpected,
                    currentFileName = manifest.projectorFileName,
                )
            }

            val active = verifyStageAndCommit(
                packId = manifest.id,
                displayName = manifest.displayName,
                stagedDir = packStageDir,
                stagedWeights = stagedWeights,
                stagedProjector = stagedProjector,
                expectedWeightsSha256 = manifest.weightsSha256,
                expectedProjectorSha256 = manifest.projectorSha256,
                source = PackInstallSource.ONLINE_DOWNLOAD,
            )
            runCatching { onPackActivated() }
            Result.success(active)
        } catch (ce: CancellationException) {
            _state.value = previousActive ?: PackInstallState.Error(
                message = "Download paused. Resume anytime without losing progress.",
                canResume = true,
            )
            throw ce
        } catch (e: Exception) {
            // Keep staged files on network error for resume, purge only on integrity corruption
            if (e is ChecksumMismatchException || e is InvalidGgufFormatException) {
                packStageDir.deleteRecursively()
            }
            val resumable = e !is ChecksumMismatchException && e !is InvalidGgufFormatException
            _state.value = previousActive ?: PackInstallState.Error(
                message = e.localizedMessage ?: "Pack installation failed.",
                canResume = resumable,
            )
            Result.failure(e)
        }
    }

    /**
     * Sideloads local GGUF weights + mmproj files chosen via zero-permission Storage Access Framework.
     */
    suspend fun sideloadLocalPack(
        context: Context,
        weightsUri: Uri,
        projectorUri: Uri,
        packId: String = ModelPackManifest.VISION_PSY2_850M.id,
        displayName: String = "Sideloaded Scene Pack (GGUF)",
    ): Result<PackInstallState.Active> = operationMutex.withLock {
        val previousActive = readPointerFile()
        val packStageDir = File(stagingDir, "${packId}_sideload").apply {
            deleteRecursively()
            mkdirs()
        }

        try {
            checkFreeStorage(1_300L * 1024L * 1024L)
            val weightsName = queryDisplayName(context, weightsUri) ?: "model-weights.gguf"
            val projectorName = queryDisplayName(context, projectorUri) ?: "mmproj.gguf"
            val stagedWeights = File(packStageDir, weightsName)
            val stagedProjector = File(packStageDir, projectorName)

            _state.value = PackInstallState.Verifying("Importing $weightsName…")
            copyUriToFile(context, weightsUri, stagedWeights)

            _state.value = PackInstallState.Verifying("Importing $projectorName…")
            copyUriToFile(context, projectorUri, stagedProjector)

            val active = verifyStageAndCommit(
                packId = packId,
                displayName = displayName,
                stagedDir = packStageDir,
                stagedWeights = stagedWeights,
                stagedProjector = stagedProjector,
                expectedWeightsSha256 = "",
                expectedProjectorSha256 = "",
                source = PackInstallSource.LOCAL_SIDELOAD,
            )
            runCatching { onPackActivated() }
            Result.success(active)
        } catch (ce: CancellationException) {
            packStageDir.deleteRecursively()
            _state.value = previousActive ?: PackInstallState.NotInstalled
            throw ce
        } catch (e: Exception) {
            packStageDir.deleteRecursively()
            _state.value = previousActive ?: PackInstallState.Error(
                message = e.localizedMessage ?: "Could not import local GGUF pack.",
                canResume = false,
            )
            Result.failure(e)
        }
    }

    /**
     * Direct file-based transactional installer used by both sideloading and unit tests.
     */
    suspend fun installFromLocalFiles(
        packId: String,
        displayName: String,
        weightsFile: File,
        projectorFile: File,
        expectedWeightsSha256: String = "",
        expectedProjectorSha256: String = "",
        source: PackInstallSource = PackInstallSource.LOCAL_SIDELOAD,
    ): Result<PackInstallState.Active> = operationMutex.withLock {
        val previousActive = readPointerFile()
        val packStageDir = File(stagingDir, "${packId}_local").apply {
            deleteRecursively()
            mkdirs()
        }
        try {
            val stagedWeights = File(packStageDir, weightsFile.name)
            val stagedProjector = File(packStageDir, projectorFile.name)
            weightsFile.copyTo(stagedWeights, overwrite = true)
            projectorFile.copyTo(stagedProjector, overwrite = true)

            val active = verifyStageAndCommit(
                packId = packId,
                displayName = displayName,
                stagedDir = packStageDir,
                stagedWeights = stagedWeights,
                stagedProjector = stagedProjector,
                expectedWeightsSha256 = expectedWeightsSha256,
                expectedProjectorSha256 = expectedProjectorSha256,
                source = source,
            )
            Result.success(active)
        } catch (e: Exception) {
            packStageDir.deleteRecursively()
            _state.value = previousActive ?: PackInstallState.Error(
                message = e.localizedMessage ?: "Local pack verification failed.",
                canResume = false,
            )
            Result.failure(e)
        }
    }

    suspend fun removeInstalledPack() = operationMutex.withLock {
        beforeCommitOrRemove()
        withContext(Dispatchers.IO) {
            pointerFile.delete()
            activePacksDir.deleteRecursively()
            stagingDir.deleteRecursively()
            activePacksDir.mkdirs()
            stagingDir.mkdirs()
        }
        _state.value = PackInstallState.NotInstalled
    }

    private suspend fun verifyStageAndCommit(
        packId: String,
        displayName: String,
        stagedDir: File,
        stagedWeights: File,
        stagedProjector: File,
        expectedWeightsSha256: String,
        expectedProjectorSha256: String,
        source: PackInstallSource,
    ): PackInstallState.Active = withContext(Dispatchers.IO) {
        _state.value = PackInstallState.Verifying("Checking GGUF format headers…")
        ModelDownloader.validateGgufHeader(stagedWeights)
        ModelDownloader.validateGgufHeader(stagedProjector)

        _state.value = PackInstallState.Verifying("Computing SHA-256 integrity digests…")
        val actualWeightsSha = ModelDownloader.computeSha256(stagedWeights)
        if (expectedWeightsSha256.isNotBlank() &&
            !actualWeightsSha.equals(expectedWeightsSha256, ignoreCase = true)
        ) {
            throw ChecksumMismatchException(
                "Weights SHA-256 mismatch: expected $expectedWeightsSha256, got $actualWeightsSha",
            )
        }

        val actualProjectorSha = ModelDownloader.computeSha256(stagedProjector)
        if (expectedProjectorSha256.isNotBlank() &&
            !actualProjectorSha.equals(expectedProjectorSha256, ignoreCase = true)
        ) {
            throw ChecksumMismatchException(
                "Projector SHA-256 mismatch: expected $expectedProjectorSha256, got $actualProjectorSha",
            )
        }

        _state.value = PackInstallState.SmokeTesting
        // Smoke test: verify both staged files are readable, non-empty, valid GGUF binaries, and pass native load
        if (stagedWeights.length() <= 8L ||
            stagedProjector.length() <= 8L ||
            !nativeSmokeTester(stagedWeights, stagedProjector)
        ) {
            throw InvalidGgufFormatException("Smoke test failed: GGUF weights or projector could not initialize.")
        }

        beforeCommitOrRemove()

        val targetActiveDir = File(activePacksDir, packId)
        val backupDir = File(activePacksDir, "${packId}_prev_backup")
        backupDir.deleteRecursively()
        if (targetActiveDir.exists()) {
            targetActiveDir.renameTo(backupDir)
        }

        val moved = stagedDir.renameTo(targetActiveDir)
        if (!moved) {
            targetActiveDir.mkdirs()
            stagedWeights.copyTo(File(targetActiveDir, stagedWeights.name), overwrite = true)
            stagedProjector.copyTo(File(targetActiveDir, stagedProjector.name), overwrite = true)
            stagedDir.deleteRecursively()
        }

        val activeState = PackInstallState.Active(
            packId = packId,
            displayName = displayName,
            weightsFileName = stagedWeights.name,
            projectorFileName = stagedProjector.name,
            weightsSha256 = actualWeightsSha,
            projectorSha256 = actualProjectorSha,
            totalInstalledBytes = File(targetActiveDir, stagedWeights.name).length() +
                File(targetActiveDir, stagedProjector.name).length(),
            installedAtEpochMs = System.currentTimeMillis(),
            source = source,
        )

        writePointerFileAtomically(activeState)
        backupDir.deleteRecursively()
        _state.value = activeState
        activeState
    }

    private fun writePointerFileAtomically(active: PackInstallState.Active) {
        val json = buildString {
            appendLine("{")
            appendLine("  \"packId\": \"${escapeJson(active.packId)}\",")
            appendLine("  \"displayName\": \"${escapeJson(active.displayName)}\",")
            appendLine("  \"weightsFileName\": \"${escapeJson(active.weightsFileName)}\",")
            appendLine("  \"projectorFileName\": \"${escapeJson(active.projectorFileName)}\",")
            appendLine("  \"weightsSha256\": \"${escapeJson(active.weightsSha256)}\",")
            appendLine("  \"projectorSha256\": \"${escapeJson(active.projectorSha256)}\",")
            appendLine("  \"totalInstalledBytes\": ${active.totalInstalledBytes},")
            appendLine("  \"installedAtEpochMs\": ${active.installedAtEpochMs},")
            appendLine("  \"source\": \"${escapeJson(active.source.name)}\"")
            append("}")
        }
        val tmpFile = File(rootDir, "installed_pack.json.tmp")
        FileOutputStream(tmpFile).use { out ->
            out.write(json.toByteArray(Charsets.UTF_8))
            out.fd.sync()
        }
        if (!tmpFile.renameTo(pointerFile)) {
            tmpFile.copyTo(pointerFile, overwrite = true)
            tmpFile.delete()
        }
    }

    private fun readPointerFile(): PackInstallState.Active? {
        if (!pointerFile.exists()) return null
        return runCatching {
            val content = pointerFile.readText(Charsets.UTF_8)
            fun strField(key: String): String {
                val regex = Regex("\"$key\"\\s*:\\s*\"((?:\\\\.|[^\"])*)\"")
                val raw = regex.find(content)?.groupValues?.get(1)
                    ?: error("Missing string field $key")
                return unescapeJson(raw)
            }
            fun longField(key: String): Long {
                val regex = Regex("\"$key\"\\s*:\\s*(-?\\d+)")
                return regex.find(content)?.groupValues?.get(1)?.toLong()
                    ?: error("Missing long field $key")
            }
            PackInstallState.Active(
                packId = strField("packId"),
                displayName = strField("displayName"),
                weightsFileName = strField("weightsFileName"),
                projectorFileName = strField("projectorFileName"),
                weightsSha256 = strField("weightsSha256"),
                projectorSha256 = strField("projectorSha256"),
                totalInstalledBytes = longField("totalInstalledBytes"),
                installedAtEpochMs = longField("installedAtEpochMs"),
                source = runCatching {
                    PackInstallSource.valueOf(strField("source"))
                }.getOrDefault(PackInstallSource.LOCAL_SIDELOAD),
            )
        }.getOrNull()
    }

    private fun escapeJson(value: String): String =
        value.replace("\\", "\\\\").replace("\"", "\\\"")

    private fun unescapeJson(value: String): String =
        value.replace("\\\"", "\"").replace("\\\\", "\\")

    private suspend fun copyUriToFile(context: Context, uri: Uri, dest: File) = withContext(Dispatchers.IO) {
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IOException("Unable to read selected file.")
        val buffer = ByteArray(64 * 1024)
        input.use { stream ->
            FileOutputStream(dest).use { out ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = stream.read(buffer)
                    if (read == -1) break
                    out.write(buffer, 0, read)
                }
                out.fd.sync()
            }
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull()
    }
}
