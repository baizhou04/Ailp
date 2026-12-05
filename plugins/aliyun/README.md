# 接入阿里百炼

一个插件同时负责「听」和「说」，都走阿里云百炼：

- 识别：`POST {服务地址}/compatible-mode/v1/chat/completions`，模型 `qwen3-asr-flash`，音频以 Base64 Data URI 上传，返回 `choices[0].message.content`
- 合成：`POST {服务地址}/api/v1/services/audio/tts/SpeechSynthesizer`，模型 `qwen-audio-3.1-tts-flash`，返回音频 URL 后再下载；长文本按句切段（每段 ≤300 字）拼成一段 WAV

配置只有五项：百炼 API Key、服务地址（默认 `https://dashscope.aliyuncs.com`，留默认即可）、识别模型、合成模型、音色 ID。同一把 Key 同时用于识别与合成。

## 声音复刻

在 App 里直接用：插件详情页 → 操作 → 「上传音频复刻音色」→ 选一段 10~60 秒的干净人声，宿主会把常见格式（wav/mp3/m4a/amr/aac/ogg/flac 等）解码成单声道 ≥16k 的 WAV 再交给插件，插件调 `voice-enrollment` 建音色、自动写入配置并启用，不用打开网页。

背后的接口：`POST {服务地址}/api/v1/services/audio/tts/customization`

```json
{
  "model": "voice-enrollment",
  "input": {
    "action": "create_voice",
    "target_model": "qwen-audio-3.1-tts-flash",
    "prefix": "chayu",
    "audio": "data:audio/wav;base64,<样本音频>",
    "language_hints": ["zh"],
    "enable_preprocess": true
  }
}
```

返回 `output.voice_id`，插件会自动填到「音色 ID」。样本要求：WAV/MP3/M4A、≥16kHz、10~60 秒（录 15 秒最稳）、≤10MB、至少 5 秒连续人声、无背景音乐与其他说话人。CosyVoice 系列创建免费，Qwen 系列 0.01 元/个。

## 构建

```bash
bash plugins/build.sh aliyun
```
