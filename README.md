# 钱管家

项目标识 `qmgrjx` 来自「钱管家」的小鹤双拼。

> 一款基于 **Kotlin + Jetpack Compose + Material 3 + Room + Hilt** 打造的现代原生 Android（Android 12+ / `minSdk 31`）全功能个人财务管理软件。本地离线优先、零追踪、端到端 AES-256-GCM 加密同步、面向个人自用与开源社区。

## 核心特性（Phase 1 – Phase 4 全量落地）

### 1. 账务引擎与多账本/多币种
- **定点数精确算术**：全链路采用 `Long (10^-4)` 整数定点数与 `BigDecimal`，彻底杜绝浮点精度漂移。
- **准复式原子联动**：每笔收支、转账、信用卡还款、报销、退款、借贷、分期、余额校准均在单 Room `@Transaction` 内原子更新账户余额，删除/编辑自动精确回滚。
- **全局账户 + 独立核算多账本**：日常/旅行账本默认共享全局资金账户；副业/班费等账本可开启「独立核算资产」，与个人总净资产彻底隔离。
- **多币种与实时汇率**：支持异币种消费入账（锁定交易发生时汇率）与跨币种净资产实时折算，支持一键联网拉取免 Key 实时汇率或手动校准。

### 2. 专业财务能力与投资追踪
- **信用卡账单周期**：按账单日/还款日自动划分已出账单、未出账单、距还款日倒计时与一键还款联动。
- **往来与分期中心**：垫付待报销归集与到账核销、消费原路退款校验、借贷往来与分次收/还款、消费分期计划与每期本息自动入账。
- **分级预算与周期账单**：支持账本总预算与分类预算（子类自动向上汇总）、月度/年度周期、**结余滚存到下月**、超支预警，以及基于 `WorkManager` 的房租/工资/订阅周期自动入账。
- **投资持仓追踪**：覆盖 **A 股 / 场内 ETF**（腾讯财经免 Key 源）、**场外公募基金**（天天基金估值/净值源）、**加密货币**（CoinGecko API），实时市值自动计入个人总净资产；支持加仓（加权平均成本）、卖出、分红与手动调净值。
- **多维报表与净资产曲线**：原生 Canvas 分类环形图、每日收支趋势柱状图、收支日历视图、**净资产历史折线图**与 **Room FTS4 跨月极速全文检索**。

### 3. 自动化采集、AI BYOK 与安全同步
- **统一自动记账管线（`CapturePipeline`）**：精确哈希 + 3 分钟时间窗模糊去重、自定义正则规则引擎与内置中文商家语义识别。
- **无障碍自动识别**：监听微信支付、支付宝、云闪付支付完成页并推送确认提醒。
- **Shizuku / Root 高权限自动记账（`:core:capture-privileged`）**：通过 `dumpsys notification --noredact` 读取未脱敏系统通知（覆盖微信/支付宝/主流银行 App 与银行短信动账），无需无障碍服务保活。
- **AI BYOK 辅助记账**：兼容标准 OpenAI 协议（支持 DeepSeek / 通义千问 / OpenAI / Gemini 兼容端点 / Ollama），支持一句话/语音自动拆多笔与小票拍照 Vision OCR。
- **微信 / 支付宝 / 银行账单导入导出**：原生支持 `.csv`（UTF-8 / GB18030 自动识别）与零三方重依赖原生 `.xlsx` 预览去重导入，支持标准 CSV（带 BOM）与 JSON 导出。
- **WebDAV 端到端加密同步**：采用 `GZIP + PBKDF2WithHmacSHA256 (120,000 次) + AES-256-GCM` 本地加密，兼容坚果云、Nextcloud、群晖 NAS，同时支持本地 `.enc` 离线加密换机。
- **隐私与系统集成**：生物识别 / PIN 应用锁、首页一键隐藏金额、Material You 动态取色 + 4 套财经主题 + 纯黑 OLED、Jetpack Glance 桌面小组件、通知栏快捷磁贴与桌面长按快捷方式。

## 多模块工程架构

```text
qmgrjx/
├── app/                      # 应用入口、主导航、应用锁门控、WorkManager/Hilt 组装
├── core/
│   ├── model/                # 纯 Kotlin 领域模型、定点数 Money、多币种目录
│   ├── datastore/            # Preferences DataStore（主题/隐私/安全/AI/WebDAV/高权限配置）
│   ├── database/             # Room v4（含 MIGRATION 1->2->3->4 与 FTS4 全文检索）
│   ├── network/              # OkHttp 可插拔实时汇率与多市场行情 Provider
│   ├── security/             # PBKDF2 + AES-256-GCM CryptoBox、PIN 哈希、BiometricPrompt
│   ├── domain/               # LedgerEngine、Phase2FinanceEngine、信用卡/预算/报表引擎、AutomationWorker
│   ├── capture/              # CapturePipeline、无障碍服务、CSV/XLSX 导入导出、AI BYOK、WebDAV 同步
│   ├── capture-privileged/   # Shizuku 13.1.5 / Root 双引擎执行器与银行动账通知解析
│   └── ui/                   # Material 3 主题（Dynamic/OLED）、四则运算计算器键盘、原生 Canvas 图表
├── feature/
│   ├── ledger/               # 明细流水、跨月 FTS 搜索、收支日历、极速记账与退款/报销
│   ├── assets/               # 资产总览、独立账本隔离、信用卡账单还款、往来与分期中心
│   ├── investment/           # A 股/ETF/基金/加密货币持仓管理与实时行情刷新
│   ├── analytics/            # 多维收支统计、分级预算预警与净资产历史折线图
│   ├── automation/           # AI/草稿队列、账单导入导出、无障碍/Shizuku/Root 与 WebDAV 加密同步
│   └── settings/             # 多账本、周期账单、主题外观、实时汇率与应用锁配置
└── widget/                   # Jetpack Glance 桌面小组件 + Quick Settings 通知栏磁贴
```

## 构建与运行

- **环境要求**：OpenJDK 25（Gradle 9.3.0，JVM 编译目标 17）、Android SDK 35、`minSdk 31`（Android 12+）。

```powershell
# 运行全部 9 个模块的单元测试
.\gradlew.bat :core:model:test :core:security:testDebugUnitTest :core:network:testDebugUnitTest :core:domain:testDebugUnitTest :core:capture:testDebugUnitTest :core:capture-privileged:testDebugUnitTest :core:ui:testDebugUnitTest :feature:assets:testDebugUnitTest :feature:automation:testDebugUnitTest

# 构建 Debug APK
.\gradlew.bat :app:assembleDebug

# 安装到已连接设备或模拟器
android install --apks="app\build\outputs\apk\debug\app-debug.apk"
```
