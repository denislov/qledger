package com.qmgrjx.ledger.core.model

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

/** Principal is already part of the bank balance. Interest is simple and paid once at maturity. */
data class TermDeposit(val principal: Money, val start: LocalDate, val months: Int, val rate: String) {
    init {
        require(principal.isPositive && months in 1..600 && start.year in 1900..9999) { "请检查本金、起存日和期限（1 至 600 个月）" }
        require(rate.matches(Regex("""[0-9]{1,3}(\.[0-9]{1,6})?""")) && rate.toBigDecimal() <= BigDecimal("100")) {
            "年利率须在 0 至 100 之间，最多 6 位小数"
        }
    }

    val maturity: LocalDate = start.plusMonths(months.toLong())
    val interest: Money = Money.fromBigDecimal(
        principal.toBigDecimal().multiply(rate.toBigDecimal()).multiply(months.toBigDecimal())
            .divide(BigDecimal("1200"), Money.SCALE, RoundingMode.HALF_UP),
    )
    init {
        require(principal.scaled <= Long.MAX_VALUE - interest.scaled) { "本息合计超出范围" }
    }
}
