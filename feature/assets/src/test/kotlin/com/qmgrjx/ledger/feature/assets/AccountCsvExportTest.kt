package com.qmgrjx.ledger.feature.assets

import com.qmgrjx.ledger.core.domain.AccountTransactionWindow
import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.AccountType
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.Transaction
import com.qmgrjx.ledger.core.model.TransactionDetail
import com.qmgrjx.ledger.core.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.StringWriter
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

class AccountCsvExportTest {
    @Test
    fun exportsSelectedDirectionWithExactBalanceAndLiteralUserText() {
        val account = Account(id = 1, name = "储蓄, 日用", type = AccountType.BANK)
        val out = TransactionDetail(transaction(2, TransactionType.EXPENSE, " \\文, \"备注\"\n新行"), null, account, null, null, null)
        val inc = TransactionDetail(transaction(1, TransactionType.INCOME, "还款来源"), null, account, null, null, null)
        val window = AccountTransactionWindow(listOf(out, inc), account = account, balancesAfter = mapOf(2L to Money(4_080_001)))
        val writer = StringWriter()
        assertEquals(1, writeAccountCsv(writer, window, ZoneOffset.UTC, FlowFilter.OUTFLOW))
        val csv = writer.toString()
        assertTrue(csv.startsWith("\uFEFF\"时间\""))
        assertTrue(csv.contains("\"储蓄, 日用\""))
        assertTrue(csv.contains("\"流出\",\"CNY\",\"-2.0001\",\"408.0001\""))
        assertTrue(csv.contains("\" \\文, \"\"备注\"\"\n新行\""))
        assertFalse(csv.contains("还款来源"))

        val formula = StringWriter()
        writeAccountCsv(formula, window.copy(records = listOf(out.copy(transaction = out.transaction.copy(note = " \t=1+2")))), ZoneOffset.UTC, FlowFilter.ALL)
        assertTrue(formula.toString().contains("\"' \t=1+2\""))
    }

    @Test
    fun emptyResultsStillHaveAHeader() {
        val writer = StringWriter()
        val account = Account(id = 1, name = "Wallet", type = AccountType.BANK)
        assertEquals(0, writeAccountCsv(writer, AccountTransactionWindow(emptyList(), account = account), ZoneOffset.UTC, FlowFilter.ALL))
        assertEquals(1, writer.toString().lineSequence().count { it.isNotEmpty() })
    }

    @Test
    fun statisticsStopsAtTodayAndRepresentsTheEndOfLongRanges() {
        val range = AccountDateRange(LocalDate.parse("2026-01-01"), LocalDate.parse("2026-12-31"))
        val today = LocalDate.parse("2026-07-01")
        val dates = balanceSampleDates(range, today)
        assertEquals(range.start, dates.first())
        assertEquals(today, dates.last())
        assertTrue(dates.size <= 32)
        assertTrue(dates.zipWithNext().all { (a, b) -> a < b })
        assertTrue(balanceSampleDates(range, range.start.minusDays(1)).isEmpty())
    }

    @Test
    fun reconciliationRejectsAmbiguousNonexistentAndInvalidLocalTimes() {
        val zone = ZoneId.of("America/New_York")
        for (time in listOf("2026-03-08 02:15", "2026-11-01 01:15", "2026-02-30 12:00")) {
            assertTrue(runCatching { reconciliationCutoff(time, zone) }.isFailure)
        }
        assertEquals(1_767_225_600_000L, reconciliationCutoff("2026-01-01 00:00:00", ZoneOffset.UTC))
    }

    private fun transaction(id: Long, type: TransactionType, note: String) = Transaction(
        id = id, ledgerId = 1, type = type, accountId = 1L, originalAmount = Money(20_001), originalCurrency = "CNY",
        accountAmount = Money(20_001), occurredAtEpochMs = 1_767_225_600_000L, note = note,
    )
}
