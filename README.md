<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="assets/mark-dark.svg">
    <source media="(prefers-color-scheme: light)" srcset="assets/mark-light.svg">
    <img src="assets/mark-light.svg" alt="zelife 抽象漫画分镜应用标识" width="108">
  </picture>
</p>

<h1 align="center">zelife</h1>

<p align="center"><strong>按住说话，松手记录——把日程提醒、花销分析、睡眠节律、自主自定义打卡与硬件加密密码本，装进一部本地优先的漫画分镜 Android 应用。</strong></p>

<p align="center">原生 Kotlin + Jetpack Compose 个人生活管理客户端：底部正中长按直录覆盖全部 5 大业务模块 CRUD，离线端侧中文语音识别、深度收支/睡眠分析、零默认隐私表的自主自定义记录与 Agent 透明数据包解读。</p>

<p align="center">
  <a href="#核心能力"><img alt="Core modules" src="https://img.shields.io/badge/Modules-6-0F766E?style=flat&amp;labelColor=161B26" /></a>
  <a href="#快速开始"><img alt="Platform" src="https://img.shields.io/badge/Android-8.0%2B-1D4ED8?style=flat&amp;labelColor=161B26" /></a>
  <a href="#验证与测试"><img alt="Unit tests" src="https://img.shields.io/badge/Tests-86%20passed-0F766E?style=flat&amp;labelColor=161B26" /></a>
  <a href="#维护"><img alt="Version" src="https://img.shields.io/badge/Version-v0.2.3-D97706?style=flat&amp;labelColor=161B26" /></a>
  <a href="LICENSE"><img alt="License" src="https://img.shields.io/badge/License-Apache--2.0-4F46E5?style=flat&amp;labelColor=161B26" /></a>
</p>

<p align="center">
  <a href="#核心能力">核心能力</a> &nbsp;·&nbsp;
  <a href="#全模块长按语音">长按语音 CRUD</a> &nbsp;·&nbsp;
  <a href="#快速开始">快速开始</a> &nbsp;·&nbsp;
  <a href="#隐私与使用边界">隐私边界</a> &nbsp;·&nbsp;
  <a href="#阅读路径">阅读路径</a> &nbsp;·&nbsp;
  <a href="#常见问题faq">FAQ</a> &nbsp;·&nbsp;
  <a href="#english-overview">English</a>
</p>

---

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="assets/github-cover-dark.svg">
    <source media="(prefers-color-scheme: light)" srcset="assets/github-cover-light.svg">
    <img src="assets/github-cover-light.svg" alt="zelife v0.2.3 抽象漫画分镜双主题横幅，展示长按语音、花销分析、睡眠节律、自定义记录、加密密码本与漫画分镜 UI 六大核心能力" width="100%">
  </picture>
</p>

**zelife** 面向追求**低摩擦记录**与**本地隐私主权**的个人用户。应用默认**零模拟数据污染**（首次安装或清空数据后仅初始化 4 个 `¥0` 基础空账户，绝不预装假账单、假睡眠或任何私人敏感记录表）；全部日常操作既可触控完成，也可以在界面正下方**长按麦克风直说、松手自动执行**。

| 漫画分镜视觉 | 离线优先与硬件加密 | 全操作语音注入 |
| :--- | :--- | :--- |
| 采用「抽象漫画折角分镜（Folded Manga Zine）」设计体系：实测像素折角容器、漫画网点、硬偏移墨影、16×10 像素网格切屏、五类语义按钮与轻触音效，支持浅纸 / 工作室深灰 / 跟随系统三态。 | 全部数据保存在本机 SQLite（`allowBackup="false"`），密码本使用 `AndroidKeyStore` AES-256-GCM 加密（硬件支持依设备），绝不参与任何云端或 Agent 分析。 | 内置 Sherpa-ONNX 端侧离线中文识别，正中麦克风支持长按直录、上滑取消、松手自动分流执行与复合多指令，覆盖 5 大业务模块完整增删改查。 |

---

## 核心能力

