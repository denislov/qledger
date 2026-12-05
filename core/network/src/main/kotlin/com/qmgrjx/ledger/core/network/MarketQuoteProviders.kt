package com.qmgrjx.ledger.core.network

import com.qmgrjx.ledger.core.model.MarketType
import com.qmgrjx.ledger.core.model.QuoteResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.math.BigDecimal
import java.nio.charset.Charset
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Tencent public quote provider for CN A-shares and CN ETFs (no API key required).
 */
@Singleton
class TencentCnStockQuoteProvider @Inject constructor(
    private val client: OkHttpClient,
) : MarketQuoteProvider {

    override fun supports(marketType: MarketType): Boolean =
        marketType == MarketType.CN_STOCK || marketType == MarketType.CN_ETF

    override suspend fun fetchQuotes(
        symbols: List<String>,
        marketType: MarketType,
    ): Map<String, QuoteResult> = withContext(Dispatchers.IO) {
        if (symbols.isEmpty()) return@withContext emptyMap()
        val normalizedMap = symbols.associateWith { normalizeSymbol(it) }
        val query = normalizedMap.values.distinct().joinToString(",")
        val url = "https://qt.gtimg.cn/q=$query"

        val body = runCatching {
            val request = Request.Builder().url(url).get().build()
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching ""
                val bytes = resp.body?.bytes() ?: return@runCatching ""
                String(bytes, Charset.forName("GBK"))
            }
        }.getOrDefault("")

        val parsedByNorm = parseTencentPayload(body)
        buildMap {
            normalizedMap.forEach { (orig, norm) ->
                parsedByNorm[norm]?.let { put(orig, it.copy(symbol = orig)) }
            }
        }
    }

    internal fun normalizeSymbol(raw: String): String {
        val cleaned = raw.trim().lowercase()
        if (cleaned.startsWith("sh") || cleaned.startsWith("sz") || cleaned.startsWith("bj")) {
            return cleaned
        }
        return when {
            cleaned.startsWith("6") || cleaned.startsWith("5") || cleaned.startsWith("9") -> "sh$cleaned"
            cleaned.startsWith("8") || cleaned.startsWith("4") -> "bj$cleaned"
            else -> "sz$cleaned"
        }
    }

    internal fun parseTencentPayload(payload: String): Map<String, QuoteResult> {
        val result = mutableMapOf<String, QuoteResult>()
        val now = System.currentTimeMillis()
        payload.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (!trimmed.startsWith("v_")) return@forEach
            val eqIdx = trimmed.indexOf('=')
            if (eqIdx <= 2) return@forEach
            val key = trimmed.substring(2, eqIdx).lowercase()
            val quoted = trimmed.substring(eqIdx + 1).trim().trimEnd(';').trim('"')
            val parts = quoted.split('~')
            if (parts.size < 33) return@forEach
            val name = parts[1].trim()
            val price = parts[3].trim().toBigDecimalOrNull() ?: return@forEach
            if (price <= BigDecimal.ZERO) return@forEach
            val changePct = parts[32].trim().toFloatOrNull()
            result[key] = QuoteResult(
                symbol = key,
                name = name.ifBlank { null },
                priceDecimal = price.stripTrailingZeros().toPlainString(),
                changePercent = changePct,
                currencyCode = "CNY",
                updatedAtMs = now,
            )
        }
        return result
    }
}

/**
 * EastMoney public fund estimate/NAV provider for China open-end mutual funds.
 */
@Singleton
class EastMoneyFundQuoteProvider @Inject constructor(
    private val client: OkHttpClient,
    private val json: Json,
) : MarketQuoteProvider {

    override fun supports(marketType: MarketType): Boolean = marketType == MarketType.CN_FUND

    override suspend fun fetchQuotes(
        symbols: List<String>,
        marketType: MarketType,
    ): Map<String, QuoteResult> = withContext(Dispatchers.IO) {
        val result = mutableMapOf<String, QuoteResult>()
        for (raw in symbols.distinct()) {
            val code = raw.trim()
            if (code.isEmpty()) continue
            val url = "https://fundgz.1234567.com.cn/js/$code.js"
            runCatching {
                val req = Request.Builder().url(url).get().build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val body = resp.body?.string().orEmpty()
                    parseFundJsonp(body, code)?.let { result[raw] = it }
                }
            }
        }
        result
    }

    internal fun parseFundJsonp(jsonp: String, symbol: String): QuoteResult? {
        val start = jsonp.indexOf('{')
        val end = jsonp.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val obj = runCatching {
            json.parseToJsonElement(jsonp.substring(start, end + 1)).jsonObject
        }.getOrNull() ?: return null

        val name = obj["name"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
        val priceStr = obj["gsz"]?.jsonPrimitive?.content?.takeIf { it.toBigDecimalOrNull() != null }
            ?: obj["dwjz"]?.jsonPrimitive?.content?.takeIf { it.toBigDecimalOrNull() != null }
            ?: return null
        val changePct = obj["gszzl"]?.jsonPrimitive?.content?.toFloatOrNull()

        return QuoteResult(
            symbol = symbol,
            name = name,
            priceDecimal = BigDecimal(priceStr).stripTrailingZeros().toPlainString(),
            changePercent = changePct,
            currencyCode = "CNY",
            updatedAtMs = System.currentTimeMillis(),
        )
    }
}

