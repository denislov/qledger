package com.qmgrjx.ledger.feature.investment

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.qmgrjx.ledger.core.domain.FxConverter
import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.CurrencyCatalog
import com.qmgrjx.ledger.core.model.FxRate
import com.qmgrjx.ledger.core.model.Holding
import com.qmgrjx.ledger.core.model.MarketType
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.ui.theme.FinanceColors
import com.qmgrjx.ledger.core.ui.theme.LocalFinanceColors
import kotlinx.coroutines.delay
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InvestmentScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: InvestmentViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var showBuyDialog by remember { mutableStateOf(false) }
    var selectedHolding by remember { mutableStateOf<Holding?>(null) }
    var pendingDelete by remember { mutableStateOf<Holding?>(null) }

    // Keeps "3 分钟前" honest while the screen stays open.
    val nowMs by produceState(initialValue = System.currentTimeMillis()) {
        while (true) {
            delay(30_000)
            value = System.currentTimeMillis()
        }
    }

    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessage()
        }
    }

    // The dialog edits a snapshot; follow the stored holding so the numbers stay live.
    val liveHolding = selectedHolding?.let { opened ->
        state.overview.holdings.firstOrNull { it.id == opened.id }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                    }
                },
                title = { Text("我的持仓", fontWeight = FontWeight.SemiBold) },
                actions = {
                    IconButton(
                        onClick = viewModel::refreshQuotes,
                        enabled = !state.isRefreshingQuotes,
                    ) {
                        if (state.isRefreshingQuotes) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.Refresh, contentDescription = "刷新行情")
                        }
                    }
                    IconButton(onClick = { showBuyDialog = true }) {
                        Icon(Icons.Rounded.Add, contentDescription = "记一笔买入")
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "market_tabs") {
                MarketTabStrip(
                    selected = state.selectedMarket,
                    counts = state.holdingCounts,
                    total = state.totalHoldingCount,
                    onSelect = viewModel::selectMarket,
                )
            }

            // The summary stays put even with nothing to show: "how much do I have here" is a
            // question the screen should answer with 0.00 rather than by vanishing, otherwise
            // the user loses their sense of place. The freshness bar is the opposite case - it
            // talks about prices that do not exist yet - so it only appears with holdings.
            item(key = "portfolio_hero") {
                PortfolioHero(state = state)
            }

            if (state.overview.holdings.isNotEmpty()) {
                item(key = "quote_freshness") {
                    QuoteFreshnessBar(
                        latestUpdateMs = state.latestPriceUpdateMs,
                        neverRefreshedCount = state.neverRefreshedCount,
                        visibleCount = state.overview.holdings.size,
                        isRefreshing = state.isRefreshingQuotes,
                        nowMs = nowMs,
                        onRefresh = viewModel::refreshQuotes,
                    )
                }
            }

            state.refreshError?.let { error ->
                item(key = "refresh_error") {
                    RefreshErrorCard(
                        message = error,
                        isRefreshing = state.isRefreshingQuotes,
                        onRetry = viewModel::refreshQuotes,
                        onDismiss = viewModel::clearRefreshError,
                    )
                }
            }

            when {
                state.totalHoldingCount == 0 -> item(key = "empty_all") {
                    NoHoldingsYetState(onAdd = { showBuyDialog = true })
                }

                state.overview.holdings.isEmpty() -> item(key = "empty_market") {
                    NoHoldingsInMarketState(
                        market = state.selectedMarket,
                        onShowAll = { viewModel.selectMarket(null) },
                        onAdd = { showBuyDialog = true },
                    )
                }

                else -> {
                    item(key = "holdings_header") {
                        HoldingsHeader(
                            count = state.overview.holdings.size,
                            selectedMarket = state.selectedMarket,
                            baseCurrency = state.baseCurrency,
                            hasForeign = state.hasForeignHoldings,
                        )
                    }
                    items(
                        items = state.overview.holdings,
                        key = { it.id },
                    ) { holding ->
                        HoldingCard(
                            holding = holding,
                            baseCurrency = state.baseCurrency,
                            fxRates = state.fxRates,
                            hideAmounts = state.hideAmounts,
                            nowMs = nowMs,
                            onRefreshQuotes = viewModel::refreshQuotes,
                            onClick = { selectedHolding = holding },
                        )
                    }
                }
            }
        }
    }

    if (showBuyDialog) {
        BuyHoldingDialog(
            cashAccounts = state.cashAccounts,
            baseCurrency = state.baseCurrency,
            fxRates = state.fxRates,
            hideAmounts = state.hideAmounts,
            initialMarket = state.selectedMarket,
            onDismiss = { showBuyDialog = false },
            onConfirm = { market, symbol, name, shares, price, deductAccId ->
                viewModel.buyHolding(market, symbol, name, shares, price, deductAccId)
                showBuyDialog = false
            },
        )
    }

    liveHolding?.let { h ->
        HoldingActionDialog(
            holding = h,
            baseCurrency = state.baseCurrency,
            cashAccounts = state.cashAccounts,
            fxRates = state.fxRates,
            hideAmounts = state.hideAmounts,
            onDismiss = { selectedHolding = null },
            onSell = { shares, price, accId ->
                viewModel.sellHolding(h.id, shares, price, accId)
                selectedHolding = null
            },
            onDividend = { amount, accId ->
                viewModel.recordDividend(h.id, amount, accId)
                selectedHolding = null
            },
            onUpdatePrice = { newPrice ->
                viewModel.updateManualPrice(h.id, newPrice)
                selectedHolding = null
            },
            onDelete = {
                pendingDelete = h
                selectedHolding = null
            },
        )
    }

    pendingDelete?.let { h ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除这只持仓？") },
            text = {
                Text("「${h.name}」会从持仓列表里拿掉，已经记过的买卖流水不会跟着删。删了只能重新记一条。")
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteHolding(h.id)
                    pendingDelete = null
                }) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("取消") }
            },
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Market tabs
// ---------------------------------------------------------------------------------------------

