package com.visionmate.pack

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

class RangeNotSupportedException(message: String) : IOException(message)
class ChecksumMismatchException(message: String) : IOException(message)
class InvalidGgufFormatException(message: String) : IOException(message)

/**
 * 64-bit resumable OkHttp file downloader with strict HTTP 206 Partial Content &
 * Content-Range validation, streaming SHA-256 verification, and GGUF binary header checks.
 */
class ModelDownloader(
    private val client: OkHttpClient = OkHttpClient(),
) {

    /**
     * Downloads [url] into [destinationFile], resuming from existing bytes if present.
     * Enforces HTTP 206 Partial Content + matching Content-Range start byte when resuming
     * so silent 200 OK full-file responses never corrupt appended weights.
     */
    suspend fun downloadResumable(
        url: String,
        destinationFile: File,
        expectedBytes: Long = -1L,
        onProgress: (bytesDownloaded: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): Long = withContext(Dispatchers.IO) {
        destinationFile.parentFile?.mkdirs()
        val existingBytes = if (destinationFile.exists()) destinationFile.length() else 0L

        if (expectedBytes > 0L && existingBytes == expectedBytes) {
            onProgress(existingBytes, expectedBytes)
            return@withContext existingBytes
        }

        val requestBuilder = Request.Builder().url(url)
        val isResuming = existingBytes > 0L
        if (isResuming) {
            requestBuilder.header("Range", "bytes=$existingBytes-")
        }

        val call = client.newCall(requestBuilder.build())
        call.execute().use { response ->
            val code = response.code

            if (isResuming) {
                if (code == 416 && expectedBytes > 0L && existingBytes >= expectedBytes) {
                    onProgress(existingBytes, expectedBytes)
                    return@withContext existingBytes
                }
                if (code != 206) {
                    throw RangeNotSupportedException(
                        "Expected HTTP 206 Partial Content when resuming from byte $existingBytes, got HTTP $code.",
                    )
                }
                val contentRange = response.header("Content-Range")
                validateContentRangeStart(contentRange, existingBytes)
            } else if (!response.isSuccessful) {
                throw IOException("Download failed with HTTP $code for $url")
            }

            val body = response.body ?: throw IOException("Empty response body for $url")
            val contentLength = body.contentLength()
            val totalBytes = when {
                isResuming -> parseTotalLengthFromContentRange(response.header("Content-Range"))
                    ?: if (contentLength > 0L) existingBytes + contentLength else expectedBytes
                contentLength > 0L -> contentLength
                else -> expectedBytes
            }

            var downloaded = existingBytes
            onProgress(downloaded, totalBytes)

            val buffer = ByteArray(DEFAULT_BUFFER_BYTES)
            body.byteStream().use { input ->
                FileOutputStream(destinationFile, isResuming).use { output ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        onProgress(downloaded, totalBytes)
                    }
                    output.fd.sync()
                }
            }

            if (expectedBytes > 0L && downloaded != expectedBytes) {
                throw IOException("Incomplete download: expected $expectedBytes bytes, got $downloaded bytes.")
            }

            downloaded
        }
    }

    companion object {
        private const val DEFAULT_BUFFER_BYTES = 64 * 1024
        private val CONTENT_RANGE_REGEX = Regex("^bytes\\s+(\\d+)-(\\d+)/(\\d+|\\*)$")

        fun validateContentRangeStart(contentRangeHeader: String?, expectedStart: Long) {
            val match = contentRangeHeader?.let { CONTENT_RANGE_REGEX.matchEntire(it.trim()) }
                ?: throw RangeNotSupportedException(
                    "Missing or malformed Content-Range header: $contentRangeHeader",
                )
            val actualStart = match.groupValues[1].toLongOrNull()
                ?: throw RangeNotSupportedException("Invalid start offset in Content-Range: $contentRangeHeader")
            if (actualStart != expectedStart) {
                throw RangeNotSupportedException(
                    "Content-Range start $actualStart did not match requested resume offset $expectedStart.",
                )
            }
        }

        fun parseTotalLengthFromContentRange(contentRangeHeader: String?): Long? {
            val match = contentRangeHeader?.let { CONTENT_RANGE_REGEX.matchEntire(it.trim()) } ?: return null
            return match.groupValues[3].toLongOrNull()
        }

        suspend fun computeSha256(file: File): String = withContext(Dispatchers.IO) {
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(DEFAULT_BUFFER_BYTES)
            FileInputStream(file).use { input ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buffer)
                    if (read == -1) break
                    digest.update(buffer, 0, read)
                }
            }
            digest.digest().joinToString("") { byte -> "%02x".format(byte) }
        }

        /**
         * Verifies the 8-byte GGUF binary header: magic ASCII "GGUF" + little-endian version (1..3).
         */
        fun validateGgufHeader(file: File): Int {
            if (!file.exists() || file.length() < 8L) {
                throw InvalidGgufFormatException("${file.name} is too small to be a valid GGUF file.")
            }
            val header = ByteArray(8)
            FileInputStream(file).use { input ->
                val read = input.read(header)
                if (read < 8) {
                    throw InvalidGgufFormatException("Could not read 8-byte GGUF header from ${file.name}.")
                }
            }
            val isMagic = header[0] == 'G'.code.toByte() &&
                header[1] == 'G'.code.toByte() &&
                header[2] == 'U'.code.toByte() &&
                header[3] == 'F'.code.toByte()
            if (!isMagic) {
                throw InvalidGgufFormatException("${file.name} does not start with valid GGUF magic bytes.")
            }
            val version = ByteBuffer.wrap(header, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
            if (version !in 1..3) {
                throw InvalidGgufFormatException("Unsupported GGUF format version $version in ${file.name}.")
            }
            return version
        }
    }
}
