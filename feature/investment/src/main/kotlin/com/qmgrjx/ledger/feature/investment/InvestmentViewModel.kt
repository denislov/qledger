package com.qmgrjx.ledger.feature.investment

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.qmgrjx.ledger.core.datastore.UserPreferencesRepository
import com.qmgrjx.ledger.core.domain.AnalyticsCalculator
import com.qmgrjx.ledger.core.domain.LedgerEngine
import com.qmgrjx.ledger.core.domain.Phase2FinanceEngine
import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.AccountType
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
import javax.inject.Inject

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
)

@HiltViewModel
class InvestmentViewModel @Inject constructor(
    private val ledgerEngine: LedgerEngine,
    private val phase2Engine: Phase2FinanceEngine,
    private val prefsRepo: UserPreferencesRepository,
) : ViewModel() {

    private val selectedMarket = MutableStateFlow<MarketType?>(null)
    private val isRefreshing = MutableStateFlow(false)
    private val statusMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<InvestmentUiState> = combine(
        phase2Engine.observeHoldings(),
        ledgerEngine.observeAccounts(),
        ledgerEngine.observeFxRates(),
        prefsRepo.preferences,
        combine(selectedMarket, isRefreshing, statusMessage) { m, r, msg -> Triple(m, r, msg) },
    ) { holdings, accounts, fxRates, prefs, (market, refreshing, message) ->
        val filtered = if (market == null) holdings else holdings.filter { it.marketType == market }
        val overview = AnalyticsCalculator.computePortfolioOverview(
            holdings = filtered,
            baseCurrency = prefs.baseCurrency,
            fxRates = fxRates,
        )
        InvestmentUiState(
            overview = overview,
            selectedMarket = market,
            investmentAccounts = accounts.filter { it.type == AccountType.INVESTMENT && !it.isArchived },
            cashAccounts = accounts.filter {
                it.type in setOf(AccountType.BANK, AccountType.E_WALLET, AccountType.CASH) &&
                    it.scopeLedgerId == null && !it.isArchived
            },
            activeLedgerId = prefs.activeLedgerId,
            hideAmounts = prefs.hideAmounts,
            isRefreshingQuotes = refreshing,
            statusMessage = message,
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

    fun refreshQuotes() {
        if (isRefreshing.value) return
        viewModelScope.launch {
            isRefreshing.value = true
            val count = runCatching { phase2Engine.refreshAllQuotes() }.getOrDefault(-1)
            isRefreshing.value = false
            statusMessage.value = when {
                count > 0 -> "已更新 $count 只标的实时行情"
                count == 0 -> "暂无可更新行情（请检查代码或网络连接）"
                else -> "行情刷新失败，请检查网络连接"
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
        viewModelScope.launch {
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
            statusMessage.value = "已记录持仓：$symbol"
        }
    }

    fun sellHolding(holdingId: Long, shares: String, price: String, creditCashAccountId: Long?) {
        viewModelScope.launch {
            phase2Engine.sellHolding(
                holdingId = holdingId,
                sharesToSellDecimal = shares,
                unitPriceDecimal = price,
                creditCashAccountId = creditCashAccountId,
                ledgerId = uiState.value.activeLedgerId,
            )
            statusMessage.value = "已记录卖出"
        }
    }

    fun recordDividend(holdingId: Long, amount: Money, creditCashAccountId: Long?) {
        viewModelScope.launch {
            phase2Engine.recordDividend(
                holdingId = holdingId,
                dividendAmount = amount,
                creditCashAccountId = creditCashAccountId,
                ledgerId = uiState.value.activeLedgerId,
            )
            statusMessage.value = "已记录分红收益"
        }
    }

    fun updateManualPrice(holdingId: Long, price: String) {
        viewModelScope.launch {
            phase2Engine.updateHoldingPriceManually(holdingId, price)
            statusMessage.value = "已更新最新净值/价格"
        }
    }

    fun deleteHolding(holdingId: Long) {
        viewModelScope.launch {
            phase2Engine.deleteHolding(holdingId)
        }
    }
}
