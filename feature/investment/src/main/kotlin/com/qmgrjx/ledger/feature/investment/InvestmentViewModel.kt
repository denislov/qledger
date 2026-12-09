package com.qmgrjx.ledger.feature.investment

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.qmgrjx.ledger.core.datastore.UserPreferencesRepository
import com.qmgrjx.ledger.core.domain.AnalyticsCalculator
import com.qmgrjx.ledger.core.domain.FxConverter
import com.qmgrjx.ledger.core.domain.LedgerEngine
import com.qmgrjx.ledger.core.domain.Phase2FinanceEngine
import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.AccountType
import com.qmgrjx.ledger.core.model.FxRate
import com.qmgrjx.ledger.core.model.Holding
import com.qmgrjx.ledger.core.model.MarketType
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.PortfolioOverview
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.math.BigDecimal
import javax.inject.Inject

/** Which way the money moves when a trade settles against a cash account. */
enum class CashFlowDirection { DEBIT, CREDIT }

/**
 * What will actually happen to the chosen cash account, worked out with the same [FxConverter]
 * call the engine makes when it books the trade, so the preview can never disagree with the
 * balance afterwards.
 */
data class SettlementPreview(
    /** Cash account involved, or null when the trade is recorded without touching cash. */
    val account: Account?,
    val direction: CashFlowDirection,
    /** Amount of the trade, in the security's own currency. */
    val tradeAmount: Money,
    val tradeCurrency: String,
    /** The amount that leaves or lands in the cash account, in the account's currency. */
    val accountAmount: Money,
    val accountCurrency: String,
    /** True when the trade and the cash account are in different currencies. */
    val converted: Boolean,
    /** Units of the account currency per 1 unit of the trade currency. */
    val rate: BigDecimal,
    val balanceBefore: Money,
    val balanceAfter: Money,
    /** How much the account is short by on a debit. Zero when there is enough money. */
    val shortfall: Money,
) {
    val linked: Boolean get() = account != null
}

object SettlementCalculator {

    fun preview(
        account: Account?,
        tradeAmount: Money,
        tradeCurrency: String,
        direction: CashFlowDirection,
        fxRates: List<FxRate>,
    ): SettlementPreview {
        val tradeCurrencyCode = tradeCurrency.uppercase()
        if (account == null) {
            return SettlementPreview(
                account = null,
                direction = direction,
                tradeAmount = tradeAmount,
                tradeCurrency = tradeCurrencyCode,
                accountAmount = Money.ZERO,
                accountCurrency = tradeCurrencyCode,
                converted = false,
                rate = BigDecimal.ONE,
                balanceBefore = Money.ZERO,
                balanceAfter = Money.ZERO,
                shortfall = Money.ZERO,
            )
        }

        val accountCurrency = account.currencyCode.uppercase()
        val converted = !accountCurrency.equals(tradeCurrencyCode, ignoreCase = true)
        val amountInAccount = FxConverter.convert(tradeAmount, tradeCurrencyCode, accountCurrency, fxRates)
        val rate = if (converted) {
            FxConverter.resolveRate(tradeCurrencyCode, accountCurrency, fxRates)
        } else {
            BigDecimal.ONE
        }
        val balanceAfter = when (direction) {
            CashFlowDirection.DEBIT -> account.balance - amountInAccount
            CashFlowDirection.CREDIT -> account.balance + amountInAccount
        }
        val shortfall = if (direction == CashFlowDirection.DEBIT && amountInAccount > account.balance) {
            amountInAccount - account.balance
        } else {
            Money.ZERO
        }

        return SettlementPreview(
            account = account,
            direction = direction,
            tradeAmount = tradeAmount,
            tradeCurrency = tradeCurrencyCode,
            accountAmount = amountInAccount,
            accountCurrency = accountCurrency,
            converted = converted,
            rate = rate,
            balanceBefore = account.balance,
            balanceAfter = balanceAfter,
            shortfall = shortfall,
        )
    }
}

