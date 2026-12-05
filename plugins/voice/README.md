# 语音识别

把你说的话转成文字，支持腾讯云一句话识别和 OpenAI Whisper 兼容接口。按住说话与实时通话的「听」都由它负责。

代码在本插件的 `classes.dex` 里，卸载后识别功能随之消失；录音与播放由 App 负责。

## 配置

识别服务有两种，在设置里选一种填一组即可。

腾讯云一句话识别（默认）：

- 腾讯云 SecretId / SecretKey：访问管理 → API 密钥管理里创建，建议用只授权「语音识别」的子账号密钥
- 识别引擎：`16k_zh` 中文通用、`16k_zh-PY` 中英粤、`16k_en` 英语

Whisper 兼容接口：

- 识别地址：提供 `/v1/audio/transcriptions` 的服务，默认 `https://api.openai.com`，填到 `/v1` 也可以
- 识别 API Key：服务商给的 Key
- 识别模型：`whisper-1`、`SenseVoiceSmall`、`whisper-large-v3` 等，按服务商填

腾讯云这条路走 `asr.tencentcloudapi.com` 的 SentenceRecognition（TC3-HMAC-SHA256 签名），单句上限 60 秒 / 3MB，引擎采样率 16k 与 App 的录音一致。

## 语音合成

不在这个插件里。装「接入Breeze官网」用云端音色，或装其它提供语音合成的插件。

## 构建

```bash
bash plugins/build.sh voice
```
