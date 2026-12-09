package com.qmgrjx.ledger.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The day a card is settled on is read in three places — the statement calculator, the detail
 * header and the account form — and they must agree. These assertions exist because they did not:
 * a card with no day stored was settled on the 1st, said "1st" on its detail page, but the form
 * pre-filled 5, so editing its icon silently moved the whole cycle to the 5th.
 */
class AccountDayDefaultsTest {

    @Test
    fun anAccountWithoutADayIsSettledOnTheFirstAndRepaidOnTheTwentieth() {
        assertEquals(1, DEFAULT_BILLING_DAY)
        assertEquals(20, DEFAULT_REPAYMENT_DAY)
    }

    /**
     * The suggestion is only ever shown, never stored, so it must not be the value the calculator
     * falls back to. If these two ever become equal the bug comes back with no visible symptom.
     */
    @Test
    fun theSuggestedDayIsNotTheDefaultDay() {
        assertTrue(SUGGESTED_BILLING_DAY != DEFAULT_BILLING_DAY)
    }

    @Test
    fun everySuggestedDayIsARealDayOfTheMonth() {
        assertTrue(SUGGESTED_BILLING_DAY in 1..28)
        assertTrue(SUGGESTED_REPAYMENT_DAY in 1..28)
        assertTrue(DEFAULT_BILLING_DAY in 1..28)
        assertTrue(DEFAULT_REPAYMENT_DAY in 1..28)
    }

    @Test
    fun aTypeWithAStatementGetsASuggestion() {
        assertEquals(SUGGESTED_BILLING_DAY, AccountType.CREDIT_CARD.suggestedBillingDay)
        assertEquals(SUGGESTED_REPAYMENT_DAY, AccountType.CREDIT_CARD.suggestedRepaymentDay)
        assertEquals(SUGGESTED_BILLING_DAY, AccountType.CREDIT_PAY.suggestedBillingDay)
        assertEquals(SUGGESTED_BILLING_DAY, AccountType.LOAN.suggestedBillingDay)
        assertEquals(SUGGESTED_BILLING_DAY, AccountType.MORTGAGE.suggestedBillingDay)
    }

    /** A wallet has no statement, so the form must leave its day fields empty instead of guessing. */
    @Test
    fun aTypeWithoutAStatementGetsNoSuggestion() {
        AccountType.entries.filterNot { it.hasStatementCycle }.forEach { type ->
            assertNull(type.suggestedBillingDay)
            assertNull(type.suggestedRepaymentDay)
        }
    }
}
