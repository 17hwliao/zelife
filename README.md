<div align="center">

# ZeLife · 人生管家

**离线优先、硬件加密的原生 Android 个人生活管理应用**

采用 **Apple Health / iOS 柔和极简 + Bento Grid（便当盒卡片）** 设计语言，将每日精准提醒、多账户资金管理、硬件级加密密码本、睡眠节律追踪与一句话语音 AI 路由融为一体。

<p>
  <img src="https://img.shields.io/badge/Platform-Android%208.0%2B%20(API%2026%2B)-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 8.0+" />
  <img src="https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin 2.0.21" />
  <img src="https://img.shields.io/badge/UI-Jetpack%20Compose%20%2B%20Material%203-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose" />
  <img src="https://img.shields.io/badge/Security-Android%20Keystore%20AES--256--GCM-0F766E?style=flat-square&logo=shield&logoColor=white" alt="AES-256-GCM" />
  <img src="https://img.shields.io/badge/Architecture-Offline--First%20SQLite-003B57?style=flat-square&logo=sqlite&logoColor=white" alt="Offline-First SQLite" />
  <img src="https://img.shields.io/badge/License-MIT-F59E0B?style=flat-square" alt="MIT License" />
</p>

</div>

---

## 核心功能模块

| 模块 | 核心能力 | 底层实现 |
| :--- | :--- | :--- |
| **今日总览 (Bento Grid)** | 一屏聚合下一次精确提醒、本月花销与预算进度、昨晚睡眠与 7 日均长、加密密码本状态及待办勾选；支持金额一键隐私打码（`¥ ****`）与浅色 / 深色 / 跟随系统三态主题 | Jetpack Compose + 自定义 `AppleSoftTheme` |
| **日程与精准闹钟** | 支持精确到未来**年-月-日 时:分**的原生提醒，支持单次 / 每天 / 工作日 / 每周重复；通知栏自带「标记完成 / 推迟 10 分钟」快捷操作，重启自动恢复 | `AlarmManager.setAlarmClock()` + `BOOT_COMPLETED` |
| **多账户资金管理** | 管理微信、支付宝、储蓄卡、信用卡、现金等多账户净资产；支持支出 / 收入 / 账户间转账事务化入账与撤销回滚、月度预算进度条与分类支出占比图 | SQLite 事务 + 整型分（Cents）精确核算 |
| **硬件加密密码本** | 逐条加密存储账号密码与敏感备注；支持指纹 / 面容 / 系统锁屏凭据解锁、按需解密、切后台自动上锁并清空内存明文、30 秒自动清空剪贴板与强密码生成器 | `AndroidKeyStore` AES-256-GCM + `BiometricPrompt` |
| **个人睡眠节律** | 一键「准备入睡 / 我起床了」实时打卡 + 手动补录（自动处理跨午夜）、1–5 星睡眠质量评分与 Apple Health 风格 7 日趋势柱状图 | 本地 SQLite + Compose Canvas |
| **一句话语音 AI 路由** | 内置 `VoiceActionRouter`，支持系统麦克风与离线中文意图解析，先展示结构化预览卡再确认写入；设置页预留 OpenAI 兼容 API（Base URL / Model / 加密 API Key） | `LocalIntentParser` + `OpenAiCompatibleIntentProvider` |

---

## 一句话语音指令示例（离线可用）

点击底部悬浮麦克风即可通过语音或文字快速录入，系统会先展示解析预览卡，确认后落库生效：

| 场景 | 示例指令 | 解析结果 |
| :--- | :--- | :--- |
| **精准提醒** | `明天早上8点30分提醒我开产品评审会` | 创建待办并注册次日 `08:30` 原生精确闹钟 |
| **重复日程** | `工作日晚上8点半提醒我复盘` | 创建 `WEEKDAYS` 重复提醒（自动跳过周末） |
| **快捷记账** | `刚才午饭花了38.5元用支付宝` | 自动匹配「支付宝」账户，记入餐饮支出 `¥38.50` |
| **加密存密** | `保存GitHub账号17hwliao密码Life#2026` | 经 Android Keystore AES-256-GCM 加密写入密码本 |
| **睡眠补录** | `昨晚23点20睡到今早7点10分质量4分` | 自动跨午夜计算 `7h 50m` 并记录 4 星质量评分 |

---

## 系统架构

