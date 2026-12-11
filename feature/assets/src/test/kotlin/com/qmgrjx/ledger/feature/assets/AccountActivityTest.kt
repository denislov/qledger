package com.qmgrjx.ledger.feature.assets

import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.Transaction
import com.qmgrjx.ledger.core.model.TransactionDetail
import com.qmgrjx.ledger.core.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

class AccountActivityTest {
    @Test
    fun dateWindowUsesLocalMidnightAcrossDaylightSaving() {
        val day = LocalDate.of(2026, 3, 8)
        val range = AccountDateRange(day, day)
        val bounds = range.epochBounds(ZoneId.of("America/New_York"))
        assertEquals(Duration.ofHours(23).toMillis(), bounds.second - bounds.first)
        assertEquals(Instant.parse("2026-03-08T05:00:00Z").toEpochMilli(), bounds.first)
    }

    @Test
    fun groupsTransactionsAtLocalDateAndOrdersTiesById() {
        val zone = ZoneId.of("Asia/Shanghai")
        val midnight = Instant.parse("2026-01-01T16:00:00Z").toEpochMilli()
        val records = listOf(
            detail(1, TransactionType.EXPENSE, 8, time = midnight),
            detail(2, TransactionType.INCOME, 12, time = midnight),
            detail(3, TransactionType.EXPENSE, 7, time = midnight - 1L),
        ).map { accountRecord(it, 1, zone) }

        val days = groupAccountDays(records)
        assertEquals(listOf(LocalDate.of(2026, 1, 2), LocalDate.of(2026, 1, 1)), days.map { it.date })
        assertEquals(listOf(2L, 1L), days.first().records.map { it.detail.transaction.id })
        assertEquals(Money.fromMajor(12), days.first().inflow)
        assertEquals(Money.fromMajor(8), days.first().outflow)
    }

    @Test
    fun transferPrincipalStaysSeparateFromSpendingAndUsesEachAccountCurrency() {
        val transfer = detail(1, TransactionType.TRANSFER, 100, target = 2, received = 700, fee = 2)
        val records = listOf(transfer, detail(2, TransactionType.EXPENSE, 40), detail(3, TransactionType.REFUND, 15))
        val source = summarizeAccountActivity(records.map { it.transaction }, 1, "USD", ZoneOffset.UTC)
        val target = summarizeAccountActivity(listOf(transfer.transaction), 2, "CNY", ZoneOffset.UTC)

        assertEquals(Money.fromMajor(27), source.summary.totalExpense)
        assertEquals(Money.fromMajor(100), source.transferOut)
        assertEquals(Money.fromMajor(700), target.transferIn)
        assertEquals(Money.ZERO, target.summary.totalIncome)
        assertEquals(Money.ZERO, target.summary.totalExpense)
        assertEquals(Money.fromMajor(-102), accountRecord(transfer, 1, ZoneOffset.UTC).delta)
        assertEquals(Money.fromMajor(700), accountRecord(transfer, 2, ZoneOffset.UTC).delta)
    }

    private fun detail(
        id: Long,
        type: TransactionType,
        amount: Long,
        target: Long? = null,
        received: Long? = null,
        fee: Long = 0,
        time: Long = 1_767_225_600_000L,
    ) = TransactionDetail(
        transaction = Transaction(
            id = id, ledgerId = 1, type = type, accountId = 1, targetAccountId = target,
            originalAmount = Money.fromMajor(amount), originalCurrency = "USD",
            accountAmount = Money.fromMajor(amount), targetAmount = received?.let(Money::fromMajor),
            feeAmount = Money.fromMajor(fee), occurredAtEpochMs = time,
        ),
        ledger = null, account = null, targetAccount = null, category = null, parentCategory = null,
    )
}
