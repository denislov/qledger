package com.qmgrjx.ledger.core.domain

import com.qmgrjx.ledger.core.model.CurrencyCatalog
import com.qmgrjx.ledger.core.model.FxRate
import com.qmgrjx.ledger.core.model.Money
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Pure FX rate resolver supporting direct, inverse, and CNY-triangulated lookups.
 */
object FxConverter {

    fun resolveRate(
        fromCurrency: String,
        toCurrency: String,
        rates: List<FxRate>,
    ): BigDecimal {
        val from = fromCurrency.uppercase()
        val to = toCurrency.uppercase()
        if (from == to) return BigDecimal.ONE

        val direct = rates.firstOrNull {
            it.baseCurrency.equals(from, true) && it.quoteCurrency.equals(to, true)
        }?.rateDecimal?.toBigDecimalOrNull()
        if (direct != null && direct > BigDecimal.ZERO) return direct

        val inverse = rates.firstOrNull {
            it.baseCurrency.equals(to, true) && it.quoteCurrency.equals(from, true)
        }?.rateDecimal?.toBigDecimalOrNull()
        if (inverse != null && inverse > BigDecimal.ZERO) {
            return BigDecimal.ONE.divide(inverse, 12, RoundingMode.HALF_UP)
        }

        // Triangulate via CNY
        val fromToCny = if (from == "CNY") {
            BigDecimal.ONE
        } else {
            rates.firstOrNull {
                it.baseCurrency.equals(from, true) && it.quoteCurrency.equals("CNY", true)
            }?.rateDecimal?.toBigDecimalOrNull()
                ?: CurrencyCatalog.defaultRate(from, "CNY")
        }
        val toToCny = if (to == "CNY") {
            BigDecimal.ONE
        } else {
            rates.firstOrNull {
                it.baseCurrency.equals(to, true) && it.quoteCurrency.equals("CNY", true)
            }?.rateDecimal?.toBigDecimalOrNull()
                ?: CurrencyCatalog.defaultRate(to, "CNY")
        }

        return fromToCny.divide(toToCny, 6, RoundingMode.HALF_UP)
    }

    fun convert(
        amount: Money,
        fromCurrency: String,
        toCurrency: String,
        rates: List<FxRate>,
    ): Money {
        val from = fromCurrency.uppercase()
        val to = toCurrency.uppercase()
        if (from == to || amount.isZero) return amount

        val direct = rates.firstOrNull {
            it.baseCurrency.equals(from, true) && it.quoteCurrency.equals(to, true)
        }?.rateDecimal?.toBigDecimalOrNull()
        if (direct != null && direct > BigDecimal.ZERO) {
            return amount.convert(direct)
        }

        val inverse = rates.firstOrNull {
            it.baseCurrency.equals(to, true) && it.quoteCurrency.equals(from, true)
        }?.rateDecimal?.toBigDecimalOrNull()
        if (inverse != null && inverse > BigDecimal.ZERO) {
            val divided = amount.toBigDecimal().divide(inverse, Money.SCALE, RoundingMode.HALF_UP)
            return Money.fromBigDecimal(divided)
        }

        val rate = resolveRate(from, to, rates)
        return amount.convert(rate)
    }
}
