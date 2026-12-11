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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.qmgrjx.ledger.core.domain.FxConverter
import com.qmgrjx.ledger.core.domain.isAccountReconciliation
import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.BillCycleStatus
import com.qmgrjx.ledger.core.model.Ledger
import com.qmgrjx.ledger.core.model.billTitleZh
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.RepaymentAmounts
import com.qmgrjx.ledger.core.model.editingFields
import com.qmgrjx.ledger.core.model.TransactionType
import com.qmgrjx.ledger.core.ui.components.IconRegistry
import com.qmgrjx.ledger.core.ui.components.NeuCard
import com.qmgrjx.ledger.core.ui.components.NeuHeroCard
import com.qmgrjx.ledger.core.ui.theme.LocalFinanceColors
import com.qmgrjx.ledger.core.ui.theme.LocalNeuPalette
import java.time.format.TextStyle
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AccountLedgerScreen(
    onBack: () -> Unit,
    onEditTransaction: (Long) -> Unit,
    onEditAccount: (Long) -> Unit,
    onOpenLoanPlan: (Long) -> Unit,
    onOpenStatistics: (Long, AccountActivitySelection) -> Unit,
    // Optional and trailing so the default keeps working for any caller that has no account in
    // hand. Passing the id here is what makes 记账 open the editor already on this account.
    onAddTransaction: (Long) -> Unit = { onEditTransaction(-1L) },
    modifier: Modifier = Modifier,
    viewModel: AccountDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val accountWriteError by viewModel.accountWriteError.collectAsStateWithLifecycle()
    AccountWriteErrorDialog(accountWriteError, viewModel::dismissWriteError)
    val financeColors = LocalFinanceColors.current
    val account = state.account
    val listState = rememberLazyListState()
    val scrollScope = rememberCoroutineScope()
    fun changeView(update: () -> Unit) {
        update()
        scrollScope.launch { listState.scrollToItem(0) }
    }
    var showDates by rememberSaveable { mutableStateOf(false) }
    var showLedgerPicker by remember { mutableStateOf(false) }

    var showMenu by remember { mutableStateOf(false) }
    var showCalibrateDialog by remember { mutableStateOf(false) }
    var showReconciliation by rememberSaveable { mutableStateOf(false) }
    var showExportConfirmation by rememberSaveable { mutableStateOf(false) }
    val startCsvExport = rememberAccountCsvExport(viewModel)
    var showRepayDialog by remember { mutableStateOf(false) }
    var showTransferDialog by remember { mutableStateOf(false) }

    val accent = Color(account?.colorArgb ?: 0xFF0E7C66)

    Column(modifier = modifier.fillMaxSize().navigationBarsPadding()) {
        TopAppBar(
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                }
            },
            title = {
                Column {
                    Text(
                        text = account?.name ?: "账户详情",
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    account?.let {
                        Text(
                            text = "${it.type.displayNameZh} · ${it.currencyCode}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            actions = {
                IconButton(
                    onClick = {
                        account?.let { onOpenStatistics(it.id, AccountActivitySelection(state.ledgerId, state.dates)) }
                    },
                    enabled = account != null,
                ) {
                    Icon(Icons.Rounded.BarChart, contentDescription = "账户统计")
                }
                IconButton(onClick = viewModel::toggleHideAmounts) {
                    Icon(
                        imageVector = if (state.hideAmounts) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = "隐藏金额",
                    )
                }
                if (account != null) Box {
                    IconButton(onClick = { showMenu = true }) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "更多")
                    }
                    DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("导出筛选流水") },
                            enabled = state.loaded && state.loadError == null,
                            onClick = {
                                showMenu = false
                                if (state.hideAmounts) showExportConfirmation = true else startCsvExport()
                            },
                        )
                        if (!account.isArchived) {
                            DropdownMenuItem(
                                text = { Text("编辑账户") },
                                onClick = {
                                    showMenu = false
                                    onEditAccount(account.id)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("余额校准") },
                                leadingIcon = { Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(20.dp)) },
                                onClick = {
                                    showMenu = false
                                    showCalibrateDialog = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("流水对账") },
                                onClick = { showMenu = false; showReconciliation = true },
                            )
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text("收起到已归档", color = MaterialTheme.colorScheme.error)
                                        Text(
                                            text = "账户不再计入净资产，随时可以恢复",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Rounded.Archive,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp),
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                },
                                onClick = {
                                    showMenu = false
                                    viewModel.archiveAccount()
                                    onBack()
                                },
                            )
                        }
                    }
                }
            },
        )

        if (!state.loaded || account == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (state.loaded) Text("找不到此账户") else CircularProgressIndicator()
            }
            return@Column
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "balance_hero") {
                val neu = LocalNeuPalette.current
                NeuHeroCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 22.dp,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color.White.copy(alpha = 0.20f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = IconRegistry.resolve(account.icon),
                                        contentDescription = null,
                                        tint = neu.onHero,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (state.isCreditCard) "当前欠款" else "当前余额",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = neu.onHeroMuted,
                                )
                            }
                            if (state.showsRevolvingLimit) {
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "额度 ${account.creditLimit.format(account.currencyCode, hideAmount = state.hideAmounts)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = neu.onHeroMuted,
                                    maxLines = 2,
                                )
                            }
                        }

                        Text(
                            text = if (state.isCreditCard) {
                                state.outstandingDebt.format(state.currencyCode, hideAmount = state.hideAmounts)
                            } else {
                                account.balance.format(state.currencyCode, hideAmount = state.hideAmounts)
                            },
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            color = neu.onHero,
                        )

                        if (state.showsRevolvingLimit) {
                            val available = state.creditBill?.availableCredit
                                ?: (account.creditLimit - state.outstandingDebt).let {
                                    if (it.isNegative) Money.ZERO else it
                                }
                            val availableRatio = (
                                available.scaled.toFloat() /
                                    account.creditLimit.scaled.toFloat()
                                ).coerceIn(0f, 1f)
                            val usedRatio = 1f - availableRatio
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "可用额度",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = neu.onHeroMuted,
                                )
                                Text(
                                    text = available.format(state.currencyCode, hideAmount = state.hideAmounts),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = if (usedRatio > 0.8f) neu.heroExpenseAccent else neu.onHero,
                                    maxLines = 1,
                                )
                            }
                            if (!state.hideAmounts) LinearProgressIndicator(
                                progress = { availableRatio },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = if (usedRatio > 0.8f) neu.heroExpenseAccent else neu.onHero,
                                trackColor = Color.Black.copy(alpha = 0.22f),
                                gapSize = 0.dp,
                                drawStopIndicator = {},
                            )
                        }

                    }
                }
            }

            if (!account.isArchived) item(key = "quick_actions") {
                QuickActionRow(
                    canAct = true,
                    canRepay = state.canRepay,
                    onRecord = { state.account?.let { onAddTransaction(it.id) } },
                    onRepay = { showRepayDialog = true },
                    onTransfer = { showTransferDialog = true },
                )
            }

            state.creditBill?.let { bill ->
                // A card whose 额度 was never filled in still gets a readable block:
                // we simply leave out 可用额度 instead of claiming a meaningless number.
                item(key = "credit_bill") {
                    NeuCard(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 16.dp,
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val loanRepayments = bill.loanRepayments
                            if (loanRepayments != null) {
                                Text("贷款还款记录", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                BillRow("累计偿还本金", loanRepayments.principal.format(state.currencyCode, hideAmount = state.hideAmounts))
                                for ((currency, costs) in loanRepayments.costsByCurrency) {
                                    if (costs.interest.isPositive) BillRow("已付利息 · $currency", costs.interest.format(currency, hideAmount = state.hideAmounts))
                                    if (costs.fee.isPositive) BillRow("已付手续费 · $currency", costs.fee.format(currency, hideAmount = state.hideAmounts))
                                }
                                TextButton(onClick = { onOpenLoanPlan(bill.account.id) }) { Text("贷款计划") }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = account?.type?.billTitleZh ?: "本期账单",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        // Not 已还清 when nothing was billed but a balance exists:
                                        // an imported account carries its debt in the balance and
                                        // never produces a cycle, so claiming a payment is a lie.
                                        text = when {
                                            bill.billedDueAmount.isPositive && bill.daysUntilDue > 0 -> "最早 ${bill.daysUntilDue} 天后到期"
                                            bill.billedDueAmount.isPositive && bill.daysUntilDue == 0L -> "最早今天到期"
                                            bill.billedDueAmount.isPositive -> "最早已逾期 ${-bill.daysUntilDue} 天"
                                            bill.unbilledAmount.isPositive -> "本期未出账"
                                            bill.totalDebt.isPositive -> "本期无账单"
                                            else -> "本期已还清"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = when {
                                            bill.billedDueAmount.isPositive && bill.daysUntilDue <= 0L ->
                                                financeColors.expense
                                            bill.billedDueAmount.isPositive -> MaterialTheme.colorScheme.primary
                                            bill.billedDueAmount.isZero && !bill.totalDebt.isPositive -> financeColors.income
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        maxLines = 2,
                                    )
                                }
                                BillRow(
                                    "已出账待还",
                                    bill.billedDueAmount.format(state.currencyCode, hideAmount = state.hideAmounts),
                                )
                                BillRow(
                                    "未出账消费",
                                    bill.unbilledAmount.format(state.currencyCode, hideAmount = state.hideAmounts),
                                )
                                if (bill.unassignedDebt.isPositive) {
                                    BillRow("未归期欠款", bill.unassignedDebt.format(state.currencyCode, hideAmount = state.hideAmounts))
                                }
                                if (bill.overpayment.isPositive) {
                                    BillRow("溢缴金额", bill.overpayment.format(state.currencyCode, hideAmount = state.hideAmounts))
                                }
                                if (state.showsRevolvingLimit) {
                                    BillRow(
                                        "可用额度",
                                        bill.availableCredit.format(state.currencyCode, hideAmount = state.hideAmounts),
                                    )
                                }
                                if (bill.billedDueAmount.isPositive) BillRow("最早还款日", bill.nextRepaymentDate.toString())
                                if (state.showsMissingLimitHint) {
                                    Text(
                                        text = "还没填这张卡的额度，填上就能看到可用额度还剩多少。",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item(key = "filters") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.isCreditCard) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(!state.showCycles, { changeView { viewModel.showCycles(false) } }, { Text("每日流水") })
                            FilterChip(state.showCycles, { changeView { viewModel.showCycles(true) } }, { Text("每期账单") })
                        }
                    }
                    if (!state.showCycles) {
                        val thisMonth = AccountDateRange.forMonth(YearMonth.now())
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(state.dates == null, { changeView { viewModel.setDates(null) } }, { Text("全部日期") })
                            FilterChip(state.dates == thisMonth, { changeView { viewModel.setDates(thisMonth) } }, { Text("本月") })
                            val custom = state.dates?.takeUnless { it == thisMonth }
                            FilterChip(custom != null, { showDates = true }, { Text(custom?.label() ?: "选择日期") })
                            if (account.scopeLedgerId == null && state.ledgers.isNotEmpty()) {
                                LedgerScopeMenu(
                                    ledgers = state.ledgers,
                                    selectedId = state.ledgerId,
                                    expanded = showLedgerPicker,
                                    onExpand = { showLedgerPicker = it },
                                    onSelect = { id -> changeView { viewModel.setLedger(id) } },
                                )
                            }
                        }
                    }
                    FlowFilterRow(state.flowFilter) { filter -> changeView { viewModel.setFlowFilter(filter) } }
                }
            }

            val cycles = state.billingCycles
            val editBill = onEditTransaction.takeUnless { account.isArchived }
            when {
                state.loadError != null -> item(key = "load_error") {
                    Column {
                        Text("暂时无法读取账户流水")
                        TextButton(onClick = viewModel::retryHistory) { Text("重试") }
                    }
                }
                cycles?.isEmpty() == true || (cycles == null && state.dayGroups.isEmpty()) -> item(key = "empty") {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(when {
                            state.hasMore -> "已加载的流水中没有符合筛选的记录"
                            state.flowFilter != FlowFilter.ALL -> "所选范围没有${state.flowFilter.label}记录"
                            else -> "所选范围没有账单"
                        })
                        if (state.flowFilter != FlowFilter.ALL && state.totalRecordCount > 0) {
                            TextButton(onClick = { changeView { viewModel.setFlowFilter(FlowFilter.ALL) } }) { Text("查看全部方向") }
                        }
                    }
                }
                cycles != null -> cycles.forEach { cycle ->
                    item(key = "cycle_${cycle.dateRange}") {
                        CycleHeader(cycle, state.currencyCode, state.hideAmounts)
                    }
                    accountDays(cycle.dayGroups, state.currencyCode, state.hideAmounts, editBill)
                }
                else -> accountDays(state.dayGroups, state.currencyCode, state.hideAmounts, editBill, state.nextRecordDate)
            }
            if (state.hasMore) item(key = "more") {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    OutlinedButton(onClick = viewModel::loadMore) { Text("加载更早的流水") }
                }
            }
        }
    }

    if (showDates) {
        AccountDateRangeDialog(
            initial = state.dates ?: AccountDateRange.forMonth(YearMonth.now()),
            onDismiss = { showDates = false },
            onApply = { dates ->
                showDates = false
                changeView { viewModel.setDates(dates) }
            },
        )
    }

    if (showRepayDialog && account != null) {
        RepayDialog(
            account = account,
            state = state,
            onDismiss = { showRepayDialog = false },
            onConfirm = { fromAccountId, amounts, requestId ->
                viewModel.repay(fromAccountId, amounts, requestId)
                showRepayDialog = false
            },
        )
    }

    if (showTransferDialog && account != null) {
        TransferDialog(
            account = account,
            state = state,
            onDismiss = { showTransferDialog = false },
            onConfirm = { targetId, amount, fee, note ->
                viewModel.transferTo(targetId, amount, note, fee)
                showTransferDialog = false
            },
        )
    }

    if (showExportConfirmation) {
        AlertDialog(
            onDismissRequest = { showExportConfirmation = false },
            title = { Text("导出筛选流水") },
            text = { Text("CSV 文件包含当前筛选下的全部流水及实际金额和余额。") },
            confirmButton = {
                TextButton(onClick = { showExportConfirmation = false; startCsvExport() }) { Text("选择保存位置") }
            },
            dismissButton = { TextButton(onClick = { showExportConfirmation = false }) { Text("取消") } },
        )
    }
    if (showReconciliation && account?.isArchived == false) {
        AccountReconciliationDialog(account.currencyCode, state.hideAmounts, onDismiss = { showReconciliation = false },
            onPreview = viewModel::previewReconciliation, onConfirm = viewModel::confirmReconciliation)
    }

    if (showCalibrateDialog) {
        val acc = account
        var input by remember(acc?.id, acc?.balance) {
            mutableStateOf(acc?.balance?.formatPlain(2) ?: "0")
        }
        AlertDialog(
            onDismissRequest = { showCalibrateDialog = false },
            title = { Text("余额校准") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "系统会生成一笔「余额校准」差额流水，保证账务可追溯。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        label = { Text("实际余额 (${state.currencyCode})") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val target = Money.parse(input)
                    if (target != null) {
                        viewModel.calibrateBalance(target)
                        showCalibrateDialog = false
                    }
                }) { Text("确认校准") }
            },
            dismissButton = {
                TextButton(onClick = { showCalibrateDialog = false }) { Text("取消") }
            },
        )
    }
}

