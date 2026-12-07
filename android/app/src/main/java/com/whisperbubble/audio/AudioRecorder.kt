package com.whisperbubble.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.sqrt

data class RecordedAudio(
    val samples: FloatArray,
    val durationMs: Long
)

class AudioRecorder {
    companion object {
        const val SAMPLE_RATE = 16000
        private const val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
        private const val AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT
    }

    private var audioRecord: AudioRecord? = null
    private var recordingJob: Job? = null
    private var startTimeMs: Long = 0L

    private val chunks = mutableListOf<ShortArray>()
    private val lock = Any()

    private val _amplitude = MutableStateFlow(0f)
    val amplitude: StateFlow<Float> = _amplitude.asStateFlow()

    @Volatile
    var isRecording: Boolean = false
        private set

    @SuppressLint("MissingPermission")
    fun start(scope: CoroutineScope): Boolean {
        if (isRecording) return true

        val minBuf = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL_CONFIG, AUDIO_FORMAT)
        if (minBuf <= 0) return false

        val bufferSize = maxOf(minBuf * 2, SAMPLE_RATE / 2)
        val record = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            SAMPLE_RATE,
            CHANNEL_CONFIG,
            AUDIO_FORMAT,
            bufferSize
        )

        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            return false
        }

        synchronized(lock) { chunks.clear() }
        audioRecord = record
        startTimeMs = System.currentTimeMillis()
        isRecording = true
        record.startRecording()

        recordingJob = scope.launch(Dispatchers.IO) {
            val readBuf = ShortArray(512) // ~32ms at 16kHz for smooth 30+ fps visualization
            while (isActive && isRecording) {
                val read = record.read(readBuf, 0, readBuf.size)
                if (read > 0) {
                    val copy = readBuf.copyOf(read)
                    synchronized(lock) { chunks.add(copy) }
                    var sumSq = 0.0
                    for (i in 0 until read) {
                        val norm = copy[i] / 32768.0
                        sumSq += norm * norm
                    }
                    val rms = sqrt(sumSq / read).toFloat()
                    _amplitude.value = (rms * 6.5f).coerceIn(0f, 1f)
                }
            }
        }
        return true
    }

    suspend fun stop(): RecordedAudio {
        isRecording = false
        recordingJob?.join()
        recordingJob = null

        runCatching {
            audioRecord?.stop()
            audioRecord?.release()
        }
        audioRecord = null
        _amplitude.value = 0f

        val durationMs = (System.currentTimeMillis() - startTimeMs).coerceAtLeast(0L)
        val totalSamples = synchronized(lock) { chunks.sumOf { it.size } }
        val floats = FloatArray(totalSamples)
        var offset = 0
        synchronized(lock) {
            for (chunk in chunks) {
                for (s in chunk) {
                    floats[offset++] = s / 32768f
                }
            }
            chunks.clear()
        }
        return RecordedAudio(samples = floats, durationMs = durationMs)
    }

    suspend fun cancel() {
        stop()
    }
}
