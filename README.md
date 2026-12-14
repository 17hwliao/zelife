<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="assets/mark-dark.svg">
    <source media="(prefers-color-scheme: light)" srcset="assets/mark-light.svg">
    <img src="assets/mark-light.svg" alt="zelife" width="112">
  </picture>
</p>

<h1 align="center">zelife</h1>

<p align="center"><strong>把每日待办、个人资金、硬件加密密码本与睡眠节律，收进一部本地优先的柔和 Android 应用。</strong></p>

<p align="center">面向个人日常管理的原生 Android 应用：精确到分钟的原生提醒、事务化多账户记账、Android Keystore 硬件加密与可扩展的语音 AI 意图路由。</p>

<p align="center">
  <a href="#能力"><img alt="Core modules" src="https://img.shields.io/badge/Modules-5-e63946?style=flat&amp;labelColor=080b11" /></a>
  <a href="#快速开始"><img alt="Platform" src="https://img.shields.io/badge/Android-8.0%2B-e63946?style=flat&amp;labelColor=080b11" /></a>
  <a href="#验证"><img alt="Unit tests" src="https://img.shields.io/badge/Tests-17%20passed-e63946?style=flat&amp;labelColor=080b11" /></a>
  <a href="LICENSE"><img alt="License" src="https://img.shields.io/badge/license-Apache--2.0-e63946?style=flat&amp;labelColor=080b11" /></a>
</p>

<p align="center">
  <a href="#能力">能力</a> &nbsp;·&nbsp;
  <a href="#封面与视觉">封面与视觉</a> &nbsp;·&nbsp;
  <a href="#快速开始">快速开始</a> &nbsp;·&nbsp;
  <a href="#使用边界">使用边界</a> &nbsp;·&nbsp;
  <a href="#阅读路径">阅读路径</a> &nbsp;·&nbsp;
  <a href="#验证">验证</a> &nbsp;·&nbsp;
  <a href="#维护">维护</a> &nbsp;·&nbsp;
  <a href="#许可">许可</a>
</p>

---

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="assets/github-cover-dark.svg">
    <source media="(prefers-color-scheme: light)" srcset="assets/github-cover-light.svg">
    <img src="assets/github-cover-light.svg" alt="zelife GitHub Cover" width="100%">
  </picture>
</p>

**zelife** 不试图替代重型团队协作套件，也不强迫用户把账单、密码与作息同步到第三方云端；它只固定解决一件事——让个人在 Android 手机上以柔和无压的 Bento 视图，安全、准时地管好日常事务与生活节律，并为后期接入任意语音 / LLM API 留好清晰的后端路由层。

| 原生可靠 | 隐私本地 | 柔和极简 |
| :--- | :--- | :--- |
| 基于 `AlarmManager.setAlarmClock()` 实现精确到分钟的原生提醒，支持息屏唤醒与重启后自动恢复。 | 全部数据默认存放在本机 SQLite，密码本使用 `AndroidKeyStore` AES-256-GCM 硬件加密且禁用系统云备份。 | 采用 Apple 柔和极简 Bento Grid 视觉体系，提供浅色、深色与跟随系统三态切换，减少工具压迫感。 |

---

## 能力

