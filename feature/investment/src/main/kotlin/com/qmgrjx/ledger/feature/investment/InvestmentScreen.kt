package com.qmgrjx.ledger.feature.investment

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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.Holding
import com.qmgrjx.ledger.core.model.MarketType
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.ui.theme.LocalFinanceColors
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InvestmentScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: InvestmentViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val financeColors = LocalFinanceColors.current
    val snackbarHostState = remember { SnackbarHostState() }

    var showBuyDialog by remember { mutableStateOf(false) }
    var selectedHolding by remember { mutableStateOf<Holding?>(null) }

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
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                    }
                },
                title = { Text("投资持仓追踪", fontWeight = FontWeight.SemiBold) },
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
                        Icon(Icons.Rounded.Add, contentDescription = "新增持仓")
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            val marketTabs = listOf<Pair<MarketType?, String>>(
                null to "全部",
                MarketType.CN_STOCK to "A 股",
                MarketType.CN_ETF to "ETF",
                MarketType.CN_FUND to "基金",
                MarketType.CRYPTO to "加密",
            )
            val selectedTabIdx = marketTabs.indexOfFirst { it.first == state.selectedMarket }.coerceAtLeast(0)
            PrimaryTabRow(selectedTabIndex = selectedTabIdx) {
                marketTabs.forEachIndexed { idx, (market, label) ->
                    Tab(
                        selected = selectedTabIdx == idx,
                        onClick = { viewModel.selectMarket(market) },
                        text = { Text(label, maxLines = 1) },
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "portfolio_hero") {
                    val ov = state.overview
                    val pnlColor = if (ov.totalPnL.scaled >= 0L) financeColors.income else financeColors.expense
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        ),
                    ) {
                        Column(modifier = Modifier.padding(18.dp)) {
                            Text(
                                text = "持仓总市值 (${ov.baseCurrency})",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = ov.totalMarketValue.format(ov.baseCurrency, hideAmount = state.hideAmounts),
                                style = MaterialTheme.typography.displaySmall,
                            )
                            Spacer(Modifier.height(12.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Surface(
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.85f),
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text("总盈亏（含分红）", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = ov.totalPnL.format(ov.baseCurrency, showSign = true, hideAmount = state.hideAmounts),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = pnlColor,
                                        )
                                        Text(
                                            text = String.format(Locale.US, "%+.2f%%", ov.returnRatePercent),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = pnlColor,
                                        )
                                    }
                                }
                                Surface(
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.85f),
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text("投入成本", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = ov.totalCostBasis.format(ov.baseCurrency, hideAmount = state.hideAmounts),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(
                                            text = "分红 ${ov.totalDividends.format(ov.baseCurrency, hideAmount = state.hideAmounts)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (state.overview.holdings.isEmpty()) {
                    item(key = "empty_holdings") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("暂无投资持仓", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "点击右上角 + 添加 A 股、ETF、场外基金或加密货币",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.outline,
                                )
                            }
                        }
                    }
                } else {
                    items(
                        items = state.overview.holdings,
                        key = { it.id },
                    ) { holding ->
                        HoldingCard(
                            holding = holding,
                            hideAmounts = state.hideAmounts,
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
            onDismiss = { showBuyDialog = false },
            onConfirm = { market, symbol, name, shares, price, deductAccId ->
                viewModel.buyHolding(market, symbol, name, shares, price, deductAccId)
                showBuyDialog = false
            },
        )
    }

    selectedHolding?.let { h ->
        HoldingActionDialog(
            holding = h,
            cashAccounts = state.cashAccounts,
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
                viewModel.deleteHolding(h.id)
                selectedHolding = null
            },
        )
    }
}

