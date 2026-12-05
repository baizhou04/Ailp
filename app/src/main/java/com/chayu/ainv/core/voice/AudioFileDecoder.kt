package com.chayu.ainv.core.voice

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 把用户挑的音频（wav/mp3/m4a/amr/aac/ogg/flac 等）统一成单声道、≥16k 的 PCM16 WAV，
 * 供复刻这类需要“一段干净人声”的接口使用。已带 WAV 头的文件原样返回，不做二次解码。
 */
object AudioFileDecoder {

    private const val MIN_RATE = 16000
    private const val MAX_SECONDS = 60
    private const val DECODE_TIMEOUT_US = 10_000L

    fun toWav(context: Context, uri: Uri): ByteArray {
        val raw = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IOException("读不到这个文件")
        if (isWav(raw)) return raw
        return decode(context, uri)
    }

    private fun isWav(bytes: ByteArray): Boolean =
        bytes.size > 44 && String(bytes, 0, 4) == "RIFF" && String(bytes, 8, 4) == "WAVE"

    private fun decode(context: Context, uri: Uri): ByteArray {
        val extractor = MediaExtractor()
        val afd = context.contentResolver.openAssetFileDescriptor(uri, "r")
            ?: throw IOException("打不开这个文件")
        try {
            extractor.setDataSource(afd.fileDescriptor, afd.startOffset, afd.declaredLength)
            val trackIndex = (0 until extractor.trackCount).firstOrNull { index ->
                extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)
                    ?.startsWith("audio/") == true
            } ?: throw IOException("这个文件里没有音频")
            extractor.selectTrack(trackIndex)
            val format = extractor.getTrackFormat(trackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME)
                ?: throw IOException("认不出音频格式")
            val sourceRate = runCatching { format.getInteger(MediaFormat.KEY_SAMPLE_RATE) }.getOrDefault(44100)
            val channels = runCatching { format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) }.getOrDefault(1)

            val pcm = decodePcm(extractor, format, mime)
            if (pcm.isEmpty()) throw IOException("解码后没有拿到声音，换个文件试试")

            val mono = toMono(pcm, channels)
            val rate = if (sourceRate >= MIN_RATE) sourceRate else MIN_RATE
            val resampled = if (rate == sourceRate) mono else resample(mono, sourceRate, rate)
            val limited = limit(resampled, rate)
            return WavUtil.wrapPcm(limited, rate)
        } finally {
            extractor.release()
            runCatching { afd.close() }
        }
    }

    private fun decodePcm(extractor: MediaExtractor, format: MediaFormat, mime: String): ByteArray {
        val codec = MediaCodec.createDecoderByType(mime)
        val out = ByteArrayOutputStream()
        try {
            codec.configure(format, null, null, 0)
            codec.start()
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var sawInputEos = false
            while (!outputDone) {
                if (!inputDone) {
                    val index = codec.dequeueInputBuffer(DECODE_TIMEOUT_US)
                    if (index >= 0) {
                        val buffer = codec.getInputBuffer(index) ?: throw IOException("解码器不可用")
                        val size = extractor.readSampleData(buffer, 0)
                        if (size < 0) {
                            codec.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val index = codec.dequeueOutputBuffer(info, DECODE_TIMEOUT_US)
                if (index >= 0) {
                    if (info.size > 0) {
                        val buffer = codec.getOutputBuffer(index) ?: throw IOException("解码器不可用")
                        buffer.position(info.offset)
                        buffer.limit(info.offset + info.size)
                        val chunk = ByteArray(info.size)
                        buffer.get(chunk)
                        out.write(chunk)
                    }
                    codec.releaseOutputBuffer(index, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                } else if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val pcmEncoding = runCatching {
                        codec.outputFormat.getInteger(MediaFormat.KEY_PCM_ENCODING)
                    }.getOrDefault(android.media.AudioFormat.ENCODING_PCM_16BIT)
                    if (pcmEncoding != android.media.AudioFormat.ENCODING_PCM_16BIT) {
                        throw IOException("这个文件的音频编码不受支持")
                    }
                } else if (inputDone && sawInputEos) {
                    outputDone = true
                }
                if (inputDone) sawInputEos = true
            }
        } finally {
            runCatching { codec.stop() }
            codec.release()
        }
        return out.toByteArray()
    }

    /** 多声道只留第一声道，复刻只需要单声道 */
    private fun toMono(pcm: ByteArray, channels: Int): ByteArray {
        if (channels <= 1) return pcm
        val frames = pcm.size / (2 * channels)
        val out = ByteArray(frames * 2)
        var src = 0
        var dst = 0
        repeat(frames) {
            out[dst] = pcm[src]
            out[dst + 1] = pcm[src + 1]
            src += 2 * channels
            dst += 2
        }
        return out
    }

    /** 线性插值重采样，够复刻用 */
    private fun resample(pcm: ByteArray, from: Int, to: Int): ByteArray {
        val inSamples = ShortArray(pcm.size / 2) { i ->
            ((pcm[i * 2].toInt() and 0xFF) or (pcm[i * 2 + 1].toInt() shl 8)).toShort()
        }
        if (inSamples.isEmpty()) return pcm
        val ratio = from.toDouble() / to
        val outCount = (inSamples.size / ratio).toInt()
        val out = ByteBuffer.allocate(outCount * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until outCount) {
            val pos = i * ratio
            val left = pos.toInt().coerceIn(0, inSamples.size - 1)
            val right = (left + 1).coerceAtMost(inSamples.size - 1)
            val frac = pos - left
            val value = (inSamples[left] * (1 - frac) + inSamples[right] * frac).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            out.putShort(value.toShort())
        }
        return out.array()
    }

    private fun limit(pcm: ByteArray, rate: Int): ByteArray {
        val maxBytes = rate * 2 * MAX_SECONDS
        return if (pcm.size <= maxBytes) pcm else pcm.copyOf(maxBytes)
    }
}