| 模块 | 核心入口 | 解决的问题 | 当前状态 |
| :--- | :--- | :--- | :--- |
| **今日总览** | [DashboardScreen.kt](app/src/main/java/com/zelife/android/ui/screens/DashboardScreen.kt) | 一屏呈现下一条精准提醒、本月花销预算、昨晚睡眠、密码本状态与今日待办，支持金额打码 | 已实现 |
| **待办与原生提醒** | [ExactReminderScheduler.kt](app/src/main/java/com/zelife/android/reminder/ExactReminderScheduler.kt) · [TodoScreen.kt](app/src/main/java/com/zelife/android/ui/screens/TodoScreen.kt) | 精确到年-月-日 时:分的未来提醒、重复周期、通知栏快捷完成/推迟 10 分钟与开机恢复 | 已实现 |
| **资金管理与财报** | [FinanceScreen.kt](app/src/main/java/com/zelife/android/ui/screens/FinanceScreen.kt) · [ZelifeFinanceReportCodec.kt](app/src/main/java/com/zelife/android/finance/ZelifeFinanceReportCodec.kt) · [FinanceReportImporter.kt](app/src/main/java/com/zelife/android/finance/FinanceReportImporter.kt) | 多账户事务化记账与预算；支持 AI/本地智能导入财报（缺失金额/账户/时间即时反馈与一键补全）及 `.zelife.json` 专有固定化报表导出（含 SHA-256 校验） | 已实现 |
| **加密密码本** | [VaultCrypto.kt](app/src/main/java/com/zelife/android/security/VaultCrypto.kt) · [VaultScreen.kt](app/src/main/java/com/zelife/android/ui/screens/VaultScreen.kt) | 硬件 Keystore AES-256-GCM 加密落库、指纹/面容/锁屏解锁、切后台自动上锁与 30 秒清空剪贴板 | 已实现 |
| **睡眠与端侧离线语音** | [SleepScreen.kt](app/src/main/java/com/zelife/android/ui/screens/SleepScreen.kt) · [OfflineSpeechEngine.kt](app/src/main/java/com/zelife/android/voice/OfflineSpeechEngine.kt) · [ChineseSpeechNormalizer.kt](app/src/main/java/com/zelife/android/voice/ChineseSpeechNormalizer.kt) | 一键入睡/起床打卡、7 日睡眠柱状图；内置 Sherpa-ONNX 端侧离线中文语音识别（硬件麦克风直录直转）+ 本地口语数字归一化直出 + 云端 AI 复杂句兜底 | 已实现 |

- **数据层与安全边界**：密码明文仅在生物识别解锁后的内存视图可见，落库与语音 API Key 均经 `AndroidKeyStoreCrypto` 逐条使用随机 12-byte IV 加密。
- **语音路由边界**：日常完全可离线运行；仅在用户在设置页主动开启并填写兼容 API Base URL 与 Key 后，才向用户指定的接口发起请求，且所有解析结果均须预览确认后再写入本地数据库。

---

## 封面与视觉

软件本体封面与图标延续暖奶油柔和底色、淡青/淡紫/雾霾蓝弥散晕染与圆角几何 **Z** 轨道微仪表盘的设计语言：

| 软件视觉封面 | 应用图标 |
| :---: | :---: |
| <img src="assets/zelife-cover.png" alt="zelife Software Cover" width="520" /> | <img src="assets/zelife-icon.png" alt="zelife App Icon" width="168" /> |

---

## 快速开始

前置依赖：Windows + Android SDK（已配置 `ANDROID_HOME` 或 `local.properties`）+ JDK 17/21（优先使用 Android Studio JBR 21）。默认构建会在系统临时目录创建纯 ASCII 构建输出，并将签名成品复制到 `release-output/zelife-release-signed.apk`，不会修改仓库源码。

1. 拉取端侧离线语音识别依赖（Sherpa-ONNX AAR 与 `paraformer-zh-small` int8 模型，均已纳入 `.gitignore`）并准备本机签名配置：

```powershell
# 自动下载端侧离线语音 SDK 与中文模型至 app/libs 与 app/src/main/assets/asr-model
powershell -ExecutionPolicy Bypass -File .\download-asr-assets.ps1
# 复制签名模板并填入本机密钥库信息
Copy-Item signing.properties.example signing.properties
```

2. 运行单元测试并打包本机签名 Release APK（含 `apksigner` 验签）：

```powershell
# 完整执行单元测试、R8 混淆裁剪、本机签名打包与签名校验
powershell -ExecutionPolicy Bypass -File .\build-release.ps1
```

3. 如已通过 USB 连接开启调试的 Android 手机，可附带安装参数直接部署：

```powershell
# 构建并通过 adb install -r 覆盖安装到已连接设备
powershell -ExecutionPolicy Bypass -File .\build-release.ps1 -InstallToDevice
```

当前采用**源码与本机签名构建分发**，尚未在 GitHub 发布公开 Release 安装包。

---

## 使用边界

| 场景 | 使用方式 |
| :--- | :--- |
| 个人自用 Android 日常管理 | 直接本地构建本机签名 APK 安装；首次使用建议按应用内提示授予「通知」与「精确闹钟」权限。 |
| 密码本换机与备份 | 出于安全考量已设置 `android:allowBackup="false"`，系统云备份不会包含数据库与 Keystore 密钥；换机前需自行确认迁移方案。 |
| 接入外部语音 / LLM API | 在应用内「设置」中填写 OpenAI 兼容接口地址与密钥后启用；未配置时自动使用内置离线解析器，不产生外网流量。 |
| iOS 或多人云端协作 | 不在本项目当前范围内，不提供跨账号云同步服务。 |

