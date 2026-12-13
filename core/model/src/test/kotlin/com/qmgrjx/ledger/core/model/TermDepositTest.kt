package com.qmgrjx.ledger.core.model

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class TermDepositTest {
    private val start = LocalDate.of(2024, 1, 31)

    @Test
    fun shortMonthsAndSimpleInterestRoundOnlyAtSettlement() {
        val term = TermDeposit(Money.fromMajor(1000), start, 1, "2.125")
        assertEquals(LocalDate.of(2024, 2, 29), term.maturity)
        assertEquals(Money(17708), term.interest)
        assertEquals(Money.fromMajor(50), term.copy(months = 24, rate = "2.5").interest)
    }

    @Test
    fun rejectsInvalidTermsAndUnrepresentableTotals() {
        for (rate in listOf("-1", "1e9", "100.01", "1.0000001")) {
            assertThrows(IllegalArgumentException::class.java) { TermDeposit(Money(1), start, 1, rate) }
        }
        assertThrows(IllegalArgumentException::class.java) { TermDeposit(Money(1), start, 0, "2") }
        assertThrows(IllegalArgumentException::class.java) { TermDeposit(Money(Long.MAX_VALUE), start, 12, "1") }
    }
}
