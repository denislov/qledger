package com.qmgrjx.ledger.core.domain

import com.qmgrjx.ledger.core.model.Money
import org.junit.Assert.assertEquals
import org.junit.Test

class AccountBalanceHistoryTest {
    @Test
    fun rollsBackHiddenMovementsAndBreaksEqualTimestampTiesById() {
        val newest = BalancePosition(20L, 5L)
        val filtered = BalancePosition(20L, 4L)
        val oldest = BalancePosition(10L, 3L)
        val changes = listOf(
            AccountBalanceChange(newest, Money(15L)),
            AccountBalanceChange(filtered, Money(-4L)),
            AccountBalanceChange(oldest, Money(8L)),
        )
        val balances = projectAccountBalances(Money(119L), changes, listOf(oldest, newest, BalancePosition(15L)))
        assertEquals(Money(119L), balances[newest])
        assertEquals(Money(108L), balances[oldest])
        assertEquals(Money(108L), balances[BalancePosition(15L)])
        assertEquals(Money(104L), projectAccountBalances(Money(119L), changes, listOf(filtered))[filtered])
    }

    @Test
    fun representableSnapshotsCanSurviveAnUnrepresentableRetroactiveBalance() {
        val latest = BalancePosition(3L, 3L)
        val middle = BalancePosition(2L, 2L)
        val first = BalancePosition(1L, 1L)
        val changes = listOf(AccountBalanceChange(latest, Money(-2L)), AccountBalanceChange(middle, Money(2L)))
        val projected = projectAccountBalances(Money(Long.MAX_VALUE), changes, listOf(latest, middle, first))
        assertEquals(Money(Long.MAX_VALUE), projected[latest])
        assertEquals(null, projected[middle])
        assertEquals(Money(Long.MAX_VALUE), projected[first])
    }
}
