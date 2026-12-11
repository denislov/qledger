package com.qmgrjx.ledger.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountEditingTest {
    @Test
    fun subtypeFieldsHaveDistinctAccountCapabilities() {
        val capabilities = AccountType.entries.associateWith { it.editingFields }
        assertEquals(13, capabilities.size)
        assertEquals(setOf(AccountType.BANK, AccountType.CREDIT_CARD), capabilities.filterValues { it.cardLastFour }.keys)
        assertEquals(setOf(AccountType.PREPAID), capabilities.filterValues { it.expiration }.keys)
        assertEquals(setOf(AccountType.FIXED_ASSET, AccountType.VALUABLE), capabilities.filterValues { it.acquisition }.keys)
        assertEquals(setOf(AccountType.LOAN, AccountType.MORTGAGE), capabilities.filterValues { it.loan }.keys)
        assertEquals(setOf(AccountType.CREDIT_CARD, AccountType.CREDIT_PAY), capabilities.filterValues { it.revolvingCredit }.keys)
    }

    @Test
    fun onlyAnEmptyUnreferencedAccountCanChangeFinancialIdentity() {
        assertTrue(AccountIdentityImpact(0, 0, hasBalance = false).canChange)
        assertFalse(AccountIdentityImpact(1, 0, hasBalance = false).canChange)
        assertFalse(AccountIdentityImpact(0, 1, hasBalance = false).canChange)
        assertFalse(AccountIdentityImpact(0, 0, hasBalance = true).canChange)
    }
}