| 模块 | 核心入口 | 解决的问题 | 当前状态 |
| :--- | :--- | :--- | :--- |
| **今日总览** | [DashboardScreen.kt](app/src/main/java/com/zelife/android/ui/screens/DashboardScreen.kt) | 一屏呈现下一条精准提醒、本月花销与月底预计、昨晚睡眠综合评分、自定义记录快捷打卡条与一键全生活分析，支持金额打码 | 已实现 |
| **待办与原生提醒** | [TodoScreen.kt](app/src/main/java/com/zelife/android/ui/screens/TodoScreen.kt) · [ExactReminderScheduler.kt](app/src/main/java/com/zelife/android/reminder/ExactReminderScheduler.kt) | 基于 `AlarmManager.setAlarmClock()` 的精确到分钟提醒、搜索与编辑、逾期高亮、快捷推迟（`+10m` / `+1h` / 明早）、重复周期与开机恢复 | 已实现 |
| **资金管理与深度分析** | [FinanceScreen.kt](app/src/main/java/com/zelife/android/ui/screens/FinanceScreen.kt) · [FinanceAnalyticsEngine.kt](app/src/main/java/com/zelife/android/analytics/FinanceAnalyticsEngine.kt) · [ZelifeFinanceReportCodec.kt](app/src/main/java/com/zelife/android/finance/ZelifeFinanceReportCodec.kt) | 本周/本月/近 30 天/全部周期分析、环比、结余率、日均花销与月底预计、剩余日均可用预算、异常消费预警、近 14 天趋势图；支持 `.zelife.json` SHA-256 专有财报导出与 AI/CSV 智能导入 | 已实现 |
| **睡眠节律与深度分析** | [SleepScreen.kt](app/src/main/java/com/zelife/android/ui/screens/SleepScreen.kt) · [SleepAnalyticsEngine.kt](app/src/main/java/com/zelife/android/analytics/SleepAnalyticsEngine.kt) | 一键入睡/起床打卡、补录任意历史日期；0–100 综合睡眠评分、累计睡眠债/盈余、跨午夜环形平均入睡/起床时刻、入睡波动标准差、晚睡频次、行内目标作息配置与独立睡前提醒 | 已实现 |
| **智能自定义记录与 Agent 分析** | [CustomTrackersScreen.kt](app/src/main/java/com/zelife/android/ui/screens/CustomTrackersScreen.kt) · [CustomTrackerAnalyticsEngine.kt](app/src/main/java/com/zelife/android/analytics/CustomTrackerAnalyticsEngine.kt) · [LifeAgentAnalyzer.kt](app/src/main/java/com/zelife/android/analytics/LifeAgentAnalyzer.kt) | **零默认隐私预装表**：用户自主新建任意记录表（表名、给 Agent 看的表描述、次数/数值/时长/日期模式、单位、语音别名、隐私授权开关），支持一键 `+1` 与历史补录、近 30 天热力条，按需预览透明数据包后将表描述 + 日期 + 次数交由 Agent 分析生活规律（未配云端 API 时提供本地确定性解读） | 已实现 |
| **加密密码本** | [VaultScreen.kt](app/src/main/java/com/zelife/android/ui/screens/VaultScreen.kt) · [VaultCrypto.kt](app/src/main/java/com/zelife/android/security/VaultCrypto.kt) · [ClipboardGuard.kt](app/src/main/java/com/zelife/android/security/ClipboardGuard.kt) | `AndroidKeyStore` AES-256-GCM 逐条随机 IV 加密落库、生物识别/锁屏凭据解锁、弱密码/重复密码体检、编辑与复制 30 秒自动清剪贴板、切后台自动上锁 | 已实现 |

---

## 全模块长按语音

底部导航栏采用 `今日 · 待办 · 资金 | 🎤 | 睡眠 · 记录 · 密码` 正中对称布局：

- **长按（≥ 220ms）**：立即启动端侧离线中文麦克风录音并弹出浮动漫画波形气泡；
- **上滑（> 72dp）**：进入警示红取消区，松手即取消录音不发送；
- **松手自动发送**：自动完成离线转写 → 复合句拆解 → 策略分流（[VoiceAutoDispatchPolicy.kt](app/src/main/java/com/zelife/android/voice/VoiceAutoDispatchPolicy.kt)）：
  - 非破坏性有效指令（新增、修改、查询、打卡、切页、切主题、触发分析等）**直接落地生效**；
  - 删除/清空类破坏性指令（如「删除当前的睡眠历史」「清空已完成待办」「撤销上一笔流水」）自动弹出确认卡片并绑定记录 ID，防止误删或目标漂移；
- **短按（< 220ms）**：打开完整语音面板支持手动编辑、多条勾选与云端 AI 精修校准。

