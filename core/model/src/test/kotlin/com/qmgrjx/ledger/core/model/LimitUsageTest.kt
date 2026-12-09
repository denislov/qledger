package com.qmgrjx.ledger.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The numbers under a card and under a loan come from the same two stored values and mean opposite
 * things. These assertions pin the meaning, because the screen that drew them used one subtraction
 * for both and told a 网贷 with nothing repaid that it had ¥50,000 available.
 */
class LimitUsageTest {

    private val limit = Money.fromMajor(50_000)

    @Test
    fun aCardShowsWhatIsLeftToSpend() {
        // Owes 12,500 of a 50,000 limit.
        val usage = AccountType.CREDIT_CARD.limitUsage(balance = Money.fromMajor(-12_500), limit = limit)!!
        assertTrue(usage.isRevolving)
        assertEquals(Money.fromMajor(12_500), usage.spent)
        assertEquals(Money.fromMajor(37_500), usage.leftToSpend)
        assertEquals(0.25f, usage.ratio, 0.0001f)
    }

    /**
     * The bug in one assertion. A 网贷 borrowed in full and not a penny repaid: 已还 is 0, and there
     * is no 可用 at all — the row used to print 可用 ¥0.00 at best, and 可用 ¥50,000.00 when the
     * balance had not been filled in yet.
     */
    @Test
    fun aLoanWithNothingRepaidHasRepaidZeroAndNoMoneyToSpend() {
        val usage = AccountType.LOAN.limitUsage(balance = Money.fromMajor(-50_000), limit = limit)!!
        assertTrue(!usage.isRevolving)
        assertEquals(Money.ZERO, usage.spent)
        assertNull(usage.leftToSpend)
        assertEquals(0f, usage.ratio, 0.0001f)
    }

    /**
     * The state the screenshot showed. A balance of 0 on a liability means nothing is owed, so the
     * loan is fully repaid — not "untouched with 50,000 to spend", which is what it said before.
     */
    @Test
    fun aLoanWithNothingOwedHasRepaidEverything() {
        val usage = AccountType.LOAN.limitUsage(balance = Money.ZERO, limit = limit)!!
        assertEquals(limit, usage.spent)
        assertNull(usage.leftToSpend)
        assertEquals(1f, usage.ratio, 0.0001f)
    }

    @Test
    fun aHalfRepaidLoanIsHalfwayAlongItsBar() {
        val usage = AccountType.LOAN.limitUsage(balance = Money.fromMajor(-25_000), limit = limit)!!
        assertEquals(Money.fromMajor(25_000), usage.spent)
        assertEquals(0.5f, usage.ratio, 0.0001f)
        assertNull(usage.leftToSpend)
    }

    @Test
    fun aRepaidLoanIsAFullBarAndACardAFullBarIsFullSpent() {
        val loan = AccountType.MORTGAGE.limitUsage(balance = Money.ZERO, limit = limit)!!
        assertEquals(1f, loan.ratio, 0.0001f)
        val card = AccountType.CREDIT_CARD.limitUsage(balance = Money.fromMajor(-50_000), limit = limit)!!
        assertEquals(1f, card.ratio, 0.0001f)
        assertEquals(Money.ZERO, card.leftToSpend)
    }

    /** Over the limit and over-borrowed both clamp: a bar cannot run past its end. */
    @Test
    fun aBarNeverGoesPastItsEndOrBelowItsStart() {
        val over = AccountType.CREDIT_CARD.limitUsage(balance = Money.fromMajor(-80_000), limit = limit)!!
        assertEquals(1f, over.ratio, 0.0001f)
        val overBorrowed = AccountType.LOAN.limitUsage(balance = Money.fromMajor(-80_000), limit = limit)!!
        assertEquals(0f, overBorrowed.ratio, 0.0001f)
    }

    /** A card repaid in full has its whole limit to spend; a loan in credit is not "over-available". */
    @Test
    fun aCardPaidOffHasItsWholeLimitLeft() {
        val usage = AccountType.CREDIT_PAY.limitUsage(balance = Money.ZERO, limit = limit)!!
        assertEquals(Money.ZERO, usage.spent)
        assertEquals(limit, usage.leftToSpend)
    }

    /** No amount stored, or a type that has no bill: no bar. */
    @Test
    fun thereIsNoBarWithoutAnAmountOrWithoutAStatement() {
        assertNull(AccountType.CREDIT_CARD.limitUsage(Money.ZERO, Money.ZERO))
        assertNull(AccountType.BANK.limitUsage(Money.ZERO, limit))
        assertNull(AccountType.PAYABLE.limitUsage(Money.ZERO, limit))
    }
}
