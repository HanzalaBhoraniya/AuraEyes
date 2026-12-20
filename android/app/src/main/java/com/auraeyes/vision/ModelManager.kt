package com.auraeyes.vision

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel

enum class ModelStatus {
    MISSING,
    DOWNLOADING,
    READY,
    ERROR
}

data class ModelDownloadState(
    val status: ModelStatus = ModelStatus.MISSING,
    val progress: Float = 0f,
    val statusText: String = "Models not downloaded",
    val faceModelBytes: Long = 0L,
    val handModelBytes: Long = 0L,
    val lastError: String? = null
) {
    val allReady: Boolean
        get() = status == ModelStatus.READY
}

/**
 * One-time downloader, atomic cache, integrity validator, and MappedByteBuffer loader
 * for the official MediaPipe FaceDetector and HandLandmarker models.
 *
 * Models are saved permanently under context.filesDir/models/ for 100% offline reuse.
 */
class ModelManager(context: Context) {

    private data class ModelSpec(
        val label: String,
        val fileName: String,
        val url: String,
        val minBytes: Long
    )

    private val modelsDir = File(context.applicationContext.filesDir, "models").apply { mkdirs() }

    private val faceSpec = ModelSpec(
        label = "Face Detector",
        fileName = "blaze_face_short_range.tflite",
        url = "https://storage.googleapis.com/mediapipe-models/face_detector/blaze_face_short_range/float16/1/blaze_face_short_range.tflite",
        minBytes = 100L * 1024L // > 100 KB
    )

    private val handSpec = ModelSpec(
        label = "Hand Landmarker",
        fileName = "hand_landmarker.task",
        url = "https://storage.googleapis.com/mediapipe-models/hand_landmarker/hand_landmarker/float16/1/hand_landmarker.task",
        minBytes = 1024L * 1024L // > 1 MB
    )

    private val _state = MutableStateFlow(ModelDownloadState())
    val state: StateFlow<ModelDownloadState> = _state.asStateFlow()

    @Volatile
    private var cancelRequested = false
    private var activeJob: Job? = null

    init {
        refreshStatus()
    }

    fun faceModelFile(): File = File(modelsDir, faceSpec.fileName)
    fun handModelFile(): File = File(modelsDir, handSpec.fileName)

    fun areModelsReady(): Boolean {
        return isValidFile(faceModelFile(), faceSpec.minBytes) &&
            isValidFile(handModelFile(), handSpec.minBytes)
    }

    fun refreshStatus() {
        val faceBytes = validSizeOrZero(faceModelFile(), faceSpec.minBytes)
        val handBytes = validSizeOrZero(handModelFile(), handSpec.minBytes)
        val ready = faceBytes > 0L && handBytes > 0L
        _state.value = ModelDownloadState(
            status = if (ready) ModelStatus.READY else ModelStatus.MISSING,
            progress = if (ready) 1f else 0f,
            statusText = if (ready) {
                "Cached offline (${formatMb(faceBytes + handBytes)})"
            } else {
                "On-device models needed (~7.8 MB one-time)"
            },
            faceModelBytes = faceBytes,
            handModelBytes = handBytes,
            lastError = null
        )
    }

    /**
     * Loads a cached model into a read-only MappedByteBuffer suitable for
     * BaseOptions.Builder().setModelAssetBuffer(...).
     */
    fun loadFaceModelBuffer(): MappedByteBuffer = mapFileReadOnly(faceModelFile(), faceSpec.minBytes)

    fun loadHandModelBuffer(): MappedByteBuffer = mapFileReadOnly(handModelFile(), handSpec.minBytes)

    private fun mapFileReadOnly(file: File, minBytes: Long): MappedByteBuffer {
        require(isValidFile(file, minBytes)) { "Model file missing or corrupted: ${file.name}" }
        FileInputStream(file).use { fis ->
            val channel = fis.channel
            return channel.map(FileChannel.MapMode.READ_ONLY, 0L, file.length())
        }
    }

