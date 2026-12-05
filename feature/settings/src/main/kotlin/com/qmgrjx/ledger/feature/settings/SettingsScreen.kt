package com.qmgrjx.ledger.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.qmgrjx.ledger.core.model.CurrencyCatalog
import com.qmgrjx.ledger.core.model.FlowType
import com.qmgrjx.ledger.core.model.FxRate
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.RecurrenceFrequency
import com.qmgrjx.ledger.core.model.ThemeMode
import com.qmgrjx.ledger.core.model.ThemePalette
import com.qmgrjx.ledger.core.model.TransactionType
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onOpenAutomation: (Int) -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs = state.preferences
    val security = state.securitySettings
    val snackbarHostState = remember { SnackbarHostState() }

    var showNewLedgerDialog by remember { mutableStateOf(false) }
    var showNewRecurringDialog by remember { mutableStateOf(false) }
    var showSetPinDialog by remember { mutableStateOf(false) }
    var editingFxRate by remember { mutableStateOf<FxRate?>(null) }

    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessage()
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("我的与设置", fontWeight = FontWeight.SemiBold) },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 0. Automation, AI BYOK & WebDAV E2EE Sync Hub
            item(key = "automation_hub") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenAutomation(0) },
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                    ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("自动化、AI 与加密云同步中心", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "AI 语音/小票 OCR · 微信/支付宝 CSV/XLSX 导入导出 · 无障碍规则 · WebDAV AES-256 备份",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
                    }
                }
            }

            // 1. Ledgers
            item(key = "ledgers") {
                SectionCard(
                    title = "多账本管理",
                    trailing = {
                        IconButton(onClick = { showNewLedgerDialog = true }) {
                            Icon(Icons.Rounded.Add, contentDescription = "新增账本")
                        }
                    },
                ) {
                    state.ledgers.forEachIndexed { idx, ledger ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.selectActiveLedger(ledger.id) }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column {
                                Text(ledger.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                Text(
                                    text = buildString {
                                        append("主币种 ${ledger.defaultCurrency} · ")
                                        append(if (ledger.isIsolatedAssets) "独立核算资产（不计入个人净资产）" else "共享个人全局账户")
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (ledger.id == prefs.activeLedgerId) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "当前账本",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                        if (idx < state.ledgers.lastIndex) {
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        }
                    }
                }
            }

            // 2. Recurring Rules
            item(key = "recurring_rules") {
                SectionCard(
                    title = "周期账单自动入账",
                    trailing = {
                        IconButton(onClick = { showNewRecurringDialog = true }) {
                            Icon(Icons.Rounded.Add, contentDescription = "新增周期账单")
                        }
                    },
                ) {
                    if (state.recurringRules.isEmpty()) {
                        Text(
                            text = "可为房租、房贷、工资、软件订阅设置周期规则，由后台 WorkManager 自动入账。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    } else {
                        state.recurringRules.forEachIndexed { idx, rule ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${rule.name} · ${rule.amount.format(rule.currencyCode)}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    Text(
                                        text = "${rule.frequency.displayNameZh} · 下次 ${LocalDate.ofEpochDay(rule.nextRunEpochDay)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(onClick = { viewModel.runRecurringRuleNow(rule.id) }) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = "立即执行")
                                }
                                Switch(
                                    checked = rule.isEnabled,
                                    onCheckedChange = { viewModel.toggleRecurringRule(rule.id, it) },
                                )
                                IconButton(onClick = { viewModel.deleteRecurringRule(rule.id) }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                            if (idx < state.recurringRules.lastIndex) {
                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            }
                        }
                    }
                }
            }

            // 3. Appearance & Theme
            item(key = "appearance") {
                SectionCard(title = "外观与主题（Material 3）") {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Material You 动态取色", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    text = "Android 12+ 跟随壁纸自动生成配色",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = prefs.dynamicColor,
                                onCheckedChange = viewModel::setDynamicColor,
                            )
                        }

                        Text("深浅色模式", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ThemeMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = prefs.themeMode == mode,
                                    onClick = { viewModel.setThemeMode(mode) },
                                    label = { Text(mode.displayNameZh) },
                                )
                            }
                        }

                        if (!prefs.dynamicColor) {
                            Text("内置质感色板", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                ThemePalette.entries.forEach { palette ->
                                    FilterChip(
                                        selected = prefs.themePalette == palette,
                                        onClick = { viewModel.setThemePalette(palette) },
                                        label = { Text(palette.displayNameZh) },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 4. Currency & FX Rates with Live Online Refresh
            item(key = "currency_fx") {
                SectionCard(
                    title = "主币种与实时汇率",
                    trailing = {
                        IconButton(
                            onClick = viewModel::refreshFxRatesOnline,
                            enabled = !state.isRefreshingFx,
                        ) {
                            if (state.isRefreshingFx) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Rounded.Refresh, contentDescription = "联网更新汇率")
                            }
                        }
                    },
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("资产总览主币种", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CurrencyCatalog.supported.take(6).forEach { cur ->
                                FilterChip(
                                    selected = prefs.baseCurrency == cur.code,
                                    onClick = { viewModel.setBaseCurrency(cur.code) },
                                    label = { Text("${cur.code} ${cur.nameZh}") },
                                )
                            }
                        }

                        HorizontalDivider()
                        Text(
                            text = "本地汇率表（右上角联网拉取，点击可手动覆盖）",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        state.fxRates.filter { it.baseCurrency != it.quoteCurrency }.forEach { fx ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { editingFxRate = fx }
                                    .padding(vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("1 ${fx.baseCurrency} → ${fx.quoteCurrency}", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = fx.rateDecimal,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }

            // 5. Privacy, App Lock & Roadmap
            item(key = "privacy_roadmap") {
                SectionCard(title = "隐私安全与演进进度") {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("默认隐藏敏感金额", style = MaterialTheme.typography.bodyLarge)
                            Switch(checked = prefs.hideAmounts, onCheckedChange = viewModel::setHideAmounts)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("生物识别 / PIN 应用锁", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    text = if (security.hasPin) "已配置备用 PIN 码" else "可点击右侧设置 PIN 码或直接使用系统指纹/面容",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(checked = security.appLockEnabled, onCheckedChange = viewModel::setAppLockEnabled)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(onClick = { showSetPinDialog = true }) {
                                Text(if (security.hasPin) "修改备用 PIN 码" else "设置备用 PIN 码")
                            }
                            if (security.appLockEnabled) {
                                FilterChip(
                                    selected = security.biometricEnabled,
                                    onClick = { viewModel.setBiometricEnabled(!security.biometricEnabled) },
                                    label = { Text("允许生物识别") },
                                )
                            }
                        }
                        HorizontalDivider()
                        listOf(
                            "✓ Phase 1 · 核心多账本/多账户/计算器极速记账/收支日历与统计",
                            "✓ Phase 2 · 信用卡账单周期、报销/退款/借贷/分期、分级预算、周期账单、投资实时行情与净资产曲线",
                            "✓ Phase 3 · 无障碍自动记账、微信/支付宝 CSV/XLSX 导入导出、AI BYOK、WebDAV AES-256 加密同步、应用锁与 Glance 小组件",
                            "✓ Phase 4 · Shizuku / Root 高权限通知采集、Room FTS4 跨月极速全文检索与开源工程文档",
                        ).forEach { line ->
                            Text(
                                text = line,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showNewLedgerDialog) {
        var name by remember { mutableStateOf("") }
        var currency by remember { mutableStateOf(prefs.baseCurrency) }
        var isIsolated by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showNewLedgerDialog = false },
            title = { Text("新建账本") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("账本名称（如：装修账本 / 欧洲游）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        CurrencyCatalog.supported.take(6).forEach { cur ->
                            FilterChip(
                                selected = currency == cur.code,
                                onClick = { currency = cur.code },
                                label = { Text(cur.code) },
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("独立核算资产", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "开启后使用独立账户池，不计入个人总净资产",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = isIsolated, onCheckedChange = { isIsolated = it })
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank(),
                    onClick = {
                        viewModel.createLedger(name, currency, isIsolated)
                        showNewLedgerDialog = false
                    },
                ) { Text("创建") }
            },
            dismissButton = {
                TextButton(onClick = { showNewLedgerDialog = false }) { Text("取消") }
            },
        )
    }

    if (showNewRecurringDialog) {
        var name by remember { mutableStateOf("") }
        var type by remember { mutableStateOf(TransactionType.EXPENSE) }
        var amountStr by remember { mutableStateOf("") }
        var frequency by remember { mutableStateOf(RecurrenceFrequency.MONTHLY) }
        var accountId by remember { mutableStateOf(state.accounts.firstOrNull { it.scopeLedgerId == null }?.id) }
        val matchingCats = state.categories.filter {
            it.parentId == null && it.flowType == if (type == TransactionType.INCOME) FlowType.INCOME else FlowType.EXPENSE
        }
        var categoryId by remember(type) { mutableStateOf(matchingCats.firstOrNull()?.id) }

        AlertDialog(
            onDismissRequest = { showNewRecurringDialog = false },
            title = { Text("新建周期账单") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("名称（如：房租 / iCloud 订阅 / 工资）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = type == TransactionType.EXPENSE, onClick = { type = TransactionType.EXPENSE }, label = { Text("支出") })
                        FilterChip(selected = type == TransactionType.INCOME, onClick = { type = TransactionType.INCOME }, label = { Text("收入") })
                    }
                    OutlinedTextField(
                        value = amountStr,
                        onValueChange = { amountStr = it },
                        label = { Text("每期金额") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        RecurrenceFrequency.entries.forEach { freq ->
                            FilterChip(selected = frequency == freq, onClick = { frequency = freq }, label = { Text(freq.displayNameZh) })
                        }
                    }
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        state.accounts.filter { it.scopeLedgerId == null }.forEach { acc ->
                            FilterChip(selected = accountId == acc.id, onClick = { accountId = acc.id }, label = { Text(acc.name) })
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val amt = Money.parse(amountStr)
                    val acc = accountId
                    if (name.isNotBlank() && amt != null && amt.isPositive && acc != null) {
                        viewModel.createRecurringRule(name, type, acc, categoryId, amt, frequency)
                        showNewRecurringDialog = false
                    }
                }) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { showNewRecurringDialog = false }) { Text("取消") }
            },
        )
    }

    editingFxRate?.let { fx ->
        var rateInput by remember(fx) { mutableStateOf(fx.rateDecimal) }
        AlertDialog(
            onDismissRequest = { editingFxRate = null },
            title = { Text("修改汇率 · 1 ${fx.baseCurrency} → ${fx.quoteCurrency}") },
            text = {
                OutlinedTextField(
                    value = rateInput,
                    onValueChange = { rateInput = it },
                    label = { Text("汇率数值") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.updateFxRate(fx.baseCurrency, fx.quoteCurrency, rateInput)
                    editingFxRate = null
                }) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { editingFxRate = null }) { Text("取消") }
            },
        )
    }

    if (showSetPinDialog) {
        var pinInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSetPinDialog = false },
            title = { Text("设置应用锁 PIN 码") },
            text = {
                OutlinedTextField(
                    value = pinInput,
                    onValueChange = { pinInput = it.filter(Char::isDigit).take(8) },
                    label = { Text("输入 4~8 位数字 PIN 码") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = pinInput.length >= 4,
                    onClick = {
                        viewModel.setPin(pinInput)
                        showSetPinDialog = false
                    },
                ) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { showSetPinDialog = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun SectionCard(
    title: String,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
                trailing?.invoke()
            }
            content()
        }
    }
}
