# 接入腾讯云

把腾讯云语音合成（`tts.tencentcloudapi.com` 的 TextToVoice）接到 App 里，实时通话与朗读都用你账号里的音色。

代码在本插件的 `classes.dex` 里，卸载后合成能力随之消失。

## 配置

- 腾讯云 SecretId / SecretKey：访问管理 → API 密钥管理里创建，建议用只授权语音合成与识别的子账号
- 音色 ID：默认 `101001`（智瑜，情感女声）；`101000` 智侠（男）、`101002` 智聆、`101003` 智美、`101050` WeJack、`101051` WeRose
- 语速：范围 -2~6，0 为正常
- 音量：范围 -10~10，0 为正常

## 实现要点

- 请求 `TextToVoice`（Version 2019-08-23），TC3-HMAC-SHA256 签名，只签 `content-type` 与 `host`
- 返回 `wav` / 16k，直接交给宿主播放
- 单次最多 150 个汉字，长文本按句末标点切段（每段不超过 120 字），逐段合成后拼接成一段 WAV
- 优先级 20，高于「接入Breeze官网」的 10，两个都启用时用腾讯云

## 构建

```bash
bash plugins/build.sh tencenttts
```
