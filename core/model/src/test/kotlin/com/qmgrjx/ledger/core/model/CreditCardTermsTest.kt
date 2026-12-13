package com.qmgrjx.ledger.core.model

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CreditCardTermsTest {
    private val card = Account(
        id = 1, name = "A", type = AccountType.CREDIT_CARD, balance = Money(-200),
        creditLimit = Money(1000), profile = AccountProfile(creditGroup = "Family"),
    )

    @Test
    fun combinesDebtWithoutPoolingOverpaymentsOrCrossingScopes() {
        val cards = listOf(
            card, card.copy(id = 2, balance = Money(-300)), card.copy(id = 3, balance = Money(600)),
            card.copy(id = 4, currencyCode = "USD"), card.copy(id = 5, scopeLedgerId = 20),
            card.copy(id = 6, profile = AccountProfile()), card.copy(id = 7, type = AccountType.CREDIT_PAY),
            card.copy(id = 8, profile = AccountProfile(creditGroup = "Other")),
        )
        val groups = sharedCreditByAccount(cards)
        assertEquals(3, groups.getValue(1).cardCount)
        assertEquals(Money(500), groups.getValue(2).usage.leftToSpend)
        assertEquals(groups[1], groups[3])
        for (id in listOf(4L, 5L, 8L)) assertEquals(Money(800), groups.getValue(id).usage.leftToSpend)
        assertNull(groups[6])
        assertNull(groups[7])
    }

    @Test
    fun repaymentReleasesCreditAndArchivedDebtStillCounts() {
        val other = card.copy(id = 2, balance = Money(-900), creditLimit = Money(800))
        fun result(second: Account) = sharedCreditByAccount(listOf(card, second)).getValue(1)
        assertTrue(result(other).differentLimits)
        assertEquals(Money.ZERO, result(other).usage.leftToSpend)
        val paid = other.copy(balance = Money(-100))
        assertEquals(Money(500), result(paid).usage.leftToSpend)
        val archived = result(paid.copy(isArchived = true))
        assertFalse(archived.differentLimits)
        assertEquals(Money(700), archived.usage.leftToSpend)
    }

    @Test
    fun extremeDebtNeverWrapsIntoAvailableCredit() {
        val result = sharedCreditByAccount(listOf(card, card.copy(id = 2, balance = Money(Long.MIN_VALUE))))
        assertEquals(Money.ZERO, result.getValue(1).usage.leftToSpend)
    }

    @Test
    fun feeDatesIncludeTodayAndClampLeapDay() {
        val profile = AccountProfile(annualFee = Money(2500), annualFeeDay = "02-29")
        assertNull(card.profile.nextAnnualFeeDate(LocalDate.of(2027, 1, 1)))
        val today = LocalDate.of(2027, 2, 28)
        assertEquals(today, profile.nextAnnualFeeDate(today))
        assertEquals(LocalDate.of(2028, 2, 29), profile.nextAnnualFeeDate(today.plusDays(1)))
    }

    @Test
    fun rejectsInvalidGroupsAndIncompleteFees() {
        validateCardTerms(true, 100, "Family", 10, "02-29")
        assertThrows(IllegalArgumentException::class.java) { validateCardTerms(false, 100, "A", null, "") }
        assertThrows(IllegalArgumentException::class.java) { validateCardTerms(true, 0, "A", null, "") }
        for ((amount, day) in listOf(null to "01-01", -1L to "01-01", 10L to "", 10L to "02-30")) {
            assertThrows(IllegalArgumentException::class.java) { validateCardTerms(true, 0, "", amount, day) }
        }
    }
}
