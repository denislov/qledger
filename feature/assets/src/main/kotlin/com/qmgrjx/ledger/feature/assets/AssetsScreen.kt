package com.qmgrjx.ledger.feature.assets

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
            // Two columns, as the reference app draws it: what you have on the left, what it is
            // made of on the right. The amount shrinks rather than wrapping or losing digits.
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
                        // The two figures sit next to the amount while there is room for both,
                        // and switch to label-over-value when there is not: that makes the right
                        // column about 60dp narrower, which is what the amount needs to keep all
                        // its digits. Nothing here may shrink the money below its smallest size
                        // and let the end be clipped away.
                        BoxWithConstraints {
                            val dense = maxWidth < 300.dp
                            Row(verticalAlignment = Alignment.Bottom) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        // On a 360dp phone at font_scale 1.3 this label plus the eye are
                                        // wider than the column the amount needs, so the label gives way
                                        // first: it may end in "…", the money may not.
                                        Text(
                                            text = "净资产(${state.overview.baseCurrency})",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false),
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
                                    // No currency symbol: the label already says which currency this
                                    // is, and the one number in the app that must never be cut short
                                    // needs every pixel of the column.
                                    NetWorthAmount(
                                        text = state.overview.netWorth.format(
                                            currencyCode = state.overview.baseCurrency,
                                            showSymbol = false,
                                            hideAmount = state.hideAmounts,
                                        ),
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                val assetsText = state.overview.totalAssets.format(
                                    state.overview.baseCurrency,
                                    showSymbol = false,
                                    hideAmount = state.hideAmounts,
                                )
                                val liabilitiesText = state.overview.totalLiabilities.format(
                                    state.overview.baseCurrency,
                                    showSymbol = false,
                                    hideAmount = state.hideAmounts,
                                )
                                Column(horizontalAlignment = Alignment.End) {
                                    if (dense) {
                                        Text(
                                            text = "总资产",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Text(
                                            text = assetsText,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = financeColors.income,
                                            maxLines = 1,
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = "负资产",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Text(
                                            text = liabilitiesText,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = financeColors.expense,
                                            maxLines = 1,
                                        )
                                    } else {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = "总资产",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = assetsText,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = financeColors.income,
                                                maxLines = 1,
                                            )
                                        }
                                        Spacer(Modifier.height(4.dp))
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = "负资产",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = liabilitiesText,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = financeColors.expense,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }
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
            orderedAssetGroups(state.overview.groupedAccounts).forEach { (groupTitle, accounts) ->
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
                                    // The count rides in the title of a collapsed group, the way the
                                    // reference app does it, and is dropped once the rows are visible —
                                    // the reader can count them, and the header stays one line.
                                    Text(
                                        text = if (isCollapsed) "$groupTitle（${accounts.size}）" else groupTitle,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    // "计入净资产" is the default and says nothing, so the line only
                                    // appears when some account here is actually left out of the total.
                                    if (excludedCount > 0) {
                                        Text(
                                            text = "其中 $excludedCount 个不计入净资产",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.outline,
                                        )
                                    }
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
                                        // "›" when closed and "⌄" when open, as the reference app
                                        // draws them: the pair reads as "there is more this way".
                                        imageVector = if (isCollapsed) {
                                            Icons.AutoMirrored.Rounded.KeyboardArrowRight
                                        } else {
                                            Icons.Rounded.ExpandMore
                                        },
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
                                // No rule between rows: the reference app separates them with
                                // whitespace alone, and the row already carries an icon and a
                                // right-aligned amount to anchor the eye.
                                accounts.forEach { acc ->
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
                    text = "归档的账户不计入净资产，流水都还在，恢复后回到原分组。",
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
                        text = "还没有垫付记录。记支出时打开「标记报销」就会到这里。",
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
                        text = "还没有借贷。朋友间借钱、向机构借款都记在这里。",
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
/**
 * Prints one line of money at the largest size that fits the width it was given.
 *
 * The asset banner shares its row with 总资产 / 负资产, so the column left for the amount depends
 * on two numbers the app does not control: the text scale, and how many digits the reader has.
 * A seven-figure net worth at font_scale 1.3 is wider than that column, and the two outcomes a
 * fixed style offers are both wrong — a wrapped amount, or one ending in "…". So the amount is
 * measured and the style steps down a point at a time until it fits, bottoming out at 14sp.
 */
@Composable
private fun NetWorthAmount(text: String, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val base = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold)
    BoxWithConstraints(modifier = modifier) {
        val widthPx = with(density) { maxWidth.toPx() }
        val fitted = remember(text, widthPx, base, measurer) {
            var size = base.fontSize
            var widest = measurer.measure(text, base, maxLines = 1).size.width
            while (widest > widthPx && size.value > 14f) {
                size = (size.value - 1f).sp
                widest = measurer.measure(text, base.copy(fontSize = size), maxLines = 1).size.width
            }
            base.copy(fontSize = size)
        }
        Text(text = text, style = fitted, maxLines = 1, softWrap = false)
    }
}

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
                // No chevron: the whole row opens the account, and an arrow next to a number
                // that is itself the widest thing on the row only narrows the name.
                Text(
                    text = account.balance.format(account.currencyCode, showSymbol = false, hideAmount = hideAmounts),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (account.balance.isNegative) financeColors.expense else financeColors.income,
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
    var showTypePicker by remember { mutableStateOf(false) }
    var showIconPicker by remember { mutableStateOf(false) }
    var showColorPicker by remember { mutableStateOf(false) }
    var showCurrencyPicker by remember { mutableStateOf(false) }
    /** Which row is currently open for typing. Null means no number dialog is up. */
    var typing by remember { mutableStateOf<TypingField?>(null) }

    val summary = draftSummary(
        name = name,
        type = type,
        currency = currency,
        balance = balanceFromInput(balanceStr, owed),
        limit = Money.parseOrZero(limitStr),
        billDay = billDaySaved,
        repayDay = repayDaySaved,
        hasStatement = hasStatement,
        pinned = pinned,
    )

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // × / ✓ instead of two buttons at the bottom: the answer to this form is one of two
            // things, and neither should need a scroll to reach.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "关闭", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (initial == null) "新增账户" else "编辑账户",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    // What this will be saved as, on one line, instead of a block at the bottom:
                    // it answers "did I get it right" without adding a screen of height.
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(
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
                ) {
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = "保存",
                        tint = if (name.isNotBlank() && dayFieldsOk) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        },
                    )
                }
            }

            EditorCard {
                EditorTextRow(
                    label = "名称",
                    value = name,
                    onValueChange = { name = it },
                    placeholder = "招商银行储蓄卡",
                )
                EditorDivider()
                EditorTextRow(
                    label = if (owed) "欠款" else "余额",
                    value = balanceStr,
                    onValueChange = { balanceStr = it },
                    placeholder = if (owed) "还欠多少，还清了填 0" else "现在有多少",
                )
                EditorDivider()
                EditorValueRow(
                    label = "类型",
                    value = type.displayNameZh,
                    onClick = { showTypePicker = true },
                )
            }

            if (hasStatement) {
                EditorCard {
                    EditorValueRow(
                        label = limitLabelShortFor(type),
                        value = limitStr,
                        placeholder = "不填",
                        onClick = { typing = TypingField.Limit },
                    )
                    EditorDivider()
                    EditorValueRow(
                        label = "账单日",
                        value = billDayStr,
                        placeholder = "不填按 $DEFAULT_BILLING_DAY 号",
                        isError = billDayBad,
                        onClick = { typing = TypingField.BillDay },
                    )
                    EditorDivider()
                    EditorValueRow(
                        label = "还款日",
                        value = repayDayStr,
                        placeholder = "不填按 $DEFAULT_REPAYMENT_DAY 号",
                        isError = repayDayBad,
                        onClick = { typing = TypingField.RepayDay },
                    )
                }
            }

            EditorCard {
                EditorValueRow(
                    label = "图标",
                    value = iconLabelFor(effectiveIcon),
                    onClick = { showIconPicker = true },
                    leading = {
                        Icon(
                            imageVector = IconRegistry.resolve(effectiveIcon),
                            contentDescription = null,
                            modifier = Modifier.size(22.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                )
                EditorDivider()
                EditorValueRow(
                    label = "颜色",
                    value = "",
                    onClick = { showColorPicker = true },
                    leading = {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(Color(colorArgb)),
                        )
                    },
                )
                EditorDivider()
                EditorValueRow(
                    label = "币种",
                    value = currency,
                    onClick = { showCurrencyPicker = true },
                )
            }

            EditorCard {
                EditorSwitchRow(title = "置顶", checked = pinned, onCheckedChange = { pinned = it })
                EditorDivider()
                EditorSwitchRow(
                    title = "计入净资产",
                    checked = includeNetWorth,
                    onCheckedChange = { includeNetWorth = it },
                )
            }

            if (onArchive != null) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    TextButton(onClick = onArchive) {
                        Text("归档这个账户", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }

    if (showTypePicker) {
        AccountTypePickerDialog(
            selected = type,
            onDismiss = { showTypePicker = false },
            onPick = { option ->
                type = option
                // Follow the new type's colour until the user chooses one.
                if (!colorPicked) colorArgb = AssetsViewModel.defaultColorFor(option)
                // Only into an empty box, and only for a type that actually has a statement: the
                // suggestion is a starting point, not a stored value.
                option.suggestedBillingDay?.let { if (billDayStr.isBlank()) billDayStr = it.toString() }
                option.suggestedRepaymentDay?.let { if (repayDayStr.isBlank()) repayDayStr = it.toString() }
                showTypePicker = false
            },
        )
    }

    if (showIconPicker) {
        IconPickerDialog(
            selected = effectiveIcon,
            onDismiss = { showIconPicker = false },
            onPick = { key ->
                iconKey = if (key == effectiveIcon) "" else key
                showIconPicker = false
            },
        )
    }

    if (showColorPicker) {
        ColorPickerDialog(
            selected = colorArgb,
            onDismiss = { showColorPicker = false },
            onPick = { color ->
                colorArgb = color
                colorPicked = true
                showColorPicker = false
            },
        )
    }

    if (showCurrencyPicker) {
        CurrencyPickerDialog(
            selected = currency,
            onDismiss = { showCurrencyPicker = false },
            onPick = { code ->
                currency = code
                showCurrencyPicker = false
            },
        )
    }

    typing?.let { field ->
        NumberEntryDialog(
            field = field,
            initial = when (field) {
                TypingField.Limit -> limitStr
                TypingField.BillDay -> billDayStr
                TypingField.RepayDay -> repayDayStr
            },
            currency = currency,
            limitLabel = limitLabelFor(type),
            onDismiss = { typing = null },
            onConfirm = { raw ->
                when (field) {
                    TypingField.Limit -> limitStr = raw
                    TypingField.BillDay -> billDayStr = raw
                    TypingField.RepayDay -> repayDayStr = raw
                }
                typing = null
            },
        )
    }
}

/** The three rows that open the number keypad. One enum keeps their state in one place. */
private enum class TypingField { Limit, BillDay, RepayDay }

@Composable
private fun EditorCard(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        content()
    }
}

@Composable
private fun EditorDivider() {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
}

/**
 * A label on the left and an editable value on the right, in one line.
 *
 * The label is not a floating caption above a box: the value is where the user is looking, and a
 * box drawn around every field turns six settings into six form controls.
 */
@Composable
private fun EditorTextRow(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(end = 16.dp),
        )
        Box(modifier = Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** A label on the left, the current value and an arrow on the right. Tapping opens a picker. */
@Composable
private fun EditorValueRow(
    label: String,
    value: String,
    onClick: () -> Unit,
    placeholder: String? = null,
    isError: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
) {
    val shown = value.ifBlank { placeholder.orEmpty() }
    val focus = LocalFocusManager.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "修改$label") {
                // The name row is an inline text field and keeps focus until something takes it.
                // Without this the keyboard stays up under a picker the user just opened.
                focus.clearFocus()
                onClick()
            }
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(end = 16.dp),
        )
        Spacer(Modifier.weight(1f))
        if (leading != null) {
            leading()
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = shown,
            style = MaterialTheme.typography.bodyMedium,
            color = when {
                isError -> MaterialTheme.colorScheme.error
                value.isBlank() -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun EditorSwitchRow(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/**
 * One number at a time, in a box that holds nothing else.
 *
 * A day is refused here rather than on the row: 29–31 cannot be stored (the cycle is calculated
 * with 1..28), and a number the user typed must never come back different, so the only place to
 * say so is before it is accepted.
 */
@Composable
private fun NumberEntryDialog(
    field: TypingField,
    initial: String,
    currency: String,
    limitLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var input by remember { mutableStateOf(initial) }
    val trimmed = input.trim()
    val asDay = trimmed.toIntOrNull()
    val bad = when (field) {
        TypingField.Limit -> false
        TypingField.BillDay, TypingField.RepayDay ->
            trimmed.isNotEmpty() && (asDay == null || asDay !in 1..28)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                when (field) {
                    TypingField.Limit -> limitLabel
                    TypingField.BillDay -> "账单日"
                    TypingField.RepayDay -> "还款日"
                },
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    singleLine = true,
                    isError = bad,
                    placeholder = {
                        Text(
                            when (field) {
                                TypingField.Limit -> "不填就只看余额"
                                TypingField.BillDay -> "不填按 $DEFAULT_BILLING_DAY 号"
                                TypingField.RepayDay -> "不填按 $DEFAULT_REPAYMENT_DAY 号"
                            },
                        )
                    },
                    suffix = if (field == TypingField.Limit) ({ Text(currency) }) else null,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (bad) {
                    Text(
                        text = "只能填 1 到 28 号",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !bad,
                onClick = {
                    onConfirm(if (field == TypingField.Limit) trimmed else asDay?.toString() ?: "")
                },
            ) { Text("确定") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

/** The 13 account types, one list, each row showing what the type is for. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccountTypePickerDialog(
    selected: AccountType,
    onDismiss: () -> Unit,
    onPick: (AccountType) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("账户类型") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                AccountType.entries.forEach { option ->
                    val isSelected = option == selected
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClickLabel = "选${option.displayNameZh}") { onPick(option) }
                            .padding(vertical = 10.dp, horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = option.displayNameZh,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = typeHintFor(option),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            // Two lines, not one: at font_scale 1.3 one line cuts the hint to
                            // "银行信用卡，能填额度和每…", which is the half of the sentence that
                            // says what the type is for. One line is enough at the default scale,
                            // so this only ever wraps when the reader asked for bigger text.
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IconPickerDialog(
    selected: String,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("图标") },
        text = {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ACCOUNT_ICON_KEYS.forEach { key ->
                    val isSelected = selected == key
                    FilterChip(
                        selected = isSelected,
                        onClick = { onPick(key) },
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
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorPickerDialog(
    selected: Long,
    onDismiss: () -> Unit,
    onPick: (Long) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("颜色") },
        text = {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ACCOUNT_COLORS.forEach { color ->
                    val isSelected = selected == color
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color(color))
                            .clickable(onClickLabel = if (isSelected) "已选中" else "用这个颜色") { onPick(color) },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CurrencyPickerDialog(
    selected: String,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("币种") },
        text = {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CurrencyCatalog.supported.forEach { cur ->
                    FilterChip(
                        selected = selected == cur.code,
                        onClick = { onPick(cur.code) },
                        label = { Text("${cur.nameZh} ${cur.code}") },
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

/** The one-line read-back the user confirms before saving. */
/**
 * Puts the group whose accounts owe money above the ones that hold it.
 *
 * The overview groups accounts by type family and hands them over in account order, so which
 * group lands first depends on when each account was created. The reference app always draws
 * the credit group first: it is the only group with a due date attached and an amount to pay,
 * and the cash total below it is what is left afterwards. Order within the same kind is kept,
 * and an empty group is not promoted just because its title mentions credit.
 */
internal fun orderedAssetGroups(
    groups: Map<String, List<Account>>,
): List<Pair<String, List<Account>>> = groups.entries
    .sortedBy { (_, accounts) -> if (accounts.any { it.type.isLiability }) 0 else 1 }
    .map { it.key to it.value }

internal fun draftSummary(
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
 * What the chosen type actually means for this form, in the smallest number of words that still
 * lets the user tell it apart from its neighbours.
 *
 * The sentence has one job: say where the money is. An earlier version ended nine of the thirteen
 * with 「只有余额」, which is a fact about a field that is not on screen yet — the user has filled
 * nothing in, so "there is no 额度 here" answers a question he has not asked, and the nine hints
 * that shared it were indistinguishable from each other. The absence of the limit card is said by
 * the form itself: pick 储蓄卡 and the second card does not appear.
 *
 * 额度 is now named only on the two types that really have a revolving limit. Naming it elsewhere
 * would promise a field the user will not get.
 *
 * Why a list and not the grouped icon grid the reference app uses: 一木 fills a grid because it
 * ships forty-odd brand icons (支付宝 / 微信 / 京东 / 抖音月付 …) that tell the cells apart. We have
 * no brand icons, so thirteen types in a grid would share one set of generic marks and read as a
 * wall of identical shapes. A list has the horizontal room for the sentence above, and that
 * sentence is doing the job the icons do there.
 */
internal fun typeHintFor(type: AccountType): String = when (type) {
    AccountType.CASH -> "手上有多少现金"
    AccountType.BANK -> "银行卡、存折"
    AccountType.E_WALLET -> "微信、支付宝、云闪付"
    AccountType.PREPAID -> "饭卡、公交卡，先充后用"
    AccountType.CREDIT_CARD -> "能填额度和每月账单日"
    AccountType.CREDIT_PAY -> "花呗、白条、分付，有额度"
    AccountType.LOAN -> "借呗、微粒贷，填借款总额"
    AccountType.MORTGAGE -> "房贷、车贷这类长期贷款"
    AccountType.INVESTMENT -> "股票、基金、理财"
    AccountType.RECEIVABLE -> "别人欠你的钱"
    AccountType.PAYABLE -> "你欠别人的钱"
    AccountType.FIXED_ASSET -> "房子、车子这类"
    AccountType.VALUABLE -> "转手能卖的旧东西"
}

internal fun iconLabelFor(key: String): String = when (key) {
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
