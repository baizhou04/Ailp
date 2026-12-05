package com.chayu.ainv.core.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import java.io.ByteArrayOutputStream
import kotlin.math.sqrt

class AudioRecorder {

    private var record: AudioRecord? = null
    private var worker: Thread? = null
    private val buffer = ByteArrayOutputStream()
    @Volatile
    private var recording = false

    /** 当前录音音量 0~1，供录音动画使用 */
    @Volatile
    var level: Float = 0f
        private set

    val isRecording: Boolean
        get() = recording

    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        if (recording) return false
        val minBuf = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL, ENCODING)
        if (minBuf <= 0) return false
        val rec = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE, CHANNEL, ENCODING, minBuf * 4
            )
        }.getOrNull() ?: return false
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release()
            return false
        }
        buffer.reset()
        recording = true
        record = rec
        rec.startRecording()
        worker = Thread({
            val chunk = ByteArray(minBuf)
            while (recording) {
                val n = rec.read(chunk, 0, chunk.size)
                if (n > 0) {
                    buffer.write(chunk, 0, n)
                    var sum = 0.0
                    var i = 0
                    while (i + 1 < n) {
                        val s = ((chunk[i].toInt() and 0xFF) or (chunk[i + 1].toInt() shl 8)).toShort()
                        sum += s.toDouble() * s
                        i += 2
                    }
                    val samples = (n / 2).coerceAtLeast(1)
                    val rms = sqrt(sum / samples)
                    level = (rms / 32768.0 * 5).coerceIn(0.0, 1.0).toFloat()
                }
            }
        }, "ainv-recorder").also { it.start() }
        return true
    }

    /** 返回 WAV 字节，过短则返回 null */
    fun stop(): ByteArray? {
        if (!recording) return null
        recording = false
        runCatching { worker?.join(800) }
        runCatching { record?.stop() }
        runCatching { record?.release() }
        record = null
        worker = null
        level = 0f
        val pcm = buffer.toByteArray()
        buffer.reset()
        if (pcm.size < SAMPLE_RATE / 2) return null
        return WavUtil.wrapPcm(pcm, SAMPLE_RATE)
    }

    fun cancel() {
        recording = false
        runCatching { worker?.join(400) }
        runCatching { record?.stop() }
        runCatching { record?.release() }
        record = null
        worker = null
        level = 0f
        buffer.reset()
    }

    companion object {
        const val SAMPLE_RATE = 16000
        private const val CHANNEL = AudioFormat.CHANNEL_IN_MONO
        private const val ENCODING = AudioFormat.ENCODING_PCM_16BIT
    }
}
