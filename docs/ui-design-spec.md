# 清账（QLedger）UI 设计规范 v2.1 — Vibrant Soft-UI（轻新拟态 + 活力色彩）

> **定位**：基于原生 Android Material 3 架构的 **轻新拟态 + 活力色彩（Vibrant Soft-UI）** 个人财经工具。
> **目标**：保留干净一致的原生 4 Tab + 滚动收起 FAB 壳层与零重复信息架构，引入柔和双投影微凸卡片、内凹槽位、彩色软立体图标徽章与主题活力主卡，让界面既有精致的实体触感，又富有层次与活力。

---

## 1. 设计原则与红线

### 核心原则
1. **原生 Material 3 优先**：导航栏、顶栏、悬浮按钮、分段选择、卡片层次、弹窗与表单尽量使用 M3 标准组件与语义角色，不做多余装饰。
2. **用色调层级（Tonal Elevation）替代视觉噪音**：靠 `background → surfaceContainerLow → surfaceContainerHigh` 与克制的 `primaryContainer` 区分主次，不用渐变、不用重投影。
3. **数据第一，情绪克制**：钱的数字永远是视觉主角；文字简短，不堆砌打卡氛围或营销式“个人中心”包装。
4. **单入口、零重复**：同一个设置或功能在一级页只出现一次，避免“上面宫格一套、下面列表再重复一遍”。
5. **极端排版韧性**：在 `360dp` 窄屏与 `fontScale = 1.3` 下，金额绝不省略号截断、页面绝不横向溢出、悬浮控件绝不遮挡数据行。

### 核心材质组件（[NeumorphicComponents.kt](../../core/ui/src/main/kotlin/com/qmgrjx/ledger/core/ui/components/NeumorphicComponents.kt)）
- **`NeuCard`（微凸实体卡）**：GPU 硬件加速左上亮高光 + 右下柔阴影双投影 + `1.dp` 斜向微高光描边，可点击卡片附带按压微缩放反馈。
- **`NeuHeroCard`（主题活力主卡）**：仅用于每页 1 个核心财务摘要（月度收支 / 净资产 / 账户余额 / 持仓总览）。浅色模式以主题 `primary` 宝石色调打底、深色/OLED 以 `primaryContainer` 打底，配彩色环境投影与右上柔和光晕；次级指标放在内凹半透明胶囊 `NeuHeroMetricPill` 中配高对比亮色语义圆点，全色板对比度 ≥ 4.5:1。
- **`NeuInsetBox` & `NeuSegmentedControl`（微凹槽位）**：内顶/内左柔阴影 + 右下亮边，用于统计页时间维度切换槽与进度条轨道，与微凸卡片形成凹凸呼应。
- **`NeuIconBadge`（彩色软立体图标徽章）**：带柔和高光与微彩影的圆角图标软垫，用于账单分类、账户行、设置分组与空态插图。
- **`NeuFab` & `CalculatorKeypad`**：主记账 FAB 与四则计算器按键均采用软立体微凸手感与按压缩放反馈。

### 明确禁止项（Red Lines）
- ❌ 禁止在「我的」页使用圆形头像/昵称/打卡横幅式“个人中心”卡片。
- ❌ 禁止在「我的」页使用与下方菜单重叠的 4×2 功能宫格。
- ❌ 禁止一级 Tab 页面绕过 `TopAppBar` 自行手写 `statusBarsPadding()` 或固定 `48.dp` 顶部留白。
- ❌ 禁止在底栏中插入第五个居中凸起「记一笔」槽位。
- ❌ 禁止在非 Hero 的普通卡片上铺大面积高饱和渐变，保持「一页一焦点」。

---

## 2. 颜色、表面与材质体系

继续沿用 [QLedgerTheme.kt](../../core/ui/src/main/kotlin/com/qmgrjx/ledger/core/ui/theme/QLedgerTheme.kt) 中已补全的完整色阶体系（消除 M3 默认紫灰泄露，兼容 Material You 动态取色、4 套内置财经色板与 OLED 纯黑模式）。

### 2.1 表面层级（Surface Hierarchy）

