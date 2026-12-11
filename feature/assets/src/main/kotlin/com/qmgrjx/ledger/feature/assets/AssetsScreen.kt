package com.qmgrjx.ledger.feature.assets

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.saveable.rememberSaveable
import java.time.LocalDate
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.CreditCardBillSummary
import com.qmgrjx.ledger.core.model.DebtDirection
import com.qmgrjx.ledger.core.model.DebtRecord
import com.qmgrjx.ledger.core.model.DebtStatus
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.TransactionDetail
import com.qmgrjx.ledger.core.model.hasStatementCycle
import com.qmgrjx.ledger.core.model.limitUsage
import com.qmgrjx.ledger.core.ui.components.IconRegistry
import com.qmgrjx.ledger.core.ui.components.NeuCard
import com.qmgrjx.ledger.core.ui.components.NeuHeroCard
import com.qmgrjx.ledger.core.ui.components.NeuIconBadge
import com.qmgrjx.ledger.core.ui.components.SyncFabVisibilityWithList
import com.qmgrjx.ledger.core.ui.theme.LocalFinanceColors
import com.qmgrjx.ledger.core.ui.theme.LocalNeuPalette
import com.qmgrjx.ledger.core.ui.theme.QmgrjxTokens

/**
 * Native Material 3 Assets screen:
 * - Solid tonal Net Worth hero card (Net Worth on left, Assets/Liabilities stacked on right)
 * - 3 compact shortcut cards (报销 / 债务分期 / 理财) with live metrics
 * - Clean collapsible account group cards with zero horizontal scrolling
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AssetsScreen(
    onOpenInvestments: () -> Unit = {},
    onOpenAccount: (Long) -> Unit = {},
    onEditAccount: (Long, Long?) -> Unit,
    onAddTransaction: () -> Unit = {},
    onFabVisibilityChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: AssetsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val accountWriteError by viewModel.accountWriteError.collectAsStateWithLifecycle()
    val financeColors = LocalFinanceColors.current
    val neu = LocalNeuPalette.current
    val listState = rememberLazyListState()

    SyncFabVisibilityWithList(listState, onFabVisibilityChange)

    var showScopeMenu by remember { mutableStateOf(false) }
    var actionSheetAccount by remember { mutableStateOf<Account?>(null) }
    var calibratingAccount by remember { mutableStateOf<Account?>(null) }
    var repayingBill by remember { mutableStateOf<CreditCardBillSummary?>(null) }

    var showReimburseSheet by remember { mutableStateOf(false) }
    var showDebtInstallmentSheet by remember { mutableStateOf(false) }
    var settlingReimbursement by remember { mutableStateOf<TransactionDetail?>(null) }
    var showNewDebtDialog by remember { mutableStateOf(false) }
    var repayingDebt by remember { mutableStateOf<DebtRecord?>(null) }
    var debtDetails by remember { mutableStateOf<DebtRecord?>(null) }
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
                    onEditAccount(0L, state.selectedIsolatedLedgerId)
                }) {
                    Icon(Icons.Rounded.Add, contentDescription = "新增账户")
                }
            },
        )

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = QmgrjxTokens.PageHorizontalPadding,
                end = QmgrjxTokens.PageHorizontalPadding,
                top = 4.dp,
                bottom = QmgrjxTokens.FabListBottomPadding,
            ),
            verticalArrangement = Arrangement.spacedBy(QmgrjxTokens.CardSpacing),
        ) {
            // 1. Vibrant Soft-3D Net Worth Hero card.
            item(key = "net_worth_banner") {
                NeuHeroCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 22.dp,
                ) {
                    BoxWithConstraints {
                        val dense = maxWidth < 300.dp
                        Row(verticalAlignment = Alignment.Bottom) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "净资产(${state.overview.baseCurrency})",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = neu.onHeroMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Icon(
                                        imageVector = if (state.hideAmounts) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = if (state.hideAmounts) "显示金额" else "隐藏金额",
                                        tint = neu.onHeroMuted,
                                        modifier = Modifier
                                            .size(18.dp)
                                            .clickable(onClick = viewModel::toggleHideAmounts),
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                NetWorthAmount(
                                    text = state.overview.netWorth.format(
                                        currencyCode = state.overview.baseCurrency,
                                        showSymbol = false,
                                        hideAmount = state.hideAmounts,
                                    ),
                                    color = neu.onHero,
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
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(Modifier.size(6.dp).clip(CircleShape).background(neu.heroIncomeAccent))
                                        Spacer(Modifier.width(5.dp))
                                        Text("总资产", style = MaterialTheme.typography.labelMedium, color = neu.onHeroMuted)
                                    }
                                    Text(
                                        text = assetsText,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = neu.onHero,
                                        maxLines = 1,
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(Modifier.size(6.dp).clip(CircleShape).background(neu.heroExpenseAccent))
                                        Spacer(Modifier.width(5.dp))
                                        Text("负资产", style = MaterialTheme.typography.labelMedium, color = neu.onHeroMuted)
                                    }
                                    Text(
                                        text = liabilitiesText,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = neu.onHero,
                                        maxLines = 1,
                                    )
                                } else {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(Modifier.size(6.dp).clip(CircleShape).background(neu.heroIncomeAccent))
                                        Spacer(Modifier.width(5.dp))
                                        Text("总资产", style = MaterialTheme.typography.labelMedium, color = neu.onHeroMuted)
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = assetsText,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = neu.onHero,
                                            maxLines = 1,
                                        )
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(Modifier.size(6.dp).clip(CircleShape).background(neu.heroExpenseAccent))
                                        Spacer(Modifier.width(5.dp))
                                        Text("负资产", style = MaterialTheme.typography.labelMedium, color = neu.onHeroMuted)
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = liabilitiesText,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = neu.onHero,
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
                            color = neu.onHeroMuted,
                        )
                    }
                }
            }

            // 2. Compact 3-column summary row: 报销 / 债务 / 理财
            if (state.selectedIsolatedLedgerId == null) {
                item(key = "three_pillar_cards") {
                    val po = state.portfolioOverview
                    val pnlColor = if (po.totalPnL.isNegative) financeColors.expense else financeColors.income
                    val reimburseCount = state.pendingReimbursements.size
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        PillarCard(
                            title = "报销",
                            firstLine = PillarMetric(
                                label = "待报",
                                value = pendingReimbTotal.format(
                                    state.overview.baseCurrency,
                                    showSymbol = false,
                                    hideAmount = state.hideAmounts,
                                ),
                                color = if (pendingReimbTotal.isPositive) financeColors.transfer else MaterialTheme.colorScheme.onSurface,
                            ),
                            secondLine = PillarMetric(
                                label = "笔数",
                                value = "$reimburseCount 笔",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                            onClick = { showReimburseSheet = true },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        )
                        PillarCard(
                            title = "债务",
                            firstLine = PillarMetric(
                                label = "应付",
                                value = openPayableTotal.format(
                                    state.overview.baseCurrency,
                                    showSymbol = false,
                                    hideAmount = state.hideAmounts,
                                ),
                                color = financeColors.expense,
                            ),
                            secondLine = PillarMetric(
                                label = "应收",
                                value = openReceivableTotal.format(
                                    state.overview.baseCurrency,
                                    showSymbol = false,
                                    hideAmount = state.hideAmounts,
                                ),
                                color = financeColors.income,
                            ),
                            onClick = { showDebtInstallmentSheet = true },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        )
                        PillarCard(
                            title = "理财",
                            firstLine = PillarMetric(
                                label = "总额",
                                value = po.totalMarketValue.format(
                                    po.baseCurrency,
                                    showSymbol = false,
                                    hideAmount = state.hideAmounts,
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                            ),
                            secondLine = PillarMetric(
                                label = "盈亏",
                                value = po.totalPnL.format(
                                    po.baseCurrency,
                                    showSign = !po.totalPnL.isZero,
                                    showSymbol = false,
                                    hideAmount = state.hideAmounts,
                                ),
                                color = pnlColor,
                            ),
                            onClick = onOpenInvestments,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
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
                                onEditAccount(0L, state.selectedIsolatedLedgerId)
                            },
                        )
                    } else {
                        EmptyPanel(
                            title = "还没有添加账户",
                            body = "把常用的银行卡、现金、电子钱包和信用卡加进来，资产和收支才会开始统计。",
                            actionLabel = "添加第一个账户",
                            onAction = {
                                onEditAccount(0L, state.selectedIsolatedLedgerId)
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

                    NeuCard(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 16.dp,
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
                    NeuCard(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 16.dp,
                        onClick = { showArchivedSheet = true },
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
                        text = "已出账待还 ${bill.billedDueAmount.format(acc.currencyCode, hideAmount = state.hideAmounts)} · " +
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
                            onEditAccount(acc.id, acc.scopeLedgerId)
                        },
                    ) { Text("编辑账户") }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    // Archived accounts can be opened to read their history or restored to the asset list.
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
                            Column(
                                modifier = Modifier.weight(1f).clickable {
                                    showArchivedSheet = false
                                    onOpenAccount(acc.id)
                                },
                            ) {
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
                            FilledTonalButton(onClick = { viewModel.restoreAccount(acc.id) }) { Text("恢复") }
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
                            Column(modifier = Modifier.weight(1f).clickable {
                                showDebtInstallmentSheet = false
                                debtDetails = debt
                            }) {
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
                                    text = if (plan.isCompleted) "本金 ${plan.totalPrincipal.format(plan.currencyCode, hideAmount = state.hideAmounts)}"
                                    else "下期本金及费用 ${plan.perPeriodTotal.format(plan.currencyCode, hideAmount = state.hideAmounts)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (!plan.isCompleted) {
                                FilledTonalButton(onClick = { viewModel.postNextInstallment(plan) }) { Text("入账下期") }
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

    AccountWriteErrorDialog(accountWriteError, viewModel::dismissWriteError)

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

    repayingBill?.let { original ->
        val bill = state.creditCardBills[original.account.id] ?: original
        RepayDialog(
            account = bill.account,
            state = AccountDetailUiState(account = bill.account, creditBill = bill, currentCycleSpend = bill.billedSpend,
                pickerAccounts = state.cashAccounts, fxRates = state.fxRates, hideAmounts = state.hideAmounts),
            onDismiss = { repayingBill = null },
            onConfirm = { from, amounts, requestId ->
                viewModel.repayCreditCard(from, bill.account.id, amounts, requestId)
                repayingBill = null
            },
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
        var dueInput by remember { mutableStateOf("") }
        val dueDate = runCatching { LocalDate.parse(dueInput.trim()) }.getOrNull()
        var accountId by remember { mutableStateOf(state.cashAccounts.firstOrNull()?.id) }

        AlertDialog(
            onDismissRequest = { showNewDebtDialog = false },
            title = { Text("记录借贷往来") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                    OutlinedTextField(dueInput, { dueInput = it }, label = { Text("到期日（YYYY-MM-DD，可选）") },
                        isError = dueInput.isNotBlank() && dueDate == null, singleLine = true)
                    OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("备注（可选）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(enabled = dueInput.isBlank() || dueDate != null, onClick = {
                    val amt = Money.parse(principalStr)
                    val accId = accountId
                    if (counterparty.isNotBlank() && amt != null && amt.isPositive && accId != null) {
                        viewModel.createDebt(direction, counterparty, accId, amt, dueDate, note)
                        showNewDebtDialog = false
                    }
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { showNewDebtDialog = false }) { Text("取消") } },
        )
    }

    repayingDebt?.let { debt ->
        val requestId = rememberSaveable(debt.id) { UUID.randomUUID().toString() }
        val candidates = state.cashAccounts.filter { it.currencyCode == debt.currencyCode }
        var amountInput by remember(debt) { mutableStateOf(if (state.hideAmounts) "" else debt.remainingAmount.formatPlain(4)) }
        var accId by remember(debt) { mutableStateOf(candidates.firstOrNull()?.id) }
        val amount = Money.parse(amountInput)?.takeIf { it.isPositive && it <= debt.remainingAmount }
        AlertDialog(
            onDismissRequest = { repayingDebt = null },
            title = { Text("${if (debt.direction == DebtDirection.LENT_OUT) "收回借款" else "归还借款"} · ${debt.counterparty}") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = amountInput, onValueChange = { amountInput = it }, label = { Text("本次本金（${debt.currencyCode}）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    if (candidates.isEmpty()) Text("请选择与债务币种一致的资金账户")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        candidates.forEach { acc ->
                            FilterChip(selected = accId == acc.id, onClick = { accId = acc.id }, label = { Text(acc.name) })
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = amount != null && accId != null, onClick = {
                    val targetAcc = accId
                    if (amount != null && targetAcc != null) {
                        viewModel.recordDebtRepayment(debt.id, amount, targetAcc, requestId)
                        repayingDebt = null
                    }
                }) { Text("确认") }
            },
            dismissButton = { TextButton(onClick = { repayingDebt = null }) { Text("取消") } },
        )
    }

    debtDetails?.let { debt ->
        val postings by remember(debt.id) { viewModel.observeDebtTransactions(debt.id) }.collectAsStateWithLifecycle(emptyList())
        val zone = ZoneId.systemDefault()
        AlertDialog(
            onDismissRequest = { debtDetails = null },
            title = { Text("${debt.counterparty} · ${debt.direction.displayNameZh}") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("本金 ${debt.principal.format(debt.currencyCode, hideAmount = state.hideAmounts)}")
                    Text("已结算 ${debt.repaidAmount.format(debt.currencyCode, hideAmount = state.hideAmounts)}")
                    Text("剩余 ${debt.remainingAmount.format(debt.currencyCode, hideAmount = state.hideAmounts)}")
                    debt.dueEpochDay?.let { Text("到期日 ${LocalDate.ofEpochDay(it)}") }
                    if (debt.note.isNotBlank()) Text(debt.note)
                    postings.forEach { tx ->
                        val day = Instant.ofEpochMilli(tx.occurredAtEpochMs).atZone(zone).toLocalDate()
                        Text("$day · ${tx.type.displayNameZh} · ${tx.accountAmount.format(debt.currencyCode, hideAmount = state.hideAmounts)}")
                    }
                }
            },
            confirmButton = { TextButton(onClick = { debtDetails = null }) { Text("关闭") } },
        )
    }

    if (showNewInstallmentDialog) {
        var title by remember { mutableStateOf("") }
        var totalStr by remember { mutableStateOf("") }
        var feeStr by remember { mutableStateOf("0") }
        var periodsStr by remember { mutableStateOf("12") }
        var originalId by remember { mutableStateOf<Long?>(null) }
        val purchases by viewModel.installmentPurchases.collectAsStateWithLifecycle(emptyList())
        var cardId by remember { mutableStateOf((state.creditAccounts + state.cashAccounts).firstOrNull()?.id) }

        AlertDialog(
            onDismissRequest = { showNewInstallmentDialog = false },
            title = { Text("新建分期计划") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("分期项目") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = totalStr, onValueChange = { totalStr = it }, label = { Text("总本金") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = periodsStr, onValueChange = { periodsStr = it }, label = { Text("分几期还") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = feeStr, onValueChange = { feeStr = it }, label = { Text("每期手续费") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        (state.creditAccounts + state.cashAccounts).forEach { acc ->
                            FilterChip(selected = cardId == acc.id, onClick = { cardId = acc.id; originalId = null }, label = { Text(acc.name) })
                        }
                    }
                    val payer = (state.creditAccounts + state.cashAccounts).firstOrNull { it.id == cardId }
                    val eligible = purchases.filter { tx ->
                        tx.ledgerId == state.activeLedgerId && tx.accountId != payer?.id &&
                            state.creditAccounts.any { it.id == tx.accountId && it.currencyCode == payer?.currencyCode }
                    }
                    if (eligible.isNotEmpty()) {
                        Text("关联已有分期消费（选填）")
                        FilterChip(selected = originalId == null, onClick = { originalId = null }, label = { Text("独立计划") })
                        eligible.forEach { tx ->
                            val label = tx.merchant.ifBlank { tx.note.ifBlank { "分期消费 #${tx.id}" } }
                            FilterChip(selected = originalId == tx.id, onClick = {
                                originalId = tx.id
                                if (!state.hideAmounts) totalStr = tx.accountAmount.formatPlain(4)
                            }, label = { Text(label) })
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
                        viewModel.createInstallmentPlan(title, acc, principal, Money.parseOrZero(feeStr), periods, originalId)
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
@Composable
private fun PillarCard(
    title: String,
    firstLine: PillarMetric,
    secondLine: PillarMetric,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant
    NeuCard(
        modifier = modifier,
        cornerRadius = 16.dp,
        elevation = 3.dp,
        onClick = onClick,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                textAlign = TextAlign.Center,
            )
            PillarCompactLine(metric = firstLine, mutedColor = mutedColor)
            PillarCompactLine(metric = secondLine, mutedColor = mutedColor)
        }
    }
}

@Composable
private fun PillarCompactLine(
    metric: PillarMetric,
    mutedColor: Color,
) {
    Text(
        text = buildAnnotatedString {
            withStyle(SpanStyle(color = mutedColor)) {
                append("${metric.label}: ")
            }
            withStyle(SpanStyle(color = metric.color, fontWeight = FontWeight.Medium)) {
                append(metric.value)
            }
        },
        style = MaterialTheme.typography.labelSmall,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
    )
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
private fun NetWorthAmount(
    text: String,
    color: Color = Color.Unspecified,
    modifier: Modifier = Modifier,
) {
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
        Text(text = text, style = fitted, color = color, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun EmptyPanel(
    title: String,
    body: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    NeuCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 16.dp,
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
            NeuIconBadge(
                icon = IconRegistry.resolve(account.icon),
                tint = accent,
                size = 38.dp,
                cornerRadius = 12.dp,
                iconSize = 19.dp,
            )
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
        val usage = account.type.limitUsage(account.balance, account.principalOrLimit)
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

@Composable
internal fun AccountWriteErrorDialog(message: String?, onDismiss: () -> Unit) {
    if (message == null) return
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("账户操作失败") },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = onDismiss) { Text("确定") } },
    )
}

internal fun orderedAssetGroups(
    groups: Map<String, List<Account>>,
): List<Pair<String, List<Account>>> = groups.entries
    .sortedBy { (_, accounts) -> if (accounts.any { it.type.isLiability }) 0 else 1 }
    .map { it.key to it.value }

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