/**
 * Wrapping strip, never a horizontally scrolling one: five markets plus "全部" reflow onto a
 * second line instead of pushing each other off screen or clipping a label, and that holds at
 * font_scale 1.3 where the same labels are noticeably wider. Short labels keep it on one line
 * at the default text size.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MarketTabStrip(
    selected: MarketType?,
    counts: Map<MarketType, Int>,
    total: Int,
    onSelect: (MarketType?) -> Unit,
) {
    val entries: List<Triple<MarketType?, String, Int>> = buildList {
        add(Triple(null, "全部", total))
        tabLabelOf.forEach { (market, label) ->
            add(Triple(market, label, counts[market] ?: 0))
        }
    }

    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        entries.forEach { (market, label, count) ->
            FilterChip(
                selected = selected == market,
                onClick = { onSelect(market) },
                label = {
                    Text(
                        text = if (count > 0) "$label $count" else label,
                        maxLines = 1,
                        softWrap = false,
                        style = MaterialTheme.typography.labelLarge,
                    )
                },
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Portfolio header
// ---------------------------------------------------------------------------------------------

@Composable
private fun PortfolioHero(state: InvestmentUiState) {
    val financeColors = LocalFinanceColors.current
    val ov = state.overview
    // Nothing gained or lost is not a loss: keep zero in plain text colour so an empty portfolio
    // does not flash red at someone who has simply not recorded a holding yet.
    val pnlColor = if (ov.totalPnL.isZero) {
        MaterialTheme.colorScheme.onSurface
    } else {
        pnlColorFor(ov.totalPnL, financeColors)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
        ),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(
                text = buildString {
                    append(state.selectedMarket?.displayNameZh ?: "全部持仓")
                    append(" 总市值（")
                    append(ov.baseCurrency)
                    append("）")
                },
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = amountText(ov.totalMarketValue, ov.baseCurrency, hideAmount = state.hideAmounts),
                style = MaterialTheme.typography.displaySmall,
            )
            Spacer(Modifier.height(12.dp))
            // Height(IntrinsicSize.Max) makes the two tiles share the taller height. At font_scale
            // 1.3 「总盈亏（含分红）」 wraps to two lines while 「投入成本」 stays on one, and two
            // cards of different heights side by side look like a layout bug.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.85f),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            "总盈亏（含分红）",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = amountText(
                                money = ov.totalPnL,
                                currencyCode = ov.baseCurrency,
                                showSign = true,
                                hideAmount = state.hideAmounts,
                            ),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = pnlColor,
                        )
                        Text(
                            text = percentText(ov.returnRatePercent),
                            style = MaterialTheme.typography.labelMedium,
                            color = pnlColor,
                        )
                    }
                }
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.85f),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            "投入成本",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = amountText(ov.totalCostBasis, ov.baseCurrency, hideAmount = state.hideAmounts),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "分红 ${amountText(ov.totalDividends, ov.baseCurrency, hideAmount = state.hideAmounts)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (state.hasForeignHoldings) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "里面有外币持仓，上面这些数已经按当前汇率换成 ${ov.baseCurrency} 算好了。",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun HoldingsHeader(
    count: Int,
    selectedMarket: MarketType?,
    baseCurrency: String,
    hasForeign: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "${selectedMarket?.displayNameZh ?: "持仓"} · $count 只",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            if (hasForeign) {
                Text(
                    text = "外币按 $baseCurrency 折算",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Quote freshness
// ---------------------------------------------------------------------------------------------

@Composable
private fun QuoteFreshnessBar(
    latestUpdateMs: Long,
    neverRefreshedCount: Int,
    visibleCount: Int,
    isRefreshing: Boolean,
    nowMs: Long,
    onRefresh: () -> Unit,
) {
    if (visibleCount == 0) return

    val fresh = latestUpdateMs > 0L
    val stale = fresh && nowMs - latestUpdateMs > STALE_AFTER_MS
    val container = when {
        !fresh -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)
        stale -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f)
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    val textColor = when {
        !fresh -> MaterialTheme.colorScheme.onErrorContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = container,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = when {
                        !fresh -> "还没有实时价格"
                        stale -> "价格有一阵没更新了"
                        else -> "价格更新过"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = textColor,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    // Says when the price was set, not that it came from a quote feed: a price
                    // typed in by hand carries the same timestamp and must not claim to be live.
                    text = buildString {
                        if (!fresh) {
                            append("现在显示的现价还是你填的成本价，涨跌看不出来。")
                        } else {
                            append("最近一次是 ")
                            append(priceAgeText(latestUpdateMs, nowMs))
                            append("。")
                            if (stale) append("价格旧了，市值和盈亏可能和现在对不上。")
                        }
                        if (neverRefreshedCount > 0 && fresh) {
                            append("另有 $neverRefreshedCount 只还没取过。")
                        }
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = textColor,
                )
            }
            Spacer(Modifier.width(8.dp))
            if (isRefreshing) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            } else {
                TextButton(onClick = onRefresh) {
                    Text(if (fresh) "刷新" else "现在刷新")
                }
            }
        }
    }
}

@Composable
private fun RefreshErrorCard(
    message: String,
    isRefreshing: Boolean,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = "行情没刷新成功",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onRetry, enabled = !isRefreshing) {
                    if (isRefreshing) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(6.dp))
                    }
                    Text("再试一次")
                }
                TextButton(onClick = onDismiss) { Text("先去手动改价") }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Empty states
// ---------------------------------------------------------------------------------------------

@Composable
private fun NoHoldingsYetState(onAdd: () -> Unit) {
    EmptyShell(
        title = "还一笔持仓都没记",
        body = "记下你买的股票、ETF、基金或者加密货币，这里就能看到股数、成本价、现价和市值。",
        hint = "记的时候填数量和你买入的单价就行。名称可以先空着，刷新行情时会自动补上。",
        actionLabel = "记第一笔持仓",
        onAction = onAdd,
    )
}

@Composable
private fun NoHoldingsInMarketState(
    market: MarketType?,
    onShowAll: () -> Unit,
    onAdd: () -> Unit,
) {
    EmptyShell(
        title = "「${market?.displayNameZh ?: "这个市场"}」下面还没有持仓",
        body = "别的市场里有持仓，只是这个标签是空的。",
        hint = "切回「全部」看所有持仓，或者直接在这里加一只 ${market?.displayNameZh ?: "新的"}。",
        actionLabel = "看全部持仓",
        onAction = onShowAll,
        secondaryLabel = "在这里加一只",
        onSecondary = onAdd,
    )
}

@Composable
private fun EmptyShell(
    title: String,
    body: String,
    hint: String,
    actionLabel: String,
    onAction: () -> Unit,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            // Body copy stays start-aligned: a three-line centred paragraph is hard to read,
            // and at font_scale 1.3 it becomes four or five lines.
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = hint,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onAction) { Text(actionLabel) }
                if (secondaryLabel != null && onSecondary != null) {
                    TextButton(onClick = onSecondary) { Text(secondaryLabel) }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Holding row
// ---------------------------------------------------------------------------------------------

@Composable
private fun HoldingCard(
    holding: Holding,
    baseCurrency: String,
    fxRates: List<FxRate>,
    hideAmounts: Boolean,
    nowMs: Long,
    onRefreshQuotes: () -> Unit,
    onClick: () -> Unit,
) {
    val financeColors = LocalFinanceColors.current
    val foreign = !holding.currencyCode.equals(baseCurrency, ignoreCase = true)
    val neverPriced = holding.isShowingCostPrice
    val pnlColor = pnlColorFor(holding.totalPnL, financeColors)
    // Same conversion the summary card uses, so the two never disagree.
    val marketValueInBase = remember(holding.marketValue, holding.currencyCode, baseCurrency, fxRates) {
        FxConverter.convert(
            holding.marketValue, holding.currencyCode, baseCurrency, fxRates,
        )
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Name, then the number that matters most: this holding's gain or loss.
            Row(verticalAlignment = Alignment.Top) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = holding.marketType.displayNameZh,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = holding.name,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "${holding.symbol} · 股数 ${holding.sharesDecimal}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "盈亏",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = amountText(
                            money = holding.totalPnL,
                            currencyCode = holding.currencyCode,
                            showCode = foreign,
                            showSign = true,
                            hideAmount = hideAmounts,
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = pnlColor,
                        maxLines = 1,
                    )
                    Text(
                        text = percentText(holding.returnRatePercent),
                        style = MaterialTheme.typography.labelMedium,
                        color = pnlColor,
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LabeledValue(
                    label = "成本价",
                    value = priceText(holding.avgCost, holding.currencyCode, showCode = foreign, hideAmount = hideAmounts),
                    modifier = Modifier.weight(1f),
                )
                LabeledValue(
                    label = "现价",
                    value = priceText(holding.latestPrice, holding.currencyCode, showCode = foreign, hideAmount = hideAmounts),
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(Modifier.height(8.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LabeledValue(
                    label = "成本",
                    value = amountText(
                        money = holding.costBasis,
                        currencyCode = holding.currencyCode,
                        showCode = foreign,
                        hideAmount = hideAmounts,
                    ),
                    modifier = Modifier.weight(1f),
                )
                LabeledValue(
                    label = "市值",
                    value = amountText(
                        money = holding.marketValue,
                        currencyCode = holding.currencyCode,
                        showCode = foreign,
                        hideAmount = hideAmounts,
                    ),
                    modifier = Modifier.weight(1f),
                    valueColor = MaterialTheme.colorScheme.onSurface,
                )
            }

            if (foreign) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "这只用的是 ${holding.currencyCode}，折合 ${
                        amountText(marketValueInBase, baseCurrency, hideAmount = hideAmounts)
                    } 算进上面的总市值。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(8.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Spacer(Modifier.height(4.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (neverPriced) {
                        // Literally true in both cases: no quote has landed yet, or one landed
                        // that equals the cost price. Either way the P&L really does read 0.
                        "现价还和成本价一样，所以盈亏读作 0"
                    } else {
                        "价格更新于 ${priceAgeText(holding.priceUpdatedAtMs, nowMs)}"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (neverPriced) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.outline
                    },
                    modifier = Modifier.weight(1f),
                )
                if (neverPriced) {
                    TextButton(onClick = onRefreshQuotes) { Text("刷新价格") }
                }
            }
        }
    }
}

@Composable
private fun LabeledValue(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = Color.Unspecified,
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        Text(
            // Two lines, not one: at font_scale 1.3 "¥1,234.56 USD" no longer fits a half-width
            // column, and an ellipsis on a money figure is worse than a wrapped one.
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = valueColor,
            maxLines = 2,
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Buy dialog
// ---------------------------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BuyHoldingDialog(
    cashAccounts: List<Account>,
    baseCurrency: String,
    fxRates: List<FxRate>,
    hideAmounts: Boolean,
    initialMarket: MarketType?,
    onDismiss: () -> Unit,
    onConfirm: (MarketType, String, String, String, String, Long?) -> Unit,
) {
    var market by remember { mutableStateOf(initialMarket ?: MarketType.CN_STOCK) }
    var symbol by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var shares by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("") }
    var deductAccountId by remember { mutableStateOf<Long?>(null) }

    val symbolHint = when (market) {
        MarketType.CN_STOCK -> "如 600519"
        MarketType.CN_ETF -> "如 510300"
        MarketType.CN_FUND -> "如 110011"
        MarketType.CRYPTO -> "如 BTC"
    }

    val sharesBd = shares.trim().toBigDecimalOrNull()
    val priceBd = price.trim().toBigDecimalOrNull()
    val tradeAmount = if (
        sharesBd != null && priceBd != null &&
        sharesBd > BigDecimal.ZERO && priceBd > BigDecimal.ZERO
    ) {
        Money.fromBigDecimal(sharesBd.multiply(priceBd))
    } else {
        Money.ZERO
    }
    val validTrade = tradeAmount.isPositive
    val selectedAccount = cashAccounts.firstOrNull { it.id == deductAccountId }
    val preview = remember(selectedAccount, tradeAmount, market, fxRates) {
        SettlementCalculator.preview(
            account = selectedAccount,
            tradeAmount = tradeAmount,
            tradeCurrency = market.defaultCurrency,
            direction = CashFlowDirection.DEBIT,
            fxRates = fxRates,
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("记一笔买入") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    MarketType.entries.forEach { m ->
                        FilterChip(
                            selected = market == m,
                            onClick = { market = m },
                            label = { Text(m.displayNameZh, maxLines = 1) },
                        )
                    }
                }
                OutlinedTextField(
                    value = symbol,
                    onValueChange = { symbol = it },
                    label = { Text("代码（$symbolHint）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("名称（可空，刷新行情会自动补）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                // Full-width fields, one per line: at font_scale 1.3 a half-width field clips
                // "买入单价（CNY）" mid-label, and a clipped label on a money field is how people
                // enter the wrong number.
                OutlinedTextField(
                    value = shares,
                    onValueChange = { shares = it },
                    label = { Text("股数 / 份额") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = price,
                    onValueChange = { price = it },
                    label = { Text("买入单价（${market.defaultCurrency}）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (validTrade) {
                    Text(
                        text = "这笔一共 ${amountText(tradeAmount, market.defaultCurrency, showCode = true, hideAmount = hideAmounts)}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                }

                Text(
                    text = "用哪个账户付这笔钱",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    FilterChip(
                        selected = deductAccountId == null,
                        onClick = { deductAccountId = null },
                        label = { Text("不动资金账户", maxLines = 1) },
                    )
                    cashAccounts.forEach { acc ->
                        FilterChip(
                            selected = deductAccountId == acc.id,
                            onClick = { deductAccountId = acc.id },
                            label = {
                                Text(
                                    text = "${acc.name}（${acc.currencyCode}）",
                                    maxLines = 1,
                                )
                            },
                        )
                    }
                }

                if (cashAccounts.isEmpty()) {
                    Text(
                        text = "还没有能付钱的账户（储蓄卡、电子钱包或现金）。可以先去「资产」里建一个，或者这次只记持仓。",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }

                SettlementCard(
                    preview = preview,
                    hideAmounts = hideAmounts,
                    nothingChosenHint = "想记账的时候一并扣钱，就在上面选一个付款账户。",
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = symbol.isNotBlank() && validTrade,
                onClick = { onConfirm(market, symbol, name, shares, price, deductAccountId) },
            ) { Text("确认买入") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

// ---------------------------------------------------------------------------------------------
// Sell / dividend / manual price
// ---------------------------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HoldingActionDialog(
    holding: Holding,
    baseCurrency: String,
    cashAccounts: List<Account>,
    fxRates: List<FxRate>,
    hideAmounts: Boolean,
    onDismiss: () -> Unit,
    onSell: (String, String, Long?) -> Unit,
    onDividend: (Money, Long?) -> Unit,
    onUpdatePrice: (String) -> Unit,
    onDelete: () -> Unit,
) {
    var mode by remember { mutableStateOf("price") } // price | sell | dividend
    var priceInput by remember { mutableStateOf(holding.latestPriceDecimal) }
    var sharesInput by remember { mutableStateOf(holding.sharesDecimal) }
    var dividendInput by remember { mutableStateOf("") }
    // Preselects the first cash account so a sale actually lands somewhere, and so the
    // settlement card always has something concrete to name before the user confirms.
    var targetAccountId by remember {
        mutableStateOf<Long?>(cashAccounts.firstOrNull()?.id)
    }

    val foreign = !holding.currencyCode.equals(baseCurrency, ignoreCase = true)
    val selectedAccount = cashAccounts.firstOrNull { it.id == targetAccountId }

    val sharesBd = sharesInput.trim().toBigDecimalOrNull()
    val priceBd = priceInput.trim().toBigDecimalOrNull()
    val requestedShares = sharesBd?.takeIf { it > BigDecimal.ZERO }
    val effectiveShares = requestedShares?.min(holding.shares)
    val oversell = requestedShares != null && requestedShares > holding.shares
    val proceeds = if (effectiveShares != null && priceBd != null && priceBd > BigDecimal.ZERO) {
        Money.fromBigDecimal(effectiveShares.multiply(priceBd))
    } else {
        Money.ZERO
    }
    val dividendMoney = Money.parse(dividendInput)

    val previewDirection = CashFlowDirection.CREDIT
    val previewTradeAmount = if (mode == "sell") proceeds else (dividendMoney ?: Money.ZERO)
    val preview = remember(
        mode, selectedAccount, previewTradeAmount, holding.currencyCode, fxRates,
    ) {
        SettlementCalculator.preview(
            account = selectedAccount,
            tradeAmount = previewTradeAmount,
            tradeCurrency = holding.currencyCode,
            direction = previewDirection,
            fxRates = fxRates,
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("${holding.name}（${holding.symbol}）")
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "股数 ${holding.sharesDecimal} · 成本价 ${
                        priceText(holding.avgCost, holding.currencyCode, showCode = foreign, hideAmount = hideAmounts)
                    } · 现价 ${
                        priceText(holding.latestPrice, holding.currencyCode, showCode = foreign, hideAmount = hideAmounts)
                    }",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    FilterChip(
                        selected = mode == "price",
                        onClick = {
                            mode = "price"
                            priceInput = holding.latestPriceDecimal
                        },
                        label = { Text("改价格", maxLines = 1) },
                    )
                    FilterChip(
                        selected = mode == "sell",
                        onClick = {
                            mode = "sell"
                            priceInput = holding.latestPriceDecimal
                            sharesInput = holding.sharesDecimal
                        },
                        label = { Text("卖出", maxLines = 1) },
                    )
                    FilterChip(
                        selected = mode == "dividend",
                        onClick = {
                            mode = "dividend"
                            dividendInput = ""
                        },
                        label = { Text("记分红", maxLines = 1) },
                    )
                }

                when (mode) {
                    "price" -> {
                        OutlinedTextField(
                            value = priceInput,
                            onValueChange = { priceInput = it },
                            label = { Text("最新价格（${holding.currencyCode}）") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            text = "行情接口取不到的时候，可以自己填。改完市值和盈亏会立刻跟着变。",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    "sell" -> {
                        OutlinedTextField(
                            value = sharesInput,
                            onValueChange = { sharesInput = it },
                            label = { Text("卖出股数（手上 ${holding.sharesDecimal}）") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = priceInput,
                            onValueChange = { priceInput = it },
                            label = { Text("卖出单价（${holding.currencyCode}）") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (oversell) {
                            Text(
                                text = "填的比手上多，只会按 ${holding.sharesDecimal} 股算。",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        if (effectiveShares != null && !oversell) {
                            val remaining = holding.shares - effectiveShares
                            Text(
                                text = if (remaining.compareTo(BigDecimal.ZERO) == 0) {
                                    "卖掉这些就一只都不剩，这条持仓会从列表里消失。"
                                } else {
                                    "卖完还剩 ${remaining.stripTrailingZeros().toPlainString()} 股。"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (proceeds.isPositive) {
                            Text(
                                text = "这笔能卖 ${amountText(proceeds, holding.currencyCode, showCode = true, hideAmount = hideAmounts)}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }

                    else -> {
                        OutlinedTextField(
                            value = dividendInput,
                            onValueChange = { dividendInput = it },
                            label = { Text("这次分红金额（${holding.currencyCode}）") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            text = "分红会加进这只的累计收益，总盈亏里能看到。",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (mode != "price") {
                    Text(
                        text = "钱进哪个账户",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        FilterChip(
                            selected = targetAccountId == null,
                            onClick = { targetAccountId = null },
                            label = { Text("不动资金账户", maxLines = 1) },
                        )
                        cashAccounts.forEach { acc ->
                            FilterChip(
                                selected = targetAccountId == acc.id,
                                onClick = { targetAccountId = acc.id },
                                label = { Text("${acc.name}（${acc.currencyCode}）", maxLines = 1) },
                            )
                        }
                    }
                    if (cashAccounts.isEmpty()) {
                        Text(
                            text = "还没有能收钱的账户。可以先去「资产」里建一个，或者这次只改持仓。",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.outline,
                        )
                    }
                    SettlementCard(
                        preview = preview,
                        hideAmounts = hideAmounts,
                        nothingChosenHint = "想让钱真的进到账户里，就在上面选一个收款账户。",
                    )
                }
            }
        },
        confirmButton = {
            val enabled = when (mode) {
                "price" -> priceBd != null && priceBd > BigDecimal.ZERO
                "sell" -> effectiveShares != null && priceBd != null && priceBd > BigDecimal.ZERO
                else -> dividendMoney != null && dividendMoney.isPositive
            }
            TextButton(
                enabled = enabled,
                onClick = {
                    when (mode) {
                        "price" -> onUpdatePrice(priceInput)
                        "sell" -> onSell(sharesInput, priceInput, targetAccountId)
                        else -> dividendMoney?.let { onDividend(it, targetAccountId) }
                    }
                },
            ) {
                Text(
                    when (mode) {
                        "price" -> "保存价格"
                        "sell" -> "确认卖出"
                        else -> "确认分红"
                    }
                )
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onDelete) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
                TextButton(onClick = onDismiss) { Text("取消") }
            }
        },
    )
}

// ---------------------------------------------------------------------------------------------
// Settlement preview
// ---------------------------------------------------------------------------------------------

/**
 * States, in the account's own currency, what a trade does to the chosen cash account — and the
 * converted figure when the trade is priced in another currency.
 */
