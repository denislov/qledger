package com.qmgrjx.ledger.core.domain

import com.qmgrjx.ledger.core.model.Budget
import com.qmgrjx.ledger.core.model.BudgetPeriod
import com.qmgrjx.ledger.core.model.BudgetProgress
import com.qmgrjx.ledger.core.model.Category
import com.qmgrjx.ledger.core.model.FxRate
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.TransactionDetail
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

/**
 * Pure budget progress calculator.
 *
 * Supports ledger-wide totals, per-category budgets (rolling sub-categories up into their
 * parent), monthly/yearly periods and surplus rollover from the previous month.
 *
 * Implementation note: the previous version walked the entire transaction list twice per
 * budget. This version aggregates once into `(yearMonth, categoryId) -> spend` buckets and
 * then answers every budget with an O(1) lookup.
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
        if (budgets.isEmpty()) return emptyList()

        val categoryMap = categories.associateBy { it.id }
        val prevMonth = yearMonth.minusMonths(1)
        val ledgerIds = budgets.map { it.ledgerId }.toSet()
        val relevantMonths = setOf(yearMonth, prevMonth)
        val table = FxRateTable.of(fxRates)

        // One pass over the transactions, bucketed by month + effective (rolled-up) category.
        val totalsByMonth = HashMap<YearMonth, Money>()
        val byCategoryMonth = HashMap<Pair<YearMonth, Long>, Money>()

        for (detail in allLedgerTransactions) {
            val tx = detail.transaction
            if (tx.ledgerId !in ledgerIds) continue
            if (!TransactionClassifier.countsInBudget(tx.type)) continue

            val txDate = Instant.ofEpochMilli(tx.occurredAtEpochMs).atZone(zoneId).toLocalDate()
            val txMonth = YearMonth.from(txDate)
            if (txMonth !in relevantMonths) continue

            val accountCurrency = detail.account?.currencyCode ?: tx.originalCurrency
            val converted = table.convert(tx.accountAmount, accountCurrency, currencyCode)
            val signed = if (TransactionClassifier.isExpenseOffset(tx.type)) -converted else converted

            totalsByMonth[txMonth] = (totalsByMonth[txMonth] ?: Money.ZERO) + signed

            // Roll a sub-category transaction up to its parent so parent budgets see it.
            val effectiveCategoryId = detail.parentCategory?.id ?: tx.categoryId ?: continue
            val key = txMonth to effectiveCategoryId
            byCategoryMonth[key] = (byCategoryMonth[key] ?: Money.ZERO) + signed
        }

        return budgets.map { budget ->
            fun spendFor(month: YearMonth): Money {
                val raw = if (budget.categoryId == null) {
                    totalsByMonth[month] ?: Money.ZERO
                } else {
                    byCategoryMonth[month to budget.categoryId] ?: Money.ZERO
                }
                return if (raw.isNegative) Money.ZERO else raw
            }

            val spentCurrent = spendFor(yearMonth)

            val rolloverCarry = if (budget.rolloverEnabled && budget.period == BudgetPeriod.MONTHLY) {
                val spentPrev = spendFor(prevMonth)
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
}