@Composable
private fun HoldingCard(
    holding: Holding,
    hideAmounts: Boolean,
    onClick: () -> Unit,
) {
    val financeColors = LocalFinanceColors.current
    val pnl = holding.totalPnL
    val pnlColor = if (pnl.scaled >= 0L) financeColors.income else financeColors.expense

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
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
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${holding.symbol} · 份额 ${holding.sharesDecimal} · 现价 ${holding.latestPriceDecimal}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "成本价 ${holding.avgCostDecimal} (${holding.currencyCode})",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline,
                )
            }

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = holding.marketValue.format(holding.currencyCode, hideAmount = hideAmounts),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "${pnl.format(holding.currencyCode, showSign = true, hideAmount = hideAmounts)} (${String.format(Locale.US, "%+.2f%%", holding.returnRatePercent)})",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = pnlColor,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BuyHoldingDialog(
    cashAccounts: List<Account>,
    onDismiss: () -> Unit,
    onConfirm: (MarketType, String, String, String, String, Long?) -> Unit,
) {
    var market by remember { mutableStateOf(MarketType.CN_STOCK) }
    var symbol by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var shares by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("") }
    var deductAccountId by remember { mutableStateOf<Long?>(null) }

    val symbolHint = when (market) {
        MarketType.CN_STOCK -> "如 600519 或 000858"
        MarketType.CN_ETF -> "如 510300 或 159915"
        MarketType.CN_FUND -> "如 110011 或 005827"
        MarketType.CRYPTO -> "如 BTC、ETH、SOL"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("买入 / 新增持仓") },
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
                            label = { Text(m.displayNameZh) },
                        )
                    }
                }
                OutlinedTextField(
                    value = symbol,
                    onValueChange = { symbol = it },
                    label = { Text("标的代码 ($symbolHint)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("名称（可选，刷新行情时自动补全）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = shares,
                        onValueChange = { shares = it },
                        label = { Text("数量/份额") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = price,
                        onValueChange = { price = it },
                        label = { Text("成本单价 (${market.defaultCurrency})") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                Text("同步扣减资金账户（可选）", style = MaterialTheme.typography.labelMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    FilterChip(
                        selected = deductAccountId == null,
                        onClick = { deductAccountId = null },
                        label = { Text("仅记持仓") },
                    )
                    cashAccounts.forEach { acc ->
                        FilterChip(
                            selected = deductAccountId == acc.id,
                            onClick = { deductAccountId = acc.id },
                            label = { Text(acc.name) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = symbol.isNotBlank() && shares.toBigDecimalOrNull() != null && price.toBigDecimalOrNull() != null,
                onClick = { onConfirm(market, symbol, name, shares, price, deductAccountId) },
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HoldingActionDialog(
    holding: Holding,
    cashAccounts: List<Account>,
    onDismiss: () -> Unit,
    onSell: (String, String, Long?) -> Unit,
    onDividend: (Money, Long?) -> Unit,
    onUpdatePrice: (String) -> Unit,
    onDelete: () -> Unit,
) {
    var mode by remember { mutableStateOf("price") } // price | sell | dividend
    var input1 by remember { mutableStateOf(holding.latestPriceDecimal) }
    var input2 by remember { mutableStateOf(holding.sharesDecimal) }
    var targetAccountId by remember { mutableStateOf<Long?>(cashAccounts.firstOrNull()?.id) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${holding.name} (${holding.symbol})") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = mode == "price", onClick = { mode = "price"; input1 = holding.latestPriceDecimal }, label = { Text("调净值") })
                    FilterChip(selected = mode == "sell", onClick = { mode = "sell"; input1 = holding.latestPriceDecimal; input2 = holding.sharesDecimal }, label = { Text("卖出") })
                    FilterChip(selected = mode == "dividend", onClick = { mode = "dividend"; input1 = "" }, label = { Text("记分红") })
                }

                when (mode) {
                    "price" -> {
                        OutlinedTextField(
                            value = input1,
                            onValueChange = { input1 = it },
                            label = { Text("最新价格/净值 (${holding.currencyCode})") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    "sell" -> {
                        OutlinedTextField(
                            value = input2,
                            onValueChange = { input2 = it },
                            label = { Text("卖出份额（当前 ${holding.sharesDecimal}）") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = input1,
                            onValueChange = { input1 = it },
                            label = { Text("卖出单价 (${holding.currencyCode})") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    "dividend" -> {
                        OutlinedTextField(
                            value = input1,
                            onValueChange = { input1 = it },
                            label = { Text("分红金额 (${holding.currencyCode})") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                if (mode != "price") {
                    Text("回款/入账账户（可选）", style = MaterialTheme.typography.labelMedium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        FilterChip(selected = targetAccountId == null, onClick = { targetAccountId = null }, label = { Text("不联动账户") })
                        cashAccounts.forEach { acc ->
                            FilterChip(selected = targetAccountId == acc.id, onClick = { targetAccountId = acc.id }, label = { Text(acc.name) })
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                when (mode) {
                    "price" -> onUpdatePrice(input1)
                    "sell" -> onSell(input2, input1, targetAccountId)
                    "dividend" -> Money.parse(input1)?.let { onDividend(it, targetAccountId) }
                }
            }) { Text("确认") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onDelete) { Text("删除", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text("取消") }
            }
        },
    )
}
