# 通用语音合成

按 OpenAI 兼容的 `POST /v1/audio/speech` 合成语音，换厂商只改地址、模型和音色。代码在本插件的 `classes.dex` 里。

## 支持的服务

| 服务 | 服务地址 | 模型 | 音色 |
|---|---|---|---|
| 智谱 GLM | `https://open.bigmodel.cn/api/paas/v4` | `glm-tts` | `tongtong`、`chuichui`、`xiaochen` |
| 硅基流动 | `https://api.siliconflow.cn` | `FunAudioLLM/CosyVoice2-0.5B` | `FunAudioLLM/CosyVoice2-0.5B:anna` |
| OpenAI 官方 | `https://api.openai.com` | `tts-1`、`gpt-4o-mini-tts` | `alloy`、`nova`、`shimmer` |
| 各类中转站 | 中转地址（填到 `/v1` 也可以） | 按其文档 | 按其文档 |

## 实现要点

- 请求体固定 `response_format=wav`，返回二进制 WAV 直接交给宿主播放
- 智谱单次最多 1024 字、语速只支持 0.5–2.0，超出会报参数错误
- 服务只返回 mp3 等非 WAV 格式时会明确报错；换成支持 wav 的模型或厂商即可
- 长文本按句末标点切段（每段 ≤600 字，部分厂商单次上限 1024 字），逐段合成后拼接 PCM
- 优先级 30，高于「接入腾讯云」的 20 与「接入Breeze官网」的 10，三个都启用时以这里的配置为准

## 构建

```bash
bash plugins/build.sh openaitts
```
