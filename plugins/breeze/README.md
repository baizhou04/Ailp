# 接入Breeze官网

把 Breeze 官网（api.breeze.blue）的 Breeze TTS 2 接到 App 里，用你账号里的音色合成语音。

代码在本插件的 `classes.dex` 里，卸载后功能随之消失。

## 配置

1. 在 Breeze 控制台创建 API Key（`brz_` 开头）。
2. 在控制台的音色页复制音色 ID（`voc_` 开头）。
3. 在插件设置里填：服务地址 `https://api.breeze.blue`、API Key、音色 ID。
4. 模型默认 `breeze-tts-2`，语速默认 1.0。

填好后插件状态会显示「云端音色」；缺 Key 或音色 ID 时会提示。

## 注意

- 接口是 `POST /v1/text-to-speech/{voice_id}`，认证头 `xi-api-key`。
- 单次文本上限 1000 字符，App 侧会自己截断。
- 和「语音」插件同时启用时，合成优先走这里。

## 构建

```bash
bash plugins/build.sh breeze
```
