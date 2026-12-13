package com.qmgrjx.ledger.feature.assets

import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.AccountType
import com.qmgrjx.ledger.core.model.FxRate
import com.qmgrjx.ledger.core.model.Money
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AccountRouteAndQuoteTest {
    @Test
    fun routePreservesLedgerAndMonthAcrossTheEpoch() {
        val selection = AccountActivitySelection(12, AccountDateRange(LocalDate.ofEpochDay(-1), LocalDate.ofEpochDay(0)))
        assertEquals("account/7/statistics?ledgerId=12&startDay=-1&endDay=0", scopedAccountRoute("account/7/statistics", selection))
        assertEquals("account/7/edit?scopeId=0", accountEditorRoute(7, null))
        assertNull(accountDateRange(NO_ACCOUNT_DATE, NO_ACCOUNT_DATE))
    }

    @Test
    fun quotePreservesLocalAmountsAndUsesTheSameInverseRateForPreviews() {
        val state = AccountDetailUiState(fxRates = listOf(FxRate("USD", "CNY", "8", 0)))
        val bank = Account(name = "Bank", type = AccountType.BANK)
        val usd = bank.copy(currencyCode = "USD")
        assertEquals(AccountQuote("1.0000", Money(1)), state.quote(bank, bank, Money(1)))
        assertEquals(AccountQuote("0.125", Money(1250)), state.quote(bank, usd, Money.fromMajor(1)))
        assertNull(state.quote(usd, bank, Money(Long.MAX_VALUE)))
    }
}
