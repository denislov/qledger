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
import kotlin.math.max

/**
 * Pure budget progress calculator.
 *
 * Supports ledger-wide totals, per-category budgets (rolling sub-categories up into their
 * parent), monthly/yearly periods and **cumulative** surplus rollover.
 *
 * Rollover semantics
 * ------------------
 * Earlier versions only looked at the single previous month and clamped negative balances to
 * zero, so overspending was never carried forward. This version accumulates from
 * [Budget.startYearMonth] to the requested month:
 *
 *     carry = Σ (limit − spent) over every month since the budget started
 *
 * A month that overspends therefore reduces the next month's allowance, which is what people
 * mean by "rollover". A budget created this month (start == requested month) has no history and
 * reports zero carry. Budgets migrated with the legacy sentinel `startYearMonth = 0` fall back
 * to one-month lookback so their behaviour does not suddenly change.
 *
 * Implementation note: one pass over the transactions builds `(yearMonth, categoryId) -> spend`
 * buckets, then every budget answers from those buckets. Cost is O(transactions + budgets).
 */
object BudgetCalculator {

    /** Legacy budgets used to have no start month; keep their one-month lookback. */
    private const val LEGACY_START_SENTINEL = 0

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
        val ledgerIds = budgets.map { it.ledgerId }.toSet()
        val earliestMonth = budgets
            .filter { it.rolloverEnabled }
            .map { it.rolloverStartMonth(yearMonth) }
            .minOrNull() ?: yearMonth
        val table = FxRateTable.of(fxRates)

        // One pass, bucketed by month + effective (rolled-up) category.
        val totalsByMonth = HashMap<YearMonth, Money>()
        val byCategoryMonth = HashMap<Pair<YearMonth, Long>, Money>()

        for (detail in allLedgerTransactions) {
            val tx = detail.transaction
            if (tx.ledgerId !in ledgerIds) continue
            if (!TransactionClassifier.countsInBudget(tx.type)) continue

            val txDate = Instant.ofEpochMilli(tx.occurredAtEpochMs).atZone(zoneId).toLocalDate()
            val txMonth = YearMonth.from(txDate)
            if (txMonth.isBefore(earliestMonth) || txMonth.isAfter(yearMonth)) continue

            val accountCurrency = detail.account?.currencyCode ?: tx.originalCurrency
            val converted = table.convert(TransactionClassifier.bookedExpense(tx), accountCurrency, currencyCode)
            val signed = if (TransactionClassifier.isExpenseOffset(tx.type)) -converted else converted

            totalsByMonth[txMonth] = (totalsByMonth[txMonth] ?: Money.ZERO) + signed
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
                cumulativeCarry(budget, yearMonth) { month -> spendFor(month) }
            } else {
                Money.ZERO
            }

            // Guard against a carry that would make the budget un-spendable
            val effectiveLimit = (budget.limitAmount + rolloverCarry).let {
                if (it.isNegative) Money.ZERO else it
            }

            val label = budget.categoryId?.let { categoryMap[it]?.name ?: "指定分类" } ?: "账本总预算"
            BudgetProgress(
                budget = budget,
                categoryName = label,
                currencyCode = budget.currencyCode.ifBlank { currencyCode },
                rolloverCarry = rolloverCarry,
                effectiveLimit = effectiveLimit,
                spent = spentCurrent,
            )
        }
    }

    /**
     * Sums `limit − spent` from the budget's start month through the month before [yearMonth].
     * Overspend produces a negative carry instead of being discarded.
     */
    private fun cumulativeCarry(
        budget: Budget,
        yearMonth: YearMonth,
        spendFor: (YearMonth) -> Money,
    ): Money {
        val startMonth = budget.rolloverStartMonth(yearMonth)
        if (!startMonth.isBefore(yearMonth)) return Money.ZERO

        var carry = Money.ZERO
        var cursor = startMonth
        var months = 0
        // Defensive bound: rollover never needs more than a few decades of history
        while (cursor.isBefore(yearMonth) && months < MAX_ROLLOVER_MONTHS) {
            carry += budget.limitAmount - spendFor(cursor)
            cursor = cursor.plusMonths(1)
            months++
        }
        return carry
    }

    /**
     * Month a budget's rollover chain starts from.
     *
     * `startYearMonth` is stored as `year * 12 + (month - 1)`. The legacy sentinel 0 means the
     * budget predates the field, so rollover keeps the old single-month lookback.
     */
    private fun Budget.rolloverStartMonth(requested: YearMonth): YearMonth {
        if (startYearMonth == LEGACY_START_SENTINEL) {
            return requested.minusMonths(1)
        }
        val year = startYearMonth / 12
        val month = startYearMonth % 12 + 1
        return YearMonth.of(year, max(1, month))
    }

    private const val MAX_ROLLOVER_MONTHS = 600

    /** Encodes a [YearMonth] the way [Budget.startYearMonth] stores it. */
    fun encodeYearMonth(yearMonth: YearMonth): Int =
        yearMonth.year * 12 + (yearMonth.monthValue - 1)
}
