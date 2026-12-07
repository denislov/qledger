package com.qmgrjx.ledger.core.domain

import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.AccountType
import com.qmgrjx.ledger.core.model.Budget
import com.qmgrjx.ledger.core.model.BudgetPeriod
import com.qmgrjx.ledger.core.model.Category
import com.qmgrjx.ledger.core.model.FlowType
import com.qmgrjx.ledger.core.model.FxRate
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.PeriodSummary
import com.qmgrjx.ledger.core.model.Transaction
import com.qmgrjx.ledger.core.model.TransactionDetail
import com.qmgrjx.ledger.core.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * Cross-layer consistency: the same record must be classified identically by the statistics
 * summary, the budget calculator, the daily running totals and the credit-card statement.
 */
class ClassifierConsistencyTest {

    private val zone = ZoneId.of("UTC")

    private val wallet = Account(
        id = 1L,
        name = "微信零钱",
        type = AccountType.E_WALLET,
        currencyCode = "CNY",
    )

    private fun detail(
        type: TransactionType,
        amount: String,
        date: LocalDate = LocalDate.of(2026, 12, 5),
        account: Account = wallet,
        targetAccount: Account? = null,
        parent: Category? = null,
        category: Category? = null,
        fee: String? = null,
    ): TransactionDetail = TransactionDetail(
        transaction = Transaction(
            ledgerId = 1L,
            type = type,
            accountId = account.id,
            targetAccountId = targetAccount?.id,
            categoryId = category?.id,
            originalAmount = Money.parse(amount)!!,
            originalCurrency = account.currencyCode,
            accountAmount = Money.parse(amount)!!,
            targetAmount = if (targetAccount != null) Money.parse(amount) else null,
            feeAmount = fee?.let { Money.parse(it)!! } ?: Money.ZERO,
            occurredAtEpochMs = date.atStartOfDay(zone).toInstant().toEpochMilli(),
        ),
        ledger = null,
        account = account,
        targetAccount = targetAccount,
        category = category,
        parentCategory = parent,
    )

    private fun summary(items: List<TransactionDetail>): PeriodSummary =
        AnalyticsCalculator.computePeriodSummary(items, "CNY", emptyList())

    // --- P0-1: installments must reach the income statement, not only budgets ---

    @Test
    fun installmentPaymentCountsAsSpendingEverywhere() {
        val items = listOf(detail(TransactionType.INSTALLMENT_PAY, "300.00"))

        assertEquals(Money.parse("300.00"), summary(items).totalExpense)
        assertTrue(TransactionClassifier.countsInBudget(TransactionType.INSTALLMENT_PAY))
        assertTrue(TransactionClassifier.countsInStatistics(TransactionType.INSTALLMENT_PAY))
    }

    @Test
    fun installmentPurchaseCountsAsSpending() {
        val items = listOf(detail(TransactionType.INSTALLMENT_BUY, "1200.00"))
        assertEquals(Money.parse("1200.00"), summary(items).totalExpense)
    }

    // --- P0-2: loan principal moves balances only, never income/expense ---

    @Test
    fun loanPrincipalAndRepaymentsAreNeutralForReporting() {
        val items = listOf(
            detail(TransactionType.LOAN_OUT, "1000.00"),
            detail(TransactionType.LOAN_COLLECT, "1000.00"),
            detail(TransactionType.LOAN_IN, "500.00"),
            detail(TransactionType.LOAN_REPAY, "500.00"),
        )

        val result = summary(items)
        assertEquals(Money.ZERO, result.totalExpense)
        assertEquals(Money.ZERO, result.totalIncome)
    }

    @Test
    fun loanCollectionDoesNotFabricateIncome() {
        val before = summary(listOf(detail(TransactionType.LOAN_OUT, "1000.00")))
        val after = summary(
            listOf(
                detail(TransactionType.LOAN_OUT, "1000.00"),
                detail(TransactionType.LOAN_COLLECT, "1000.00"),
            ),
        )
        assertEquals(before.totalIncome, after.totalIncome)
        assertEquals(Money.ZERO, after.totalIncome)
    }

    // --- P0-3: transfers and card repayment are neutral but their fees are real ---

    @Test
    fun transferIsNeutralButItsFeeIsCounted() {
        val target = Account(id = 2L, name = "储蓄卡", type = AccountType.BANK, currencyCode = "CNY")
        val result = summary(
            listOf(
                detail(
                    type = TransactionType.TRANSFER,
                    amount = "1000.00",
                    targetAccount = target,
                    fee = "2.00",
                ),
            ),
        )
        assertEquals(Money.parse("2.00"), result.totalExpense)
        assertEquals(Money.ZERO, result.totalIncome)
    }

    @Test
    fun refundOffsetsSpending() {
        val items = listOf(
            detail(TransactionType.EXPENSE, "100.00"),
            detail(TransactionType.REFUND, "30.00"),
        )
        assertEquals(Money.parse("70.00"), summary(items).totalExpense)
    }

    // --- Reimbursements ---

    @Test
    fun reimburseExpenseIsSpendingAndReimburseSettleIsNotIncome() {
        val items = listOf(detail(TransactionType.REIMBURSE_EXPENSE, "260.00"))
        assertEquals(Money.parse("260.00"), summary(items).totalExpense)

        val settle = detail(TransactionType.REIMBURSE_SETTLE, "260.00")
        val afterSettle = summary(listOf(settle))
        assertEquals(Money.ZERO, afterSettle.totalIncome)
        assertFalse(TransactionClassifier.countsInStatistics(TransactionType.REIMBURSE_SETTLE))
    }

    // --- Budget and statistics must agree for every type ---

