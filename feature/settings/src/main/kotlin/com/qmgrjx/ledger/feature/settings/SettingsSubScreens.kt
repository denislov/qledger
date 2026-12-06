package com.qmgrjx.ledger.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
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

/**
 * Dedicated Level-2 Settings sub-pages (zero horizontal scrolling; all chip groups wrap via FlowRow).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsSubPageScreen(
    page: SettingsSubPage,
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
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

    val title = when (page) {
        SettingsSubPage.LEDGERS -> "账本管理"
        SettingsSubPage.RECURRING -> "周期记账"
        SettingsSubPage.CURRENCY_FX -> "主币种与实时汇率"
        SettingsSubPage.APPEARANCE -> "主题外观"
        SettingsSubPage.SECURITY -> "隐私与应用锁"
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                    }
                },
                title = { Text(title, fontWeight = FontWeight.SemiBold) },
                actions = {
                    when (page) {
                        SettingsSubPage.LEDGERS -> IconButton(onClick = { showNewLedgerDialog = true }) {
                            Icon(Icons.Rounded.Add, contentDescription = "新建账本")
                        }
                        SettingsSubPage.RECURRING -> IconButton(onClick = { showNewRecurringDialog = true }) {
                            Icon(Icons.Rounded.Add, contentDescription = "新建周期账单")
                        }
                        SettingsSubPage.CURRENCY_FX -> IconButton(
                            onClick = viewModel::refreshFxRatesOnline,
                            enabled = !state.isRefreshingFx,
                        ) {
                            if (state.isRefreshingFx) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Rounded.Refresh, contentDescription = "联网刷新汇率")
                            }
                        }
                        else -> Unit
                    }
                },
            )
        },
    ) { innerPadding ->
        when (page) {
            SettingsSubPage.LEDGERS -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(innerPadding),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    itemsIndexed(state.ledgers, key = { _, l -> l.id }) { _, ledger ->
                        val active = ledger.id == state.preferences.activeLedgerId
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.selectActiveLedger(ledger.id) },
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (active) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLow
                                },
                            ),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(ledger.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        text = "主币种 ${ledger.defaultCurrency} · ${if (ledger.isIsolatedAssets) "独立核算资产（不计个人净资产）" else "共享个人全局账户"}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (active) {
                                    Icon(Icons.Rounded.Check, contentDescription = "当前账本", tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            }

            SettingsSubPage.RECURRING -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(innerPadding),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (state.recurringRules.isEmpty()) {
                        item {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(18.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            ) {
                                Text(
                                    text = "暂无周期账单。点击右上角 + 可为房租、房贷、工资或会员订阅设置自动周期入账。",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(18.dp),
                                )
                            }
                        }
                    } else {
                        itemsIndexed(state.recurringRules, key = { _, r -> r.id }) { _, rule ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("${rule.name} · ${rule.amount.format(rule.currencyCode)}", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                        Text(
                                            text = "${rule.frequency.displayNameZh} · 下次执行 ${LocalDate.ofEpochDay(rule.nextRunEpochDay)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    IconButton(onClick = { viewModel.runRecurringRuleNow(rule.id) }) {
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = "立即执行")
                                    }
                                    Switch(checked = rule.isEnabled, onCheckedChange = { viewModel.toggleRecurringRule(rule.id, it) })
                                    IconButton(onClick = { viewModel.deleteRecurringRule(rule.id) }) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除", tint = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            SettingsSubPage.CURRENCY_FX -> {
                val nonSelfRates = state.fxRates.filter { it.baseCurrency != it.quoteCurrency }
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(innerPadding),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item(key = "base_currency") {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("资产总览主币种", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    CurrencyCatalog.supported.take(8).forEach { cur ->
                                        FilterChip(
                                            selected = state.preferences.baseCurrency == cur.code,
                                            onClick = { viewModel.setBaseCurrency(cur.code) },
                                            label = { Text("${cur.code} ${cur.nameZh}") },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    item(key = "fx_table") {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        ) {
                            Column(modifier = Modifier.padding(vertical = 8.dp)) {
                                Text(
                                    text = "本地汇率表（右上角联网刷新，点击任意行手动校准）",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                )
                                nonSelfRates.forEachIndexed { idx, fx ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { editingFxRate = fx }
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "1 ${fx.baseCurrency} (${CurrencyCatalog.find(fx.baseCurrency).nameZh}) → ${fx.quoteCurrency}",
                                            style = MaterialTheme.typography.bodyMedium,
                                        )
                                        Text(
                                            text = fx.rateDecimal,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                    if (idx < nonSelfRates.lastIndex) {
                                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            SettingsSubPage.APPEARANCE -> {
                val prefs = state.preferences
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(innerPadding),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Material You 动态取色", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                        Text("跟随系统壁纸自动生成配色", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Switch(checked = prefs.dynamicColor, onCheckedChange = viewModel::setDynamicColor)
                                }
                                HorizontalDivider()
                                Text("深浅色模式", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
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
                                    HorizontalDivider()
                                    Text("内置质感色板", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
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
                }
            }

            SettingsSubPage.SECURITY -> {
                val prefs = state.preferences
                val security = state.securitySettings
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(innerPadding),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("默认隐藏敏感金额", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                        Text("首页与资产页默认以 **** 显示金额", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Switch(checked = prefs.hideAmounts, onCheckedChange = viewModel::setHideAmounts)
                                }
                                HorizontalDivider()
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("应用锁保护", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                        Text(
                                            text = if (security.hasPin) "已设置备用 PIN 码" else "开启后启动应用需验证生物识别或 PIN 码",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Switch(checked = security.appLockEnabled, onCheckedChange = viewModel::setAppLockEnabled)
                                }
                                if (security.appLockEnabled) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text("允许指纹 / 面容解锁", style = MaterialTheme.typography.bodyMedium)
                                        Switch(checked = security.biometricEnabled, onCheckedChange = viewModel::setBiometricEnabled)
                                    }
                                }
                                TextButton(onClick = { showSetPinDialog = true }) {
                                    Text(if (security.hasPin) "修改备用 PIN 码" else "设置备用 PIN 码")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNewLedgerDialog) {
        var name by remember { mutableStateOf("") }
        var currency by remember { mutableStateOf(state.preferences.baseCurrency) }
        var isIsolated by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showNewLedgerDialog = false },
            title = { Text("新建账本") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("账本名称（如：装修 / 欧洲游）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        CurrencyCatalog.supported.take(6).forEach { cur ->
                            FilterChip(selected = currency == cur.code, onClick = { currency = cur.code }, label = { Text(cur.code) })
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("独立核算资产", style = MaterialTheme.typography.bodyMedium)
                            Text("开启后不计入个人总净资产", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
            dismissButton = { TextButton(onClick = { showNewLedgerDialog = false }) { Text("取消") } },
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
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("名称（如：房租 / 工资）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = type == TransactionType.EXPENSE, onClick = { type = TransactionType.EXPENSE }, label = { Text("支出") })
                        FilterChip(selected = type == TransactionType.INCOME, onClick = { type = TransactionType.INCOME }, label = { Text("收入") })
                    }
                    OutlinedTextField(value = amountStr, onValueChange = { amountStr = it }, label = { Text("每期金额") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        RecurrenceFrequency.entries.forEach { freq ->
                            FilterChip(selected = frequency == freq, onClick = { frequency = freq }, label = { Text(freq.displayNameZh) })
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
            dismissButton = { TextButton(onClick = { showNewRecurringDialog = false }) { Text("取消") } },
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
            dismissButton = { TextButton(onClick = { editingFxRate = null }) { Text("取消") } },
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
