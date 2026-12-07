package com.qmgrjx.ledger.core.domain

import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.AccountType
import com.qmgrjx.ledger.core.model.Budget
import com.qmgrjx.ledger.core.model.BudgetPeriod
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.Transaction
import com.qmgrjx.ledger.core.model.TransactionDetail
import com.qmgrjx.ledger.core.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * Cumulative rollover: a month that overspends must shrink the following month's allowance,
 * and a budget created this month must not inherit history from before it existed.
 */
class BudgetRolloverTest {

    private val zone = ZoneId.of("UTC")
    private val wallet = Account(
        id = 1L,
        name = "微信零钱",
        type = AccountType.E_WALLET,
        currencyCode = "CNY",
    )

    private fun spend(amount: String, date: LocalDate): TransactionDetail = TransactionDetail(
        transaction = Transaction(
            ledgerId = 1L,
            type = TransactionType.EXPENSE,
            accountId = wallet.id,
            originalAmount = Money.parse(amount)!!,
            originalCurrency = "CNY",
            accountAmount = Money.parse(amount)!!,
            occurredAtEpochMs = date.atStartOfDay(zone).toInstant().toEpochMilli(),
        ),
        ledger = null,
        account = wallet,
        targetAccount = null,
        category = null,
        parentCategory = null,
    )

    private fun budget(
        limit: String,
        startMonth: YearMonth,
        rollover: Boolean = true,
    ) = Budget(
        id = 1L,
        ledgerId = 1L,
        categoryId = null,
        period = BudgetPeriod.MONTHLY,
        limitAmount = Money.parse(limit)!!,
        currencyCode = "CNY",
        rolloverEnabled = rollover,
        startYearMonth = BudgetCalculator.encodeYearMonth(startMonth),
    )

    private fun carry(
        budget: Budget,
        transactions: List<TransactionDetail>,
        viewMonth: YearMonth,
    ): Money = BudgetCalculator.calculate(
        budgets = listOf(budget),
        allLedgerTransactions = transactions,
        categories = emptyList(),
        yearMonth = viewMonth,
        currencyCode = "CNY",
        fxRates = emptyList(),
        zoneId = zone,
    ).single().rolloverCarry

    // --- Surplus accumulates across multiple months ---

    @Test
    fun surplusAccumulatesAcrossMultipleMonths() {
        val start = YearMonth.of(2026, 10)
        val transactions = listOf(
            spend("100.00", LocalDate.of(2026, 10, 15)), // 1000 - 100 = +900
            spend("200.00", LocalDate.of(2026, 11, 15)), // 1000 - 200 = +800
        )

        val result = carry(budget("1000", start), transactions, YearMonth.of(2026, 12))

        assertEquals(Money.parse("1700.00"), result)
    }

    // --- Overspending now carries forward as a negative balance ---

    @Test
    fun overspendingReducesNextMonthsAllowance() {
        val start = YearMonth.of(2026, 11)
        val transactions = listOf(
            spend("1300.00", LocalDate.of(2026, 11, 20)), // 1000 - 1300 = -300
        )

        val result = carry(budget("1000", start), transactions, YearMonth.of(2026, 12))

        assertEquals(Money.parse("-300.00"), result)
    }

    @Test
    fun effectiveLimitShrinksWhenCarryIsNegative() {
        val start = YearMonth.of(2026, 11)
        val transactions = listOf(spend("1300.00", LocalDate.of(2026, 11, 20)))

        val progress = BudgetCalculator.calculate(
            budgets = listOf(budget("1000", start)),
            allLedgerTransactions = transactions,
            categories = emptyList(),
            yearMonth = YearMonth.of(2026, 12),
            currencyCode = "CNY",
            fxRates = emptyList(),
            zoneId = zone,
        ).single()

        assertEquals(Money.parse("700.00"), progress.effectiveLimit)
    }

    // --- A brand new budget inherits nothing ---

    @Test
    fun budgetCreatedThisMonthHasNoCarry() {
        val month = YearMonth.of(2026, 12)
        val transactions = listOf(spend("500.00", LocalDate.of(2026, 11, 10)))

        val result = carry(budget("1000", month), transactions, month)

        assertEquals(Money.ZERO, result)
    }

    // --- Rollover disabled means zero carry regardless of history ---

    @Test
    fun rolloverDisabledProducesNoCarry() {
        val start = YearMonth.of(2026, 10)
        val transactions = listOf(spend("100.00", LocalDate.of(2026, 10, 15)))

        val result = carry(
            budget("1000", start, rollover = false),
            transactions,
            YearMonth.of(2026, 12),
        )

        assertEquals(Money.ZERO, result)
    }

    // --- Budget keeps its own currency, independent of the ledger default ---

    @Test
    fun budgetReportsItsOwnCurrency() {
        val usdBudget = Budget(
            id = 1L,
            ledgerId = 1L,
            categoryId = null,
            period = BudgetPeriod.MONTHLY,
            limitAmount = Money.parse("500.00")!!,
            currencyCode = "USD",
            rolloverEnabled = false,
            startYearMonth = BudgetCalculator.encodeYearMonth(YearMonth.of(2026, 12)),
        )

        val progress = BudgetCalculator.calculate(
            budgets = listOf(usdBudget),
            allLedgerTransactions = emptyList(),
            categories = emptyList(),
            yearMonth = YearMonth.of(2026, 12),
            // The ledger default is CNY, but the budget was written in USD.
            currencyCode = "CNY",
            fxRates = emptyList(),
            zoneId = zone,
        ).single()

        assertEquals("USD", progress.currencyCode)
    }

    // --- Encoding round-trips ---

    @Test
    fun yearMonthEncodingRoundTrips() {
        listOf(
            YearMonth.of(2026, 1),
            YearMonth.of(2026, 12),
            YearMonth.of(2030, 7),
        ).forEach { month ->
            val encoded = BudgetCalculator.encodeYearMonth(month)
            assertEquals(month.year, encoded / 12)
            assertEquals(month.monthValue, encoded % 12 + 1)
        }
    }

    @Test
    fun threeMonthOverspendThenUnderspendNetsCorrectly() {
        val start = YearMonth.of(2026, 9)
        val transactions = listOf(
            spend("1200.00", LocalDate.of(2026, 9, 10)),  // -200
            spend("900.00", LocalDate.of(2026, 10, 10)),  // +100
            spend("1100.00", LocalDate.of(2026, 11, 10)), // -100
        )

        val result = carry(budget("1000", start), transactions, YearMonth.of(2026, 12))

        // -200 + 100 - 100 = -200
        assertEquals(Money.parse("-200.00"), result)
        assertTrue(result.isNegative)
    }
}