| 业务模块 | 语音示例（离线直出 + 云端上下文兜底） |
| :--- | :--- |
| **待办** | `明天早上八点半提醒我开会` / `把买牛奶标题改为买面包` / `清空已完成待办` |
| **资金** | `午饭花了三十八块五用支付宝` / `从微信零钱转五百元到支付宝` / `修改午饭流水金额为四十元` / `撤销上一笔流水` |
| **睡眠** | `准备入睡` / `昨晚十一点二十睡到今早七点十分` / `把昨晚睡眠评分改为五分` / `删除当前的睡眠历史` / `清空睡眠历史` |
| **自定义记录** | `新建记录表跑步，描述记录有氧训练，单位公里` / `今天跑步五公里` / `删除跑步记录表最近一条` / `分析跑步记录` |
| **密码本 & 应用控制** | `查询 GitHub 密码` / `锁定密码本` / `切换到深色模式` / `分析本月花销` / `删除当前这条`（自动感知当前页） |

---

## 快速开始

前置依赖：Windows + Android SDK（已配置 `ANDROID_HOME`）+ JDK 17/21（脚本自动优先选用 Android Studio JBR 21）。构建产物默认重定向到纯 ASCII 系统临时目录，并将签名 APK 输出到 `release-output/zelife-release-signed.apk`（已纳入 `.gitignore`）。

1. 下载端侧离线语音识别依赖（Sherpa-ONNX AAR 与 `paraformer-zh-small` int8 模型，均已纳入 `.gitignore`）并配置本机签名：

```powershell
# 下载端侧离线语音 SDK 与中文模型至 app/libs 与 app/src/main/assets/asr-model
powershell -ExecutionPolicy Bypass -File .\download-asr-assets.ps1
# 复制签名模板并填入本机密钥库配置（严禁提交真实密钥）
Copy-Item signing.properties.example signing.properties
```

2. 运行全量单元测试并打包本机签名 Release APK（含 R8 混淆裁剪与 `apksigner` 验签）：

```powershell
powershell -ExecutionPolicy Bypass -File .\build-release.ps1
```

3. 连接开启 USB 调试的 Android 手机覆盖安装：

```powershell
powershell -ExecutionPolicy Bypass -File .\build-release.ps1 -InstallToDevice
```

---

## 隐私与使用边界

| 场景 | 边界与说明 |
| :--- | :--- |
| **零默认隐私预装与零模拟数据** | 首次启动仅内置 4 个 `¥0` 空白基础账户（微信零钱 / 支付宝 / 储蓄卡 / 现金），不注入任何模拟待办、账单、睡眠或私人自定义表。 |
| **自定义记录 Agent 授权控制** | 每张自定义表拥有独立的 `allowAgentAnalysis` 开关，分析前可点「预览数据包」逐字核对即将发送的表描述、日期与次数；未启用云端 API 时全程离线分析，不产生外网流量。 |
| **密码本强隔离** | 密码条目与 API Key 均经 `AndroidKeyStore` AES-256-GCM 加密存储，全局 `android:allowBackup="false"`；密码本数据绝对排除在任何 Agent 数据包与云端 LLM 请求之外，锁定态禁止语音修改凭证。 |
| **平台范围** | 当前专注于个人自用原生 Android 8.0+，不提供 iOS 版本或多人云同步服务；目前采用源码本机签名构建，尚未在 GitHub Releases 分发公开二进制包。 |

---

## 阅读路径

