# 人生管家 (LifeButler Android)

面向个人日常生活的原生 Android 应用，采用 **Apple 柔和极简 + Bento Grid（便当盒卡片）** 设计语言，本地优先、硬件加密，并内置可插拔语音 AI 意图路由架构。

## 核心功能模块

1. **今日总览（Bento Grid）**：一屏聚合下一条精确提醒、本月花销与预算进度、昨晚睡眠与 7 日均长、加密密码本状态及今日待办勾选，支持金额一键隐私打码（`¥ ****`）与日/夜/跟随系统三态柔和主题。
2. **每日待办 + 原生精确到分钟提醒**：支持设定未来精确到年-月-日 时:分的提醒时间，支持单次 / 每天 / 工作日 / 每周重复；底层使用 Android 原生 `AlarmManager.setAlarmClock()`，并配合 `BOOT_COMPLETED` 重启自动恢复提醒及通知栏「标记完成 / 推迟 10 分钟」快捷按钮。
3. **完整资金管理**：多账户净资产管理（微信、支付宝、储蓄卡、信用卡、现金）、支出 / 收入 / 账户转账事务化记账（原子更新账户余额与撤销回滚）、月度预算进度条与分类支出占比图。
4. **本地硬件加密密码本**：使用 `AndroidKeyStore` 硬件级 **AES-256-GCM**（随机 12-byte IV）逐条加密密码与敏感备注，集成 `BiometricPrompt`（指纹 / 面容 / 系统锁屏凭据）解锁、切后台自动重新锁定、30 秒自动清空剪贴板（标记 `EXTRA_IS_SENSITIVE`）及强密码生成器。
5. **个人睡眠管理**：一键「准备入睡 / 我起床了」实时打卡 + 手动补录（自动处理跨午夜）、1–5 星质量评分与 Apple Health 风格 7 天柱状图。
6. **语音 AI 意图路由（预留扩展）**：内置 `VoiceActionRouter`，支持 Android 麦克风语音输入与离线中文自然语言解析（说一句话即可解析为待办精准提醒、记账、加密存密码或记睡眠，预览确认后写入）；设置页已预留 OpenAI 兼容 API（Base URL / Model / Keystore 加密存储的 API Key），后期可一键切换云端大模型与语音 API。

## 技术栈

- **Kotlin 2.0.21 + Jetpack Compose + Material 3（自定义 Apple 柔和设计系统）**
- **本地 SQLite (`SQLiteOpenHelper`) + Kotlin Coroutines / `StateFlow`**
- **安全与权限**：`AndroidKeyStore` (AES-256-GCM)、`androidx.biometric:biometric`、`AlarmManager` 精确闹钟、`android:allowBackup="false"`
- **本机签名构建**：本机 PKCS12 密钥库 `.signing/lifebutler-release.jks` + `signing.properties`（均已 `.gitignore`，绝不入库）

## 构建本机签名 Release APK

```powershell
powershell -ExecutionPolicy Bypass -File .\build-release.ps1
```

产物输出至 `release-output\LifeButler-release-signed.apk`，脚本会自动执行：
1. JVM 单元测试（`testDebugUnitTest`）
2. R8 混淆与资源裁剪打包（`assembleRelease`）
3. `apksigner verify --print-certs` 校验证书与 V1/V2/V3 签名完整性
