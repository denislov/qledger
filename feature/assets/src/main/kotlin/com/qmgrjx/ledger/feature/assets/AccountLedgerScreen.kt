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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.AccountType
import com.qmgrjx.ledger.core.model.Ledger
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.billTitleZh
import com.qmgrjx.ledger.core.model.nextAnnualFeeDate
import com.qmgrjx.ledger.core.ui.components.IconRegistry
import com.qmgrjx.ledger.core.ui.components.NeuCard
import com.qmgrjx.ledger.core.ui.components.NeuHeroCard
import com.qmgrjx.ledger.core.ui.theme.LocalFinanceColors
import com.qmgrjx.ledger.core.ui.theme.LocalNeuPalette
import java.time.YearMonth
import kotlinx.coroutines.launch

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
    var operationAccount by remember { mutableStateOf<Account?>(null) }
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
                            account.operationLabel()?.let { label ->
                                DropdownMenuItem(
                                    text = { Text(label) },
                                    onClick = { showMenu = false; operationAccount = account },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(if (account.type.isPhysicalAsset) "更新估值" else "余额校准") },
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
                                    text = "额度 ${state.effectiveLimit.format(account.currencyCode, hideAmount = state.hideAmounts)}",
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

                        state.sharedCredit?.let { shared ->
                            Text(
                                "授信组 · ${account.profile.creditGroup}（${shared.cardCount} 张卡）" +
                                    if (shared.differentLimits) " · 按最低额度计算" else "",
                                style = MaterialTheme.typography.labelSmall,
                                color = neu.onHeroMuted,
                            )
                        }
                        account.profile.annualFee?.let { fee ->
                            val next = account.profile.nextAnnualFeeDate(viewModel.today())
                            Text(
                                "年费 ${fee.format(state.currencyCode, hideAmount = state.hideAmounts)} · 预计 $next",
                                style = MaterialTheme.typography.labelSmall,
                                color = neu.onHeroMuted,
                            )
                        }
                        if (state.showsRevolvingLimit) {
                            val available = state.availableCredit
                            val availableRatio = (
                                available.scaled.toFloat() /
                                    state.effectiveLimit.scaled.toFloat()
                                ).coerceIn(0f, 1f)
                            val usedRatio = 1f - availableRatio
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = state.availableLabel,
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

            account.deposit?.takeUnless { account.isArchived }?.let { terms ->
                item(key = "deposit") {
                    DepositSummary(terms, account.currencyCode, state.hideAmounts, viewModel.today()) {
                        operationAccount = account
                    }
                }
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
                                        state.availableLabel,
                                        state.availableCredit.format(state.currencyCode, hideAmount = state.hideAmounts),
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
                        val thisMonth = AccountDateRange.forMonth(YearMonth.from(viewModel.today()))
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
                    accountDays(cycle.dayGroups, state.currencyCode, state.hideAmounts, editBill, viewModel.today())
                }
                else -> accountDays(state.dayGroups, state.currencyCode, state.hideAmounts, editBill, viewModel.today(), state.nextRecordDate)
            }
            if (state.hasMore) item(key = "more") {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    OutlinedButton(onClick = viewModel::loadMore) { Text("加载更早的流水") }
                }
            }
        }
    }

    operationAccount?.let { expected ->
        val context = androidx.compose.ui.platform.LocalContext.current.applicationContext
        AssetActionDialog(expected, state, viewModel.today(), onDismiss = { operationAccount = null }) { action ->
            operationAccount = null
            viewModel.applyAssetAction(expected, action) { message ->
                android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    if (showDates) {
        AccountDateRangeDialog(
            initial = state.dates ?: AccountDateRange.forMonth(YearMonth.from(viewModel.today())),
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

    if (showCalibrateDialog && account != null) {
        AccountValueDialog(account, state.hideAmounts, { showCalibrateDialog = false }, viewModel::calibrateBalance)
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