/**
 * 记账 / 还款 / 转账, one tap each. The cell labels are two characters wide and share the row
 * evenly, so nothing scrolls sideways or gets clipped even at font_scale 1.3.
 */
@Composable
private fun QuickActionRow(
    canAct: Boolean,
    canRepay: Boolean,
    onRecord: () -> Unit,
    onRepay: () -> Unit,
    onTransfer: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            QuickAction(
                icon = Icons.Rounded.Add,
                label = "记账",
                enabled = canAct,
                modifier = Modifier.weight(1f),
                onClick = onRecord,
            )
            QuickAction(
                icon = Icons.Rounded.Payments,
                label = "还款",
                enabled = canAct && canRepay,
                modifier = Modifier.weight(1f),
                onClick = onRepay,
            )
            QuickAction(
                icon = Icons.Rounded.SwapHoriz,
                label = "转账",
                enabled = canAct,
                modifier = Modifier.weight(1f),
                onClick = onTransfer,
            )
        }
    }
}

@Composable
private fun QuickAction(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val tint = if (enabled) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowFilterRow(selected: FlowFilter, onSelect: (FlowFilter) -> Unit) {
    // Wraps onto a second line at a larger text size instead of pushing off the right edge.
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        FlowFilter.entries.forEach { filter ->
            val isSelected = selected == filter
            Surface(
                onClick = { onSelect(filter) },
                shape = RoundedCornerShape(9.dp),
                color = if (isSelected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
            ) {
                Text(
                    text = filter.label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
    }
}

/** The statement-cycle header: cycle name, span, amount and whether it is settled. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CycleHeader(cycle: AccountCycleGroup, currencyCode: String, hideAmounts: Boolean) {
    val financeColors = LocalFinanceColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = cycle.label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.width(8.dp))
            CycleBadge(cycle.status, cycle.isCurrentStatement)
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = cycle.dateRange,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            Text(
                text = "账单 ${cycle.billAmount.format(currencyCode, hideAmount = hideAmounts)}",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
            if (cycle.dueAmount.isPositive && cycle.status != BillCycleStatus.UNBILLED) {
                Text(
                    text = "待还 ${cycle.dueAmount.format(currencyCode, hideAmount = hideAmounts)}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = financeColors.expense,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun CycleBadge(status: BillCycleStatus, isCurrent: Boolean) {
    val financeColors = LocalFinanceColors.current
    val container: Color
    val content: Color
    when (status) {
        BillCycleStatus.PENDING, BillCycleStatus.PARTIAL, BillCycleStatus.OVERDUE -> {
            container = MaterialTheme.colorScheme.errorContainer
            content = MaterialTheme.colorScheme.onErrorContainer
        }
        BillCycleStatus.PAID -> {
            container = financeColors.income.copy(alpha = 0.16f)
            content = financeColors.income
        }
        BillCycleStatus.UNBILLED -> {
            container = MaterialTheme.colorScheme.surfaceContainerHighest
            content = MaterialTheme.colorScheme.onSurfaceVariant
        }
    }
    val text = if (isCurrent) "${status.label} · 本期" else status.label
    Surface(shape = RoundedCornerShape(8.dp), color = container) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = content,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.accountDays(
    groups: List<AccountDayGroup>,
    currencyCode: String,
    hideAmounts: Boolean,
    onEditTransaction: ((Long) -> Unit)?,
    nextRecordDate: LocalDate? = null,
) {
    groups.forEach { group ->
        item(key = "date_${group.date.toEpochDay()}", contentType = "day") {
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                val date = group.date
                val weekday = date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.CHINA)
                val year = if (date.year == LocalDate.now().year) "" else "${date.year}年"
                Text("$year${date.monthValue}月${date.dayOfMonth}日 $weekday",
                    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                if (group.inflow.isPositive) {
                    Text("入 ${group.inflow.format(currencyCode, hideAmount = hideAmounts)}",
                        style = MaterialTheme.typography.labelMedium)
                }
                if (group.outflow.isPositive) {
                    Text("出 ${group.outflow.format(currencyCode, hideAmount = hideAmounts)}",
                        style = MaterialTheme.typography.labelMedium)
                }
                if (date == nextRecordDate) {
                    Text("已加载小计", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        items(group.records, key = { it.detail.transaction.id }, contentType = { "bill" }) { record ->
            NeuCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 12.dp) {
                AccountRecordRow(record, currencyCode, hideAmounts, onEditTransaction?.let { edit ->
                    { edit(record.detail.transaction.id) }
                })
            }
        }
    }
}

@Composable
private fun LedgerScopeMenu(
    ledgers: List<Ledger>, selectedId: Long?, expanded: Boolean,
    onExpand: (Boolean) -> Unit, onSelect: (Long?) -> Unit,
) {
    val label = selectedId?.let { id -> ledgers.firstOrNull { it.id == id }?.name ?: "指定账本" } ?: "全部账本"
    Box {
        TextButton(onClick = { onExpand(true) }) { Text(label) }
        DropdownMenu(expanded = expanded, onDismissRequest = { onExpand(false) }) {
            DropdownMenuItem(text = { Text("全部账本") }, onClick = {
                onExpand(false)
                onSelect(null)
            })
            ledgers.forEach { ledger ->
                DropdownMenuItem(text = { Text(ledger.name) }, onClick = {
                    onExpand(false)
                    onSelect(ledger.id)
                })
            }
        }
    }
}

/**
 * Repay the card from the card's own page.
 *
 * All four figures come from the existing bill summary: 本期账单 is the gross spend of the live
 * cycle, 待还 is what CreditCardBillCalculator says is still owed, and the preview quotes the new
 * 待还 after this payment. The accounting itself is Phase2FinanceEngine.repayCreditCard.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RepayDialog(
    account: Account,
    state: AccountDetailUiState,
    onDismiss: () -> Unit,
    onConfirm: (fromAccountId: Long, amounts: RepaymentAmounts, requestId: String) -> Unit,
) {
    val bill = state.creditBill
    val loan = account.type.editingFields.loan
    val requestId = rememberSaveable(account.id) { UUID.randomUUID().toString() }
    val payableFrom = remember(state.pickerAccounts) {
        state.pickerAccounts.filter { it.id != account.id && !it.type.isLiability }
    }
    var fromId by remember(account.id) { mutableStateOf(payableFrom.firstOrNull()?.id) }
    val suggested = (bill?.billedDueAmount ?: Money.ZERO).takeIf { it.isPositive }
        ?: bill?.totalDebt?.takeIf { it.isPositive }
        ?: Money.ZERO
    // With 隐藏金额 on, pre-filling the real figure would leak it straight back through the
    // text field, so the user types it themselves; the row figures above stay masked.
    val from = payableFrom.firstOrNull { it.id == fromId }
    var amountInput by rememberSaveable(account.id) {
        mutableStateOf(if (!state.hideAmounts && from?.currencyCode == account.currencyCode && suggested.isPositive) suggested.formatPlain(4) else "")
    }
    var interestInput by rememberSaveable(account.id) { mutableStateOf("") }
    var feeInput by rememberSaveable(account.id) { mutableStateOf("") }
    val amount = if (loan && amountInput.isBlank()) Money.ZERO else Money.parse(amountInput)?.takeIf { !it.isNegative }
    val interest = if (interestInput.isBlank()) Money.ZERO else Money.parse(interestInput)?.takeUnless { it.isNegative }
    val fee = if (feeInput.isBlank()) Money.ZERO else Money.parse(feeInput)?.takeUnless { it.isNegative }
    val amounts = if (amount != null && interest != null && fee != null) RepaymentAmounts(amount, interest, fee) else null
    val total = amounts?.let { runCatching { it.total }.getOrNull() }
    val crossCurrency = from != null && !from.currencyCode.equals(account.currencyCode, ignoreCase = true)
    val converted = amount?.let {
        if (crossCurrency) FxConverter.convert(it, from.currencyCode, account.currencyCode, state.fxRates) else it
    }
    val billedDue = bill?.billedDueAmount ?: Money.ZERO
    val remaining = converted?.let { paid ->
        maxOf(state.outstandingDebt - paid, Money.ZERO)
    } ?: state.outstandingDebt

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "还款 · ${account.name}", maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            // Scrolls inside the dialog instead of growing past the screen at font_scale 1.3.
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (bill != null && !loan) {
                    BillRow(
                        "本期账单",
                        state.currentCycleSpend.format(account.currencyCode, hideAmount = state.hideAmounts),
                    )
                }
                // 待还 only earns that name when there is a closed statement still open. A
                // fully-paid statement leaves 待还 at ¥0.00 while unbilled spend and any
                // carried balance still owe money, so the row switches to 当前欠款.
                if (billedDue.isPositive && !loan) {
                    BillRow(
                        "待还",
                        billedDue.format(account.currencyCode, hideAmount = state.hideAmounts),
                    )
                } else {
                    BillRow(
                        "当前欠款",
                        state.outstandingDebt.format(account.currencyCode, hideAmount = state.hideAmounts),
                    )
                }
                if (state.showsRevolvingLimit) {
                    BillRow(
                        "可用额度",
                        (bill?.availableCredit ?: Money.ZERO).format(account.currencyCode, hideAmount = state.hideAmounts),
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                Text("从哪个账户扣款", style = MaterialTheme.typography.labelMedium)
                if (payableFrom.isEmpty()) {
                    Text(
                        text = if (account.scopeLedgerId != null) {
                            "这个账户在独立账本里。还款只会记在本账本，所以只能选本账本的账户——先去那个账本加一个扣款账户。"
                        } else {
                            "还没有可以扣款的账户，先在「资产」里加一个储蓄卡或电子钱包。"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        payableFrom.forEach { acc ->
                            FilterChip(
                                selected = fromId == acc.id,
                                onClick = {
                                    if (from?.currencyCode != acc.currencyCode) {
                                        amountInput = ""
                                        interestInput = ""
                                        feeInput = ""
                                    }
                                    fromId = acc.id
                                },
                                label = { Text(text = acc.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = amountInput,
                    onValueChange = { amountInput = it },
                    label = { Text("${if (loan) "偿还本金" else "还款金额"}（${from?.currencyCode ?: account.currencyCode}）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (loan) {
                    OutlinedTextField(interestInput, { interestInput = it }, label = { Text("利息（选填）") }, singleLine = true)
                    OutlinedTextField(feeInput, { feeInput = it }, label = { Text("手续费（选填）") }, singleLine = true)
                }
                if (from != null && total != null) {
                    Text(
                        text = "从「${from.name}」扣 ${total.format(from.currencyCode, hideAmount = state.hideAmounts)}，" +
                            "${account.name}剩余欠款 " +
                            remaining.format(account.currencyCode, hideAmount = state.hideAmounts),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (crossCurrency && converted != null) {
                        val rate = FxConverter.resolveRate(from.currencyCode, account.currencyCode, state.fxRates)
                            .stripTrailingZeros().toPlainString()
                        Text(
                            text = "两个账户币种不同，按 1 ${from.currencyCode} ≈ $rate ${account.currencyCode} " +
                                "折算为 ${converted.format(account.currencyCode, hideAmount = state.hideAmounts)} 入账。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = from != null && amounts != null && total?.isPositive == true && converted != null &&
                    (if (loan) converted <= state.outstandingDebt && (!amounts.principal.isPositive || converted.isPositive) else converted.isPositive),
                onClick = { if (from != null && amounts != null) onConfirm(from.id, amounts, requestId) },
            ) { Text("确认还款") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

/**
 * Transfer between the account being viewed and any other account. Mirrors the editor's
 * TRANSFER branch: amount in the outgoing currency, target amount converted with FxConverter,
 * and the same account can never sit on both sides.
 *
 * The fee is optional and defaults to empty, because most transfers cost nothing. When it is
 * filled in, the outgoing account is charged amount + fee while the incoming account receives
 * amount -- that split already lives in BalanceDeltaCalculator, this dialog only supplies the
 * number. Yimu's own transfer sheet has the same field on the same place, and 53 of the 81
 * transfers in a real export carry a fee, so a person migrating a loan repayment would otherwise
 * see the card drop more than the amount they typed, with nowhere to record the difference.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TransferDialog(
    account: Account,
    state: AccountDetailUiState,
    onDismiss: () -> Unit,
    onConfirm: (targetAccountId: Long, amount: Money, fee: Money, note: String) -> Unit,
) {
    val candidates = remember(state.pickerAccounts) { state.pickerAccounts.filter { it.id != account.id } }
    var targetId by remember(account.id) { mutableStateOf(candidates.firstOrNull()?.id) }
    var amountInput by remember(account.id) { mutableStateOf("") }
    var feeInput by remember(account.id) { mutableStateOf("") }
    var noteInput by remember(account.id) { mutableStateOf("") }

    val target = candidates.firstOrNull { it.id == targetId }
    val amount = Money.parse(amountInput)?.takeIf { it.isPositive }
    // A fee can be entered but never negative: unlike a balance calibration there is no
    // "discount" reading of a transfer fee, so a minus sign is a typo, not an intent.
    val fee = Money.parse(feeInput)?.takeIf { it.isPositive } ?: Money.ZERO
    val totalOut = amount?.let { it + fee }
    val crossCurrency = target != null && !target.currencyCode.equals(account.currencyCode, ignoreCase = true)
    val converted = amount?.let { amt ->
        target?.let { to ->
            if (crossCurrency) {
                FxConverter.convert(amt, account.currencyCode, to.currencyCode, state.fxRates)
            } else {
                amt
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "转账 · ${account.name}", maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                BillRow(
                    "转出",
                    "${account.name} · ${account.balance.format(account.currencyCode, hideAmount = state.hideAmounts)}",
                )

                Text("转到哪个账户", style = MaterialTheme.typography.labelMedium)
                if (candidates.isEmpty()) {
                    Text(
                        text = if (account.scopeLedgerId != null) {
                            "这个账户在独立账本里。转账只会记在本账本，所以只能选本账本的账户。"
                        } else {
                            "还没有其他账户可以转入，先去「资产」里加一个。"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        candidates.forEach { acc ->
                            FilterChip(
                                selected = targetId == acc.id,
                                onClick = { targetId = acc.id },
                                label = { Text(text = acc.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = amountInput,
                    onValueChange = { amountInput = it },
                    label = { Text("转出金额（${account.currencyCode}）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = feeInput,
                    onValueChange = { feeInput = it },
                    label = { Text("手续费（可选，${account.currencyCode}）") },
                    supportingText = if (feeInput.isNotBlank() && fee.isZero) {
                        { Text("填一个大于 0 的数，不用就留空") }
                    } else {
                        null
                    },
                    isError = feeInput.isNotBlank() && fee.isZero,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = noteInput,
                    onValueChange = { noteInput = it },
                    label = { Text("备注（可不填）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (target != null && amount != null) {
                    Text(
                        // The fee is spelled out on its own line rather than added into the
                        // amount: 503 is the number that appears on the card, 500 is the number
                        // that arrives, and a person checking their statement needs both.
                        text = buildString {
                            append("从「${account.name}」转 ")
                            append(amount.format(account.currencyCode, hideAmount = state.hideAmounts))
                            append(" 到「${target.name}」")
                            if (fee.isPositive && totalOut != null) {
                                append("，手续费 ")
                                append(fee.format(account.currencyCode, hideAmount = state.hideAmounts))
                                append("。")
                                append(account.name)
                                append("共扣 ")
                                append(totalOut.format(account.currencyCode, hideAmount = state.hideAmounts))
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (crossCurrency && converted != null) {
                        val rate = FxConverter.resolveRate(account.currencyCode, target.currencyCode, state.fxRates)
                            .stripTrailingZeros().toPlainString()
                        Text(
                            text = "转入账户是 ${target.currencyCode}，按 1 ${account.currencyCode} ≈ $rate " +
                                "${target.currencyCode} 到账 " +
                                converted.format(target.currencyCode, hideAmount = state.hideAmounts) + "。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = target != null && amount != null && !(feeInput.isNotBlank() && fee.isZero),
                onClick = { if (target != null && amount != null) onConfirm(target.id, amount, fee, noteInput) },
            ) { Text("确认转账") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
private fun BillRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f, fill = false),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
        )
    }
}

@Composable
private fun AccountRecordRow(
    record: AccountRecord,
    currencyCode: String,
    hideAmounts: Boolean,
    onClick: (() -> Unit)?,
) {
    val financeColors = LocalFinanceColors.current
    val tx = record.detail.transaction

    val iconColor = when (tx.type) {
        TransactionType.TRANSFER, TransactionType.REPAYMENT -> financeColors.transfer
        TransactionType.BALANCE_ADJUSTMENT -> MaterialTheme.colorScheme.secondary
        else -> record.detail.category?.let { Color(it.colorArgb) } ?: MaterialTheme.colorScheme.primary
    }
    val iconKey = when (tx.type) {
        TransactionType.TRANSFER, TransactionType.REPAYMENT -> "transfer"
        TransactionType.BALANCE_ADJUSTMENT -> "tune"
        else -> record.detail.category?.icon
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = onClick != null) { onClick?.invoke() }
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(iconColor.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = IconRegistry.resolve(iconKey),
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(20.dp),
            )
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = record.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val time = Instant.ofEpochMilli(tx.occurredAtEpochMs).atZone(ZoneId.systemDefault()).format(ACCOUNT_ROW_TIME)
            val subtitle = record.subtitle.takeIf { it.isNotBlank() && (!tx.isAccountReconciliation || !hideAmounts) }
            val detailLine = listOfNotNull(time, record.detail.ledger?.name, subtitle)
            Text(
                text = detailLine.joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(Modifier.width(8.dp))

        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = record.delta.format(
                    currencyCode = currencyCode,
                    showSign = record.delta.isPositive,
                    hideAmount = hideAmounts,
                ),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = when (record.direction) {
                    RecordDirection.IN -> financeColors.income
                    RecordDirection.OUT -> financeColors.expense
                    RecordDirection.NEUTRAL -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            if (!tx.originalCurrency.equals(currencyCode, ignoreCase = true)) {
                Text(
                    text = tx.originalAmount.format(tx.originalCurrency, hideAmount = hideAmounts),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            record.balanceAfter?.let { balance ->
                Text(
                    text = "余额 ${balance.format(currencyCode, hideAmount = hideAmounts)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }

        if (onClick != null) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = "查看这笔",
                tint = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

private val ACCOUNT_ROW_TIME = DateTimeFormatter.ofPattern("HH:mm")