data class InvestmentUiState(
    val overview: PortfolioOverview = PortfolioOverview(
        baseCurrency = "CNY",
        totalMarketValue = Money.ZERO,
        totalCostBasis = Money.ZERO,
        totalDividends = Money.ZERO,
        totalPnL = Money.ZERO,
        returnRatePercent = 0f,
        holdings = emptyList(),
    ),
    val selectedMarket: MarketType? = null,
    val investmentAccounts: List<Account> = emptyList(),
    val cashAccounts: List<Account> = emptyList(),
    val activeLedgerId: Long = 1L,
    val hideAmounts: Boolean = false,
    val isRefreshingQuotes: Boolean = false,
    val statusMessage: String? = null,
    val baseCurrency: String = "CNY",
    val fxRates: List<FxRate> = emptyList(),
    /** How many holdings sit in each market, so the tab strip can show counts. */
    val holdingCounts: Map<MarketType, Int> = emptyMap(),
    /** Holdings across every market, ignoring the selected tab. */
    val totalHoldingCount: Int = 0,
    /**
     * When the newest price that is not just the recorded cost price was set.
     *
     * Creating a holding stamps `priceUpdatedAtMs` even though no quote was ever fetched, so a
     * plain max would claim a price is fresh when it is only the number the user typed. Only
     * holdings whose price differs from their cost price count here; 0 means none has a real
     * price yet.
     */
    val latestPriceUpdateMs: Long = 0L,
    /** Visible holdings still showing their own cost price, so the P&L reads 0 by definition. */
    val neverRefreshedCount: Int = 0,
    /** Set when the last quote refresh failed, so the screen can explain and offer a retry. */
    val refreshError: String? = null,
) {
    /** True when some visible holding is not priced in the portfolio currency. */
    val hasForeignHoldings: Boolean
        get() = overview.holdings.any { !it.currencyCode.equals(baseCurrency, ignoreCase = true) }
}

/**
 * A holding whose latest price is still exactly its cost price. The engine writes the cost price
 * into `latestPriceDecimal` when the holding is created, so this is the only reliable way to tell
 * "no quote has landed yet" from "a quote landed and happened to match".
 */
internal val Holding.isShowingCostPrice: Boolean
    get() = priceUpdatedAtMs <= 0L || latestPrice.compareTo(avgCost) == 0