@Composable
private fun SettlementCard(
    preview: SettlementPreview,
    hideAmounts: Boolean,
    nothingChosenHint: String,
) {
    val financeColors = LocalFinanceColors.current
    val isDebit = preview.direction == CashFlowDirection.DEBIT

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            if (!preview.linked) {
                Text(
                    text = "不动资金账户",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "这次只动持仓，不会从任何账户扣钱或进钱，也不会多出一条流水。",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = nothingChosenHint,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline,
                )
                return@Column
            }

            val account = preview.account!!
            Text(
                text = if (isDebit) "要从这里扣钱" else "钱会进到这里",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(3.dp))
            // Stacked, not side by side: at font_scale 1.3 a long account name would squeeze
            // the amount off the row, and the amount is the number the user came to check.
            Text(
                text = "${account.name}（${account.type.displayNameZh} · ${preview.accountCurrency}）",
                style = MaterialTheme.typography.bodyMedium,
            )
            if (preview.tradeAmount.isZero) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "把数量和单价填上，这里就写清楚扣多少、扣完还剩多少。",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                return@Column
            }
            Text(
                text = (if (isDebit) "-" else "+") + amountText(
                    money = preview.accountAmount,
                    currencyCode = preview.accountCurrency,
                    hideAmount = hideAmounts,
                ),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = if (isDebit) financeColors.expense else financeColors.income,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "余额 ${
                    amountText(preview.balanceBefore, preview.accountCurrency, hideAmount = hideAmounts)
                } → ${
                    amountText(preview.balanceAfter, preview.accountCurrency, hideAmount = hideAmounts)
                }",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (preview.converted) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "这笔按 ${preview.tradeCurrency} 算，是 ${
                        amountText(preview.tradeAmount, preview.tradeCurrency, showCode = true, hideAmount = hideAmounts)
                    }；汇率 1 ${preview.tradeCurrency} = ${rateText(preview.rate)} ${preview.accountCurrency}，换成 ${
                        amountText(preview.accountAmount, preview.accountCurrency, showCode = true, hideAmount = hideAmounts)
                    }。",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "和持仓同币种，不用换算。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline,
                )
            }

            if (preview.shortfall.isPositive) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "这个账户钱不够，还差 ${
                        amountText(preview.shortfall, preview.accountCurrency, hideAmount = hideAmounts)
                    }。记完账余额会变成负数，建议先充点钱或者换个账户。",
                    style = MaterialTheme.typography.labelMedium,
                    color = financeColors.expense,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Formatting helpers