    @Test
    fun everyTypeAgreesBetweenBudgetAndStatistics() {
        TransactionType.entries.forEach { type ->
            val inStats = TransactionClassifier.countsInStatistics(type)
            val inBudget = TransactionClassifier.countsInBudget(type)
            if (inStats && TransactionClassifier.flowOf(type) == TransactionClassifier.Flow.EXPENSE) {
                assertTrue("$type counts as statistics expense but not in budgets", inBudget || TransactionClassifier.isExpenseOffset(type))
            }
            if (inBudget) {
                assertTrue("$type counts in budgets but not in statistics", inStats)
            }
        }
    }

    // --- Budget aggregation: sub-categories roll up, refunds net out, rollover works ---

    @Test
    fun budgetRollsSubCategoriesIntoParentAndNetsRefunds() {
        val food = Category(
            id = 10, parentId = null, name = "餐饮",
            flowType = FlowType.EXPENSE, icon = "restaurant", colorArgb = 0xFFE65100L,
        )
        val coffee = Category(
            id = 11, parentId = 10, name = "咖啡",
            flowType = FlowType.EXPENSE, icon = "coffee", colorArgb = 0xFFE65100L,
        )
        val budget = Budget(
            id = 1, ledgerId = 1L, categoryId = 10,
            period = BudgetPeriod.MONTHLY, limitAmount = Money.parse("1000.00")!!,
        )
        val items = listOf(
            detail(TransactionType.EXPENSE, "300.00", parent = food, category = coffee),
            detail(TransactionType.EXPENSE, "200.00", parent = food, category = coffee),
            detail(TransactionType.REFUND, "50.00", parent = food, category = coffee),
        )

        val progress = BudgetCalculator.calculate(
            budgets = listOf(budget),
            allLedgerTransactions = items,
            categories = listOf(food, coffee),
            yearMonth = YearMonth.of(2026, 12),
            currencyCode = "CNY",
            fxRates = emptyList(),
            zoneId = zone,
        ).single()

        assertEquals(Money.parse("450.00"), progress.spent)
        assertEquals(Money.parse("550.00"), progress.remaining)
    }

    @Test
    fun budgetMatchesSummaryTotalsForLedgerWideBudget() {
        val items = listOf(
            detail(TransactionType.EXPENSE, "100.00"),
            detail(TransactionType.REFUND, "20.00"),
            detail(TransactionType.INSTALLMENT_PAY, "50.00"),
            detail(TransactionType.TRANSFER, "400.00", targetAccount = Account(id = 9, name = "卡", type = AccountType.BANK)),
            detail(TransactionType.LOAN_COLLECT, "300.00"),
        )
        val budget = Budget(
            id = 1, ledgerId = 1L, categoryId = null,
            period = BudgetPeriod.MONTHLY, limitAmount = Money.parse("1000.00")!!,
        )

        val progress = BudgetCalculator.calculate(
            budgets = listOf(budget),
            allLedgerTransactions = items,
            categories = emptyList(),
            yearMonth = YearMonth.of(2026, 12),
            currencyCode = "CNY",
            fxRates = emptyList(),
            zoneId = zone,
        ).single()

        assertEquals(summary(items).totalExpense, progress.spent)
    }

    // --- FX table must agree with the reference converter ---

    @Test
    fun fxRateTableMatchesFxConverter() {
        val rates = listOf(
            FxRate("USD", "CNY", "7.2000", 0L),
            FxRate("JPY", "CNY", "0.0500", 0L),
            FxRate("EUR", "CNY", "7.8500", 0L),
        )
        val table = FxRateTable.of(rates)
        val amount = Money.parse("123.45")!!

        listOf("CNY", "USD", "JPY", "EUR").forEach { from ->
            listOf("CNY", "USD", "JPY", "EUR").forEach { to ->
                assertEquals(
                    "convert $from -> $to",
                    FxConverter.convert(amount, from, to, rates),
                    table.convert(amount, from, to),
                )
            }
        }
    }

    @Test
    fun fxRoundTripStaysWithinOneCent() {
        val rates = listOf(FxRate("USD", "CNY", "7.2000", 0L))
        val table = FxRateTable.of(rates)
        val original = Money.parse("720.00")!!

        val there = table.convert(original, "CNY", "USD")
        val back = table.convert(there, "USD", "CNY")

        assertEquals(Money.parse("100.00"), there)
        assertTrue(
            "round trip drifted: $back",
            (back - original).abs() <= Money.parse("0.01")!!,
        )
    }

    // --- Card statement uses the shared classifier ---

    @Test
    fun cardStatementIgnoresLoanAndInstallmentPayRecords() {
        val card = Account(
            id = 7L, name = "招行信用卡", type = AccountType.CREDIT_CARD,
            currencyCode = "CNY", balance = Money.parse("-500.00")!!,
            creditLimit = Money.parse("20000.00")!!, billingDay = 5, repaymentDay = 23,
        )
        val spend = detail(TransactionType.EXPENSE, "400.00", account = card, date = LocalDate.of(2026, 12, 2))
        val installmentPay = detail(TransactionType.INSTALLMENT_PAY, "100.00", account = card, date = LocalDate.of(2026, 12, 3))
        val loanCollect = detail(TransactionType.LOAN_COLLECT, "800.00", account = card, date = LocalDate.of(2026, 12, 3))

        val bill = CreditCardBillCalculator.calculate(
            account = card,
            transactions = listOf(spend, installmentPay, loanCollect).map { it.transaction },
            today = LocalDate.of(2026, 12, 15),
            zoneId = zone,
        )

        // Only the 400 purchase counts as billed spend; loan collection must not reduce it.
        assertEquals(Money.parse("400.00"), bill.billedDueAmount)
    }
}