| 主题 | 源码入口 |
| :--- | :--- |
| 漫画分镜主题、折角组件、像素切屏与音效 | [ZineTheme.kt](app/src/main/java/com/zelife/android/ui/theme/ZineTheme.kt) · [ZineComponents.kt](app/src/main/java/com/zelife/android/ui/components/ZineComponents.kt) · [ZineSoundEngine.kt](app/src/main/java/com/zelife/android/ui/sound/ZineSoundEngine.kt) |
| 本地存储（DB v2）、事务模型与设置 | [LifeButlerDatabase.kt](app/src/main/java/com/zelife/android/data/db/LifeButlerDatabase.kt) · [LifeRepository.kt](app/src/main/java/com/zelife/android/data/db/LifeRepository.kt) · [SettingsStore.kt](app/src/main/java/com/zelife/android/data/db/SettingsStore.kt) · [LifeModels.kt](app/src/main/java/com/zelife/android/data/model/LifeModels.kt) |
| 财务/睡眠/自定义分析与 Agent 引擎 | [FinanceAnalyticsEngine.kt](app/src/main/java/com/zelife/android/analytics/FinanceAnalyticsEngine.kt) · [SleepAnalyticsEngine.kt](app/src/main/java/com/zelife/android/analytics/SleepAnalyticsEngine.kt) · [CustomTrackerAnalyticsEngine.kt](app/src/main/java/com/zelife/android/analytics/CustomTrackerAnalyticsEngine.kt) · [LifeAgentAnalyzer.kt](app/src/main/java/com/zelife/android/analytics/LifeAgentAnalyzer.kt) |
| 离线语音识别、全模块 CRUD 与自动分流 | [OfflineSpeechEngine.kt](app/src/main/java/com/zelife/android/voice/OfflineSpeechEngine.kt) · [ChineseSpeechNormalizer.kt](app/src/main/java/com/zelife/android/voice/ChineseSpeechNormalizer.kt) · [LocalIntentParser.kt](app/src/main/java/com/zelife/android/voice/LocalIntentParser.kt) · [VoiceRecordCrudEngine.kt](app/src/main/java/com/zelife/android/voice/VoiceRecordCrudEngine.kt) · [VoiceAutoDispatchPolicy.kt](app/src/main/java/com/zelife/android/voice/VoiceAutoDispatchPolicy.kt) · [VoiceActionRouter.kt](app/src/main/java/com/zelife/android/voice/VoiceActionRouter.kt) |
| 原生精确提醒与睡前提醒 | [ExactReminderScheduler.kt](app/src/main/java/com/zelife/android/reminder/ExactReminderScheduler.kt) · [ReminderReceivers.kt](app/src/main/java/com/zelife/android/reminder/ReminderReceivers.kt) · [ReminderScheduleCalculator.kt](app/src/main/java/com/zelife/android/reminder/ReminderScheduleCalculator.kt) |
| 专有财报与智能导入 | [ZelifeFinanceReportCodec.kt](app/src/main/java/com/zelife/android/finance/ZelifeFinanceReportCodec.kt) · [FinanceReportImporter.kt](app/src/main/java/com/zelife/android/finance/FinanceReportImporter.kt) · [FinanceReportSheets.kt](app/src/main/java/com/zelife/android/ui/screens/FinanceReportSheets.kt) |
| 硬件加密密码本与剪贴板防护 | [VaultCrypto.kt](app/src/main/java/com/zelife/android/security/VaultCrypto.kt) · [ClipboardGuard.kt](app/src/main/java/com/zelife/android/security/ClipboardGuard.kt) |

---

## 验证与测试

```powershell
powershell -ExecutionPolicy Bypass -File .\build-release.ps1
```

当前自动化验证覆盖 **86 项 JVM 单元测试** + `lintDebug` / `lintVitalRelease` + R8 Release 打包 + `apksigner` 验签：

- [AnalyticsEnginesTest.kt](app/src/test/java/com/zelife/android/analytics/AnalyticsEnginesTest.kt)（13 项）：财务多周期/环比/预算预测、睡眠评分/睡眠债/跨午夜环形均时、自定义表统计与 Agent 隐私开关拦截；
- [VoiceFullCrudTest.kt](app/src/test/java/com/zelife/android/voice/VoiceFullCrudTest.kt)（28 项）：全部 5 大模块增删改查、睡眠日期匹配、目标 ID 变更保护、密码本锁定拦截与云端 JSON 解码；
- [FullVoiceRoutingTest.kt](app/src/test/java/com/zelife/android/voice/FullVoiceRoutingTest.kt)（13 项）· [LocalIntentParserTest.kt](app/src/test/java/com/zelife/android/voice/LocalIntentParserTest.kt)（7 项）· [VoiceAutoDispatchPolicyTest.kt](app/src/test/java/com/zelife/android/voice/VoiceAutoDispatchPolicyTest.kt)（7 项）：复合句拆解、纯中文口语归一、自动分流与安全确认边界；
- [CoreEnginesTest.kt](app/src/test/java/com/zelife/android/security/CoreEnginesTest.kt)（7 项）· [FinanceReportTest.kt](app/src/test/java/com/zelife/android/finance/FinanceReportTest.kt)（6 项）· [ReviewBoundaryTest.kt](app/src/test/java/com/zelife/android/security/ReviewBoundaryTest.kt)（5 项）：AES-256-GCM 防篡改、零余额种子账户核验、财报 SHA-256 校验与转账缺项拦截。