// ---------------------------------------------------------------------------------------------

private val tabLabelOf: List<Pair<MarketType, String>> =
    MarketType.entries.map { it to it.tabLabel }

/**
 * Short, one-line form of the market name. Derived from [MarketType.displayNameZh] so a market
 * added later still shows up here instead of silently disappearing from the strip.
 */
private val MarketType.tabLabel: String
    get() = when (this) {
        MarketType.CN_STOCK -> "A股"
        MarketType.CN_ETF -> "ETF"
        MarketType.CN_FUND -> "基金"
        MarketType.CRYPTO -> "加密"
    }

private const val STALE_AFTER_MS = 30 * 60 * 1000L

private val LOW_PRICE_THRESHOLD: BigDecimal = BigDecimal("0.01")

private fun pnlColorFor(pnl: Money, colors: FinanceColors): Color =
    when {
        pnl.isPositive -> colors.income
        pnl.isNegative -> colors.expense
        else -> Color.Unspecified
    }

private fun amountText(
    money: Money,
    currencyCode: String,
    showCode: Boolean = false,
    showSign: Boolean = false,
    hideAmount: Boolean = false,
): String {
    val formatted = money.format(currencyCode, showSign = showSign, hideAmount = hideAmount)
    return if (showCode) "$formatted $currencyCode" else formatted
}