    suspend fun ensureModelsDownloaded(): Boolean = withContext(Dispatchers.IO) {
        if (areModelsReady()) {
            refreshStatus()
            return@withContext true
        }

        cancelRequested = false
        val currentFace = validSizeOrZero(faceModelFile(), faceSpec.minBytes)
        val currentHand = validSizeOrZero(handModelFile(), handSpec.minBytes)

        val toDownload = mutableListOf<ModelSpec>()
        if (currentFace == 0L) toDownload.add(faceSpec)
        if (currentHand == 0L) toDownload.add(handSpec)

        _state.value = ModelDownloadState(
            status = ModelStatus.DOWNLOADING,
            progress = 0.02f,
            statusText = "Preparing model download…",
            faceModelBytes = currentFace,
            handModelBytes = currentHand
        )

        try {
            coroutineScope {
                activeJob = currentCoroutineContext()[Job]
                toDownload.forEachIndexed { index, spec ->
                    val baseWeight = index.toFloat() / toDownload.size.toFloat()
                    val sliceWeight = 1f / toDownload.size.toFloat()
                    downloadSingleModel(spec) { modelFraction, downloadedBytes, totalBytes ->
                        val totalProgress = (baseWeight + modelFraction * sliceWeight).coerceIn(0f, 1f)
                        val sizeText = if (totalBytes > 0L) {
                            "${formatMb(downloadedBytes)} / ${formatMb(totalBytes)}"
                        } else {
                            formatMb(downloadedBytes)
                        }
                        _state.value = _state.value.copy(
                            status = ModelStatus.DOWNLOADING,
                            progress = totalProgress,
                            statusText = "Downloading ${spec.label} ($sizeText)",
                            lastError = null
                        )
                    }
                }
            }
            refreshStatus()
            true
        } catch (ce: CancellationException) {
            refreshStatus()
            false
        } catch (e: Exception) {
            val faceBytes = validSizeOrZero(faceModelFile(), faceSpec.minBytes)
            val handBytes = validSizeOrZero(handModelFile(), handSpec.minBytes)
            _state.value = ModelDownloadState(
                status = ModelStatus.ERROR,
                progress = 0f,
                statusText = "Download failed — tap Retry",
                faceModelBytes = faceBytes,
                handModelBytes = handBytes,
                lastError = e.message ?: e.javaClass.simpleName
            )
            false
        } finally {
            activeJob = null
        }
    }

    fun cancel() {
        cancelRequested = true
        activeJob?.cancel()
    }

    fun deleteModels() {
        cancel()
        listOf(
            faceModelFile(),
            handModelFile(),
            File(modelsDir, "${faceSpec.fileName}.part"),
            File(modelsDir, "${handSpec.fileName}.part")
        ).forEach { file ->
            if (file.exists()) {
                file.delete()
            }
        }
        refreshStatus()
    }

    private suspend fun downloadSingleModel(
        spec: ModelSpec,
        onProgress: (fraction: Float, downloaded: Long, total: Long) -> Unit
    ) {
        val target = File(modelsDir, spec.fileName)
        val partFile = File(modelsDir, "${spec.fileName}.part")
        if (partFile.exists()) partFile.delete()

        var connection: HttpURLConnection? = null
        try {
            connection = openConnectionFollowingRedirects(spec.url)
            val code = connection.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code while fetching ${spec.fileName}")
            }

            val totalBytes = connection.contentLengthLong
            var downloadedBytes = 0L
            var lastReportMs = 0L

            connection.inputStream.use { input ->
                FileOutputStream(partFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        if (cancelRequested || !currentCoroutineContext().isActive) {
                            throw CancellationException("Model download cancelled")
                        }
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloadedBytes += read

                        val now = System.currentTimeMillis()
                        if (now - lastReportMs > 90L) {
                            lastReportMs = now
                            val fraction = if (totalBytes > 0L) {
                                downloadedBytes.toFloat() / totalBytes.toFloat()
                            } else {
                                (downloadedBytes.toFloat() / (spec.minBytes * 3f)).coerceIn(0f, 0.95f)
                            }
                            onProgress(fraction, downloadedBytes, totalBytes)
                        }
                    }
                    output.flush()
                }
            }

            if (partFile.length() < spec.minBytes) {
                partFile.delete()
                throw IllegalStateException(
                    "${spec.fileName} incomplete (${partFile.length()} bytes)"
                )
            }

            if (target.exists()) target.delete()
            val renamed = partFile.renameTo(target)
            if (!renamed) {
                // Cross-filesystem fallback copy
                partFile.copyTo(target, overwrite = true)
                partFile.delete()
            }
            onProgress(1f, target.length(), target.length())
        } finally {
            connection?.disconnect()
        }
    }

    private fun openConnectionFollowingRedirects(startUrl: String, maxHops: Int = 5): HttpURLConnection {
        var currentUrl = startUrl
        repeat(maxHops) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 25_000
                instanceFollowRedirects = true
                requestMethod = "GET"
            }
            val code = conn.responseCode
            if (code in listOf(
                    HttpURLConnection.HTTP_MOVED_PERM,
                    HttpURLConnection.HTTP_MOVED_TEMP,
                    HttpURLConnection.HTTP_SEE_OTHER,
                    307,
                    308
                )
            ) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    throw IllegalStateException("Redirect missing Location header")
                }
                currentUrl = URL(URL(currentUrl), location).toString()
            } else {
                return conn
            }
        }
        throw IllegalStateException("Too many redirects while downloading model")
    }

    private fun isValidFile(file: File, minBytes: Long): Boolean {
        return file.exists() && file.isFile && file.length() >= minBytes
    }

    private fun validSizeOrZero(file: File, minBytes: Long): Long {
        return if (isValidFile(file, minBytes)) file.length() else 0L
    }

    companion object {
        fun formatMb(bytes: Long): String {
            if (bytes <= 0L) return "0 MB"
            return String.format("%.1f MB", bytes.toFloat() / (1024f * 1024f))
        }
    }
}
