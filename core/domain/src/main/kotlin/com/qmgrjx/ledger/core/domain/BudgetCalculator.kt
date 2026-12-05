package com.qmgrjx.ledger.core.domain

import com.qmgrjx.ledger.core.model.Budget
import com.qmgrjx.ledger.core.model.BudgetPeriod
import com.qmgrjx.ledger.core.model.BudgetProgress
import com.qmgrjx.ledger.core.model.Category
import com.qmgrjx.ledger.core.model.FxRate
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.TransactionDetail
import com.qmgrjx.ledger.core.model.TransactionType
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

/**
 * Pure budget progress calculator supporting total budgets, category budgets
 * (rolling up subcategories), monthly/yearly periods, and surplus rollover.
 */
object BudgetCalculator {

    fun calculate(
        budgets: List<Budget>,
        allLedgerTransactions: List<TransactionDetail>,
        categories: List<Category>,
        yearMonth: YearMonth,
        currencyCode: String,
        fxRates: List<FxRate>,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): List<BudgetProgress> {
        val categoryMap = categories.associateBy { it.id }
        val prevMonth = yearMonth.minusMonths(1)

        return budgets.map { budget ->
            val spentCurrent = sumSpendForBudget(
                budget = budget,
                transactions = allLedgerTransactions,
                currencyCode = currencyCode,
                fxRates = fxRates,
                predicate = { txDate ->
                    when (budget.period) {
                        BudgetPeriod.MONTHLY -> YearMonth.from(txDate) == yearMonth
                        BudgetPeriod.YEARLY -> txDate.year == yearMonth.year
                    }
                },
                zoneId = zoneId,
            )

            val rolloverCarry = if (budget.rolloverEnabled && budget.period == BudgetPeriod.MONTHLY) {
                val spentPrev = sumSpendForBudget(
                    budget = budget,
                    transactions = allLedgerTransactions,
                    currencyCode = currencyCode,
                    fxRates = fxRates,
                    predicate = { txDate -> YearMonth.from(txDate) == prevMonth },
                    zoneId = zoneId,
                )
                (budget.limitAmount - spentPrev).let { if (it.isNegative) Money.ZERO else it }
            } else {
                Money.ZERO
            }

            val label = budget.categoryId?.let { categoryMap[it]?.name ?: "指定分类" } ?: "账本总预算"
            BudgetProgress(
                budget = budget,
                categoryName = label,
                currencyCode = currencyCode,
                rolloverCarry = rolloverCarry,
                effectiveLimit = budget.limitAmount + rolloverCarry,
                spent = spentCurrent,
            )
        }
    }

    private fun sumSpendForBudget(
        budget: Budget,
        transactions: List<TransactionDetail>,
        currencyCode: String,
        fxRates: List<FxRate>,
        predicate: (java.time.LocalDate) -> Boolean,
        zoneId: ZoneId,
    ): Money {
        var total = Money.ZERO
        for (detail in transactions) {
            val tx = detail.transaction
            if (tx.ledgerId != budget.ledgerId) continue
            val txDate = Instant.ofEpochMilli(tx.occurredAtEpochMs).atZone(zoneId).toLocalDate()
            if (!predicate(txDate)) continue

            val matchesCategory = budget.categoryId == null ||
                tx.categoryId == budget.categoryId ||
                detail.parentCategory?.id == budget.categoryId
            if (!matchesCategory) continue

            val accCur = detail.account?.currencyCode ?: tx.originalCurrency
            val converted = FxConverter.convert(tx.accountAmount, accCur, currencyCode, fxRates)
            when (tx.type) {
                TransactionType.EXPENSE, TransactionType.INSTALLMENT_PAY -> total += converted
                TransactionType.REFUND -> total -= converted
                else -> Unit
            }
        }
        return if (total.isNegative) Money.ZERO else total
    }
}
