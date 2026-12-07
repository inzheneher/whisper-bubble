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

data class DownloadProgress(
    val modelId: String,
    val downloadedBytes: Long,
    val totalBytes: Long,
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
        _activeDownload.value = null
    }

    fun startDownload(
        model: WhisperModelInfo,
        onCompleted: (suspend () -> Unit)? = null
    ) {
        if (currentJob?.isActive == true) return
        cancelled = false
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
            _activeDownload.value = DownloadProgress(model.id, 0L, model.sizeBytes)
            val request = Request.Builder().url(model.url).build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val msg = "HTTP ${response.code}: ${response.message}"
                    _activeDownload.value = DownloadProgress(model.id, 0L, model.sizeBytes, msg)
                    return Result.failure(IllegalStateException(msg))
                }

                val body = response.body ?: return Result.failure(IllegalStateException("Empty body"))
                val total = body.contentLength().takeIf { it > 0 } ?: model.sizeBytes

                body.byteStream().use { input ->
                    FileOutputStream(tmpFile).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var copied = 0L
                        var lastEmit = 0L
                        while (true) {
                            if (cancelled || !downloadScope.isActive) {
                                tmpFile.delete()
                                _activeDownload.value = null
                                return Result.failure(IllegalStateException("Загрузка отменена"))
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
            _activeDownload.value = null
            Result.success(targetFile)
        } catch (e: Exception) {
            tmpFile.delete()
            if (cancelled) {
                _activeDownload.value = null
            } else {
                _activeDownload.value = DownloadProgress(model.id, 0L, model.sizeBytes, e.message ?: "Ошибка загрузки")
            }
            Result.failure(e)
        }
    }

    fun delete(model: WhisperModelInfo) {
        catalog.modelFile(model).delete()
        _catalogVersion.value += 1
    }
}
