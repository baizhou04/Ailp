package com.chayu.ainv.core.voice

import java.io.ByteArrayOutputStream

object WavUtil {

    /** 给裸 PCM16 加标准 WAV 头 */
    fun wrapPcm(pcm: ByteArray, sampleRate: Int, channels: Int = 1): ByteArray {
        val out = ByteArrayOutputStream(44 + pcm.size)
        val byteRate = sampleRate * channels * 2
        out.write("RIFF".toByteArray())
        out.write(intLE(36 + pcm.size))
        out.write("WAVE".toByteArray())
        out.write("fmt ".toByteArray())
        out.write(intLE(16))
        out.write(shortLE(1))
        out.write(shortLE(channels))
        out.write(intLE(sampleRate))
        out.write(intLE(byteRate))
        out.write(shortLE(channels * 2))
        out.write(shortLE(16))
        out.write("data".toByteArray())
        out.write(intLE(pcm.size))
        out.write(pcm)
        return out.toByteArray()
    }

    /**
     * Breeze 返回的是流式 WAV，RIFF/data 长度字段是占位符，
     * 直接交给播放器会截断或时长错乱，这里按实际 PCM 长度重建头。
     */
    fun normalizeWav(raw: ByteArray): ByteArray {
        val idx = indexOf(raw, "data".toByteArray())
        if (idx < 0) return raw
        val pcmStart = idx + 8
        if (pcmStart >= raw.size) return raw
        val pcm = raw.copyOfRange(pcmStart, raw.size)
        val rate = if (raw.size >= 28) readIntLE(raw, 24) else 24000
        val safeRate = if (rate in 8000..192000) rate else 24000
        return wrapPcm(pcm, safeRate)
    }

    fun readSampleRate(raw: ByteArray): Int {
        val idx = indexOf(raw, "data".toByteArray())
        val rate = if (raw.size >= 28) readIntLE(raw, 24) else 24000
        return if (rate in 8000..192000) rate else 24000
    }

    fun extractPcm(normalizedWav: ByteArray): ByteArray {
        if (normalizedWav.size <= 44) return ByteArray(0)
        return normalizedWav.copyOfRange(44, normalizedWav.size)
    }

    private fun indexOf(hay: ByteArray, needle: ByteArray): Int {
        if (needle.isEmpty() || hay.size < needle.size) return -1
        outer@ for (i in 0..hay.size - needle.size) {
            for (j in needle.indices) {
                if (hay[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }

    private fun intLE(v: Int): ByteArray = byteArrayOf(
        (v and 0xFF).toByte(),
        ((v shr 8) and 0xFF).toByte(),
        ((v shr 16) and 0xFF).toByte(),
        ((v shr 24) and 0xFF).toByte()
    )

    private fun shortLE(v: Int): ByteArray = byteArrayOf(
        (v and 0xFF).toByte(),
        ((v shr 8) and 0xFF).toByte()
    )

    private fun readIntLE(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xFF) or
            ((b[off + 1].toInt() and 0xFF) shl 8) or
            ((b[off + 2].toInt() and 0xFF) shl 16) or
            ((b[off + 3].toInt() and 0xFF) shl 24)
}
