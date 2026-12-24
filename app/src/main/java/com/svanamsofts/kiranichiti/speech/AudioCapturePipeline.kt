package com.svanamsofts.kiranichiti.speech

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.sqrt

/**
 * Non-blocking 16 kHz mono Float PCM capture pipeline backed by a bounded chunk queue.
 * Never buffers or re-emits the entire growing recording.
 */
class AudioCapturePipeline(
    private val targetSampleRateHz: Int = 16000,
    private val chunkSamples: Int = 16000, // ~1 second initial target per Needle contract
    private val maxQueuedChunks: Int = 8,
    private val onAudioLevel: (Float) -> Unit = {},
) {
    private val running = AtomicBoolean(false)
    private val droppedChunkCount = AtomicInteger(0)
    private var captureJob: Job? = null
    private var audioRecord: AudioRecord? = null

    val droppedChunks: Int get() = droppedChunkCount.get()

    @SuppressLint("MissingPermission")
    fun start(scope: CoroutineScope): Channel<FloatArray> {
        check(running.compareAndSet(false, true)) { "Microphone capture is already active." }
        droppedChunkCount.set(0)
        val channel = Channel<FloatArray>(capacity = maxQueuedChunks)

        val candidateRates = listOf(targetSampleRateHz, 48000, 44100).distinct()
        var chosenRate = targetSampleRateHz
        var record: AudioRecord? = null
        var minBytes = 0

        for (rate in candidateRates) {
            val minBuf = AudioRecord.getMinBufferSize(
                rate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
            if (minBuf <= 0) continue
            val candidate = runCatching {
                AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    rate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    maxOf(minBuf * 4, rate * 2),
                )
            }.getOrNull()
            if (candidate != null && candidate.state == AudioRecord.STATE_INITIALIZED) {
                record = candidate
                chosenRate = rate
                minBytes = minBuf
                break
            } else {
                candidate?.release()
            }
        }

        val activeRecord = record ?: run {
            running.set(false)
            channel.close(IllegalStateException("Could not initialize Android AudioRecord microphone."))
            return channel
        }
        audioRecord = activeRecord

        captureJob = scope.launch(Dispatchers.IO) {
            try {
                activeRecord.startRecording()
                val readSizeShorts = maxOf(minBytes / 2, chosenRate / 10) // ~100ms reads
                val readBuffer = ShortArray(readSizeShorts)
                val chunkBuilder = FloatArray(chunkSamples)
                var chunkFilled = 0

                while (running.get() && currentCoroutineContext().isActive) {
                    val read = activeRecord.read(readBuffer, 0, readBuffer.size)
                    if (read <= 0) {
                        if (read < 0) break
                        continue
                    }

                    val monoFloat = resamplePcm16ToTarget(readBuffer, read, chosenRate, targetSampleRateHz)
                    onAudioLevel(computeRms(monoFloat))

                    var offset = 0
                    while (offset < monoFloat.size) {
                        val copyLen = minOf(chunkSamples - chunkFilled, monoFloat.size - offset)
                        System.arraycopy(monoFloat, offset, chunkBuilder, chunkFilled, copyLen)
                        chunkFilled += copyLen
                        offset += copyLen

                        if (chunkFilled >= chunkSamples) {
                            val packet = chunkBuilder.copyOf(chunkSamples)
                            if (channel.trySend(packet).isFailure) {
                                droppedChunkCount.incrementAndGet()
                            }
                            chunkFilled = 0
                        }
                    }
                }

                // Flush trailing partial chunk (>= 100ms) on graceful stop.
                if (chunkFilled >= targetSampleRateHz / 10) {
                    channel.trySend(chunkBuilder.copyOf(chunkFilled))
                }
            } catch (ce: CancellationException) {
                throw ce
            } finally {
                running.set(false)
                safeReleaseRecord(activeRecord)
                audioRecord = null
                channel.close()
            }
        }

        return channel
    }

    suspend fun stopAndJoin() {
        running.set(false)
        runCatching { audioRecord?.stop() }
        captureJob?.join()
        captureJob = null
    }

    fun cancelImmediately() {
        running.set(false)
        runCatching { audioRecord?.stop() }
        captureJob?.cancel()
        captureJob = null
        audioRecord?.let(::safeReleaseRecord)
        audioRecord = null
    }

    private fun safeReleaseRecord(record: AudioRecord) {
        runCatching {
            if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                record.stop()
            }
        }
        runCatching { record.release() }
    }

    companion object {
        fun resamplePcm16ToTarget(
            input: ShortArray,
            count: Int,
            sourceRateHz: Int,
            targetRateHz: Int,
        ): FloatArray {
            if (count <= 0) return FloatArray(0)
            if (sourceRateHz == targetRateHz) {
                return FloatArray(count) { i -> (input[i] / 32768f).coerceIn(-1f, 1f) }
            }
            val ratio = sourceRateHz.toDouble() / targetRateHz.toDouble()
            val outLen = ((count - 1) / ratio).toInt().coerceAtLeast(0) + 1
            val output = FloatArray(outLen)
            for (i in 0 until outLen) {
                val srcPos = i * ratio
                val idx = srcPos.toInt().coerceIn(0, count - 1)
                val nextIdx = (idx + 1).coerceAtMost(count - 1)
                val frac = (srcPos - idx).toFloat()
                val s0 = input[idx] / 32768f
                val s1 = input[nextIdx] / 32768f
                output[i] = (s0 + (s1 - s0) * frac).coerceIn(-1f, 1f)
            }
            return output
        }

        fun computeRms(samples: FloatArray): Float {
            if (samples.isEmpty()) return 0f
            var sumSq = 0.0
            for (s in samples) sumSq += (s * s)
            return sqrt(sumSq / samples.size).toFloat().coerceIn(0f, 1f)
        }
    }
}
