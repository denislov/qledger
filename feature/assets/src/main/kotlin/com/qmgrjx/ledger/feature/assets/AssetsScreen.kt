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
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Check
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
import com.qmgrjx.ledger.core.model.DEFAULT_BILLING_DAY
import com.qmgrjx.ledger.core.model.DEFAULT_REPAYMENT_DAY
import com.qmgrjx.ledger.core.model.DebtDirection
import com.qmgrjx.ledger.core.model.DebtRecord
import com.qmgrjx.ledger.core.model.DebtStatus
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.TransactionDetail
import com.qmgrjx.ledger.core.model.hasStatementCycle
import com.qmgrjx.ledger.core.model.limitUsage
import com.qmgrjx.ledger.core.model.suggestedBillingDay
import com.qmgrjx.ledger.core.model.suggestedRepaymentDay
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
    onAddTransaction: () -> Unit = {},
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
    var showArchivedSheet by remember { mutableStateOf(false) }
    val collapsedGroups = remember { mutableStateMapOf<String, Boolean>() }

    val currentScopeLabel = state.selectedIsolatedLedgerId?.let { id ->
        state.isolatedLedgers.firstOrNull { it.id == id }?.let { "${it.name}（独立）" }
    } ?: "个人总资产"

    val visibleAccounts = state.overview.groupedAccounts.values.flatten()
    /** Accounts the user told us to keep out of 净资产; the banner and the group headers both skip them. */
    val excludedFromNetWorth = visibleAccounts.count { !state.countsTowardNetWorth(it) }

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
            // 1. Net worth banner.
            // Stacked rather than side-by-side: at a larger text size the amount and the two
            // secondary figures each get the full width instead of fighting for it.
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
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "净资产(${state.overview.baseCurrency})",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                imageVector = if (state.hideAmounts) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (state.hideAmounts) "显示金额" else "隐藏金额",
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
                        )
                        Spacer(Modifier.height(10.dp))
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(20.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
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
                        if (excludedFromNetWorth > 0) {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "另有 $excludedFromNetWorth 个账户未计入净资产（账户设置里可改）",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // 2. Quick metric rows: 报销 / 债务分期 / 理财
            // Stacked full-width so the copy can breathe and never clips at a larger text size.
            if (state.selectedIsolatedLedgerId == null) {
                item(key = "three_pillar_cards") {
                    val po = state.portfolioOverview
                    val pnlColor = if (po.totalPnL.scaled >= 0L) financeColors.income else financeColors.expense
                    val reimburseCount = state.pendingReimbursements.size
                    val openDebts = state.debts.count { it.status == DebtStatus.OPEN }
                    val holdingCount = po.holdings.size
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PillarCard(
                            title = "报销",
                            metrics = if (reimburseCount == 0) {
                                emptyList()
                            } else {
                                listOf(
                                    PillarMetric(
                                        "待报",
                                        pendingReimbTotal.format(state.overview.baseCurrency, showSymbol = false, hideAmount = state.hideAmounts),
                                        MaterialTheme.colorScheme.onSurface,
                                    ),
                                    PillarMetric("单据", "$reimburseCount 笔", MaterialTheme.colorScheme.onSurfaceVariant),
                                )
                            },
                            emptyLine = "还没有垫付记录",
                            emptyHint = "记支出时打开「标记报销」，垫付的钱就会归到这里",
                            emptyAction = "记一笔带报销的支出",
                            onClick = { showReimburseSheet = true },
                            onEmptyAction = onAddTransaction,
                        )
                        PillarCard(
                            title = "债务分期",
                            metrics = if (openDebts == 0 && state.installmentPlans.isEmpty()) {
                                emptyList()
                            } else {
                                listOf(
                                    PillarMetric(
                                        "应付",
                                        openPayableTotal.format(state.overview.baseCurrency, showSymbol = false, hideAmount = state.hideAmounts),
                                        financeColors.expense,
                                    ),
                                    PillarMetric(
                                        "应收",
                                        openReceivableTotal.format(state.overview.baseCurrency, showSymbol = false, hideAmount = state.hideAmounts),
                                        financeColors.income,
                                    ),
                                )
                            },
                            emptyLine = "还没有借钱往来或分期",
                            emptyHint = "借出、借入和购物分期都能记在这里，到期会提醒你",
                            emptyAction = "记一笔借贷往来",
                            onClick = { showDebtInstallmentSheet = true },
                            onEmptyAction = { showDebtInstallmentSheet = true },
                        )
                        PillarCard(
                            title = "理财",
                            metrics = if (holdingCount == 0) {
                                emptyList()
                            } else {
                                listOf(
                                    PillarMetric(
                                        "市值",
                                        po.totalMarketValue.format(po.baseCurrency, showSymbol = false, hideAmount = state.hideAmounts),
                                        MaterialTheme.colorScheme.onSurface,
                                    ),
                                    PillarMetric(
                                        "盈亏",
                                        po.totalPnL.format(po.baseCurrency, showSign = true, showSymbol = false, hideAmount = state.hideAmounts),
                                        pnlColor,
                                    ),
                                )
                            },
                            emptyLine = "还没有持仓",
                            emptyHint = "添加一笔股票、基金或加密货币，就能看到市值和盈亏",
                            emptyAction = "去理财添加持仓",
                            onClick = onOpenInvestments,
                            onEmptyAction = onOpenInvestments,
                        )
                    }
                }
            }

            // 3. Nothing at all yet — say so instead of showing three zeroes and no accounts.
            if (state.hasNoAccounts) {
                item(key = "no_accounts") {
                    if (state.archivedAccounts.isNotEmpty()) {
                        EmptyPanel(
                            title = "账户都归档了",
                            body = "你现在有 ${state.archivedAccounts.size} 个已归档的账户，净资产里暂时什么都没有。" +
                                "在下面的「已归档账户」里恢复，或者新建一个账户。",
                            actionLabel = "添加账户",
                            onAction = {
                                editingAccount = null
                                showAccountDialog = true
                            },
                        )
                    } else {
                        EmptyPanel(
                            title = "还没有添加账户",
                            body = "把常用的银行卡、现金、电子钱包和信用卡加进来，资产和收支才会开始统计。",
                            actionLabel = "添加第一个账户",
                            onAction = {
                                editingAccount = null
                                showAccountDialog = true
                            },
                        )
                    }
                }
            }

            // 4. Collapsible account group cards
            state.overview.groupedAccounts.forEach { (groupTitle, accounts) ->
                item(key = "group_$groupTitle") {
                    val isCollapsed = collapsedGroups[groupTitle] == true
                    val counted = accounts.filter { state.countsTowardNetWorth(it) }
                    val excludedCount = accounts.size - counted.size
                    val groupSum = counted.fold(Money.ZERO) { acc, item -> acc + state.convertToBase(item) }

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
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = groupTitle,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = if (excludedCount == 0) {
                                            "${accounts.size} 个账户 · 计入净资产"
                                        } else {
                                            "${accounts.size} 个账户 · 其中 $excludedCount 个不计入净资产"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.outline,
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (counted.isEmpty()) {
                                        Text(
                                            text = "不计入净资产",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.outline,
                                        )
                                    } else {
                                        Text(
                                            text = groupSum.format(state.overview.baseCurrency, showSymbol = false, hideAmount = state.hideAmounts),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (groupSum.isNegative) financeColors.expense else financeColors.income,
                                        )
                                    }
                                    Spacer(Modifier.width(4.dp))
                                    Icon(
                                        imageVector = if (isCollapsed) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
                                        contentDescription = if (isCollapsed) "展开" else "收起",
                                        tint = MaterialTheme.colorScheme.outline,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }

                            if (!isCollapsed) {
                                if (accounts.isEmpty()) {
                                    Text(
                                        text = "这一类还没有账户",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.outline,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                    )
                                }
                                accounts.forEachIndexed { idx, acc ->
                                    AccountRowCompact(
                                        account = acc,
                                        baseCurrency = state.overview.baseCurrency,
                                        convertedBalance = state.convertToBase(acc),
                                        creditBill = state.creditCardBills[acc.id],
                                        hideAmounts = state.hideAmounts,
                                        countsTowardNetWorth = state.countsTowardNetWorth(acc),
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

            // 5. Put-away accounts. The whole block stays invisible until something is archived.
            if (state.archivedAccounts.isNotEmpty()) {
                item(key = "archived_entry") {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showArchivedSheet = true },
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Archive,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.outline,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "已归档账户（${state.archivedAccounts.size}）",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = "归档的账户不参与净资产，可随时恢复",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = "查看已归档账户",
                                tint = MaterialTheme.colorScheme.outline,
                                modifier = Modifier.size(18.dp),
                            )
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
                    text = "${acc.type.displayNameZh} · ${acc.currencyCode} · " + if (acc.balance.isNegative) {
                        "还欠 ${acc.balance.abs().format(acc.currencyCode, hideAmount = state.hideAmounts)}"
                    } else {
                        "还剩 ${acc.balance.format(acc.currencyCode, hideAmount = state.hideAmounts)}"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (bill != null) {
                    val phase = phaseOf(bill)
                    Text(
                        text = "本期已出账单 ${bill.billedDueAmount.format(acc.currencyCode, hideAmount = state.hideAmounts)} · " +
                            "未出 ${bill.unbilledAmount.format(acc.currencyCode, hideAmount = state.hideAmounts)}" +
                            // "已还清" would claim a payment happened on a card that was never
                            // billed here at all, which is what an imported balance looks like.
                            // 未出账 already shows in the 未出 field above, so it adds nothing.
                            if (phase == BillPhase.Due || phase == BillPhase.NoBill) {
                                " · " + billStatusText(bill, acc.currencyCode, state.hideAmounts, withAmount = false)
                            } else {
                                ""
                            },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    FilledTonalButton(
                        onClick = {
                            actionSheetAccount = null
                            repayingBill = bill
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("还这笔账单") }
                }
                // Two or three actions that wrap instead of squeezing each other at a larger text size.
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilledTonalButton(onClick = { onOpenAccount(acc.id) }) { Text("看这个账户的明细") }
                    OutlinedButton(
                        onClick = {
                            actionSheetAccount = null
                            calibratingAccount = acc
                        },
                    ) { Text("余额校准") }
                    OutlinedButton(
                        onClick = {
                            actionSheetAccount = null
                            editingAccount = acc
                            showAccountDialog = true
                        },
                    ) { Text("编辑账户") }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    // Archived accounts: the only place a put-away account can be seen or brought back.
    if (showArchivedSheet) {
        ModalBottomSheet(onDismissRequest = { showArchivedSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("已归档账户", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    text = "归档的账户不再计入净资产，历史记录都还在。恢复后它会回到原来的分组里。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (state.archivedAccounts.isEmpty()) {
                    Text(
                        text = "没有已归档的账户。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    state.archivedAccounts.forEach { acc ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Color(acc.colorArgb).copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = IconRegistry.resolve(acc.icon),
                                    contentDescription = null,
                                    tint = Color(acc.colorArgb),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = acc.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${acc.type.displayNameZh} · ${acc.currencyCode} · " +
                                        acc.balance.format(acc.currencyCode, hideAmount = state.hideAmounts),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            FilledTonalButton(onClick = { viewModel.restoreAccount(acc) }) { Text("恢复") }
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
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
                    Text(
                        text = "还没有垫付记录。记支出时打开「标记报销」，垫付的钱就会归到这里。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(onClick = {
                        showReimburseSheet = false
                        onAddTransaction()
                    }, modifier = Modifier.fillMaxWidth()) { Text("记一笔带报销的支出") }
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
                            Text(tx.accountAmount.format(tx.originalCurrency, hideAmount = state.hideAmounts), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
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
                    Text(
                        text = "还没有借贷往来。朋友间借钱、向机构借款，都可以记在这里，剩余多少一目了然。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(
                        onClick = { showDebtInstallmentSheet = false; showNewDebtDialog = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("记一笔借贷往来") }
                } else {
                    state.debts.forEach { debt ->
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${debt.counterparty} · ${debt.direction.displayNameZh}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(
                                    text = "剩余 ${debt.remainingAmount.format(debt.currencyCode, hideAmount = state.hideAmounts)}" +
                                        " / 本金 ${debt.principal.format(debt.currencyCode, hideAmount = state.hideAmounts)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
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
                    Text(
                        text = "还没有分期计划。大额消费改成按月还款，每期还多少会列在这里。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(
                        onClick = { showDebtInstallmentSheet = false; showNewInstallmentDialog = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("新建分期计划") }
                } else {
                    state.installmentPlans.forEach { plan ->
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${plan.title} (${plan.completedPeriods}/${plan.totalPeriods}期)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(
                                    text = "每期本息 ${plan.perPeriodTotal.format(plan.currencyCode, hideAmount = state.hideAmounts)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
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
            onSave = { draft ->
                viewModel.saveAccount(
                    id = editingAccount?.id ?: 0L,
                    name = draft.name,
                    type = draft.type,
                    currencyCode = draft.currencyCode,
                    initialBalance = draft.balance,
                    creditLimit = draft.creditLimit,
                    billingDay = draft.billingDay,
                    repaymentDay = draft.repaymentDay,
                    scopeLedgerId = editingAccount?.scopeLedgerId ?: state.selectedIsolatedLedgerId,
                    includeInNetWorth = draft.includeInNetWorth,
                    icon = draft.icon,
                    colorArgb = draft.colorArgb,
                    isPinned = draft.isPinned,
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
            title = { Text("还款 · ${bill.account.name}") },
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
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                    OutlinedTextField(value = totalStr, onValueChange = { totalStr = it }, label = { Text("总本金") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = periodsStr, onValueChange = { periodsStr = it }, label = { Text("分几期还") }, singleLine = true, modifier = Modifier.fillMaxWidth())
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

private data class PillarMetric(val label: String, val value: String, val color: Color)

/**
 * One of the 报销 / 债务分期 / 理财 shortcut cards.
 *
 * An empty card never shows 0.00 with no explanation: it says what is missing and offers the one
 * action that fills it. Metrics wrap instead of clipping when the text scale grows.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun PillarCard(
    title: String,
    metrics: List<PillarMetric>,
    emptyLine: String,
    emptyHint: String,
    emptyAction: String,
    onClick: () -> Unit,
    onEmptyAction: () -> Unit,
) {
    val isEmpty = metrics.isEmpty()
    Card(
        modifier = Modifier.fillMaxWidth(),
        onClick = if (isEmpty) onEmptyAction else onClick,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = if (isEmpty) emptyAction else "查看$title",
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(16.dp),
                )
            }
            if (isEmpty) {
                Text(
                    text = emptyLine,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = emptyHint,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = emptyAction,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
            } else {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    metrics.forEach { metric ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = metric.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = metric.value,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = metric.color,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** A plain, honest empty state with exactly one way forward. */
@Composable
private fun EmptyPanel(
    title: String,
    body: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(2.dp))
            FilledTonalButton(onClick = onAction, modifier = Modifier.fillMaxWidth()) { Text(actionLabel) }
        }
    }
}

/**
 * One account. Two separate targets on purpose:
 * the row on the left opens the account's records, the ⋮ on the right opens account actions,
 * and the chevron sits with the balance so nobody has to guess.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccountRowCompact(
    account: Account,
    baseCurrency: String,
    convertedBalance: Money,
    creditBill: CreditCardBillSummary?,
    hideAmounts: Boolean,
    countsTowardNetWorth: Boolean,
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
                val detailParts = buildList {
                    if (!countsTowardNetWorth) add("不计入净资产")
                    val hasStatement = account.type.hasStatementCycle &&
                        account.billingDay != null && account.repaymentDay != null
                    if (hasStatement) {
                        add("账单${account.billingDay}日 · 还款${account.repaymentDay}日")
                        // Only when something is actually owed. A countdown on a card with
                        // nothing due reads as "overdue", and a negative day count printed raw
                        // ("距还款-17天") means nothing to anyone.
                        creditBill?.let { bill ->
                            if (bill.billedDueAmount.isPositive) {
                                val days = bill.daysUntilDue
                                add(
                                    when {
                                        days < 0 -> "已逾期 ${-days} 天"
                                        days == 0L -> "今天到期"
                                        else -> "$days 天后还款"
                                    },
                                )
                            }
                        }
                    } else if (!account.currencyCode.equals(baseCurrency, ignoreCase = true)) {
                        add("${account.currencyCode} · 折合 ${convertedBalance.format(baseCurrency, hideAmount = hideAmounts)}")
                    }
                }
                if (detailParts.isNotEmpty()) {
                    Text(
                        text = detailParts.joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = account.balance.format(account.currencyCode, showSymbol = false, hideAmount = hideAmounts),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (account.balance.isNegative) financeColors.expense else financeColors.income,
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = "查看明细",
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(18.dp),
                )
            }
            IconButton(
                onClick = onMore,
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "账户操作",
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        // A card has to answer two questions at a glance: how much is left to spend, and how
        // much is due next. Both are derived from the balance and the limit that are already
        // stored; nothing here re-derives the statement.
        //
        // A loan has the same two stored numbers but they mean something else: there is no limit
        // left to spend, only 借了多少 and 还了多少. Drawing 可用 ¥50,000 for a 网贷 that owes
        // nothing states money that does not exist, so the two cases are built apart.
        val usage = account.type.limitUsage(account.balance, account.creditLimit)
        if (usage != null) {
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { usage.ratio },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(4.dp)),
                // Opposite directions on purpose: a card's bar filling up is bad news, a loan's
                // filling up means it is nearly repaid.
                color = when {
                    usage.isRevolving && usage.ratio > 0.8f -> financeColors.expense
                    !usage.isRevolving && usage.ratio >= 0.999f -> financeColors.income
                    else -> MaterialTheme.colorScheme.primary
                },
            )
            Spacer(Modifier.height(4.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                usage.leftToSpend?.let { left ->
                    Text(
                        text = "可用 ${left.format(account.currencyCode, hideAmount = hideAmounts)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = if (usage.isRevolving) {
                        "已用 ${usage.spent.format(account.currencyCode, hideAmount = hideAmounts)}" +
                            " / ${usage.total.format(account.currencyCode, hideAmount = hideAmounts)}"
                    } else {
                        "已还 ${usage.spent.format(account.currencyCode, hideAmount = hideAmounts)}"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!usage.isRevolving) {
                    Text(
                        text = "${limitLabelShortFor(account.type)} " +
                            usage.total.format(account.currencyCode, hideAmount = hideAmounts),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (creditBill != null) {
                    val phase = phaseOf(creditBill)
                    Text(
                        text = billStatusText(creditBill, account.currencyCode, hideAmounts, withAmount = true),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (phase == BillPhase.Due) FontWeight.Medium else FontWeight.Normal,
                        color = when (phase) {
                            BillPhase.Due ->
                                if (creditBill.daysUntilDue <= 3) financeColors.expense else MaterialTheme.colorScheme.primary
                            BillPhase.Settled -> financeColors.income
                            BillPhase.NotYetBilled, BillPhase.NoBill -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                } else if (account.billingDay != null) {
                    Text(
                        text = if (account.repaymentDay != null) {
                            "${account.repaymentDay} 号还款"
                        } else {
                            "${account.billingDay} 号出账"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** What the form hands back. One object instead of eleven positional arguments. */
private data class AccountDraft(
    val name: String,
    val type: AccountType,
    val currencyCode: String,
    val balance: Money,
    val creditLimit: Money,
    val billingDay: Int?,
    val repaymentDay: Int?,
    val includeInNetWorth: Boolean,
    val icon: String,
    val colorArgb: Long,
    val isPinned: Boolean,
)

/**
 * One chip per *distinct picture*: `wallet`/`cash`/`pay_wallet` all draw the same wallet, so only
 * one is offered. Labels are distinct too — two chips that look and read the same are not a choice.
 */
private val ACCOUNT_ICON_KEYS = listOf(
    "bank", "credit_card", "credit_pay", "loan", "mortgage", "prepaid",
    "wallet", "trending_up", "savings", "payments", "home", "valuable",
    "favorite", "work", "transfer", "chat_wallet",
)

private val ACCOUNT_COLORS = listOf(
    0xFF0E7C66L, 0xFF1565C0L, 0xFF07C160L, 0xFF6B4EFFL,
    0xFFEF6C00L, 0xFFC62828L, 0xFF00838FL, 0xFF546E7AL,
)

/** What the limit field is called for each kind of debt. */
private fun limitLabelFor(type: AccountType): String = when (type) {
    AccountType.CREDIT_CARD -> "总额度（这张卡最多能刷多少）"
    AccountType.CREDIT_PAY -> "总额度（白条 / 分付给的额度）"
    AccountType.LOAN -> "借款总额（一共借了多少）"
    AccountType.MORTGAGE -> "贷款总额（房贷车贷一共贷了多少）"
    else -> "总额度"
}

/**
 * The same label without the parenthetical, for the one-line read-back. A loan the editor called
 * 借款总额 must not be read back as 总额度: one field with two names is how the user stops
 * trusting the number.
 */
private fun limitLabelShortFor(type: AccountType): String =
    limitLabelFor(type).substringBefore('（')

/** Whether the balance field means "how much is left" or "how much is still owed". */
private fun balanceInput(balance: Money, owed: Boolean): String =
    (if (owed) -balance else balance).formatPlain(2)

private fun balanceFromInput(raw: String, owed: Boolean): Money {
    val typed = Money.parseOrZero(raw)
    return if (owed) -typed else typed
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun AccountEditorDialog(
    initial: Account?,
    defaultScopeLedgerId: Long?,
    onDismiss: () -> Unit,
    onArchive: (() -> Unit)?,
    onSave: (AccountDraft) -> Unit,
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var type by remember { mutableStateOf(initial?.type ?: AccountType.BANK) }
    var currency by remember { mutableStateOf(initial?.currencyCode ?: "CNY") }
    var balanceStr by remember {
        mutableStateOf(initial?.let { balanceInput(it.balance, it.type.isLiability) } ?: "0")
    }
    var limitStr by remember {
        mutableStateOf(initial?.creditLimit?.takeIf { it.isPositive }?.formatPlain(0) ?: "")
    }
    // Empty when the account has no day stored. A placeholder that reads "5" looks like a value
    // the user already entered, and saving it would quietly move the card's cycle from the 1st
    // (what the detail page and the calculator both use) to the 5th.
    var billDayStr by remember { mutableStateOf(initial?.billingDay?.toString().orEmpty()) }
    var repayDayStr by remember { mutableStateOf(initial?.repaymentDay?.toString().orEmpty()) }
    var includeNetWorth by remember {
        mutableStateOf(initial?.includeInNetWorth ?: (defaultScopeLedgerId == null))
    }
    var iconKey by remember { mutableStateOf(initial?.icon?.takeIf { it.isNotBlank() } ?: "") }
    var colorArgb by remember {
        mutableStateOf(initial?.colorArgb?.takeIf { it != 0L } ?: AssetsViewModel.defaultColorFor(type))
    }
    /** Once the user picks a colour (or already had one), switching type must not repaint it. */
    var colorPicked by remember { mutableStateOf(initial != null) }
    var pinned by remember { mutableStateOf(initial?.sortOrder == AssetsViewModel.PINNED_SORT_ORDER) }

    val owed = type.isLiability
    // The set of "has a monthly statement" types lives in core:model as hasStatementCycle, so the
    // form, the calculator and the detail page can never disagree about which accounts have a bill.
    val hasStatement = type.hasStatementCycle
    val parsedBillDay = billDayStr.trim().toIntOrNull()
    val parsedRepayDay = repayDayStr.trim().toIntOrNull()
    // Anything outside 1..28 is refused at the field instead of quietly being turned into
    // the 28th on save: a number the user typed must never come back different.
    val billDayBad = billDayStr.isNotBlank() && (parsedBillDay == null || parsedBillDay !in 1..28)
    val repayDayBad = repayDayStr.isNotBlank() && (parsedRepayDay == null || parsedRepayDay !in 1..28)
    val billDaySaved = parsedBillDay?.takeIf { it in 1..28 }
    val repayDaySaved = parsedRepayDay?.takeIf { it in 1..28 }
    val dayFieldsOk = !billDayBad && !repayDayBad

    val effectiveIcon = iconKey.ifBlank { AssetsViewModel.defaultIconFor(type) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = if (initial == null) "新增账户" else "编辑账户",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "先选它是什么，再填这个月还剩多少或还欠多少。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // --- 基本信息 ---
            EditorSection(title = "基本信息") {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("账户名称") },
                    placeholder = { Text("例如：招商银行储蓄卡") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                FieldLabel("账户类型")
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AccountType.entries.forEach { option ->
                        FilterChip(
                            selected = type == option,
                            onClick = {
                                type = option
                                // Follow the new type's colour until the user chooses one.
                                if (!colorPicked) colorArgb = AssetsViewModel.defaultColorFor(option)
                                // Only into an empty box, and only for a type that actually has a
                                // statement: the suggestion is a starting point, not a stored value.
                                option.suggestedBillingDay?.let { if (billDayStr.isBlank()) billDayStr = it.toString() }
                                option.suggestedRepaymentDay?.let { if (repayDayStr.isBlank()) repayDayStr = it.toString() }
                            },
                            label = { Text(option.displayNameZh) },
                        )
                    }
                }
                Text(
                    text = typeHintFor(type),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline,
                )
                FieldLabel("币种")
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CurrencyCatalog.supported.forEach { cur ->
                        FilterChip(
                            selected = currency == cur.code,
                            onClick = { currency = cur.code },
                            label = { Text("${cur.nameZh} ${cur.code}") },
                        )
                    }
                }
            }

            // --- 余额 ---
            EditorSection(title = if (owed) "当前欠款" else "余额") {
                OutlinedTextField(
                    value = balanceStr,
                    onValueChange = { balanceStr = it },
                    label = { Text(if (owed) "现在还欠多少（${currency}）" else "现在有多少（${currency}）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = if (owed) {
                        "填正数就是还欠这么多，比如 12500 表示还欠一万二；多还了可以填负数。还清了填 0。"
                    } else {
                        "余额不够可以填负数，比如透支的储值卡。"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // Only when the account does not exist yet. Editing an existing account and
                // changing its balance is deliberate, so the warning would just be noise there.
                // The last sentence matters as much as the warning: 填 0 must not read as
                // "give up your real number", so it names the tool that puts it back, and
                // 余额校准 leaves a traceable line behind instead of a mystery balance.
                if (initial == null) {
                    Text(
                        text = "如果之后要导入历史流水，这里填 0 —— 导入会把这些流水一笔笔加上去，" +
                            "先填了余额就会算两遍。导入完再按「余额校准」调到你要的数就行。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }

            // --- 额度与账单 ---
            if (hasStatement) {
                EditorSection(title = "额度与账单") {
                    OutlinedTextField(
                        value = limitStr,
                        onValueChange = { limitStr = it },
                        label = { Text(limitLabelFor(type)) },
                        placeholder = { Text("例如：50000") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = "只填数字。不填的话就只看余额，不算额度用了多少。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = billDayStr,
                        onValueChange = { billDayStr = it },
                        label = { Text("账单日（每月几号出账单）") },
                        placeholder = { Text("不填就按每月 $DEFAULT_BILLING_DAY 号") },
                        singleLine = true,
                        isError = billDayBad,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = when {
                            billDayBad -> "账单日只能填 1 到 28 号。29 号及以后在这栏填不进来——账单周期本身也按 28 号算，填 29 会算出错的日期。"
                            billDayStr.isBlank() -> "不填就按每月 $DEFAULT_BILLING_DAY 号算。知道实际出账日的话填上，账单才分在对的月份。"
                            else -> "每月 1–28 号。大多数卡出账在 25 号前后，按实际出账日填。"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (billDayBad) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                    OutlinedTextField(
                        value = repayDayStr,
                        onValueChange = { repayDayStr = it },
                        label = { Text("还款日（每月几号还款）") },
                        placeholder = { Text("不填就按每月 $DEFAULT_REPAYMENT_DAY 号") },
                        singleLine = true,
                        isError = repayDayBad,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = when {
                            repayDayBad -> "还款日只能填 1 到 28 号。29 号及以后在这栏填不进来——提醒按 28 号算，不会漏。"
                            repayDayStr.isBlank() -> "不填就按每月 $DEFAULT_REPAYMENT_DAY 号算。银行宽限期之后的那天，知道就填上。"
                            else -> "每月 1–28 号。银行宽限期之后的那天，按实际还款日填。"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (repayDayBad) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }

            // --- 外观 ---
            EditorSection(title = "外观") {
                FieldLabel("图标")
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ACCOUNT_ICON_KEYS.forEach { key ->
                        val selected = effectiveIcon == key
                        FilterChip(
                            selected = selected,
                            onClick = { iconKey = if (selected) "" else key },
                            label = { Text(iconLabelFor(key)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = IconRegistry.resolve(key),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                        )
                    }
                }
                FieldLabel("颜色")
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ACCOUNT_COLORS.forEach { color ->
                        val selected = colorArgb == color
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(Color(color))
                                .clickable(
                                    onClickLabel = if (selected) "已选中这个颜色" else "用这个颜色",
                                    onClick = {
                                        colorArgb = color
                                        colorPicked = true
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "已选中",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
                EditorSwitchRow(
                    title = "置顶",
                    subtitle = "排在这一组的最前面，常用的账户不用翻",
                    checked = pinned,
                    onCheckedChange = { pinned = it },
                )
            }

            // --- 其他 ---
            EditorSection(title = "其他") {
                EditorSwitchRow(
                    title = "计入个人总净资产",
                    subtitle = "关掉后这个账户的钱不算进净资产，适合临时记账或代管的账户",
                    checked = includeNetWorth,
                    onCheckedChange = { includeNetWorth = it },
                )
            }

            // --- 保存前复述一遍 ---
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "保存后是这样",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = draftSummary(
                            name = name,
                            type = type,
                            currency = currency,
                            balance = balanceFromInput(balanceStr, owed),
                            limit = Money.parseOrZero(limitStr),
                            billDay = billDaySaved,
                            repayDay = repayDaySaved,
                            hasStatement = hasStatement,
                            pinned = pinned,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (onArchive != null) {
                    TextButton(onClick = onArchive) {
                        Text("归档", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text("取消") }
                FilledTonalButton(
                    enabled = name.isNotBlank() && dayFieldsOk,
                    onClick = {
                        onSave(
                            AccountDraft(
                                name = name,
                                type = type,
                                currencyCode = currency,
                                balance = balanceFromInput(balanceStr, owed),
                                creditLimit = if (hasStatement) {
                                    Money.parseOrZero(limitStr)
                                } else {
                                    // Hidden, not deleted: keeping the old figure means switching
                                    // the type back does not silently wipe the user's limit.
                                    initial?.creditLimit ?: Money.ZERO
                                },
                                billingDay = if (hasStatement) billDaySaved else initial?.billingDay,
                                repaymentDay = if (hasStatement) repayDaySaved else initial?.repaymentDay,
                                includeInNetWorth = includeNetWorth,
                                icon = effectiveIcon,
                                colorArgb = colorArgb,
                                isPinned = pinned,
                            ),
                        )
                    },
                ) { Text("保存") }
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

/** The one-line read-back the user confirms before saving. */
private fun draftSummary(
    name: String,
    type: AccountType,
    currency: String,
    balance: Money,
    limit: Money,
    billDay: Int?,
    repayDay: Int?,
    hasStatement: Boolean,
    pinned: Boolean,
): String {
    val parts = buildList {
        add(name.trim().ifBlank { "未命名账户" })
        add(type.displayNameZh)
        add(currency)
        if (hasStatement && limit.isPositive) add("${limitLabelShortFor(type)} ${limit.format(currency)}")
        if (hasStatement && billDay != null && repayDay != null) {
            add("每月 $billDay 号出账 / $repayDay 号还款")
        }
        if (type.isLiability) {
            add(
                when {
                    balance.isNegative -> "还欠 ${balance.abs().format(currency)}"
                    balance.isPositive -> "多还了 ${balance.format(currency)}"
                    else -> "已经还清"
                },
            )
        } else {
            add(if (balance.isNegative) "透支 ${balance.abs().format(currency)}" else "余额 ${balance.format(currency)}")
        }
        if (pinned) add("置顶")
        if (!type.isLiability && balance.isNegative) add("这笔算负债")
    }
    return parts.joinToString(" · ")
}

/**
 * What the chosen type actually means for this form. The group name alone ("流动资金") repeats
 * for four different types, so it told the user nothing; this says what they will be able to do
 * with the account once it exists.
 */
private fun typeHintFor(type: AccountType): String = when (type) {
    AccountType.CASH -> "手上的现金，只有余额"
    AccountType.BANK -> "银行卡、存折，只有余额"
    AccountType.E_WALLET -> "微信、支付宝这类钱包，只有余额"
    AccountType.PREPAID -> "饭卡、交通卡、会员卡，钱先充进去再花"
    AccountType.CREDIT_CARD -> "银行信用卡，能填额度和每月账单日"
    AccountType.CREDIT_PAY -> "花呗、白条、分付，有额度也出账单"
    AccountType.LOAN -> "借呗、微粒贷这类借款，能填额度和还款日"
    AccountType.MORTGAGE -> "房贷、车贷这类长期贷款"
    AccountType.INVESTMENT -> "股票、基金、理财，只有余额"
    AccountType.RECEIVABLE -> "别人欠你的钱，只有余额"
    AccountType.PAYABLE -> "你欠别人的钱，只有余额"
    AccountType.FIXED_ASSET -> "房、车这类固定资产，只有余额"
    AccountType.VALUABLE -> "闲置的数码、家具等，按估值记"
}

private fun iconLabelFor(key: String): String = when (key) {
    "wallet" -> "钱包"
    "bank" -> "银行"
    "credit_card" -> "信用卡"
    "credit_pay" -> "信用支付"
    "loan" -> "网贷"
    "mortgage" -> "房贷车贷"
    "prepaid" -> "储值卡"
    "trending_up" -> "投资"
    "savings" -> "储蓄"
    "payments" -> "债务"
    "home" -> "房"
    "valuable" -> "数码"
    "favorite" -> "常用"
    "work" -> "工作"
    "transfer" -> "转账"
    "chat_wallet" -> "聊天钱包"
    else -> "其他"
}

/**
 * What is left to say about this cycle. There are three different situations behind a zero
 * bill, and calling all of them 本期已还清 is wrong:
 *
 * - money was spent inside this cycle (未出账)     -> it is spent, just not billed yet
 * - the card carries a debt from before this app  -> nothing here was billed to this cycle
 * - genuinely nothing owed and nothing spent      -> 已还清
 *
 * The middle one is the normal state right after importing from another app, where a balance
 * is written straight onto the account and no cycle is ever produced. Telling nine of those
 * "已还清" next to 已用 ¥12,500 is a contradiction on one line.
 */
private enum class BillPhase { Due, NotYetBilled, NoBill, Settled }

private fun phaseOf(bill: CreditCardBillSummary): BillPhase = when {
    bill.billedDueAmount.isPositive -> BillPhase.Due
    bill.unbilledAmount.isPositive -> BillPhase.NotYetBilled
    bill.totalDebt.isPositive -> BillPhase.NoBill
    else -> BillPhase.Settled
}

/** The one place that words a bill. Every caller goes through here so the three copies stay one. */
private fun billStatusText(
    bill: CreditCardBillSummary,
    currency: String,
    hideAmounts: Boolean,
    withAmount: Boolean,
): String {
    val dueDays = bill.daysUntilDue
    val dueText = bill.billedDueAmount.format(currency, hideAmount = hideAmounts)
    return when (phaseOf(bill)) {
        BillPhase.Due -> when {
            dueDays < 0 -> if (withAmount) "已逾期 ${-dueDays} 天，待还 $dueText" else "已逾期 ${-dueDays} 天"
            dueDays == 0L -> if (withAmount) "今天到期，待还 $dueText" else "今天到期"
            else -> if (withAmount) "$dueDays 天后待还 $dueText" else "$dueDays 天后还款"
        }
        BillPhase.NotYetBilled ->
            "本期未出账 " + bill.unbilledAmount.format(currency, hideAmount = hideAmounts)
        // Not "已还清": nothing was billed here at all, so there is nothing to have paid.
        BillPhase.NoBill -> "本期无账单"
        BillPhase.Settled -> "本期已还清"
    }
}

@Composable
private fun EditorSection(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        content()
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun EditorSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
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
