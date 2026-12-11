package com.qmgrjx.ledger.feature.assets

import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.AccountLoanTerms
import com.qmgrjx.ledger.core.model.AccountType
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.editingFields
import com.qmgrjx.ledger.core.model.hasRevolvingLimit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/**
 * The detail page must not state 可用额度 for an account that cannot spend against a limit.
 *
 * The bug this pins: a 网贷 storing its borrowed total in [Account.creditLimit] was rendered by the
 * card branch, so a loan with nothing repaid read 当前欠款 ¥0.00 / 额度 ¥50,000.00 /
 * 可用额度 ¥50,000.00 plus a full bar — a claim that ¥50,000 of available money exists. The asset
 * list was already fixed to ask [AccountType.hasRevolvingLimit]; these tests keep the detail page
 * asking the same question, and keep the two facts that answer it from drifting apart.
 */
class ShowsRevolvingLimitTest {

    private fun card(type: AccountType, limitScaled: Long, balanceScaled: Long = 0L) = Account(
        id = 1L,
        name = type.displayNameZh,
        type = type,
        currencyCode = "CNY",
        balance = Money(balanceScaled),
        creditLimit = if (type.hasRevolvingLimit) Money(limitScaled) else Money.ZERO,
        loanTerms = if (type.editingFields.loan) AccountLoanTerms(principal = Money(limitScaled)) else AccountLoanTerms(),
        billingDay = 5,
        repaymentDay = 20,
    )

    private fun stateOf(account: Account?) = AccountDetailUiState(account = account)

    /** The reported case: 50,000 borrowed, nothing repaid, no limit to spend against. */
    @Test
    fun aLoanWithAFilledInAmountHasNoAvailableCredit() {
        val state = stateOf(card(AccountType.LOAN, limitScaled = 500_000_000L))
        assertFalse(state.showsRevolvingLimit)
        assertTrue(state.isCreditCard) // still has a statement, still grouped by cycle
    }

    @Test
    fun aMortgageWithAFilledInAmountHasNoAvailableCredit() {
        assertFalse(stateOf(card(AccountType.MORTGAGE, limitScaled = 500_000_000L)).showsRevolvingLimit)
    }

    /** 花呗 / 白条 / 分付 do let you spend the limit down and grow it back. */
    @Test
    fun creditPayKeepsTheAvailableCreditBar() {
        assertTrue(stateOf(card(AccountType.CREDIT_PAY, limitScaled = 200_000_000L)).showsRevolvingLimit)
    }

    @Test
    fun creditCardKeepsTheAvailableCreditBar() {
        assertTrue(stateOf(card(AccountType.CREDIT_CARD, limitScaled = 300_000_000L)).showsRevolvingLimit)
    }

    /** An unfilled limit means no number, but the card still gets the prompt to fill one in. */
    @Test
    fun anUnfilledCardLimitShowsThePromptInsteadOfANumber() {
        val state = stateOf(card(AccountType.CREDIT_CARD, limitScaled = 0L))
        assertFalse(state.showsRevolvingLimit)
        assertTrue(state.showsMissingLimitHint)
    }

    /**
     * A loan was never going to have a 额度 to fill in, so "填上就能看到可用额度" would be an
     * instruction it cannot follow — and printed under a ¥50,000 amount it reads as a bug.
     */
    @Test
    fun aLoanNeverAsksForALimitToBeFilledIn() {
        assertFalse(stateOf(card(AccountType.LOAN, limitScaled = 500_000_000L)).showsMissingLimitHint)
        assertFalse(stateOf(card(AccountType.LOAN, limitScaled = 0L)).showsMissingLimitHint)
        assertFalse(stateOf(card(AccountType.MORTGAGE, limitScaled = 0L)).showsMissingLimitHint)
    }

    @Test
    fun noAccountMeansNoLimitAndNoPrompt() {
        val state = stateOf(null)
        assertFalse(state.showsRevolvingLimit)
        assertFalse(state.showsMissingLimitHint)
    }

    /** A card carrying debt still shows 可用额度 — the balance must never suppress the bar. */
    @Test
    fun aCardWithOutstandingDebtStillShowsAvailableCredit() {
        val state = stateOf(card(AccountType.CREDIT_CARD, limitScaled = 300_000_000L, balanceScaled = -98_556_000L))
        assertTrue(state.showsRevolvingLimit)
        // 98,556,000 scaled by 10^4 is ¥9,855.60 — the same debt the screenshots show.
        assertEquals(0, BigDecimal("9855.60").compareTo(state.outstandingDebt.toBigDecimal()))
    }
}
