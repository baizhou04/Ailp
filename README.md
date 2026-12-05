# AI女友（Ailp）

一个本地运行的 AI 伴侣 App：不注册、不登录，聊天记录、记忆、人格档案全部存在设备私有目录里，只把对话请求发给你自己配置的模型供应商。

Kotlin + Jetpack Compose，单 Activity，数据落地为 JSON / SQLite，不用 Room、不接任何云端后端。

## 功能

- **强制引导**：首次进入先定下她是谁（名字、称呼、年龄、性别、身份、外貌）、性格底色（30 张卡里选 1–3 张）、性格描述、与你的关系（16 种单选，各自带不同的初始面板值）。
- **人格随时间生长**：人格档案只读，性格、关系、情绪由聊天自动演化，可以「重置成长」或「重新开始一段关系」。
- **冷落机制**：6 小时有小情绪、1 天话变少、3 天以上生气；生气到顶前两条不回、第三条冷回；哄回来会掉 25 点、隔天自然回落。
- **主动消息**：两段自由填的时段（不可重叠），每天 1–20 条按比例随机排点，段内随机发；改设置立刻重排，错过太久不补；写进主会话并发通知。
- **安静时段**：识别「这段时间别找我」这类委婉说法，主动消息避开，也会带进提示词。
- **多层记忆**：内置插件包，抽取记忆、规则、档案三段注入，带可交互的记忆星图。
- **语音回复**：模型自己判断这句话该用语音说，气泡按微信样式显示声波条，点按播放。
- **多供应商体系**：OpenAI 兼容、Anthropic、Gemini 三种协议，可加任意多份实例，各自独立 Key / 模型 / 启用状态。
- **插件包**：真正的独立插件——功能代码在插件包自己的 `classes.dex` 里，导入才存在，卸载即失效；插件设置由 `package.json` 声明，宿主统一渲染。

## 构建要求

已经按下面这套环境验证过 release 构建：

| 项 | 版本 |
|---|---|
| JDK | 21 |
| Gradle | 9.6.0（仓库自带 wrapper，不用另装） |
| Android Gradle Plugin | 9.4.1 |
| Kotlin | 2.4.20 |
| compileSdk | 37（minor 2） |
| buildToolsVersion | 37.0.0 |
| minSdk / targetSdk | 26 / 36 |

Android SDK 需要装到 `platforms/android-37.2` 与 `build-tools/37.0.0`（用 sdkmanager 装 `platforms;android-37.2` 与 `build-tools;37.0.0` 即可）。

## 构建

```bash
# 1. 指定 SDK 位置（local.properties 不入库）
echo "sdk.dir=/绝对路径/到/android-sdk" > local.properties

# 2. 构建 release
./gradlew assembleRelease

# 产物
# app/build/outputs/apk/release/app-release.apk
```

几个需要知道的点：

- `release` 目前用 `signingConfigs.debug` 签名，所以 `assembleRelease` 出来就能直接装。要正式分发，请在 `app/build.gradle` 的 `signingConfigs` 里换成自己的 keystore（`*.jks` / `*.keystore` 已在 `.gitignore` 里）。
- 首次构建要下载依赖，国内网络建议给 Gradle 配代理或在 `~/.gradle/gradle.properties` 里设 `systemProp.http.proxyHost` / `systemProp.https.proxyHost`。
- 不需要额外的 ABI / 分包配置，产物是单个通用 APK。

## 第一次运行

1. 安装后按引导填完她的身份、性格底色、性格描述和关系。
2. 到「设置 → AI 供应商」添加一个供应商：选协议类型，填 Base URL（例如 `https://api.deepseek.com/`）和 API Key，然后拉取模型列表并选一个默认模型。App 里不内置任何供应商，也不带任何 Key。
3. 可选：在「插件」页导入插件包（zip），导入后功能才生效。

## 目录结构

```
app/          主程序：Compose 界面、会话、记忆、人格、供应商、语音
plugin-api/   插件与宿主之间的接口定义（插件只编译期引用，不打进插件包）
plugins/      插件源码，每个子目录一个独立插件
  qqbot/      QQ 官方机器人（AppID + AppSecret，后台常驻连接）
  aliyun/     阿里云语音合成
  mood/       心情：心情与亲近度随聊天变化
  voice/ breeze/ tencenttts/ openaitts/ fishheart/   其它插件源码
  build.sh    把插件模块编译成可导入的 zip
```

`settings.gradle` 当前纳入构建的插件模块是 `qqbot`、`aliyun`、`mood`。其它插件目录需要时把它加到 `settings.gradle` 的 `include` 里再构建。

## 插件包怎么打

```bash
bash plugins/build.sh mood
# 生成 plugins/心情.zip：package.json + icon + README + classes.dex
```

脚本流程：`./gradlew :plugins:<name>:assembleRelease` → 从 aar 里取出 `classes.jar` → `d8` 转成 `classes.dex`（min-api 26）→ 与 `package.json` 等文件一起打 zip。插件依赖（`plugin-api`、kotlinx-coroutines、kotlinx-serialization）由宿主提供，插件侧用 `compileOnly`，不打进 dex。

## 隐私

- 会话、记忆、人格档案、供应商 Key 都存在应用私有目录（`filesDir`），不上传任何服务器。
- 唯一的出网请求是你配置的模型接口、语音合成接口或你自己导入的插件发出的请求。
- 仓库里不含任何第三方 Key、内网地址或个人数据。

## 说明

- 版本号目前固定在 `0.1.0 (1)`，数据结构还在变，升级不保证兼容。
- 本项目仅供个人自用与研究，请遵守所用模型服务的条款。
