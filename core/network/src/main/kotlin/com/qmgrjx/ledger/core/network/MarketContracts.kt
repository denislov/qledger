package com.qmgrjx.ledger.core.network

import com.qmgrjx.ledger.core.model.FxRate
import com.qmgrjx.ledger.core.model.MarketType
import com.qmgrjx.ledger.core.model.QuoteResult

interface FxRateProvider {
    suspend fun fetchRatesToCny(): Result<List<FxRate>>
}

interface MarketQuoteProvider {
    fun supports(marketType: MarketType): Boolean
    suspend fun fetchQuotes(symbols: List<String>, marketType: MarketType): Map<String, QuoteResult>
}

interface QuoteRouter {
    suspend fun fetchQuotes(requests: Map<MarketType, List<String>>): Map<Pair<MarketType, String>, QuoteResult>
}
