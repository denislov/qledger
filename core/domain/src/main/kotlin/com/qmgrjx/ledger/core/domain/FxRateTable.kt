package com.qmgrjx.ledger.core.domain

import com.qmgrjx.ledger.core.model.CurrencyCatalog
import com.qmgrjx.ledger.core.model.FxRate
import com.qmgrjx.ledger.core.model.Money
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Immutable, pre-resolved FX lookup table.
 *
 * [FxConverter] resolves a pair by scanning the raw rate list up to six times (direct,
 * inverse, then two CNY legs). Called from inside aggregation loops it turns into a hot
 * path: budgets loop `O(budgets × transactions)` and each iteration performs those scans.
 *
 * [FxRateTable] builds every needed rate once (direct, inverse and CNY-triangulated) and
 * then answers lookups in O(1). Build it once per aggregation pass and reuse it.
 */
class FxRateTable private constructor(
    private val rates: Map<Pair<String, String>, BigDecimal>,
) {

    /** Direct pair only, if the table happens to hold one. */
    private fun direct(from: String, to: String): BigDecimal? = rates[from to to]

    fun resolve(fromCurrency: String, toCurrency: String): BigDecimal {
        val from = fromCurrency.uppercase()
        val to = toCurrency.uppercase()
        if (from == to) return BigDecimal.ONE
        direct(from, to)?.let { return it }

        // Only the reverse was supplied
        rates[to to from]?.let { inverse ->
            if (inverse > BigDecimal.ZERO) {
                return BigDecimal.ONE.divide(inverse, INVERSE_SCALE, RoundingMode.HALF_UP)
            }
        }

        // Otherwise fall back to the shipped defaults rather than silently using 1.0
        return CurrencyCatalog.defaultRate(from, to)
    }

    fun convert(amount: Money, fromCurrency: String, toCurrency: String): Money {
        val from = fromCurrency.uppercase()
        val to = toCurrency.uppercase()
        if (from == to || amount.isZero) return amount

        // A pair reachable by multiplication keeps the historical "multiply" semantics.
        direct(from, to)?.let { stored ->
            if (stored > BigDecimal.ZERO) return amount.convert(stored)
        }
        // A pair that only exists the other way round divides, matching FxConverter.convert.
        rates[to to from]?.let { inverse ->
            if (inverse > BigDecimal.ZERO) {
                val divided = amount.toBigDecimal().divide(inverse, Money.SCALE, RoundingMode.HALF_UP)
                return Money.fromBigDecimal(divided)
            }
        }
        return amount.convert(resolve(from, to))
    }

    /**
     * True when [convert] would answer by multiplication (as opposed to division), used by
     * callers that persist the applied rate alongside the record.
     */
    fun isDirect(fromCurrency: String, toCurrency: String): Boolean =
        direct(fromCurrency.uppercase(), toCurrency.uppercase()) != null

    companion object {
        private const val INVERSE_SCALE = 12

        /** Matches the rounding `FxConverter.resolveRate` uses for triangulated pairs. */
        private const val CROSS_SCALE = 6

        val EMPTY: FxRateTable = FxRateTable(emptyMap())

        fun of(rates: List<FxRate>): FxRateTable {
            if (rates.isEmpty()) return EMPTY

            val normalized = rates.mapNotNull { rate ->
                val base = rate.baseCurrency.uppercase()
                val quote = rate.quoteCurrency.uppercase()
                val value = rate.rateDecimal.toBigDecimalOrNull() ?: return@mapNotNull null
                if (value <= BigDecimal.ZERO || base == quote) return@mapNotNull null
                Triple(base, quote, value)
            }
            if (normalized.isEmpty()) return EMPTY

            val map = HashMap<Pair<String, String>, BigDecimal>(normalized.size * 6)

            // Pass 1 — the stored pairs, plus their inverses.
            normalized.forEach { (base, quote, value) ->
                map[base to quote] = value
                map.putIfAbsent(
                    quote to base,
                    BigDecimal.ONE.divide(value, INVERSE_SCALE, RoundingMode.HALF_UP),
                )
            }

            // Pass 2 — one authoritative "X -> CNY" leg per currency, taken only from the
            // original rate list. Deriving it from `map` would risk picking up an inverse.
            val toCny = HashMap<String, BigDecimal>()
            normalized.forEach { (base, quote, value) ->
                when {
                    quote == "CNY" -> toCny.putIfAbsent(base, value)
                    base == "CNY" -> toCny.putIfAbsent(
                        quote,
                        BigDecimal.ONE.divide(value, INVERSE_SCALE, RoundingMode.HALF_UP),
                    )
                }
            }

            // Pass 3 — triangulate every cross pair through CNY, mirroring
            // FxConverter.resolveRate's 6-decimal rounding so both paths agree to the cent.
            val currencies = toCny.keys.toList()
            currencies.forEach { from ->
                currencies.forEach { to ->
                    if (from == to) return@forEach
                    val key = from to to
                    if (map.containsKey(key)) return@forEach
                    val fromLeg = toCny[from] ?: return@forEach
                    val toLeg = toCny[to] ?: return@forEach
                    if (fromLeg <= BigDecimal.ZERO || toLeg <= BigDecimal.ZERO) return@forEach
                    map[key] = fromLeg.divide(toLeg, CROSS_SCALE, RoundingMode.HALF_UP)
                }
            }

            return FxRateTable(map)
        }
    }
}
