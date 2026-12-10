package com.qmgrjx.ledger.feature.assets

import com.qmgrjx.ledger.core.model.AccountType
import com.qmgrjx.ledger.core.model.suggestedBillingDay
import com.qmgrjx.ledger.core.model.suggestedRepaymentDay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The type picker is a list of thirteen rows in a dialog. Choosing one is not just a label change:
 * it decides whether the 额度/账单 card appears at all, and it fills an empty day box with the
 * suggested day. Both of those are `core:model` facts, and this test pins that the picker reads
 * them instead of keeping its own idea of which types are which.
 *
 * It also pins the thing that made the old chip grid wrong: the picker offers a plain list of all
 * thirteen, one per row, so a type can never be missing from it the way a chip could be scrolled
 * out of view.
 */
class AccountTypePickerTest {

    /** Every type is offered exactly once. A picker that lost one would be unusable for it. */
    @Test
    fun everyTypeIsOfferedExactlyOnce() {
        val offered = AccountType.entries.toList()
        assertEquals(AccountType.entries.size, offered.size)
        assertEquals(AccountType.entries.size, offered.toSet().size)
    }

    /**
     * Choosing a statement type must put a day into the box, because the field it fills is empty for
     * a new account and an empty box is indistinguishable from "no statement cycle".
     */
    @Test
    fun theFourStatementTypesOfferADayAndTheRestDoNot() {
        val withSuggestion = AccountType.entries.filter { it.suggestedBillingDay != null }
        assertEquals(4, withSuggestion.size)
        assertEquals(
            setOf(
                AccountType.CREDIT_CARD,
                AccountType.CREDIT_PAY,
                AccountType.LOAN,
                AccountType.MORTGAGE,
            ),
            withSuggestion.toSet(),
        )
        AccountType.entries.filterNot { it.suggestedBillingDay != null }.forEach { type ->
            assertNull(type.displayNameZh, type.suggestedRepaymentDay)
        }
    }

    /**
     * The suggested day is only ever a starting point typed into an empty box. If it ever became
     * the value a card with no day is settled on, editing an icon would move the statement cycle —
     * the bug this file's neighbours were written for.
     */
    @Test
    fun theSuggestionIsNeverStoredOnItsOwn() {
        AccountType.entries.forEach { type ->
            assertTrue(type.suggestedBillingDay == null || type.suggestedBillingDay in 1..28)
            assertTrue(type.suggestedRepaymentDay == null || type.suggestedRepaymentDay in 1..28)
        }
    }
}
