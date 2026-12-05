package com.chayu.plugin.api

/**
 * 语音能力由插件提供，宿主只负责录音与播放。
 * 插件返回完整 WAV（PCM16 单声道）字节，宿主播放前会修正流式 WAV 的头部。
 */
interface SpeechSynthesizer {

    val displayName: String

    suspend fun synthesize(text: String): ByteArray
}

interface SpeechRecognizer {

    val displayName: String

    suspend fun transcribe(wav: ByteArray): String
}
