package com.qmgrjx.ledger.core.network

import com.qmgrjx.ledger.core.model.CurrencyCatalog
import com.qmgrjx.ledger.core.model.FxRate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.math.BigDecimal
import java.math.RoundingMode
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class OpenErApiFxProvider @Inject constructor(
    private val client: OkHttpClient,
    private val json: Json,
) : FxRateProvider {

    override suspend fun fetchRatesToCny(): Result<List<FxRate>> = withContext(Dispatchers.IO) {
        val primary = runCatching {
            val body = fetchUrl("https://open.er-api.com/v6/latest/CNY")
            parseCnyBaseRatesJson(body, ratesKey = "rates")
        }
        if (primary.isSuccess && primary.getOrNull().orEmpty().isNotEmpty()) {
            return@withContext primary
        }
        runCatching {
            val body = fetchUrl("https://api.frankfurter.app/latest?from=CNY")
            parseCnyBaseRatesJson(body, ratesKey = "rates")
        }
    }

    private fun fetchUrl(url: String): String {
        val request = Request.Builder().url(url).get().build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("HTTP ${response.code}")
            return response.body?.string().orEmpty()
        }
    }

    internal fun parseCnyBaseRatesJson(rawJson: String, ratesKey: String = "rates"): List<FxRate> {
        val root = json.parseToJsonElement(rawJson).jsonObject
        val ratesObj = root[ratesKey]?.jsonObject ?: return emptyList()
        val now = System.currentTimeMillis()
        val supportedCodes = CurrencyCatalog.supported.map { it.code }.toSet()

        return buildList {
            add(FxRate("CNY", "CNY", "1.0000", now))
            for ((code, valueEl) in ratesObj) {
                val upper = code.uppercase()
                if (upper == "CNY" || upper !in supportedCodes) continue
                val cnyToForeign = valueEl.jsonPrimitive.doubleOrNull ?: continue
                if (cnyToForeign <= 0.0) continue
                val foreignToCny = BigDecimal.ONE.divide(
                    BigDecimal.valueOf(cnyToForeign),
                    6,
                    RoundingMode.HALF_UP,
                )
                add(
                    FxRate(
                        baseCurrency = upper,
                        quoteCurrency = "CNY",
                        rateDecimal = foreignToCny.stripTrailingZeros().toPlainString(),
                        updatedAtMs = now,
                    ),
                )
            }
            // Keep USDT pegged to USD rate if USD was fetched
            val usdRate = firstOrNull { it.baseCurrency == "USD" }
            if (usdRate != null && none { it.baseCurrency == "USDT" }) {
                add(usdRate.copy(baseCurrency = "USDT"))
            }
        }
    }
}