---

## 常见问题（FAQ）

**1. 离线状态下可以使用语音记账、提醒和删除历史记录吗？**  
可以。内置 Sherpa-ONNX 端侧中文识别与离线复合解析引擎完全在手机本地运行，不联网也能长按说话完成 5 大模块日常增删改查；仅在设置中主动启用云端 OpenAI 兼容接口后，才会在复杂句或点击 Agent 深度解读时发起请求。

**2. 为什么自定义记录里没有默认内置生理周期或私人自律表？**  
私人生活记录高度个体化且涉及敏感隐私。zelife 坚持只默认提供所有人都需要的基础模块，私人记录完全由用户自主新建表名、填写给 Agent 的分析描述并单独控制隐私授权开关；界面仅在空状态气泡中提供简单说明示例。

**3. 语音删除记录会不会因为误触导致误删？**  
不会。长按录音中手指上滑超过 72dp 可立即取消录音；即便松手发送，所有删除与清空指令都会经由 `VoiceAutoDispatchPolicy` 拦截进入二次确认卡片，且执行前会重新比对记录 ID，目标发生变化会自动中止执行。

**4. 如何清空应用历史数据重新开始？**  
可在系统「应用信息 → 存储 → 清除数据」清空全部本地记录；重新启动后应用不会注入任何模拟待办、账单或睡眠记录，仅初始化 4 个 `¥0` 基础空账户。

---

## 维护

- 当前版本：`v0.2.3`（`versionCode = 5`，维护于 [app/build.gradle.kts](app/build.gradle.kts)）。

```text
zelife/
├─ .github/ISSUE_TEMPLATE/    隐私脱敏 Bug 反馈表单与配置
├─ app/                       Android 原生应用模块（Kotlin + Jetpack Compose + 86 项单测）
│  ├─ build.gradle.kts        模块依赖、R8 配置与本机签名接入
│  └─ src/                    业务源码、资源文件（含轻触声 WAV）与 JVM 单元测试
├─ assets/                    双主题漫画分镜 SVG 标识/横幅与 1280×640 Social Preview
├─ build-release.ps1          一键单测、ASCII 构建目录重定向、签名打包与验签脚本
├─ download-asr-assets.ps1    端侧离线语音 SDK 与 Paraformer 中文模型下载脚本
├─ build.gradle.kts           根 Gradle 与构建插件配置
├─ signing.properties.example 本机签名配置模板（真实密钥已 gitignore）
└─ LICENSE                    Apache-2.0 开源许可协议
```

---

## English Overview

**zelife** is a local-first Android personal life manager built with Kotlin and Jetpack Compose, featuring an **Abstract Manga Zine** visual system (measured chamfered folded panels, halftone dots, crisp ink strokes, 16×10 pixel-grid view transitions, tactile button sound, and light paper / dark studio themes).

- **Center Hold-to-Talk Full-App Voice CRUD**: Powered by on-device Sherpa-ONNX Mandarin ASR (`paraformer-zh-small`), a deterministic multi-action Chinese intent engine, and optional OpenAI-compatible LLM/Whisper fallback. Hold the center mic button to speak, swipe up to cancel, or release to auto-dispatch safe actions across Todos, Finance, Sleep, Custom Trackers, and Vault (with mandatory confirmation and ID drift protection for destructive deletions).
- **Deep Local Analytics**: Multi-period expense trends, MoM deltas, month-end projections, and anomaly alerts; 0–100 sleep scoring, sleep debt, circular cross-midnight bedtime/wake averages, regularity standard deviation, and bedtime reminders.
- **Privacy-First Custom Trackers & Agent Life Analysis**: Zero pre-seeded private trackers or mock data. Users define their own custom tables (description, mode/unit, voice aliases, per-table agent consent toggle), preview the exact JSON payload (strictly excluding vault secrets), and run cloud or offline life analysis.
- **Hardware-Backed Password Vault**: `AndroidKeyStore` AES-256-GCM encryption with randomized IVs, biometric/device-credential unlock, password health audit, auto-lock on background, and 30-second clipboard auto-clear.

---

## 许可

Copyright (c) 2026 17hwliao.

本项目基于 **Apache-2.0** 协议开源，完整条款见 [LICENSE](LICENSE)。分发时请附上许可证，保留适用的版权和归属声明，并在修改过的文件中注明变更。第三方组件和语音模型沿用各自的许可。
