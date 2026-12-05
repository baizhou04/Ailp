package com.chayu.ainv.core.voice

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.chayu.plugin.api.PluginRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * 语音识别的上传、合成的请求都在插件里，宿主只负责录音与播放。
 * 没装或没启用对应插件时直接报错，由界面提示用户。
 */
class VoiceClient {

    @Volatile
    private var currentTrack: AudioTrack? = null

    /** 打断正在播放的语音 */
    fun stopPlayback() {
        val track = currentTrack ?: return
        currentTrack = null
        runCatching { track.stop() }
        runCatching { track.release() }
    }

    suspend fun transcribe(wav: ByteArray): String {
        val recognizer = PluginRegistry.recognizer()
            ?: throw IOException("没有可用的语音识别：请导入并启用「语音」插件")
        return recognizer.transcribe(wav)
    }

    suspend fun synthesize(text: String): ByteArray {
        val synthesizer = PluginRegistry.synthesizer()
            ?: throw IOException("没有可用的语音合成：请导入并启用提供语音合成的插件（如「接入腾讯云」）")
        return WavUtil.normalizeWav(synthesizer.synthesize(text))
    }

    val hasSynthesizer: Boolean get() = PluginRegistry.synthesizer() != null

    val hasRecognizer: Boolean get() = PluginRegistry.recognizer() != null

    suspend fun synthesizeAndPlay(text: String) {
        val wav = synthesize(text)
        play(wav)
    }

    /** 阻塞播放 PCM16 单声道，播完释放 */
    suspend fun play(wav: ByteArray) = withContext(Dispatchers.IO) {
        val sampleRate = WavUtil.readSampleRate(wav)
        val pcm = WavUtil.extractPcm(wav)
        if (pcm.isEmpty()) return@withContext

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(pcm.size.coerceAtLeast(sampleRate))
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()

        try {
            currentTrack = track
            track.write(pcm, 0, pcm.size)
            track.play()
            // 用播放状态轮询代替 sleep，方便被 stopPlayback 立刻打断
            while (track.playState == AudioTrack.PLAYSTATE_PLAYING && currentTrack === track) {
                delay(40)
            }
        } finally {
            if (currentTrack === track) currentTrack = null
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }
}
