package com.qmgrjx.ledger.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * "Has a bill" and "has money left to spend" look like one question and are not.
 *
 * A card and a 花呗 both let you spend down a limit and grow it back by repaying, so 可用 and 已用
 * describe them. A 网贷 and a 房贷 are drawn down once and repaid on a schedule; there is no limit
 * left to spend, and the only honest numbers are how much was borrowed and how much is still owed.
 * One set answering both questions is how a loan with nothing repaid came to show 可用 ¥50,000.
 */
class RevolvingLimitTest {

    @Test
    fun onlyCardsHaveALimitToSpendAgainst() {
        assertEquals(
            setOf(AccountType.CREDIT_CARD, AccountType.CREDIT_PAY),
            AccountType.entries.filter { it.hasRevolvingLimit }.toSet(),
        )
    }

    /**
     * The trap this set was created to avoid. 应付债务 is a liability and has an amount, so it looks
     * like a candidate; it is an IOU kept by hand with no limit at all, and must never grow a bar.
     */
    @Test
    fun aHandKeptIouHasNoRevolvingLimit() {
        assertFalse(AccountType.PAYABLE.hasRevolvingLimit)
        assertFalse(AccountType.PAYABLE.hasStatementCycle)
    }

    /** Everything with a revolving limit has a statement, but not the other way round. */
    @Test
    fun aRevolvingLimitIsASubsetOfHavingAStatement() {
        AccountType.entries.forEach { type ->
            if (type.hasRevolvingLimit) assertTrue(type.displayNameZh, type.hasStatementCycle)
        }
        assertTrue(AccountType.LOAN.hasStatementCycle)
        assertFalse(AccountType.LOAN.hasRevolvingLimit)
        assertTrue(AccountType.MORTGAGE.hasStatementCycle)
        assertFalse(AccountType.MORTGAGE.hasRevolvingLimit)
    }
}
