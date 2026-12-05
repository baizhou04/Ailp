package com.chayu.ainv.core.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * 持续录音 + 能量 VAD：
 * - 用 VOICE_COMMUNICATION 音源并开启系统的回声消除，避免播放时把自己的声音录进去
 * - 连续有声超过起始阈值视为开口，随后静音超过 hangover 视为说完，回调整段 WAV
 */
class VadRecorder(
    private val onSpeechStart: () -> Unit,
    private val onSpeechEnd: (ByteArray) -> Unit,
    private val onLevel: (Float) -> Unit = {}
) {

    private var record: AudioRecord? = null
    private var worker: Thread? = null
    private var aec: AcousticEchoCanceler? = null

    @Volatile
    private var running = false

    /** 播放期间抬高门槛，减少自身回声误触 */
    @Volatile
    var speakingMode = false

    val isRunning: Boolean get() = running

    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        if (running) return false
        val minBuf = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL, ENCODING)
        if (minBuf <= 0) return false

        val rec = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                SAMPLE_RATE, CHANNEL, ENCODING, minBuf * 4
            )
        }.getOrNull() ?: return false

        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release()
            return false
        }

        aec = runCatching {
            if (AcousticEchoCanceler.isAvailable()) {
                AcousticEchoCanceler.create(rec.audioSessionId)?.also { it.enabled = true }
            } else null
        }.getOrNull()

        record = rec
        running = true
        rec.startRecording()

        worker = Thread({ loop(rec, minBuf) }, "ainv-vad").also { it.start() }
        return true
    }

    fun stop() {
        running = false
        runCatching { worker?.join(600) }
        runCatching { record?.stop() }
        runCatching { record?.release() }
        runCatching { aec?.release() }
        record = null
        aec = null
        worker = null
    }

    private fun loop(rec: AudioRecord, minBuf: Int) {
        val chunk = ByteArray(minBuf)
        val segment = java.io.ByteArrayOutputStream()
        var speaking = false
        var silentMs = 0
        var voicedMs = 0
        var noiseFloor = 180.0

        while (running) {
            val n = rec.read(chunk, 0, chunk.size)
            if (n <= 0) continue
            val chunkMs = n / 2 * 1000 / SAMPLE_RATE

            val rms = rmsOf(chunk, n)
            onLevel((rms / 3000.0).coerceIn(0.0, 1.0).toFloat())

            // 底噪慢速跟随
            if (!speaking) noiseFloor = noiseFloor * 0.95 + rms * 0.05
            val base = maxOf(noiseFloor * 2.6, MIN_RMS)
            val threshold = if (speakingMode) base * 1.6 else base

            if (rms > threshold) {
                voicedMs += chunkMs
                silentMs = 0
                if (!speaking && voicedMs >= ONSET_MS) {
                    speaking = true
                    segment.reset()
                    onSpeechStart()
                }
            } else {
                voicedMs = 0
                if (speaking) silentMs += chunkMs
            }

            if (speaking) {
                segment.write(chunk, 0, n)
                if (silentMs >= HANGOVER_MS) {
                    speaking = false
                    val pcm = segment.toByteArray()
                    segment.reset()
                    silentMs = 0
                    voicedMs = 0
                    if (pcm.size > SAMPLE_RATE / 2) {
                        onSpeechEnd(WavUtil.wrapPcm(pcm, SAMPLE_RATE))
                    }
                }
            }
        }
    }

    private fun rmsOf(buf: ByteArray, len: Int): Double {
        var sum = 0.0
        var i = 0
        while (i + 1 < len) {
            val v = ((buf[i + 1].toInt() shl 8) or (buf[i].toInt() and 0xFF)).toShort().toInt()
            sum += abs(v).toDouble() * abs(v).toDouble()
            i += 2
        }
        val count = (len / 2).coerceAtLeast(1)
        return sqrt(sum / count)
    }

    companion object {
        const val SAMPLE_RATE = 16000
        private const val CHANNEL = AudioFormat.CHANNEL_IN_MONO
        private const val ENCODING = AudioFormat.ENCODING_PCM_16BIT
        private const val ONSET_MS = 120
        private const val HANGOVER_MS = 650
        private const val MIN_RMS = 220.0
    }
}
