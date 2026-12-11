package com.qmgrjx.ledger.core.domain

import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.AccountType
import com.qmgrjx.ledger.core.model.BillCycleStatus
import com.qmgrjx.ledger.core.model.CreditStatementRule
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.Transaction
import com.qmgrjx.ledger.core.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class StatementAllocationTest {
    @Test
    fun paymentReducesOlderStatementBeforeTheLatestOne() {
        val rows = listOf(spend(1, "2026-09-04", 100), spend(2, "2026-11-04", 80), payment("2026-11-06", 60))
        val bill = summarize(-120, rows)
        assertEquals(Money.fromMajor(120), bill.billedDueAmount)
        assertEquals(LocalDate.parse("2026-09-23"), bill.nextRepaymentDate)
    }

    @Test
    fun refundGoesToItsPurchaseEvenWhenAnOlderStatementIsUnpaid() {
        val refund = spend(3, "2026-11-06", 40).copy(type = TransactionType.REFUND, linkedTransactionId = 2)
        val rows = listOf(spend(1, "2026-10-04", 100), spend(2, "2026-11-04", 80), refund, payment("2026-11-08", 70))
        val bill = summarize(-70, rows)
        assertEquals(Money.fromMajor(70), bill.billedDueAmount)
        assertEquals(LocalDate.parse("2026-10-23"), bill.nextRepaymentDate)
    }

    @Test
    fun overpaymentAlsoReducesUnbilledPurchases() {
        val rows = listOf(spend(1, "2026-11-04", 100), payment("2026-11-06", 145), spend(2, "2026-11-08", 50))
        val bill = summarize(-5, rows)
        assertEquals(Money.ZERO, bill.billedDueAmount)
        assertEquals(Money.fromMajor(5), bill.unbilledAmount)
    }

    @Test
    fun newerRulesDoNotMoveAClosingAndShortMonthsUseTheirActualEnd() {
        val card = Account(id = 7L, name = "Test card", type = AccountType.CREDIT_CARD, balance = Money.fromMajor(-70))
        val rules = listOf(CreditStatementRule(LocalDate.MIN, 5, 23), CreditStatementRule(LocalDate.parse("2026-02-06"), 31, 31))
        val result = CreditCardBillCalculator.history(
            card, listOf(spend(1, "2026-02-05", 50), spend(2, "2026-02-06", 30), payment("2026-03-01", 10)),
            rules, LocalDate.parse("2026-03-02"), ZoneOffset.UTC,
        )
        val earlier = result.periods.getValue(LocalDate.parse("2026-02-05"))
        val later = result.periods.getValue(LocalDate.parse("2026-02-28"))
        assertEquals(LocalDate.parse("2026-02-23"), earlier.dueOn)
        assertEquals(Money.fromMajor(40), earlier.remaining)
        assertEquals(BillCycleStatus.OVERDUE, earlier.status)
        assertEquals(LocalDate.parse("2026-02-06"), later.start)
        assertEquals(LocalDate.parse("2026-03-31"), later.dueOn)
        assertEquals(Money.fromMajor(30), later.remaining)
        assertEquals(BillCycleStatus.PENDING, later.status)
    }

    @Test
    fun refundOnAnAlreadyPaidPurchaseReleasesCreditToTheNextPurchase() {
        val refund = spend(3, "2026-11-13", 25).copy(type = TransactionType.REFUND, linkedTransactionId = 1)
        val bill = summarize(-35, listOf(spend(1, "2026-10-04", 100), payment("2026-10-10", 100), spend(2, "2026-11-04", 60), refund))
        assertEquals(Money.fromMajor(35), bill.billedDueAmount)
        assertEquals(LocalDate.parse("2026-11-23"), bill.nextRepaymentDate)
    }

    @Test
    fun paymentSettlesTheOpeningDebtAndFuturePaymentsDoNotChangeTodaysBill() {
        val rows = listOf(spend(1, "2026-11-04", 50), payment("2026-11-07", 30), payment("2026-11-30", 50))
        val bill = summarize(-70, rows)
        assertEquals(Money.fromMajor(120), bill.totalDebt)
        assertEquals(Money.fromMajor(50), bill.billedDueAmount)
        assertEquals(Money.fromMajor(70), bill.unassignedDebt)
    }

    private fun summarize(balance: Long, rows: List<Transaction>) = CreditCardBillCalculator.calculate(
        Account(id = 7L, name = "Test card", type = AccountType.CREDIT_CARD, balance = Money.fromMajor(balance),
            billingDay = 5, repaymentDay = 23), rows, LocalDate.parse("2026-11-15"), ZoneOffset.UTC,
    )

    private fun spend(id: Long, date: String, amount: Long) = Transaction(
        id = id, ledgerId = 1L, type = TransactionType.EXPENSE, accountId = 7L, originalAmount = Money.fromMajor(amount),
        accountAmount = Money.fromMajor(amount), originalCurrency = "CNY",
        occurredAtEpochMs = LocalDate.parse(date).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
    )

    private fun payment(date: String, amount: Long) = spend(0, date, amount).copy(
        type = TransactionType.REPAYMENT, accountId = 8L, targetAccountId = 7L, targetAmount = Money.fromMajor(amount),
    )
}