/**
 * CoinGecko public API provider for major cryptocurrencies (USD-denominated).
 */
@Singleton
class CoinGeckoCryptoQuoteProvider @Inject constructor(
    private val client: OkHttpClient,
    private val json: Json,
) : MarketQuoteProvider {

    private val tickerToId = mapOf(
        "BTC" to "bitcoin",
        "ETH" to "ethereum",
        "SOL" to "solana",
        "BNB" to "binancecoin",
        "USDT" to "tether",
        "USDC" to "usd-coin",
        "XRP" to "ripple",
        "DOGE" to "dogecoin",
        "ADA" to "cardano",
        "TON" to "the-open-network",
        "SUI" to "sui",
        "AVAX" to "avalanche-2",
        "LINK" to "chainlink",
        "DOT" to "polkadot",
    )

    override fun supports(marketType: MarketType): Boolean = marketType == MarketType.CRYPTO

    override suspend fun fetchQuotes(
        symbols: List<String>,
        marketType: MarketType,
    ): Map<String, QuoteResult> = withContext(Dispatchers.IO) {
        if (symbols.isEmpty()) return@withContext emptyMap()
        val symbolToId = symbols.associateWith { raw ->
            tickerToId[raw.trim().uppercase()] ?: raw.trim().lowercase()
        }
        val idsParam = symbolToId.values.distinct().joinToString(",")
        val url = "https://api.coingecko.com/api/v3/simple/price?ids=$idsParam&vs_currencies=usd&include_24hr_change=true"

        val body = runCatching {
            val req = Request.Builder().url(url).get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) "" else resp.body?.string().orEmpty()
            }
        }.getOrDefault("")

        if (body.isBlank()) return@withContext emptyMap()
        val parsed = parseCoinGeckoJson(body)
        buildMap {
            symbolToId.forEach { (orig, id) ->
                parsed[id]?.let { put(orig, it.copy(symbol = orig)) }
            }
        }
    }

    internal fun parseCoinGeckoJson(rawJson: String): Map<String, QuoteResult> {
        val root = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull() ?: return emptyMap()
        val now = System.currentTimeMillis()
        return buildMap {
            for ((id, el) in root) {
                val obj = runCatching { el.jsonObject }.getOrNull() ?: continue
                val usd = obj["usd"]?.jsonPrimitive?.doubleOrNull ?: continue
                val change = obj["usd_24h_change"]?.jsonPrimitive?.floatOrNull
                put(
                    id,
                    QuoteResult(
                        symbol = id,
                        name = null,
                        priceDecimal = BigDecimal.valueOf(usd).stripTrailingZeros().toPlainString(),
                        changePercent = change,
                        currencyCode = "USD",
                        updatedAtMs = now,
                    ),
                )
            }
        }
    }
}

@Singleton
class CompositeQuoteRouter @Inject constructor(
    private val cnStockProvider: TencentCnStockQuoteProvider,
    private val cnFundProvider: EastMoneyFundQuoteProvider,
    private val cryptoProvider: CoinGeckoCryptoQuoteProvider,
) : QuoteRouter {

    private val providers: List<MarketQuoteProvider> = listOf(
        cnStockProvider,
        cnFundProvider,
        cryptoProvider,
    )

    override suspend fun fetchQuotes(
        requests: Map<MarketType, List<String>>,
    ): Map<Pair<MarketType, String>, QuoteResult> = buildMap {
        for ((market, symbols) in requests) {
            val provider = providers.firstOrNull { it.supports(market) } ?: continue
            val quotes = provider.fetchQuotes(symbols, market)
            quotes.forEach { (sym, quote) ->
                put(market to sym, quote)
            }
        }
    }
}
