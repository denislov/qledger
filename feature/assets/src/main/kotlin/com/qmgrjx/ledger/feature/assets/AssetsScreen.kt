package com.qmgrjx.ledger.feature.assets

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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

/**
 * Yimu-inspired high-clarity Assets screen:
 * - Compact Net Worth hero banner (Net Worth on left, Assets/Liabilities stacked on right)
 * - 3 equal-width shortcut cards (报销 / 债务分期 / 理财) with live metrics
 * - Clean collapsible account group cards with zero horizontal scrolling
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AssetsScreen(
    onOpenInvestments: () -> Unit = {},
    onOpenAccount: (Long) -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: AssetsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val financeColors = LocalFinanceColors.current

    var showScopeMenu by remember { mutableStateOf(false) }
    var showAccountDialog by remember { mutableStateOf(false) }
    var editingAccount by remember { mutableStateOf<Account?>(null) }
    var actionSheetAccount by remember { mutableStateOf<Account?>(null) }
    var calibratingAccount by remember { mutableStateOf<Account?>(null) }
    var repayingBill by remember { mutableStateOf<CreditCardBillSummary?>(null) }

    var showReimburseSheet by remember { mutableStateOf(false) }
    var showDebtInstallmentSheet by remember { mutableStateOf(false) }
    var settlingReimbursement by remember { mutableStateOf<TransactionDetail?>(null) }
    var showNewDebtDialog by remember { mutableStateOf(false) }
    var repayingDebt by remember { mutableStateOf<DebtRecord?>(null) }
    var showNewInstallmentDialog by remember { mutableStateOf(false) }
    val collapsedGroups = remember { mutableStateMapOf<String, Boolean>() }

    val currentScopeLabel = state.selectedIsolatedLedgerId?.let { id ->
        state.isolatedLedgers.firstOrNull { it.id == id }?.let { "${it.name}（独立）" }
    } ?: "个人总资产"

    val pendingReimbTotal = remember(state.pendingReimbursements) {
        state.pendingReimbursements.fold(Money.ZERO) { acc, item -> acc + item.transaction.accountAmount }
    }
    val openPayableTotal = remember(state.debts) {
        state.debts.filter { it.status == DebtStatus.OPEN && it.direction == DebtDirection.BORROWED_IN }
            .fold(Money.ZERO) { acc, d -> acc + d.remainingAmount }
    }
    val openReceivableTotal = remember(state.debts) {
        state.debts.filter { it.status == DebtStatus.OPEN && it.direction == DebtDirection.LENT_OUT }
            .fold(Money.ZERO) { acc, d -> acc + d.remainingAmount }
    }

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Box {
                    Surface(
                        onClick = { if (state.isolatedLedgers.isNotEmpty()) showScopeMenu = true },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = currentScopeLabel,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            if (state.isolatedLedgers.isNotEmpty()) {
                                Icon(Icons.Rounded.ExpandMore, contentDescription = "切换资产范围", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    DropdownMenu(expanded = showScopeMenu, onDismissRequest = { showScopeMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("个人总资产（全局）") },
                            onClick = {
                                viewModel.selectScope(null)
                                showScopeMenu = false
                            },
                        )
                        state.isolatedLedgers.forEach { ledger ->
                            DropdownMenuItem(
                                text = { Text("${ledger.name}（独立核算）") },
                                onClick = {
                                    viewModel.selectScope(ledger.id)
                                    showScopeMenu = false
                                },
                            )
                        }
                    }
                }
            },
            actions = {
                IconButton(onClick = {
                    editingAccount = null
                    showAccountDialog = true
                }) {
                    Icon(Icons.Rounded.Add, contentDescription = "新增账户")
                }
            },
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 1. Compact Net Worth Banner (Yimu-inspired split left/right layout)
            item(key = "net_worth_banner") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                                ),
                            ),
                        )
                        .padding(horizontal = 18.dp, vertical = 18.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1.1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "净资产(${state.overview.baseCurrency})",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(Modifier.width(4.dp))
                                Icon(
                                    imageVector = if (state.hideAmounts) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = "隐藏金额",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clickable(onClick = viewModel::toggleHideAmounts),
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = state.overview.netWorth.format(
                                    currencyCode = state.overview.baseCurrency,
                                    hideAmount = state.hideAmounts,
                                ),
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                        }

                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("总资产  ", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = state.overview.totalAssets.format(state.overview.baseCurrency, showSymbol = false, hideAmount = state.hideAmounts),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = financeColors.income,
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("负资产  ", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = state.overview.totalLiabilities.format(state.overview.baseCurrency, showSymbol = false, hideAmount = state.hideAmounts),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = financeColors.expense,
                                )
                            }
                        }
                    }
                }
            }

            // 2. Three equal-width quick metric cards: 报销 / 债务分期 / 理财
            if (state.selectedIsolatedLedgerId == null) {
                item(key = "three_pillar_cards") {
                    val po = state.portfolioOverview
                    val pnlColor = if (po.totalPnL.scaled >= 0L) financeColors.income else financeColors.expense
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        PillarCard(
                            title = "报销",
                            line1Label = "待报",
                            line1Value = pendingReimbTotal.format(state.overview.baseCurrency, showSymbol = false, hideAmount = state.hideAmounts),
                            line1Color = MaterialTheme.colorScheme.onSurface,
                            line2Label = "单据",
                            line2Value = "${state.pendingReimbursements.size} 笔",
                            line2Color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                            onClick = { showReimburseSheet = true },
                        )
                        PillarCard(
                            title = "债务分期",
                            line1Label = "应付",
                            line1Value = openPayableTotal.format(state.overview.baseCurrency, showSymbol = false, hideAmount = state.hideAmounts),
                            line1Color = financeColors.expense,
                            line2Label = "应收",
                            line2Value = openReceivableTotal.format(state.overview.baseCurrency, showSymbol = false, hideAmount = state.hideAmounts),
                            line2Color = financeColors.income,
                            modifier = Modifier.weight(1f),
                            onClick = { showDebtInstallmentSheet = true },
                        )
                        PillarCard(
                            title = "理财",
                            line1Label = "市值",
                            line1Value = po.totalMarketValue.format(po.baseCurrency, showSymbol = false, hideAmount = state.hideAmounts),
                            line1Color = MaterialTheme.colorScheme.onSurface,
                            line2Label = "盈亏",
                            line2Value = po.totalPnL.format(po.baseCurrency, showSign = true, showSymbol = false, hideAmount = state.hideAmounts),
                            line2Color = pnlColor,
                            modifier = Modifier.weight(1f),
                            onClick = onOpenInvestments,
                        )
                    }
                }
            }

            // 3. Clean Collapsible Account Group Cards (Yimu style)
            state.overview.groupedAccounts.forEach { (groupTitle, accounts) ->
                item(key = "group_$groupTitle") {
                    val isCollapsed = collapsedGroups[groupTitle] == true
                    val groupSum = accounts.fold(Money.ZERO) { acc, item -> acc + state.convertToBase(item) }

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    ) {
                        Column(modifier = Modifier.padding(vertical = 6.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { collapsedGroups[groupTitle] = !isCollapsed }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = groupTitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = groupSum.format(state.overview.baseCurrency, showSymbol = false, hideAmount = state.hideAmounts),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (groupSum.isNegative) financeColors.expense else financeColors.income,
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Icon(
                                        imageVector = if (isCollapsed) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.outline,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }

                            if (!isCollapsed) {
                                accounts.forEachIndexed { idx, acc ->
                                    AccountRowCompact(
                                        account = acc,
                                        baseCurrency = state.overview.baseCurrency,
                                        convertedBalance = state.convertToBase(acc),
                                        creditBill = state.creditCardBills[acc.id],
                                        hideAmounts = state.hideAmounts,
                                        onClick = { onOpenAccount(acc.id) },
                                        onMore = { actionSheetAccount = acc },
                                    )
                                    if (idx < accounts.lastIndex) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(start = 62.dp, end = 16.dp),
                                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Account Quick Action Sheet (replaces cluttered inline tune icon)
    actionSheetAccount?.let { acc ->
        val bill = state.creditCardBills[acc.id]
        ModalBottomSheet(onDismissRequest = { actionSheetAccount = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(acc.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    text = "${acc.type.displayNameZh} · ${acc.currencyCode} · 当前余额 ${acc.balance.format(acc.currencyCode)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (bill != null) {
                    Text(
                        text = "本期已出账单 ${bill.billedDueAmount.format(acc.currencyCode)} · 未出 ${bill.unbilledAmount.format(acc.currencyCode)} · 距还款日 ${bill.daysUntilDue} 天",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    FilledTonalButton(
                        onClick = {
                            actionSheetAccount = null
                            repayingBill = bill
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("信用卡还款") }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FilledTonalButton(
                        onClick = {
                            actionSheetAccount = null
                            calibratingAccount = acc
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("余额校准") }
                    OutlinedButton(
                        onClick = {
                            actionSheetAccount = null
                            editingAccount = acc
                            showAccountDialog = true
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("编辑 / 归档") }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    // Reimbursement Bottom Sheet
    if (showReimburseSheet) {
        ModalBottomSheet(onDismissRequest = { showReimburseSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("待报销单据 (${state.pendingReimbursements.size})", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                if (state.pendingReimbursements.isEmpty()) {
                    Text("暂无待报销垫付记录。记支出时开启「标记报销」即可归集于此。", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    state.pendingReimbursements.forEach { detail ->
                        val tx = detail.transaction
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(detail.category?.name ?: "垫付报销", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                Text(
                                    text = listOfNotNull(detail.account?.name, tx.note.ifBlank { null }).joinToString(" · "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(tx.accountAmount.format(tx.originalCurrency), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(8.dp))
                            FilledTonalButton(onClick = {
                                showReimburseSheet = false
                                settlingReimbursement = detail
                            }) { Text("到账") }
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }

    // Debt & Installment Bottom Sheet
    if (showDebtInstallmentSheet) {
        ModalBottomSheet(onDismissRequest = { showDebtInstallmentSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("借贷往来", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    TextButton(onClick = { showDebtInstallmentSheet = false; showNewDebtDialog = true }) { Text("+ 记借贷") }
                }
                if (state.debts.isEmpty()) {
                    Text("暂无借贷记录", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    state.debts.forEach { debt ->
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${debt.counterparty} · ${debt.direction.displayNameZh}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text("剩余 ${debt.remainingAmount.format(debt.currencyCode)} / 本金 ${debt.principal.format(debt.currencyCode)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (debt.status == DebtStatus.OPEN) {
                                FilledTonalButton(onClick = { showDebtInstallmentSheet = false; repayingDebt = debt }) {
                                    Text(if (debt.direction == DebtDirection.LENT_OUT) "收款" else "还款")
                                }
                            } else {
                                Text("已结清", style = MaterialTheme.typography.labelMedium, color = financeColors.income)
                            }
                        }
                    }
                }

                HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("消费分期计划", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    TextButton(onClick = { showDebtInstallmentSheet = false; showNewInstallmentDialog = true }) { Text("+ 新分期") }
                }
                if (state.installmentPlans.isEmpty()) {
                    Text("暂无分期计划", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    state.installmentPlans.forEach { plan ->
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${plan.title} (${plan.completedPeriods}/${plan.totalPeriods}期)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text("每期本息 ${plan.perPeriodTotal.format(plan.currencyCode)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (!plan.isCompleted) {
                                FilledTonalButton(onClick = { viewModel.postNextInstallment(plan.id) }) { Text("入账下期") }
                            } else {
                                Text("已完成", style = MaterialTheme.typography.labelMedium, color = financeColors.income)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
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
                    OutlinedTextField(value = amountInput, onValueChange = { amountInput = it }, label = { Text("还款金额") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Text("扣款账户", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        state.cashAccounts.forEach { acc ->
                            FilterChip(selected = fromAccId == acc.id, onClick = { fromAccId = acc.id }, label = { Text(acc.name) })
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
                    OutlinedTextField(value = amountInput, onValueChange = { amountInput = it }, label = { Text("实际到账金额") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        state.cashAccounts.forEach { acc ->
                            FilterChip(selected = receiveAccId == acc.id, onClick = { receiveAccId = acc.id }, label = { Text(acc.name) })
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
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DebtDirection.entries.forEach { d ->
                            FilterChip(selected = direction == d, onClick = { direction = d }, label = { Text(d.displayNameZh) })
                        }
                    }
                    OutlinedTextField(value = counterparty, onValueChange = { counterparty = it }, label = { Text("对方姓名 / 机构") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = principalStr, onValueChange = { principalStr = it }, label = { Text("借贷本金") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        state.cashAccounts.forEach { acc ->
                            FilterChip(selected = accountId == acc.id, onClick = { accountId = acc.id }, label = { Text(acc.name) })
                        }
                    }
                    OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("备注（可选）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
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
                    OutlinedTextField(value = amountInput, onValueChange = { amountInput = it }, label = { Text("本次金额") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("分期项目") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = totalStr, onValueChange = { totalStr = it }, label = { Text("总本金") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = periodsStr, onValueChange = { periodsStr = it }, label = { Text("期数") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    OutlinedTextField(value = feeStr, onValueChange = { feeStr = it }, label = { Text("每期手续费") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
private fun PillarCard(
    title: String,
    line1Label: String,
    line1Value: String,
    line1Color: Color,
    line2Label: String,
    line2Value: String,
    line2Color: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Card(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Spacer(Modifier.height(6.dp))
            Text(
                text = "$line1Label: $line1Value",
                style = MaterialTheme.typography.labelSmall,
                color = line1Color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "$line2Label: $line2Value",
                style = MaterialTheme.typography.labelSmall,
                color = line2Color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun AccountRowCompact(
    account: Account,
    baseCurrency: String,
    convertedBalance: Money,
    creditBill: CreditCardBillSummary?,
    hideAmounts: Boolean,
    onClick: () -> Unit,
    onMore: () -> Unit,
) {
    val accent = Color(account.colorArgb)
    val financeColors = LocalFinanceColors.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = IconRegistry.resolve(account.icon),
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = account.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (account.type == AccountType.CREDIT_CARD && account.billingDay != null && account.repaymentDay != null) {
                    Text(
                        text = "账单${account.billingDay}日 · 还款${account.repaymentDay}日" +
                            (creditBill?.let { " · 距还款${it.daysUntilDue}天" }.orEmpty()),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (!account.currencyCode.equals(baseCurrency, ignoreCase = true)) {
                    Text(
                        text = "${account.currencyCode} · 折合 ${convertedBalance.format(baseCurrency, hideAmount = hideAmounts)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                text = account.balance.format(account.currencyCode, showSymbol = false, hideAmount = hideAmounts),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (account.balance.isNegative) financeColors.expense else financeColors.income,
            )
            IconButton(
                onClick = onMore,
                modifier = Modifier.size(28.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "账户操作",
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        if (account.type == AccountType.CREDIT_CARD && account.creditLimit.isPositive) {
            val used = if (account.balance.isNegative) account.balance.abs() else Money.ZERO
            val ratio = (used.scaled.toFloat() / account.creditLimit.scaled.toFloat()).coerceIn(0f, 1f)
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { ratio },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = if (ratio > 0.8f) financeColors.expense else MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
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
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("账户名称") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("账户类型", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AccountType.entries.forEach { t ->
                        FilterChip(selected = type == t, onClick = { type = t }, label = { Text(t.displayNameZh) })
                    }
                }
                Text("币种", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    CurrencyCatalog.supported.take(8).forEach { cur ->
                        FilterChip(selected = currency == cur.code, onClick = { currency = cur.code }, label = { Text(cur.code) })
                    }
                }
                OutlinedTextField(
                    value = balanceStr,
                    onValueChange = { balanceStr = it },
                    label = { Text(if (type == AccountType.CREDIT_CARD) "当前余额（欠款填负数）" else "当前余额") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (type == AccountType.CREDIT_CARD) {
                    OutlinedTextField(value = limitStr, onValueChange = { limitStr = it }, label = { Text("授信额度") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = billDayStr, onValueChange = { billDayStr = it }, label = { Text("账单日") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = repayDayStr, onValueChange = { repayDayStr = it }, label = { Text("还款日") }, singleLine = true, modifier = Modifier.weight(1f))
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
                    TextButton(onClick = onArchive) { Text("归档", color = MaterialTheme.colorScheme.error) }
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
                Text("系统将自动生成一笔「余额校准」差额流水，保证历史账务可追溯。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(value = input, onValueChange = { input = it }, label = { Text("实际余额 (${account.currencyCode})") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(onClick = { Money.parse(input)?.let(onConfirm) }) { Text("确认校准") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