| 层级 | Material 角色 | 适用场景 | 备注 |
| --- | --- | --- | --- |
| **L0 画布** | `background` | 页面底色 | OLED 模式为纯黑 `#000000` |
| **L1 常规卡片** | `surfaceContainerLow` | 账单日分组卡、账户分组卡、图表卡、设置分组卡、资产快捷卡 | 常规内容的统一承载面 |
| **L2 核心摘要卡（Hero）** | `primaryContainer.copy(alpha = 0.55f)`（浅/深色）或纯色 `primaryContainer`（按对比度校核） | 月度收支摘要、净资产总览、账户余额总览、持仓总览 | **严禁渐变**；浅色/深色/OLED/动态取色四态均保持纯色 Tonal 质感 |
| **L3 轻交互元素** | `surfaceContainerHigh` | 顶栏范围切换胶囊、分段选择底槽、图标圆底 | 与 L1 保持清晰但柔和的层次差 |
| **分隔线** | `outlineVariant`（`1.dp`） | 卡片内行分隔、底栏顶边 hairline | 不使用阴影，避免 OLED 模式下发灰糊边 |

### 2.2 财经语义色（`LocalFinanceColors`）
独立于主题色，确保无论用户选择哪种色板或壁纸动态取色，收支语义恒定且在所有卡片表面满足 **WCAG ≥ 5:1** 对比度：
- **支出（`expense`）**：浅色 `#B81D1D` / 深色 `#FF9A91`
- **收入（`income`）**：浅色 `#0B6E5A` / 深色 `#5CE1BE`
- **转账（`transfer`）**：浅色 `#1B5BBF` / 深色 `#8AB8FF`
- **零值与中性数字**：统一使用 `onSurface` / `onSurfaceVariant`，零盈亏或空态不误用红绿色。

---

## 3. 形状、间距与排版体系

### 3.1 统一圆角阶梯（固化到 `QLedgerShapes` / `core/ui` 常量）
收敛当前代码中散落的 `18dp / 20dp / 22dp`，全应用仅使用四档圆角：

| 语义档位 | 圆角值 | 使用范围 |
| --- | --- | --- |
| **Hero 主卡** | `20.dp` | 每页最多 1 个核心摘要主卡（月度收支、净资产、账户余额、持仓总览） |
| **标准卡片** | `16.dp` | 日明细卡、账户分组卡、资产快捷卡、统计图表卡、设置分组卡、空态卡 |
| **表单与控件** | `12.dp` | 输入框（`OutlinedTextField`）、按钮、下拉菜单、顶栏切换胶囊、内嵌提示条 |
| **徽标与标签** | `6.dp` / `CircleShape` | 「独立」标签、状态徽章、分类图标圆底 |

### 3.2 统一页面栅格与间距
- **页面左右边距**：统一 `16.dp`。
- **卡片纵向间距**：`LazyColumn` 统一 `Arrangement.spacedBy(12.dp)`。
- **卡片内边距**：Hero 主卡 `horizontal = 18.dp, vertical = 16.dp`；标准卡片 `16.dp`。
- **底部安全区**：
  - 无 FAB 页面（如「我的」、二级详情页）：`bottom = 24.dp`–`32.dp`。
  - 有 FAB 的一级页面（账单、资产、统计）：`bottom = 96.dp`，确保最底行在 `fontScale = 1.3` 下滚到底部仍完全高于 FAB，永不遮挡。

### 3.3 排版与数字
- 全量文本样式继承 `QLedgerTypography`，默认开启 `fontFeatureSettings = "tnum"` 等宽数字。
- **主金额防截断**：净资产、月结余等核心大数字采用自适应字号（类似现有 `NetWorthAmount`），宁可标签缩略或排版折行，**金额本身绝不出现 `...`**。
- **图标体系**：全应用统一使用 Material `Icons.Rounded.*`（双向图标使用 `Icons.AutoMirrored.Rounded.*`）。

---

## 4. 应用壳层与导航规范

### 4.1 底部导航栏（回归标准 Material 3 `NavigationBar`）
- **4 个一级 Tab**：
  1. `账单`（`Icons.AutoMirrored.Rounded.ReceiptLong`）
  2. `资产`（`Icons.Rounded.AccountBalanceWallet`）
  3. `统计`（`Icons.Rounded.PieChart`）
  4. `我的`（`Icons.Rounded.Person`）