---

## 阅读路径

| 主题 | 入口 |
| :--- | :--- |
| 视觉主题与组件体系 | [AppleSoftTheme.kt](app/src/main/java/com/zelife/android/ui/theme/AppleSoftTheme.kt) · [AppleComponents.kt](app/src/main/java/com/zelife/android/ui/components/AppleComponents.kt) |
| 本地存储与事务模型 | [LifeButlerDatabase.kt](app/src/main/java/com/zelife/android/data/db/LifeButlerDatabase.kt) · [LifeRepository.kt](app/src/main/java/com/zelife/android/data/db/LifeRepository.kt) · [LifeModels.kt](app/src/main/java/com/zelife/android/data/model/LifeModels.kt) |
| 原生精确提醒引擎 | [ExactReminderScheduler.kt](app/src/main/java/com/zelife/android/reminder/ExactReminderScheduler.kt) · [ReminderReceivers.kt](app/src/main/java/com/zelife/android/reminder/ReminderReceivers.kt) · [ReminderScheduleCalculator.kt](app/src/main/java/com/zelife/android/reminder/ReminderScheduleCalculator.kt) |
| 密码本加密与剪贴板防护 | [VaultCrypto.kt](app/src/main/java/com/zelife/android/security/VaultCrypto.kt) · [ClipboardGuard.kt](app/src/main/java/com/zelife/android/security/ClipboardGuard.kt) |
| 财报智能导入与专有报表导出 | [ZelifeFinanceReportCodec.kt](app/src/main/java/com/zelife/android/finance/ZelifeFinanceReportCodec.kt) · [FinanceReportImporter.kt](app/src/main/java/com/zelife/android/finance/FinanceReportImporter.kt) · [FinanceReportSheets.kt](app/src/main/java/com/zelife/android/ui/screens/FinanceReportSheets.kt) |
| 语音意图路由与本地解析 | [VoiceActionRouter.kt](app/src/main/java/com/zelife/android/voice/VoiceActionRouter.kt) · [LocalIntentParser.kt](app/src/main/java/com/zelife/android/voice/LocalIntentParser.kt) |

---

## 验证

```powershell
powershell -ExecutionPolicy Bypass -File .\build-release.ps1
```

该命令覆盖：JVM 单元测试（16 项，包含 AES-256-GCM 加解密与篡改拒绝、强密码生成、工作日重复闹钟计算、月度收支/睡眠聚合、中文自然语言及云端 JSON 意图解码、专有财报导出与 SHA-256 防篡改校验、AI/CSV 智能导入及缺项即时反馈）、`lintVitalRelease` 静态检查、R8 混淆打包与 `apksigner verify` V1/V2/V3 签名校验。实机 UI 渲染与真实系统锁屏闹钟唤醒需在物理 Android 设备上人工复核。

---

## 维护

- 当前开发位于特性分支 `17hwliao/feat-life-manager-mobile`，版本号同步维护于 [app/build.gradle.kts](app/build.gradle.kts)（`versionCode = 1`、`versionName = "0.1.0"`）；尚未创建远端 Tag 或 GitHub Release。

```text
zelife/
├─ app/                       Android 原生应用模块（Kotlin + Jetpack Compose + 单测）
│  ├─ build.gradle.kts        模块依赖、R8 配置与本机签名接入
│  └─ src/                    业务源码、资源文件与 JVM 单元测试
├─ assets/                    GitHub 深浅主题 SVG 标识、封面横幅与重绘软件封面/图标
├─ build-release.ps1          一键单测、ASCII 构建目录重定向、签名打包与验签脚本
├─ build.gradle.kts           根 Gradle 与构建插件配置
├─ gradle.properties          Gradle 内存与编码配置
├─ signing.properties.example 本机签名配置模板（真实密钥已 gitignore）
└─ LICENSE                    Apache-2.0 开源许可协议
```

---

## 许可

Copyright (c) 2026 17hwliao.

本项目基于 **Apache-2.0** 协议开源，完整条款见 [LICENSE](LICENSE)。分发时请附上许可证，保留适用的版权和归属声明，并在修改过的文件中注明变更。第三方组件和语音模型沿用各自的许可。