@HiltViewModel
class InvestmentViewModel @Inject constructor(
    private val ledgerEngine: LedgerEngine,
    private val phase2Engine: Phase2FinanceEngine,
    private val prefsRepo: UserPreferencesRepository,
) : ViewModel() {

    private val selectedMarket = MutableStateFlow<MarketType?>(null)
    private val isRefreshing = MutableStateFlow(false)
    private val statusMessage = MutableStateFlow<String?>(null)
    private val refreshError = MutableStateFlow<String?>(null)

    private data class Transient(
        val market: MarketType?,
        val refreshing: Boolean,
        val message: String?,
        val error: String?,
    )

    val uiState: StateFlow<InvestmentUiState> = combine(
        phase2Engine.observeHoldings(),
        ledgerEngine.observeAccounts(),
        ledgerEngine.observeFxRates(),
        prefsRepo.preferences,
        combine(selectedMarket, isRefreshing, statusMessage, refreshError) { m, r, msg, err ->
            Transient(m, r, msg, err)
        },
    ) { holdings, accounts, fxRates, prefs, transient ->
        val filtered = if (transient.market == null) {
            holdings
        } else {
            holdings.filter { it.marketType == transient.market }
        }
        val overview = AnalyticsCalculator.computePortfolioOverview(
            holdings = filtered,
            baseCurrency = prefs.baseCurrency,
            fxRates = fxRates,
        )
        InvestmentUiState(
            overview = overview,
            selectedMarket = transient.market,
            investmentAccounts = accounts.filter { it.type == AccountType.INVESTMENT && !it.isArchived },
            cashAccounts = accounts.filter {
                it.type in setOf(AccountType.BANK, AccountType.E_WALLET, AccountType.CASH) &&
                    it.scopeLedgerId == null && !it.isArchived
            },
            activeLedgerId = prefs.activeLedgerId,
            hideAmounts = prefs.hideAmounts,
            isRefreshingQuotes = transient.refreshing,
            statusMessage = transient.message,
            baseCurrency = prefs.baseCurrency,
            fxRates = fxRates,
            holdingCounts = holdings.groupingBy { it.marketType }.eachCount(),
            totalHoldingCount = holdings.size,
            latestPriceUpdateMs = filtered
                .filterNot { it.isShowingCostPrice }
                .maxOfOrNull { it.priceUpdatedAtMs } ?: 0L,
            neverRefreshedCount = filtered.count { it.isShowingCostPrice },
            refreshError = transient.error,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = InvestmentUiState(),
    )

    fun selectMarket(market: MarketType?) {
        selectedMarket.value = market
    }

    fun clearMessage() {
        statusMessage.value = null
    }

    fun clearRefreshError() {
        refreshError.value = null
    }

    fun refreshQuotes() {
        if (isRefreshing.value) return
        viewModelScope.launch {
            isRefreshing.value = true
            refreshError.value = null
            val result = runCatching { phase2Engine.refreshAllQuotes() }
            isRefreshing.value = false
            val updated = result.getOrNull()
            when {
                updated == null -> refreshError.value =
                    "没能连上行情服务，价格还是上一次的。检查一下网络，然后再试一次。"
                updated > 0 -> statusMessage.value = "已更新 $updated 只的行情价格"
                uiState.value.totalHoldingCount == 0 -> statusMessage.value = "还没有持仓，先记一笔再刷新行情"
                else -> refreshError.value =
                    "这次一只都没取到行情。检查一下代码是不是填错了，或者网络能不能用。"
            }
        }
    }

    fun buyHolding(
        marketType: MarketType,
        symbol: String,
        name: String,
        sharesDecimal: String,
        unitPriceDecimal: String,
        deductCashAccountId: Long?,
    ) {
        val addedShares = sharesDecimal.toBigDecimalOrNull()
        val unitPrice = unitPriceDecimal.toBigDecimalOrNull()
        if (symbol.isBlank()) {
            statusMessage.value = "代码不能空着"
            return
        }
        if (addedShares == null || addedShares <= BigDecimal.ZERO) {
            statusMessage.value = "数量要填一个大于 0 的数字"
            return
        }
        if (unitPrice == null || unitPrice <= BigDecimal.ZERO) {
            statusMessage.value = "单价要填一个大于 0 的数字"
            return
        }

        viewModelScope.launch {
            val result = runCatching {
                val existingInvestAcc = uiState.value.investmentAccounts.firstOrNull()
                val investAccountId = existingInvestAcc?.id ?: ledgerEngine.saveAccount(
                    Account(
                        name = "证券/基金投资户",
                        type = AccountType.INVESTMENT,
                        currencyCode = "CNY",
                        balance = Money.ZERO,
                        includeInNetWorth = true,
                        icon = "trending_up",
                        colorArgb = 0xFFEF6C00L,
                    ),
                )
                phase2Engine.buyHolding(
                    investmentAccountId = investAccountId,
                    marketType = marketType,
                    symbol = symbol,
                    name = name,
                    sharesDecimal = sharesDecimal,
                    unitPriceDecimal = unitPriceDecimal,
                    currencyCode = marketType.defaultCurrency,
                    deductCashAccountId = deductCashAccountId,
                    ledgerId = uiState.value.activeLedgerId,
                )
            }
            statusMessage.value = result.fold(
                onSuccess = { "已记下这笔买入：${symbol.trim().uppercase()}" },
                onFailure = { "没能记下这笔买入，请再试一次" },
            )
        }
    }

    fun sellHolding(holdingId: Long, shares: String, price: String, creditCashAccountId: Long?) {
        val sharesToSell = shares.toBigDecimalOrNull()
        val unitPrice = price.toBigDecimalOrNull()
        if (sharesToSell == null || sharesToSell <= BigDecimal.ZERO) {
            statusMessage.value = "卖出数量要大于 0"
            return
        }
        if (unitPrice == null || unitPrice <= BigDecimal.ZERO) {
            statusMessage.value = "卖出单价要大于 0"
            return
        }

        viewModelScope.launch {
            val result = runCatching {
                phase2Engine.sellHolding(
                    holdingId = holdingId,
                    sharesToSellDecimal = shares,
                    unitPriceDecimal = price,
                    creditCashAccountId = creditCashAccountId,
                    ledgerId = uiState.value.activeLedgerId,
                )
            }
            statusMessage.value = result.fold(
                onSuccess = { "已记下这笔卖出" },
                onFailure = { "没能记下这笔卖出，请再试一次" },
            )
        }
    }

    fun recordDividend(holdingId: Long, amount: Money, creditCashAccountId: Long?) {
        if (!amount.isPositive) {
            statusMessage.value = "分红金额要大于 0"
            return
        }
        viewModelScope.launch {
            val result = runCatching {
                phase2Engine.recordDividend(
                    holdingId = holdingId,
                    dividendAmount = amount,
                    creditCashAccountId = creditCashAccountId,
                    ledgerId = uiState.value.activeLedgerId,
                )
            }
            statusMessage.value = result.fold(
                onSuccess = { "已记下这笔分红" },
                onFailure = { "没能记下这笔分红，请再试一次" },
            )
        }
    }

    fun updateManualPrice(holdingId: Long, price: String) {
        val parsed = price.toBigDecimalOrNull()
        if (parsed == null || parsed <= BigDecimal.ZERO) {
            statusMessage.value = "价格要大于 0"
            return
        }
        viewModelScope.launch {
            val result = runCatching { phase2Engine.updateHoldingPriceManually(holdingId, price) }
            statusMessage.value = result.fold(
                onSuccess = { "已更新价格，市值和盈亏跟着变了" },
                onFailure = { "没能更新价格，请再试一次" },
            )
        }
    }

    fun deleteHolding(holdingId: Long) {
        viewModelScope.launch {
            val result = runCatching { phase2Engine.deleteHolding(holdingId) }
            statusMessage.value = result.fold(
                onSuccess = { "已删除这只持仓" },
                onFailure = { "没能删除这只持仓，请再试一次" },
            )
        }
    }
}
