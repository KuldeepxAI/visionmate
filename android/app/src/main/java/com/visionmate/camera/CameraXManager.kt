package com.visionmate.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.Log
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.LifecycleOwner
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Manages CameraX PreviewView in PERFORMANCE (SurfaceView) mode and full-resolution
 * ImageCapture stills with guaranteed ImageProxy closure, single rotation normalization,
 * and automatic torch cleanup.
 */
class CameraXManager(
    private val context: Context,
) {
    private val captureExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private var cameraProvider: ProcessCameraProvider? = null
    private var analysis: ImageAnalysis? = null
    private var binding = 0L
    private var imageCapture: ImageCapture? = null
    private var boundCamera: Camera? = null
    @Volatile
    private var readyWaiter: CompletableDeferred<Boolean>? = null

    fun isCameraReady(): Boolean = imageCapture != null

    suspend fun awaitCameraReady(timeoutMs: Long = 2_500L): Boolean {
        if (imageCapture != null) return true
        val waiter = readyWaiter ?: CompletableDeferred<Boolean>().also { readyWaiter = it }
        return withTimeoutOrNull(timeoutMs) { waiter.await() } ?: (imageCapture != null)
    }

    fun bind(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        onCameraReady: (hasTorch: Boolean) -> Unit,
        onCameraError: (String) -> Unit,
    ) {
        previewView.implementationMode = PreviewView.ImplementationMode.PERFORMANCE
        previewView.scaleType = PreviewView.ScaleType.FILL_CENTER

        val generation = ++binding
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener(
            {
                if (generation != binding) return@addListener
                try {
                    val provider = providerFuture.get()
                    cameraProvider = provider

                    val preview = Preview.Builder().build().also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }

                    val capture = ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                        .build()

                    val selector = when {
                        provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) ->
                            CameraSelector.DEFAULT_BACK_CAMERA
                        provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) ->
                            CameraSelector.DEFAULT_FRONT_CAMERA
                        else -> null
                    }

                    if (selector == null) {
                        onCameraError("No camera available on this device. You can still pick a photo.")
                        return@addListener
                    }

                    provider.unbindAll()
                    @Suppress("DEPRECATION")
                    val sampler = ImageAnalysis.Builder()
                        .setTargetResolution(android.util.Size(320, 240))
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                    val camera = try {
                        provider.bindToLifecycle(lifecycleOwner, selector, preview, capture, sampler)
                            .also { analysis = sampler }
                    } catch (_: IllegalArgumentException) {
                        // Some limited cameras cannot bind a third stream.
                        provider.unbindAll()
                        analysis = null
                        provider.bindToLifecycle(lifecycleOwner, selector, preview, capture)
                    }
                    imageCapture = capture
                    boundCamera = camera
                    readyWaiter?.complete(true)
                    readyWaiter = null
                    onCameraReady(camera.cameraInfo.hasFlashUnit())
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to bind CameraX use cases", e)
                    onCameraError("Camera could not start: ${e.localizedMessage ?: "Unknown error"}")
                }
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    fun setTorchEnabled(enabled: Boolean): Boolean {
        val camera = boundCamera ?: return false
        if (!camera.cameraInfo.hasFlashUnit()) return false
        camera.cameraControl.enableTorch(enabled)
        return enabled
    }

    fun turnOffTorchSafely() {
        runCatching {
            boundCamera?.cameraControl?.enableTorch(false)
        }
    }

    fun detach() {
        binding++
        turnOffTorchSafely()
        analysis?.clearAnalyzer()
        analysis = null
        imageCapture = null
        boundCamera = null
        cameraProvider?.unbindAll()
    }

    /** Voice capture only. A hard deadline keeps tremor or a slow camera from blocking a shot. */
    internal suspend fun waitForSteadyView(): ViewCheck {
        val sampler = analysis ?: return ViewCheck.UNAVAILABLE
        val last = java.util.concurrent.atomic.AtomicReference(ViewCheck.UNAVAILABLE)
        val ready = CompletableDeferred<Unit>()
        val stability = SteadyFrame()
        var nextSample = 0L
        try {
            sampler.setAnalyzer(captureExecutor) { frame ->
                try {
                    val now = android.os.SystemClock.elapsedRealtime()
                    if (now < nextSample || ready.isCompleted) return@setAnalyzer
                    nextSample = now + 150
                    val y = frame.planes.firstOrNull() ?: return@setAnalyzer
                    val buffer = y.buffer
                    val grid = IntArray(16 * 12) { i ->
                        val row = (2 * (i / 16) + 1) * frame.height / 24
                        val col = (2 * (i % 16) + 1) * frame.width / 32
                        val offset = row * y.rowStride + col * y.pixelStride
                        if (offset < buffer.limit()) buffer.get(offset).toInt() and 255 else 0
                    }
                    val state = stability.check(grid)
                    last.set(state)
                    if (state == ViewCheck.STEADY) ready.complete(Unit)
                } finally {
                    frame.close()
                }
            }
            withTimeoutOrNull(950L) { ready.await() }
            return last.get()
        } finally {
            sampler.clearAnalyzer()
        }
    }

    /**
     * Captures a full-resolution still photo from CameraX, normalizes sensor rotation once,
     * and guarantees ImageProxy.close() on every code path.
     */
    suspend fun captureStillBitmap(): Bitmap {
        val capture = imageCapture
            ?: throw IllegalStateException("Camera is not ready yet. Please wait a moment.")

        return suspendCancellableCoroutine { continuation ->
            capture.takePicture(
                captureExecutor,
                object : ImageCapture.OnImageCapturedCallback() {
                    override fun onCaptureSuccess(imageProxy: ImageProxy) {
                        try {
                            val rotationDegrees = imageProxy.imageInfo.rotationDegrees
                            val rawBitmap = imageProxy.toBitmap()
                            val oriented = rotateIfNeeded(rawBitmap, rotationDegrees)
                            if (continuation.isActive) {
                                continuation.resume(oriented)
                            } else {
                                oriented.recycle()
                            }
                        } catch (t: Throwable) {
                            if (continuation.isActive) {
                                continuation.resumeWithException(t)
                            }
                        } finally {
                            // Guaranteed release on every branch
                            imageProxy.close()
                        }
                    }

                    override fun onError(exception: ImageCaptureException) {
                        if (continuation.isActive) {
                            continuation.resumeWithException(exception)
                        }
                    }
                },
            )
        }
    }

    /**
     * Decodes an image picked via Android Photo Picker with EXIF orientation applied and
     * full OCR-friendly resolution (capped at 2048px longest edge to protect 3-4 GB devices).
     */
    suspend fun decodeUriToBitmap(uri: Uri, maxEdge: Int = 2048): Bitmap = withContext(Dispatchers.IO) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val boundsStream = context.contentResolver.openInputStream(uri)
            ?: throw IllegalArgumentException("Could not open selected image.")
        boundsStream.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IllegalArgumentException("Selected file is not a supported image.")
        }

        val longest = max(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
        var sampleSize = 1
        while (longest / (sampleSize * 2) >= maxEdge) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }

        val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: throw IllegalArgumentException("Selected file is not a supported image.")

        val exifRotation = context.contentResolver.openInputStream(uri)?.use { stream ->
            val exif = ExifInterface(stream)
            when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90
                ExifInterface.ORIENTATION_ROTATE_180 -> 180
                ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> 0
            }
        } ?: 0

        rotateIfNeeded(decoded, exifRotation)
    }

    fun release() {
        detach()
        captureExecutor.shutdown()
    }

    private fun rotateIfNeeded(source: Bitmap, rotationDegrees: Int): Bitmap {
        if (rotationDegrees % 360 == 0) return source
        val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
        val rotated = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        if (rotated !== source) {
            source.recycle()
        }
        return rotated
    }

    companion object {
        private const val TAG = "CameraXManager"
    }
}
