package com.qmgrjx.ledger.core.model

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs

/**
 * Fixed-point monetary value stored as scaled Long (scale = 4, i.e., 10^-4).
 * Example: ¥12.34 -> scaled = 123_400L.
 * Avoids all binary floating-point rounding errors across accounting and FX calculations.
 */
@JvmInline
value class Money(val scaled: Long) : Comparable<Money> {

    operator fun plus(other: Money): Money = Money(Math.addExact(scaled, other.scaled))

    operator fun minus(other: Money): Money = Money(Math.subtractExact(scaled, other.scaled))

    operator fun unaryMinus(): Money = Money(Math.negateExact(scaled))

    fun abs(): Money = Money(abs(scaled))

    val isZero: Boolean get() = scaled == 0L
    val isPositive: Boolean get() = scaled > 0L
    val isNegative: Boolean get() = scaled < 0L

    fun toBigDecimal(): BigDecimal = BigDecimal.valueOf(scaled, SCALE)

    /**
     * Converts this amount using [exchangeRate] (units of target currency per 1 unit of source currency).
     */
    fun convert(exchangeRate: BigDecimal): Money {
        val result = toBigDecimal()
            .multiply(exchangeRate)
            .setScale(SCALE, RoundingMode.HALF_UP)
        return fromBigDecimal(result)
    }

    /**
     * Formats amount with currency symbol, thousands separators, and currency-appropriate decimals.
     */
    fun format(
        currencyCode: String = "CNY",
        showSign: Boolean = false,
        showSymbol: Boolean = true,
        hideAmount: Boolean = false,
    ): String {
        if (hideAmount) return if (showSymbol) "${CurrencyCatalog.symbolOf(currencyCode)}****" else "****"
        val currency = CurrencyCatalog.find(currencyCode)
        val digits = currency.displayDecimals
        val formatter = formatters(digits)
        val bd = toBigDecimal().abs().setScale(digits, RoundingMode.HALF_UP)
        val signPrefix = when {
            scaled < 0L -> "-"
            showSign && scaled > 0L -> "+"
            else -> ""
        }
        val symbolPrefix = if (showSymbol) currency.symbol else ""
        val formatted = synchronized(formatter) { formatter.format(bd) }
        return "$signPrefix$symbolPrefix$formatted"
    }

    fun formatPlain(decimals: Int = 2): String {
        val bd = toBigDecimal().setScale(decimals, RoundingMode.HALF_UP)
        return bd.stripTrailingZeros().toPlainString().let { raw ->
            if (raw.contains('.')) raw else bd.toPlainString()
        }
    }

    override fun compareTo(other: Money): Int = scaled.compareTo(other.scaled)

    companion object {
        const val SCALE: Int = 4
        const val FACTOR: Long = 10_000L
        val ZERO: Money = Money(0L)

        /**
         * `DecimalFormat` construction parses a pattern and builds symbol tables, which is far
         * too expensive to repeat for every row of every frame. Cache one instance per decimal
         * count; the instances are mutable so callers must synchronize.
         */
        private val formatterCache = arrayOfNulls<DecimalFormat>(4)

        private fun formatters(digits: Int): DecimalFormat {
            val index = digits.coerceIn(0, 3)
            formatterCache[index]?.let { return it }
            val pattern = if (index == 0) "#,##0" else "#,##0.${"0".repeat(index)}"
            val created = DecimalFormat(pattern, DecimalFormatSymbols(Locale.US))
            formatterCache[index] = created
            return created
        }

        fun fromBigDecimal(value: BigDecimal): Money {
            val rescaled = value.setScale(SCALE, RoundingMode.HALF_UP)
            return Money(rescaled.movePointRight(SCALE).longValueExact())
        }

        fun fromMajor(amount: Long): Money = Money(Math.multiplyExact(amount, FACTOR))

        fun parse(raw: String): Money? {
            val cleaned = raw.trim().replace(",", "")
            if (cleaned.isEmpty()) return null
            return runCatching {
                fromBigDecimal(BigDecimal(cleaned))
            }.getOrNull()
        }

        fun parseOrZero(raw: String): Money = parse(raw) ?: ZERO
    }
}