```mermaid
flowchart LR
    UI["Jetpack Compose UI (Bento Grid + 5 Tabs)"] --> VM["LifeButlerViewModel (StateFlow)"]
    VM --> Repo["LifeRepository"]
    VM --> Router["VoiceActionRouter"]

    Repo --> DB["SQLite (LifeButlerDatabase)"]
    Repo --> Crypto["AndroidKeyStoreCrypto (AES-256-GCM)"]
    Repo --> Alarm["ExactReminderScheduler (AlarmManager)"]
    Repo --> Prefs["SettingsStore (Encrypted API Key)"]

    Router --> Local["LocalIntentParser (Offline CN NLP)"]
    Router --> Cloud["OpenAiCompatibleIntentProvider (Optional)"]
```

---

## 安全与隐私设计

- **100% 本地优先**：所有待办、财务流水、密码条目与睡眠记录均仅保存在设备本地 SQLite，无第三方追踪 SDK。
- **硬件级密码加密**：密码本正文与敏感备注通过 `AndroidKeyStore` 生成的 256-bit AES-GCM 密钥加密，每次加密使用随机 12-byte IV，防篡改校验（GCM Tag 128-bit）。
- **最小暴露窗口**：未解锁状态下仅加载条目元数据（用于展示计数），不解密明文到内存；应用切入后台（`onStop`）自动锁定并立即清除内存中的明文密码。
- **剪贴板防护**：复制密码时在 Android 13+ 标记 `ClipDescription.EXTRA_IS_SENSITIVE`，并在 30 秒后自动校验并清空剪贴板。
- **禁止系统云备份**：`AndroidManifest.xml` 显式关闭 `android:allowBackup="false"` 与 `android:fullBackupContent="false"`。
- **签名凭据隔离**：本地 `.signing/*.jks` 与 `signing.properties` 严格加入 `.gitignore`，绝不进入版本库。

---

## 项目结构

```text
zelife/
├── app/
│   ├── src/main/java/com/lifebutler/android/
│   │   ├── data/
│   │   │   ├── db/          # LifeButlerDatabase, LifeRepository, SettingsStore
│   │   │   └── model/       # LifeModels, Formatters
│   │   ├── reminder/        # ExactReminderScheduler, ReminderReceivers, ReminderScheduleCalculator
│   │   ├── security/        # AndroidKeyStoreCrypto, InMemoryAesGcmCrypto, PasswordGenerator, ClipboardGuard
│   │   ├── voice/           # VoiceActionRouter, LocalIntentParser, VoiceModels
│   │   └── ui/
│   │       ├── theme/       # AppleSoftTheme (Light / Dark / System)
│   │       ├── components/  # Bento Card, Floating Capsule NavBar, Pill Chips
│   │       └── screens/     # Dashboard, Todo, Finance, Vault, Sleep, Voice & Settings
│   └── src/test/java/       # JVM 单元测试 (意图路由、加密引擎、重复闹钟、财务/睡眠统计)
├── build-release.ps1        # 一键单测 + R8 签名构建 + apksigner 验签脚本
├── signing.properties.example
└── LICENSE
```

---

## 本地构建与签名指南

### 环境要求
- **Android SDK**（Compile SDK 36 / Build Tools 36.1.0 / Min SDK 26）
- **JDK 17 或 21**（推荐使用 Android Studio 自带 JBR 21）
- **Gradle 8.14.3**

### 1. 配置本地签名（可选，Release 签名需要）

复制模板并填入你本地生成的 `.jks` 密钥库信息：

```powershell
Copy-Item signing.properties.example signing.properties
```

### 2. 一键测试、打包并验签 Release APK

```powershell
# 运行全量单元测试 + R8 混淆压缩 + 本机签名 Release APK + apksigner 验签
powershell -ExecutionPolicy Bypass -File .\build-release.ps1

# 连接 USB 真机后一键编译并 adb install -r 安装
powershell -ExecutionPolicy Bypass -File .\build-release.ps1 -InstallToDevice
```

产物输出路径：`release-output/LifeButler-release-signed.apk`（启用 R8 混淆与资源裁剪后约 **1.86 MB**）。

---

## Roadmap

- [x] 原生 Android 5 大核心模块（今日 Bento 总览、精确闹钟待办、多账户资金、Keystore 加密密码本、睡眠节律）
- [x] 离线中文语音意图路由 + OpenAI 兼容 API 接口预留
- [x] R8 混淆压缩与本机 V1/V2/V3 签名 Release 打包流程
- [ ] 本地加密备份导出与导入（`.zelife` 加密归档）
- [ ] 云端 Whisper ASR 语音直传与流式语音交互
- [ ] 桌面微件（App Widget：今日待办与月度预算速览）

---

## License

本项目基于 [MIT License](LICENSE) 开源。
