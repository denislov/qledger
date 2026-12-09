package com.qmgrjx.ledger.core.domain

import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.AccountType
import com.qmgrjx.ledger.core.model.DEFAULT_BILLING_DAY
import com.qmgrjx.ledger.core.model.Money
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/**
 * A card that was imported (or created before the day fields existed) carries no billing day at
 * all. The statement then has to fall back to something, and whatever it falls back to is what the
 * user is shown on the detail page — so the form must not invent a different day, and this test
 * pins the fallback to a single number instead of a literal buried in the calculator.
 */
class CreditCardDayFallbackTest {

    private val zone = ZoneId.of("UTC")
    private val today = LocalDate.of(2026, 6, 15)

    private fun card(billingDay: Int?, repaymentDay: Int?) = Account(
        id = 9L,
        name = "花呗",
        type = AccountType.CREDIT_PAY,
        currencyCode = "CNY",
        balance = Money.ZERO,
        creditLimit = Money.fromMajor(20_000),
        billingDay = billingDay,
        repaymentDay = repaymentDay,
    )

    private fun summary(billingDay: Int?, repaymentDay: Int?) =
        CreditCardBillCalculator.calculate(
            account = card(billingDay, repaymentDay),
            transactions = emptyList(),
            today = today,
            zoneId = zone,
        )

    @Test
    fun aCardWithNoDayIsSettledOnTheDeclaredDefault() {
        val bill = summary(null, null)
        assertEquals(DEFAULT_BILLING_DAY, bill.cycleEndDate.dayOfMonth)
        assertEquals(today.withDayOfMonth(DEFAULT_BILLING_DAY), bill.cycleEndDate)
    }

    /**
     * The bug this guards against: "no day stored" and "day stored as the default" looked the same
     * on the detail page but produced different grouping once the form wrote its placeholder value
     * to the database. Both must calculate the same cycle.
     */
    @Test
    fun noStoredDayBehavesExactlyLikeTheDefaultStoredAsADay() {
        val absent = summary(null, null)
        val explicit = summary(DEFAULT_BILLING_DAY, null)
        assertEquals(explicit.cycleEndDate, absent.cycleEndDate)
        assertEquals(explicit.cycleStartDate, absent.cycleStartDate)
        assertEquals(explicit.nextRepaymentDate, absent.nextRepaymentDate)
    }

    /** ...and the assertion above is not vacuous: a different stored day really does move the cycle. */
    @Test
    fun aDifferentStoredDayMovesTheCycle() {
        val absent = summary(null, null)
        val fifth = summary(5, null)
        assertNotEquals(fifth.cycleEndDate, absent.cycleEndDate)
    }

    @Test
    fun aCardWithNoDayIsRepaidOnTheDeclaredDefault() {
        val bill = summary(null, null)
        assertEquals(com.qmgrjx.ledger.core.model.DEFAULT_REPAYMENT_DAY, bill.nextRepaymentDate.dayOfMonth)
    }
}
