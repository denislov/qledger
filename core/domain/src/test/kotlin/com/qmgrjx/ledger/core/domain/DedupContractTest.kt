package com.qmgrjx.ledger.core.domain

import com.qmgrjx.ledger.core.model.Transaction
import com.qmgrjx.ledger.core.model.TransactionType
import com.qmgrjx.ledger.core.model.Money
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Guards the contract that makes auto-capture idempotency atomic.
 *
 * The storage-level guarantee comes from the unique `dedupHash` index (migration 5 -> 6): a
 * duplicate insert returns a negative row id instead of throwing. These tests pin the sentinel
 * value and the classification side-effects that the dedup path relies on, so a future refactor
 * cannot silently restore the check-then-write race.
 */
class DedupContractTest {

    @Test
    fun duplicateSentinelIsNegativeSoItCannotCollideWithARealRowId() {
        assertEquals(-1L, LedgerEngine.DUPLICATE_TRANSACTION_ID)
    }

    @Test
    fun manualEntriesHaveNoDedupHashSoTheyAreNeverRejected() {
        val manual = Transaction(
            ledgerId = 1L,
            type = TransactionType.EXPENSE,
            accountId = 1L,
            originalAmount = Money.parse("20.00")!!,
            originalCurrency = "CNY",
            accountAmount = Money.parse("20.00")!!,
            occurredAtEpochMs = 1_700_000_000_000L,
        )
        // null hash => NULL in SQLite => distinct in a unique index => always insertable
        assertEquals(null, manual.dedupHash)
    }

    @Test
    fun capturedEntriesCarryTheHashThatTheIndexEnforces() {
        val captured = Transaction(
            ledgerId = 1L,
            type = TransactionType.EXPENSE,
            accountId = 1L,
            originalAmount = Money.parse("20.00")!!,
            originalCurrency = "CNY",
            accountAmount = Money.parse("20.00")!!,
            occurredAtEpochMs = 1_700_000_000_000L,
            dedupHash = "abc123",
        )
        assertEquals("abc123", captured.dedupHash)
    }

    @Test
    fun neutralLoanFlowsNeverMoveIncomeOrExpense() {
        // Loan collection used to be booked as INCOME, which fabricated a month of income.
        // It is now a neutral cash movement, so a pair of matching records nets to zero.
        listOf(
            TransactionType.LOAN_OUT,
            TransactionType.LOAN_COLLECT,
            TransactionType.LOAN_IN,
            TransactionType.LOAN_REPAY,
        ).forEach { type ->
            assertEquals(
                "expected $type to be neutral",
                TransactionClassifier.Flow.NONE,
                TransactionClassifier.flowOf(type),
            )
        }
    }
}