private fun percentText(value: Float): String =
    // A flat return is "0.00%", not "+0.00%": the plus sign would claim a gain.
    if (value > -0.005f && value < 0.005f) {
        "0.00%"
    } else {
        String.format(Locale.US, "%+.2f%%", value)
    }

/**
 * Unit prices need more than two decimals: a crypto price of 0.00042 must not read as 0.00.
 * Thousands separators are dropped on purpose so a long price still fits the row.
 */
private fun priceText(
    value: BigDecimal,
    currencyCode: String,
    showCode: Boolean = false,
    hideAmount: Boolean = false,
): String {
    val symbol = CurrencyCatalog.symbolOf(currencyCode)
    if (hideAmount) return if (showCode) "$symbol**** $currencyCode" else "$symbol****"
    val digits = when {
        value >= BigDecimal.ONE -> 2
        value >= LOW_PRICE_THRESHOLD -> 4
        else -> 6
    }
    val text = "$symbol${value.setScale(digits, RoundingMode.HALF_UP).toPlainString()}"
    return if (showCode) "$text $currencyCode" else text
}

private fun rateText(rate: BigDecimal): String =
    rate.setScale(4, RoundingMode.HALF_UP).toPlainString()

private fun priceAgeText(updatedAtMs: Long, nowMs: Long): String {
    val delta = (nowMs - updatedAtMs).coerceAtLeast(0L)
    val minutes = delta / 60_000L
    val hours = delta / 3_600_000L
    return when {
        minutes < 1L -> "刚刚"
        minutes < 60L -> "$minutes 分钟前"
        hours < 24L -> "$hours 小时前"
        else -> {
            val stamp = Instant.ofEpochMilli(updatedAtMs).atZone(ZoneId.systemDefault())
            String.format(Locale.US, "%d 月 %d 日 %02d:%02d", stamp.monthValue, stamp.dayOfMonth, stamp.hour, stamp.minute)
        }
    }
}