- 使用标准 Material 3 `NavigationBar` + `NavigationBarItem`（自带标准 M3 选中胶囊指示器），顶部配 `1.dp` `outlineVariant` hairline 线（替代阴影以适配 OLED）。
- 移除底栏中间第 5 个凸起「记一笔」按钮。

### 4.2 「记一笔」悬浮按钮（FAB）
- 回归右下角标准 Material 3 `FloatingActionButton`（`Icons.Rounded.Add`，`contentDescription = "记一笔"`）。
- **显示范围**：在 `账单 / 资产 / 统计` 三个业务主 Tab 显示；在 `我的`（纯设置导航页）隐藏。
- **防遮挡机制（必须同时满足）**：
  1. **滚动联动收起**：当列表向下滚动浏览内容时，FAB 平滑缩放/淡出隐藏；停止并向上回滚或回到顶部时重新浮现（避免在任何滚动位置压住当前正在阅读的行，彻底解决此前大字号遮挡信用卡行的问题）。
  2. **列表底部安全留白**：所有带 FAB 的 `LazyColumn` 保持 `contentPadding(bottom = 96.dp)`，滑到最底部时末行始终完整可见。

### 4.3 顶栏统一规范（所有页面强制使用 `TopAppBar`）
- **四大一级 Tab 全部使用原生 `TopAppBar`**，由 `TopAppBar` 统一处理状态栏 inset；`QLedgerRoot` 的 `NavHost` 不重复叠加顶部 inset。
- **两类一级顶栏标题范式**：
  - **可切换范围的业务页（账单、资产）**：左侧放置统一样式的 `RoundedCornerShape(12.dp)` + `surfaceContainerHigh` 胶囊下拉选择器（账本名 / 资产范围），右侧放最多 3 个简洁 `IconButton`。
  - **无范围胶囊的一级页（统计、我的）**：左侧使用标准粗体页面标题（`titleLarge` / `SemiBold`），右侧按需放操作图标（如统计页的账本切换/隐藏金额/更多菜单；我的页留白保持清爽）。
- **二级详情页**：统一使用带返回键（`ArrowBack`）的 `TopAppBar` + 右侧动作区，搭配一致的水平入场/出场过渡动效。

---

## 5. 各核心页面收敛方案

### 5.1 账单页（`LedgerScreen`）
- **顶栏**：保留现有原生 `TopAppBar`（账本胶囊选择器 + 搜索 / 日历 / 隐藏金额图标），微调为统一 `12.dp` 胶囊圆角。
- **月度摘要卡**：移除 `Brush.linearGradient`，改为 `20.dp` 圆角纯色 Tonal 主卡（`primaryContainer.copy(alpha = 0.55f)`），保留月份切换器、收支与结余清晰排版及记录笔数。
- **日流水卡片与日历卡**：统一 `16.dp` 圆角、`surfaceContainerLow` 纯色底；列表接入滚动状态驱动 FAB 显隐，底部留白 `96.dp`。

### 5.2 资产页（`AssetsScreen`）与账户详情页（`AccountDetailScreen`）
- **顶栏**：保留原生 `TopAppBar`（资产范围胶囊 + 新增账户 `+`，可选将隐藏金额眼睛图标统一收口到顶栏或保留在主卡标签旁，保持两页一致）。
- **净资产主卡 / 账户余额主卡**：
  - 移除 `Brush.linearGradient`；
  - 净资产主卡改为 `20.dp` 纯色 Tonal 主卡（保留优秀的「左净资产 + 右总资产/负资产」窄屏自适应排布与不截断字号算法）；
  - 账户详情主卡改为 `20.dp` 纯色 Tonal 主卡（用账户图标小圆底保留账户主题色点缀，不再铺大面积彩色渐变）。
- **三项快捷入口卡（报销 / 债务分期 / 理财）**：保留当前清晰的 3 等分信息架构，统一为 `16.dp` 圆角 + `surfaceContainerLow` 纯色卡片，无冗余装饰。
- **账户分组卡**：保留可折叠分组结构，统一 `16.dp` 圆角 + `surfaceContainerLow`，移除源码注释中的 `Yimu-inspired` 历史遗留表述。

