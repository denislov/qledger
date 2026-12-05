package com.qmgrjx.ledger.core.domain

import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.AccountType
import com.qmgrjx.ledger.core.model.Budget
import com.qmgrjx.ledger.core.model.BudgetPeriod
import com.qmgrjx.ledger.core.model.Category
import com.qmgrjx.ledger.core.model.FlowType
import com.qmgrjx.ledger.core.model.FxRate
import com.qmgrjx.ledger.core.model.Holding
import com.qmgrjx.ledger.core.model.MarketType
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

class Phase2DomainTest {

    private val zone = ZoneId.of("UTC")

    @Test
    fun creditCardBillSeparatesBilledAndUnbilledCycles() {
        val card = Account(
            id = 4L,
            name = "招行信用卡",
            type = AccountType.CREDIT_CARD,
            currencyCode = "CNY",
            balance = Money.fromMajor(-1_300),
            creditLimit = Money.fromMajor(30_000),
            billingDay = 5,
            repaymentDay = 23,
        )
        val billedTx = Transaction(
            ledgerId = 1L,
            type = TransactionType.EXPENSE,
            accountId = 4L,
            originalAmount = Money.fromMajor(1_000),
            originalCurrency = "CNY",
            accountAmount = Money.fromMajor(1_000),
            occurredAtEpochMs = LocalDate.of(2026, 12, 2).atStartOfDay(zone).toInstant().toEpochMilli(),
        )
        val unbilledTx = Transaction(
            ledgerId = 1L,
            type = TransactionType.EXPENSE,
            accountId = 4L,
            originalAmount = Money.fromMajor(500),
            originalCurrency = "CNY",
            accountAmount = Money.fromMajor(500),
            occurredAtEpochMs = LocalDate.of(2026, 12, 10).atStartOfDay(zone).toInstant().toEpochMilli(),
        )
        val partialRepay = Transaction(
            ledgerId = 1L,
            type = TransactionType.REPAYMENT,
            accountId = 1L,
            targetAccountId = 4L,
            originalAmount = Money.fromMajor(200),
            originalCurrency = "CNY",
            accountAmount = Money.fromMajor(200),
            targetAmount = Money.fromMajor(200),
            occurredAtEpochMs = LocalDate.of(2026, 12, 12).atStartOfDay(zone).toInstant().toEpochMilli(),
        )

        val bill = CreditCardBillCalculator.calculate(
            account = card,
            transactions = listOf(billedTx, unbilledTx, partialRepay),
            today = LocalDate.of(2026, 12, 15),
            zoneId = zone,
        )

        assertEquals(LocalDate.of(2026, 11, 6), bill.cycleStartDate)
        assertEquals(LocalDate.of(2026, 12, 5), bill.cycleEndDate)
        assertEquals(LocalDate.of(2026, 12, 23), bill.nextRepaymentDate)
        assertEquals(8L, bill.daysUntilDue)
        assertEquals(Money.fromMajor(800), bill.billedDueAmount)
        assertEquals(Money.fromMajor(500), bill.unbilledAmount)
        assertEquals(Money.fromMajor(28_700), bill.availableCredit)
    }

    @Test
    fun budgetCalculatorAppliesMonthlySurplusRolloverAndRefundOffset() {
        val food = Category(id = 1, parentId = null, name = "餐饮", flowType = FlowType.EXPENSE, icon = "restaurant", colorArgb = 0xFFE65100L)
        val wallet = Account(id = 1, name = "微信", type = AccountType.E_WALLET, currencyCode = "CNY")
        val budget = Budget(
            id = 1,
            ledgerId = 1,
            categoryId = 1,
            period = BudgetPeriod.MONTHLY,
            limitAmount = Money.fromMajor(1_000),
            rolloverEnabled = true,
        )

        val prevSpend = TransactionDetail(
            transaction = Transaction(
                ledgerId = 1, type = TransactionType.EXPENSE, accountId = 1, categoryId = 1,
                originalAmount = Money.fromMajor(700), originalCurrency = "CNY",
                accountAmount = Money.fromMajor(700),
                occurredAtEpochMs = LocalDate.of(2026, 11, 20).atStartOfDay(zone).toInstant().toEpochMilli(),
            ),
            ledger = null, account = wallet, targetAccount = null, category = food, parentCategory = null,
        )
        val currSpend = TransactionDetail(
            transaction = Transaction(
                ledgerId = 1, type = TransactionType.EXPENSE, accountId = 1, categoryId = 1,
                originalAmount = Money.fromMajor(500), originalCurrency = "CNY",
                accountAmount = Money.fromMajor(500),
                occurredAtEpochMs = LocalDate.of(2026, 12, 3).atStartOfDay(zone).toInstant().toEpochMilli(),
            ),
            ledger = null, account = wallet, targetAccount = null, category = food, parentCategory = null,
        )
        val currRefund = TransactionDetail(
            transaction = Transaction(
                ledgerId = 1, type = TransactionType.REFUND, accountId = 1, categoryId = 1,
                originalAmount = Money.fromMajor(100), originalCurrency = "CNY",
                accountAmount = Money.fromMajor(100),
                occurredAtEpochMs = LocalDate.of(2026, 12, 4).atStartOfDay(zone).toInstant().toEpochMilli(),
            ),
            ledger = null, account = wallet, targetAccount = null, category = food, parentCategory = null,
        )

        val result = BudgetCalculator.calculate(
            budgets = listOf(budget),
            allLedgerTransactions = listOf(prevSpend, currSpend, currRefund),
            categories = listOf(food),
            yearMonth = YearMonth.of(2026, 12),
            currencyCode = "CNY",
            fxRates = emptyList(),
            zoneId = zone,
        )

        assertEquals(1, result.size)
        assertEquals(Money.fromMajor(300), result[0].rolloverCarry)
        assertEquals(Money.fromMajor(1_300), result[0].effectiveLimit)
        assertEquals(Money.fromMajor(400), result[0].spent)
        assertEquals(Money.fromMajor(900), result[0].remaining)
    }

    @Test
    fun holdingsContributeToNetWorthAndPortfolioPnL() {
        val rates = listOf(FxRate("USD", "CNY", "7.0000", 0L))
        val investAcc = Account(
            id = 5, name = "投资账户", type = AccountType.INVESTMENT,
            currencyCode = "CNY", balance = Money.fromMajor(2_000),
        )
        val holding = Holding(
            id = 1,
            accountId = 5,
            marketType = MarketType.CRYPTO,
            symbol = "BTC",
            name = "Bitcoin",
            sharesDecimal = "0.1",
            avgCostDecimal = "80000",
            currencyCode = "USD",
            latestPriceDecimal = "90000",
            totalDividends = Money.ZERO,
        )

        val portfolio = AnalyticsCalculator.computePortfolioOverview(listOf(holding), "CNY", rates)
        // 0.1 * 90000 USD = 9000 USD = 63000 CNY; cost = 56000 CNY; PnL = +7000 CNY
        assertEquals(Money.fromMajor(63_000), portfolio.totalMarketValue)
        assertEquals(Money.fromMajor(56_000), portfolio.totalCostBasis)
        assertEquals(Money.fromMajor(7_000), portfolio.totalPnL)
        assertTrue(portfolio.returnRatePercent > 12.4f)

        val overview = AnalyticsCalculator.computeAssetOverview(
            accounts = listOf(investAcc),
            baseCurrency = "CNY",
            fxRates = rates,
            holdings = listOf(holding),
        )
        assertEquals(Money.fromMajor(65_000), overview.netWorth)
    }
}
