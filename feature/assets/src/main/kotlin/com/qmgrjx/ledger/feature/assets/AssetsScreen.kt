package com.qmgrjx.ledger.feature.assets

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.AccountType
import com.qmgrjx.ledger.core.model.CreditCardBillSummary
import com.qmgrjx.ledger.core.model.CurrencyCatalog
import com.qmgrjx.ledger.core.model.DebtDirection
import com.qmgrjx.ledger.core.model.DebtRecord
import com.qmgrjx.ledger.core.model.DebtStatus
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.TransactionDetail
import com.qmgrjx.ledger.core.ui.components.IconRegistry
import com.qmgrjx.ledger.core.ui.theme.LocalFinanceColors
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssetsScreen(
    onOpenInvestments: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: AssetsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val financeColors = LocalFinanceColors.current

    var showAccountDialog by remember { mutableStateOf(false) }
    var editingAccount by remember { mutableStateOf<Account?>(null) }
    var calibratingAccount by remember { mutableStateOf<Account?>(null) }
    var repayingBill by remember { mutableStateOf<CreditCardBillSummary?>(null) }
    var settlingReimbursement by remember { mutableStateOf<TransactionDetail?>(null) }
    var showNewDebtDialog by remember { mutableStateOf(false) }
    var repayingDebt by remember { mutableStateOf<DebtRecord?>(null) }
    var showNewInstallmentDialog by remember { mutableStateOf(false) }
    var activeToolTab by remember { mutableStateOf(0) } // 0=报销, 1=借贷, 2=分期

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("资产总览", fontWeight = FontWeight.SemiBold) },
            actions = {
                IconButton(onClick = viewModel::toggleHideAmounts) {
                    Icon(
                        imageVector = if (state.hideAmounts) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = "隐藏金额",
                    )
                }
                IconButton(onClick = {
                    editingAccount = null
                    showAccountDialog = true
                }) {
                    Icon(Icons.Rounded.Add, contentDescription = "新增账户")
                }
            },
        )

        if (state.isolatedLedgers.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = state.selectedIsolatedLedgerId == null,
                    onClick = { viewModel.selectScope(null) },
                    label = { Text("个人总资产（全局）") },
                )
                state.isolatedLedgers.forEach { ledger ->
                    FilterChip(
                        selected = state.selectedIsolatedLedgerId == ledger.id,
                        onClick = { viewModel.selectScope(ledger.id) },
                        label = { Text("${ledger.name}（独立）") },
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "net_worth_card") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                    ),
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Text(
                            text = if (state.selectedIsolatedLedgerId == null) {
                                "个人净资产 (${state.overview.baseCurrency})"
                            } else {
                                "独立账本净资产 (${state.overview.baseCurrency})"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = state.overview.netWorth.format(
                                currencyCode = state.overview.baseCurrency,
                                hideAmount = state.hideAmounts,
                            ),
                            style = MaterialTheme.typography.displaySmall,
                        )
                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Surface(
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.85f),
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text("总资产", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = state.overview.totalAssets.format(state.overview.baseCurrency, hideAmount = state.hideAmounts),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = financeColors.income,
                                    )
                                }
                            }
                            Surface(
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.85f),
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text("总负债", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = state.overview.totalLiabilities.format(state.overview.baseCurrency, hideAmount = state.hideAmounts),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = financeColors.expense,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Investment Portfolio Entry Card (when viewing personal global assets)
            if (state.selectedIsolatedLedgerId == null) {
                item(key = "investment_entry") {
                    val po = state.portfolioOverview
                    val pnlColor = if (po.totalPnL.scaled >= 0L) financeColors.income else financeColors.expense
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenInvestments),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFEF6C00).copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.TrendingUp,
                                    contentDescription = null,
                                    tint = Color(0xFFEF6C00),
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("投资持仓追踪", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = if (po.holdings.isEmpty()) {
                                        "支持 A 股 / ETF / 场外基金 / 加密货币实时行情"
                                    } else {
                                        "${po.holdings.size} 只持仓 · 盈亏 ${po.totalPnL.format(po.baseCurrency, showSign = true, hideAmount = state.hideAmounts)} (${String.format(Locale.US, "%+.2f%%", po.returnRatePercent)})"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (po.holdings.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else pnlColor,
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = po.totalMarketValue.format(po.baseCurrency, hideAmount = state.hideAmounts),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
                        }
                    }
                }
            }

            state.overview.groupedAccounts.forEach { (groupTitle, accounts) ->
                item(key = "group_$groupTitle") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    ) {
                        Column(modifier = Modifier.padding(vertical = 8.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = groupTitle,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = "${accounts.size} 个账户",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.outline,
                                )
                            }
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                            )

                            accounts.forEachIndexed { idx, acc ->
                                AccountItemRow(
                                    account = acc,
                                    baseCurrency = state.overview.baseCurrency,
                                    convertedBalance = state.convertToBase(acc),
                                    creditBill = state.creditCardBills[acc.id],
                                    hideAmounts = state.hideAmounts,
                                    onEdit = {
                                        editingAccount = acc
                                        showAccountDialog = true
                                    },
                                    onCalibrate = { calibratingAccount = acc },
                                    onRepayCard = { bill -> repayingBill = bill },
                                )
                                if (idx < accounts.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(start = 66.dp, end = 16.dp),
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Phase 2 Pro Finance Center: Reimbursements, Debts, Installments
            if (state.selectedIsolatedLedgerId == null) {
                item(key = "pro_finance_center") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("往来与分期中心", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                when (activeToolTab) {
                                    1 -> TextButton(onClick = { showNewDebtDialog = true }) { Text("+ 记借贷") }
                                    2 -> TextButton(onClick = { showNewInstallmentDialog = true }) { Text("+ 新分期") }
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = activeToolTab == 0,
                                    onClick = { activeToolTab = 0 },
                                    label = { Text("待报销 (${state.pendingReimbursements.size})") },
                                )
                                FilterChip(
                                    selected = activeToolTab == 1,
                                    onClick = { activeToolTab = 1 },
                                    label = { Text("借贷 (${state.debts.count { it.status == DebtStatus.OPEN }})") },
                                )
                                FilterChip(
                                    selected = activeToolTab == 2,
                                    onClick = { activeToolTab = 2 },
                                    label = { Text("分期 (${state.installmentPlans.count { !it.isCompleted }})") },
                                )
                            }

                            when (activeToolTab) {
                                0 -> {
                                    if (state.pendingReimbursements.isEmpty()) {
                                        Text(
                                            text = "暂无待报销垫付单据（在记支出时开启「标记报销」即可归集）",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    } else {
                                        state.pendingReimbursements.forEach { detail ->
                                            val tx = detail.transaction
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = detail.category?.name ?: "垫付报销",
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = FontWeight.Medium,
                                                    )
                                                    Text(
                                                        text = listOfNotNull(detail.account?.name, tx.note.ifBlank { null }).joinToString(" · "),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                                Text(
                                                    text = tx.accountAmount.format(tx.originalCurrency, hideAmount = state.hideAmounts),
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                )
                                                Spacer(Modifier.width(8.dp))
                                                FilledTonalButton(
                                                    onClick = { settlingReimbursement = detail },
                                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                ) { Text("到账") }
                                            }
                                        }
                                    }
                                }

                                1 -> {
                                    if (state.debts.isEmpty()) {
                                        Text(
                                            text = "暂无借贷往来记录，点击右上角「+ 记借贷」追踪借出/借入与分次还款",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    } else {
                                        state.debts.forEach { debt ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = "${debt.counterparty} · ${debt.direction.displayNameZh}",
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = FontWeight.Medium,
                                                    )
                                                    Text(
                                                        text = "本金 ${debt.principal.format(debt.currencyCode, hideAmount = state.hideAmounts)} · 已还 ${debt.repaidAmount.format(debt.currencyCode, hideAmount = state.hideAmounts)}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                                if (debt.status == DebtStatus.OPEN) {
                                                    FilledTonalButton(
                                                        onClick = { repayingDebt = debt },
                                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                    ) { Text(if (debt.direction == DebtDirection.LENT_OUT) "收款" else "还款") }
                                                } else {
                                                    Text("已结清", style = MaterialTheme.typography.labelMedium, color = financeColors.income)
                                                }
                                            }
                                        }
                                    }
                                }

                                2 -> {
                                    if (state.installmentPlans.isEmpty()) {
                                        Text(
                                            text = "暂无分期计划，点击右上角「+ 新分期」管理信用卡分期与每期手续费",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    } else {
                                        state.installmentPlans.forEach { plan ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = "${plan.title} (${plan.completedPeriods}/${plan.totalPeriods}期)",
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = FontWeight.Medium,
                                                    )
                                                    Text(
                                                        text = "每期本息 ${plan.perPeriodTotal.format(plan.currencyCode, hideAmount = state.hideAmounts)} · 剩余本金 ${plan.remainingPrincipal.format(plan.currencyCode, hideAmount = state.hideAmounts)}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                                if (!plan.isCompleted) {
                                                    FilledTonalButton(
                                                        onClick = { viewModel.postNextInstallment(plan.id) },
                                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                    ) { Text("入账下期") }
                                                } else {
                                                    Text("已完成", style = MaterialTheme.typography.labelMedium, color = financeColors.income)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAccountDialog) {
        AccountEditorDialog(
            initial = editingAccount,
            defaultScopeLedgerId = state.selectedIsolatedLedgerId,
            onDismiss = { showAccountDialog = false },
            onArchive = editingAccount?.let { acc ->
                {
                    viewModel.archiveAccount(acc.id)
                    showAccountDialog = false
                }
            },
            onSave = { name, type, currency, balance, limit, billDay, repayDay, includeNetWorth ->
                viewModel.saveAccount(
                    id = editingAccount?.id ?: 0L,
                    name = name,
                    type = type,
                    currencyCode = currency,
                    initialBalance = balance,
                    creditLimit = limit,
                    billingDay = billDay,
                    repaymentDay = repayDay,
                    scopeLedgerId = editingAccount?.scopeLedgerId ?: state.selectedIsolatedLedgerId,
                    includeInNetWorth = includeNetWorth,
                )
                showAccountDialog = false
            },
        )
    }

    calibratingAccount?.let { acc ->
        CalibrateBalanceDialog(
            account = acc,
            onDismiss = { calibratingAccount = null },
            onConfirm = { target ->
                viewModel.calibrateBalance(acc.id, target)
                calibratingAccount = null
            },
        )
    }

    repayingBill?.let { bill ->
        var amountInput by remember(bill) {
            val suggested = if (bill.billedDueAmount.isPositive) bill.billedDueAmount else bill.totalDebt
            mutableStateOf(suggested.formatPlain(2))
        }
        var fromAccId by remember(bill) { mutableStateOf(state.cashAccounts.firstOrNull()?.id) }
        AlertDialog(
            onDismissRequest = { repayingBill = null },
            title = { Text("信用卡还款 · ${bill.account.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "本期已出账单 ${bill.billedDueAmount.format(bill.account.currencyCode)} · 未出 ${bill.unbilledAmount.format(bill.account.currencyCode)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = amountInput,
                        onValueChange = { amountInput = it },
                        label = { Text("还款金额") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text("扣款账户", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        state.cashAccounts.forEach { acc ->
                            FilterChip(
                                selected = fromAccId == acc.id,
                                onClick = { fromAccId = acc.id },
                                label = { Text(acc.name) },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val amt = Money.parse(amountInput)
                    val from = fromAccId
                    if (amt != null && amt.isPositive && from != null) {
                        viewModel.repayCreditCard(from, bill.account.id, amt)
                        repayingBill = null
                    }
                }) { Text("确认还款") }
            },
            dismissButton = { TextButton(onClick = { repayingBill = null }) { Text("取消") } },
        )
    }

    settlingReimbursement?.let { detail ->
        var amountInput by remember(detail) { mutableStateOf(detail.transaction.accountAmount.formatPlain(2)) }
        var receiveAccId by remember(detail) { mutableStateOf(state.cashAccounts.firstOrNull()?.id) }
        AlertDialog(
            onDismissRequest = { settlingReimbursement = null },
            title = { Text("确认报销到账") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = amountInput,
                        onValueChange = { amountInput = it },
                        label = { Text("实际到账金额") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        state.cashAccounts.forEach { acc ->
                            FilterChip(
                                selected = receiveAccId == acc.id,
                                onClick = { receiveAccId = acc.id },
                                label = { Text(acc.name) },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val amt = Money.parse(amountInput)
                    val accId = receiveAccId
                    if (amt != null && amt.isPositive && accId != null) {
                        viewModel.settleReimbursement(detail.transaction.id, accId, amt)
                        settlingReimbursement = null
                    }
                }) { Text("确认到账") }
            },
            dismissButton = { TextButton(onClick = { settlingReimbursement = null }) { Text("取消") } },
        )
    }

    if (showNewDebtDialog) {
        var direction by remember { mutableStateOf(DebtDirection.LENT_OUT) }
        var counterparty by remember { mutableStateOf("") }
        var principalStr by remember { mutableStateOf("") }
        var note by remember { mutableStateOf("") }
        var accountId by remember { mutableStateOf(state.cashAccounts.firstOrNull()?.id) }

        AlertDialog(
            onDismissRequest = { showNewDebtDialog = false },
            title = { Text("记录借贷往来") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DebtDirection.entries.forEach { d ->
                            FilterChip(selected = direction == d, onClick = { direction = d }, label = { Text(d.displayNameZh) })
                        }
                    }
                    OutlinedTextField(
                        value = counterparty,
                        onValueChange = { counterparty = it },
                        label = { Text("对方姓名 / 机构") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = principalStr,
                        onValueChange = { principalStr = it },
                        label = { Text("借贷本金") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        state.cashAccounts.forEach { acc ->
                            FilterChip(selected = accountId == acc.id, onClick = { accountId = acc.id }, label = { Text(acc.name) })
                        }
                    }
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text("备注（可选）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val amt = Money.parse(principalStr)
                    val accId = accountId
                    if (counterparty.isNotBlank() && amt != null && amt.isPositive && accId != null) {
                        viewModel.createDebt(direction, counterparty, accId, amt, note)
                        showNewDebtDialog = false
                    }
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { showNewDebtDialog = false }) { Text("取消") } },
        )
    }

    repayingDebt?.let { debt ->
        var amountInput by remember(debt) { mutableStateOf(debt.remainingAmount.formatPlain(2)) }
        var accId by remember(debt) { mutableStateOf(state.cashAccounts.firstOrNull()?.id) }
        AlertDialog(
            onDismissRequest = { repayingDebt = null },
            title = { Text("${if (debt.direction == DebtDirection.LENT_OUT) "收回借款" else "归还借款"} · ${debt.counterparty}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = amountInput,
                        onValueChange = { amountInput = it },
                        label = { Text("本次金额（剩余 ${debt.remainingAmount.format(debt.currencyCode)}）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        state.cashAccounts.forEach { acc ->
                            FilterChip(selected = accId == acc.id, onClick = { accId = acc.id }, label = { Text(acc.name) })
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val amt = Money.parse(amountInput)
                    val targetAcc = accId
                    if (amt != null && amt.isPositive && targetAcc != null) {
                        viewModel.recordDebtRepayment(debt.id, amt, targetAcc)
                        repayingDebt = null
                    }
                }) { Text("确认") }
            },
            dismissButton = { TextButton(onClick = { repayingDebt = null }) { Text("取消") } },
        )
    }

    if (showNewInstallmentDialog) {
        var title by remember { mutableStateOf("") }
        var totalStr by remember { mutableStateOf("") }
        var feeStr by remember { mutableStateOf("0") }
        var periodsStr by remember { mutableStateOf("12") }
        var cardId by remember { mutableStateOf((state.creditAccounts + state.cashAccounts).firstOrNull()?.id) }

        AlertDialog(
            onDismissRequest = { showNewInstallmentDialog = false },
            title = { Text("新建分期计划") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("分期项目（如：MacBook Pro 12期）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = totalStr,
                            onValueChange = { totalStr = it },
                            label = { Text("总本金") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = periodsStr,
                            onValueChange = { periodsStr = it },
                            label = { Text("总期数") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    OutlinedTextField(
                        value = feeStr,
                        onValueChange = { feeStr = it },
                        label = { Text("每期手续费（免息填 0）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        (state.creditAccounts + state.cashAccounts).forEach { acc ->
                            FilterChip(selected = cardId == acc.id, onClick = { cardId = acc.id }, label = { Text(acc.name) })
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val principal = Money.parse(totalStr)
                    val periods = periodsStr.toIntOrNull() ?: 12
                    val acc = cardId
                    if (title.isNotBlank() && principal != null && principal.isPositive && acc != null) {
                        viewModel.createInstallmentPlan(title, acc, principal, Money.parseOrZero(feeStr), periods)
                        showNewInstallmentDialog = false
                    }
                }) { Text("创建") }
            },
            dismissButton = { TextButton(onClick = { showNewInstallmentDialog = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun AccountItemRow(
    account: Account,
    baseCurrency: String,
    convertedBalance: Money,
    creditBill: CreditCardBillSummary?,
    hideAmounts: Boolean,
    onEdit: () -> Unit,
    onCalibrate: () -> Unit,
    onRepayCard: (CreditCardBillSummary) -> Unit,
) {
    val accent = Color(account.colorArgb)
    val financeColors = LocalFinanceColors.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEdit)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = IconRegistry.resolve(account.icon),
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = account.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                )
                val subtitle = buildString {
                    append(account.type.displayNameZh)
                    append(" · ")
                    append(account.currencyCode)
                    if (account.type == AccountType.CREDIT_CARD && account.billingDay != null && account.repaymentDay != null) {
                        append(" · 账单${account.billingDay}日/还款${account.repaymentDay}日")
                    }
                    if (!account.includeInNetWorth) {
                        append(" · 不计净资产")
                    }
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = account.balance.format(account.currencyCode, hideAmount = hideAmounts),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (account.balance.isNegative) financeColors.expense else MaterialTheme.colorScheme.onSurface,
                )
                if (!account.currencyCode.equals(baseCurrency, ignoreCase = true)) {
                    Text(
                        text = "≈ ${convertedBalance.format(baseCurrency, hideAmount = hideAmounts)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            IconButton(onClick = onCalibrate, modifier = Modifier.size(34.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = "余额校准",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        if (account.type == AccountType.CREDIT_CARD && account.creditLimit.isPositive) {
            val used = if (account.balance.isNegative) account.balance.abs() else Money.ZERO
            val ratio = (used.scaled.toFloat() / account.creditLimit.scaled.toFloat()).coerceIn(0f, 1f)
            val available = (account.creditLimit - used).let { if (it.isNegative) Money.ZERO else it }
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { ratio },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = if (ratio > 0.8f) financeColors.expense else MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    if (creditBill != null) {
                        val dueLabel = when {
                            creditBill.daysUntilDue > 0 -> "距还款日 ${creditBill.daysUntilDue} 天"
                            creditBill.daysUntilDue == 0L -> "今日到期"
                            else -> "已过本期还款日"
                        }
                        Text(
                            text = "已出 ${creditBill.billedDueAmount.format(account.currencyCode, hideAmount = hideAmounts)} · 未出 ${creditBill.unbilledAmount.format(account.currencyCode, hideAmount = hideAmounts)} · $dueLabel",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = "可用额度 ${available.format(account.currencyCode, hideAmount = hideAmounts)} / ${account.creditLimit.format(account.currencyCode, hideAmount = hideAmounts)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
                if (creditBill != null) {
                    TextButton(onClick = { onRepayCard(creditBill) }) {
                        Text("还款")
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountEditorDialog(
    initial: Account?,
    defaultScopeLedgerId: Long?,
    onDismiss: () -> Unit,
    onArchive: (() -> Unit)?,
    onSave: (String, AccountType, String, Money, Money, Int?, Int?, Boolean) -> Unit,
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var type by remember { mutableStateOf(initial?.type ?: AccountType.BANK) }
    var currency by remember { mutableStateOf(initial?.currencyCode ?: "CNY") }
    var balanceStr by remember { mutableStateOf(initial?.balance?.formatPlain(2) ?: "0") }
    var limitStr by remember { mutableStateOf(initial?.creditLimit?.takeIf { it.isPositive }?.formatPlain(0) ?: "") }
    var billDayStr by remember { mutableStateOf(initial?.billingDay?.toString() ?: "5") }
    var repayDayStr by remember { mutableStateOf(initial?.repaymentDay?.toString() ?: "23") }
    var includeNetWorth by remember { mutableStateOf(initial?.includeInNetWorth ?: (defaultScopeLedgerId == null)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "新增账户" else "编辑账户") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("账户名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("账户类型", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AccountType.entries.forEach { t ->
                        FilterChip(
                            selected = type == t,
                            onClick = { type = t },
                            label = { Text(t.displayNameZh) },
                        )
                    }
                }
                Text("币种", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CurrencyCatalog.supported.take(8).forEach { cur ->
                        FilterChip(
                            selected = currency == cur.code,
                            onClick = { currency = cur.code },
                            label = { Text("${cur.code} ${cur.symbol}") },
                        )
                    }
                }
                OutlinedTextField(
                    value = balanceStr,
                    onValueChange = { balanceStr = it },
                    label = { Text(if (type == AccountType.CREDIT_CARD) "当前余额（欠款填负数，如 -500）" else "当前余额") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (type == AccountType.CREDIT_CARD) {
                    OutlinedTextField(
                        value = limitStr,
                        onValueChange = { limitStr = it },
                        label = { Text("授信额度") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = billDayStr,
                            onValueChange = { billDayStr = it },
                            label = { Text("账单日") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = repayDayStr,
                            onValueChange = { repayDayStr = it },
                            label = { Text("还款日") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("计入个人总净资产")
                    Switch(checked = includeNetWorth, onCheckedChange = { includeNetWorth = it })
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = {
                    onSave(
                        name,
                        type,
                        currency,
                        Money.parseOrZero(balanceStr),
                        Money.parseOrZero(limitStr),
                        if (type == AccountType.CREDIT_CARD) billDayStr.toIntOrNull()?.coerceIn(1, 28) else null,
                        if (type == AccountType.CREDIT_CARD) repayDayStr.toIntOrNull()?.coerceIn(1, 28) else null,
                        includeNetWorth,
                    )
                },
            ) { Text("保存") }
        },
        dismissButton = {
            Row {
                if (onArchive != null) {
                    TextButton(onClick = onArchive) {
                        Text("归档", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text("取消") }
            }
        },
    )
}

@Composable
private fun CalibrateBalanceDialog(
    account: Account,
    onDismiss: () -> Unit,
    onConfirm: (Money) -> Unit,
) {
    var input by remember { mutableStateOf(account.balance.formatPlain(2)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("余额校准 · ${account.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "系统将自动生成一笔「余额校准」差额流水，保证历史账务可追溯。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    label = { Text("实际余额 (${account.currencyCode})") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                Money.parse(input)?.let(onConfirm)
            }) { Text("确认校准") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}