### 5.3 统计页（`AnalyticsScreen`）
- **补齐原生 `TopAppBar`**：标题「统计」（或附带当前账本轻副标/切换入口），将右上角更多菜单（切换账本、隐藏金额、预算管理）收入 `TopAppBar.actions`，彻底移除手写 `statusBarsPadding()` 顶条。
- **时间维度切换（月 / 年 / 全部 / 自定义）**：下沉至 `TopAppBar` 下方内容区首行，改用标准 Material 3 `SingleChoiceSegmentedButtonRow`（或统一 `surfaceContainerHigh` 底槽的分段控件），左右对齐 `16.dp` 栅格。
- **图表与预算卡片**：保留已打磨好的 `LeaderLineDonutChart`、`LabeledTrendBarChart`、`BudgetRingChart`、`NetWorthLineChart`，所有承载卡片统一 `16.dp` 圆角、`surfaceContainerLow` 底色，周期步进器简洁居中。

### 5.4 我的页（`SettingsScreen`）
- **补齐原生 `TopAppBar`**：标题「我的」，彻底移除列表顶部硬编码的 `top = 48.dp`。
- **彻底去“个人中心化”**：
  - ❌ 删除圆形「清」字头像 + 线性渐变记账天数大横幅；
  - ❌ 删除 4×2 快捷宫格（消除「账本 / 币种汇率 / 主题外观 / 安全隐私」四项重复入口）。
- **保留轻量化统计概览（可选一行）**：在列表最顶部放一张单行/双行极简 `surfaceContainerLow` 摘要条（无头像、无渐变），仅展示 `已记账 N 天 · 累计 M 笔账单`（空态展示 `本地离线记账 · 数据仅存于本机`）。
- **重构为清爽的 M3 分组列表**（单入口、零重复，统一 `16.dp` 卡片 + `outlineVariant` 分隔线）：
  1. **记账与自动化**：自动记账、周期记账、AI 记账、自动分类
  2. **账本与财务**：账本管理（右侧显示当前账本名）、币种与汇率（右侧显示主币种）
  3. **数据与备份**：云端备份（已开启/未开启）、换机备份、导入账单
  4. **偏好与安全**：主题与外观（当前模式）、安全与隐私（已上锁/未上锁）、关于清账（当前版本号）
- 所有二级子页（[SettingsSubScreens.kt](../../feature/settings/src/main/kotlin/com/qmgrjx/ledger/feature/settings/SettingsSubScreens.kt)）继续复用，保持原生 `TopAppBar` 与分组卡片样式一致。

### 5.5 持仓页（`InvestmentScreen`）与自动化页（`AutomationScreen`）
- 两者已经采用原生 `TopAppBar` 与无渐变 Tonal 卡片（`PortfolioHero` 已非常接近目标风格），改造时仅需将圆角统一对齐 `20.dp`（Hero）与 `16.dp`（常规卡片）常量即可。

---

## 6. 改造落地路线（确认规范后执行）

| 阶段 | 改造范围 | 核心交付 |
| --- | --- | --- |
| **Phase 1：设计 Token 与应用壳层** | `core/ui`、`app` | 在 `core/ui` 沉淀圆角/间距/Hero 容器规范常量；将 `QLedgerBottomBar` 改回标准 4 Tab M3 `NavigationBar`；在 `MainActivity` 恢复右下角 M3 `FAB` 并接入列表滚动显隐联动。 |
| **Phase 2：顶栏统一与全站去渐变** | `feature/ledger`、`feature/assets`、`feature/analytics`、`feature/investment` | 移除全部 4 处 `Brush.linearGradient`，统一为纯色 M3 Tonal Hero 卡；为 `AnalyticsScreen` 补回标准 `TopAppBar` 并将时间范围切换改为 M3 分段控件；统一圆角与 `96.dp` 底部安全区。 |
| **Phase 3：「我的」页去个人中心化** | `feature/settings` | 为 `SettingsScreen` 补回 `TopAppBar`，移除头像渐变卡与 4×2 重复宫格，重组为 4 组清爽无重复的 M3 设置列表。 |
| **Phase 4：四态视觉与回归验收** | 全模块 | 编译、单测通过，并在「浅色 / 深色 / OLED 纯黑 / 动态取色」及 `fontScale = 1.3` 下检查无截断、无遮挡、无溢出。 |
