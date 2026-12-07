package com.whisperbubble.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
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
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val _activeDownload = MutableStateFlow<DownloadProgress?>(null)
    val activeDownload: StateFlow<DownloadProgress?> = _activeDownload.asStateFlow()

    @Volatile
    private var cancelled = false

    fun cancelDownload() {
        cancelled = true
    }

    suspend fun download(model: WhisperModelInfo): Result<File> = withContext(Dispatchers.IO) {
        cancelled = false
        val targetFile = catalog.modelFile(model)
        val tmpFile = File(targetFile.parentFile, "${model.filename}.part")

        try {
            _activeDownload.value = DownloadProgress(model.id, 0L, model.sizeBytes)
            val request = Request.Builder().url(model.url).build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val msg = "HTTP ${response.code}: ${response.message}"
                    _activeDownload.value = DownloadProgress(model.id, 0L, model.sizeBytes, msg)
                    return@withContext Result.failure(IllegalStateException(msg))
                }

                val body = response.body ?: return@withContext Result.failure(IllegalStateException("Empty body"))
                val total = body.contentLength().takeIf { it > 0 } ?: model.sizeBytes

                body.byteStream().use { input ->
                    FileOutputStream(tmpFile).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var copied = 0L
                        var lastEmit = 0L
                        while (true) {
                            if (cancelled || !isActive) {
                                tmpFile.delete()
                                _activeDownload.value = null
                                return@withContext Result.failure(IllegalStateException("Загрузка отменена"))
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
            _activeDownload.value = DownloadProgress(model.id, 0L, model.sizeBytes, e.message ?: "Ошибка загрузки")
            Result.failure(e)
        }
    }

    fun delete(model: WhisperModelInfo) {
        catalog.modelFile(model).delete()
    }
}
