package com.whisperbubble.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import com.whisperbubble.R
import com.whisperbubble.util.LocalizedException

data class DownloadProgress(
    val modelId: String,
    val downloadedBytes: Long,
    val totalBytes: Long,
    /** Raw error text; UI wraps it with R.string.err_download_failed_resume. */
    val error: String? = null
) {
    val fraction: Float
        get() = if (totalBytes > 0) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

class ModelDownloader(
    private val catalog: ModelCatalog
) {
    private val downloadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var currentJob: Job? = null
    private var activeModel: WhisperModelInfo? = null

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val _activeDownload = MutableStateFlow<DownloadProgress?>(null)
    val activeDownload: StateFlow<DownloadProgress?> = _activeDownload.asStateFlow()

    private val _catalogVersion = MutableStateFlow(0)
    val catalogVersion: StateFlow<Int> = _catalogVersion.asStateFlow()

    @Volatile
    private var cancelled = false

    fun cancelDownload() {
        cancelled = true
        currentJob?.cancel()
        currentJob = null
        activeModel?.let { model ->
            File(catalog.modelsDir(), "${model.filename}.part").delete()
        }
        activeModel = null
        _activeDownload.value = null
    }

    fun startDownload(
        model: WhisperModelInfo,
        onCompleted: (suspend () -> Unit)? = null
    ) {
        if (currentJob?.isActive == true) return
        cancelled = false
        activeModel = model
        currentJob = downloadScope.launch {
            val result = downloadInternal(model)
            _catalogVersion.value += 1
            if (result.isSuccess) {
                onCompleted?.invoke()
            }
        }
    }

    private fun downloadInternal(model: WhisperModelInfo): Result<File> {
        val targetFile = catalog.modelFile(model)
        val tmpFile = File(targetFile.parentFile, "${model.filename}.part")

        return try {
            val existingBytes = if (tmpFile.exists()) tmpFile.length() else 0L
            _activeDownload.value = DownloadProgress(model.id, existingBytes, model.sizeBytes)

            val reqBuilder = Request.Builder().url(model.url)
            if (existingBytes > 0L && existingBytes < model.sizeBytes) {
                reqBuilder.header("Range", "bytes=$existingBytes-")
            }

            client.newCall(reqBuilder.build()).execute().use { response ->
                val isPartial = response.code == 206
                if (!response.isSuccessful && !isPartial) {
                    val msg = "HTTP ${response.code}" + response.message.takeIf { it.isNotBlank() }?.let { ": $it" }.orEmpty()
                    _activeDownload.value = DownloadProgress(model.id, existingBytes, model.sizeBytes, msg)
                    return Result.failure(IllegalStateException(msg))
                }

                val body = response.body ?: run {
                    _activeDownload.value = DownloadProgress(model.id, existingBytes, model.sizeBytes, "Empty response body")
                    return Result.failure(IllegalStateException("Empty response body"))
                }
                val startOffset = if (isPartial) existingBytes else 0L
                val remainingLen = body.contentLength()
                val total = if (remainingLen > 0) startOffset + remainingLen else model.sizeBytes

                body.byteStream().use { input ->
                    FileOutputStream(tmpFile, isPartial).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var copied = startOffset
                        var lastEmit = 0L
                        while (true) {
                            if (cancelled || !downloadScope.isActive) {
                                tmpFile.delete()
                                _activeDownload.value = null
                                return Result.failure(LocalizedException(R.string.err_download_cancelled))
                            }
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            copied += read
                            val now = System.currentTimeMillis()
                            if (now - lastEmit > 150) {
                                _activeDownload.value = DownloadProgress(model.id, copied, total)
                                lastEmit = now
                            }
                        }
                        output.flush()
                    }
                }
            }

            if (targetFile.exists()) targetFile.delete()
            if (!tmpFile.renameTo(targetFile)) {
                tmpFile.copyTo(targetFile, overwrite = true)
                tmpFile.delete()
            }
            activeModel = null
            _activeDownload.value = null
            Result.success(targetFile)
        } catch (e: Exception) {
            // Keep .part file on network error so user can resume instead of starting from 0%
            if (cancelled) {
                tmpFile.delete()
                _activeDownload.value = null
            } else {
                val partial = if (tmpFile.exists()) tmpFile.length() else 0L
                _activeDownload.value = DownloadProgress(
                    model.id,
                    partial,
                    model.sizeBytes,
                    e.message ?: e.javaClass.simpleName
                )
            }
            Result.failure(e)
        }
    }

    fun delete(model: WhisperModelInfo) {
        catalog.modelFile(model).delete()
        File(catalog.modelsDir(), "${model.filename}.part").delete()
        _catalogVersion.value += 1
    }
}
