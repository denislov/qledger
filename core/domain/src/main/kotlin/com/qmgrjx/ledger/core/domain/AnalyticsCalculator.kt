package com.qmgrjx.ledger.core.domain

import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.AssetOverview
import com.qmgrjx.ledger.core.model.CategoryStat
import com.qmgrjx.ledger.core.model.FlowType
import com.qmgrjx.ledger.core.model.FxRate
import com.qmgrjx.ledger.core.model.Holding
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.PeriodSummary
import com.qmgrjx.ledger.core.model.PortfolioOverview
import com.qmgrjx.ledger.core.model.TransactionDetail

object AnalyticsCalculator {

    /**
     * Money that counts in 收入 / 支出, already converted to [targetCurrency].
     *
     * Single implementation shared by the ledger home, the analytics screen and the daily
     * running totals so the numbers can never drift apart again.
     */
    fun computePeriodSummary(
        transactions: List<TransactionDetail>,
        targetCurrency: String,
        fxRates: List<FxRate>,
    ): PeriodSummary {
        var income = Money.ZERO
        var expense = Money.ZERO
        val table = FxRateTable.of(fxRates)

        for (detail in transactions) {
            val tx = detail.transaction
            val accountCurrency = detail.account?.currencyCode ?: tx.originalCurrency
            val amountInTarget = table.convert(tx.accountAmount, accountCurrency, targetCurrency)

            when (TransactionClassifier.flowOf(tx.type)) {
                TransactionClassifier.Flow.EXPENSE ->
                    if (TransactionClassifier.isExpenseOffset(tx.type)) {
                        expense -= amountInTarget
                    } else {
                        expense += table.convert(TransactionClassifier.bookedExpense(tx), accountCurrency, targetCurrency)
                    }
                TransactionClassifier.Flow.INCOME -> income += amountInTarget
                // Transfers, cards, loans and adjustments only move balances, but any fee
                // charged on them is a real cost.
                TransactionClassifier.Flow.NONE -> if (tx.feeAmount.isPositive) {
                    expense += table.convert(tx.feeAmount, accountCurrency, targetCurrency)
                }
            }
        }

        if (expense.isNegative) expense = Money.ZERO
        return PeriodSummary(
            currencyCode = targetCurrency,
            totalIncome = income,
            totalExpense = expense,
        )
    }

    /**
     * Category totals for one flow direction. Sub-categories roll up into their parent when
     * [groupByParent] is set, and refunds net against the category they were booked to.
     */
    fun computeCategoryBreakdown(
        transactions: List<TransactionDetail>,
        flowType: FlowType,
        targetCurrency: String,
        fxRates: List<FxRate>,
        groupByParent: Boolean = true,
    ): List<CategoryStat> {
        data class Acc(
            val id: Long,
            val name: String,
            val icon: String,
            val color: Long,
            var total: Money = Money.ZERO,
            var count: Int = 0,
        )

        val buckets = linkedMapOf<Long, Acc>()
        val table = FxRateTable.of(fxRates)

        for (detail in transactions) {
            val tx = detail.transaction
            if (!TransactionClassifier.matchesFlow(tx.type, flowType)) continue
            if (TransactionClassifier.isExpenseOffset(tx.type)) continue

            val category = if (groupByParent && detail.parentCategory != null) {
                detail.parentCategory!!
            } else {
                detail.category
            }
            val catId = category?.id ?: -1L
            val accountCurrency = detail.account?.currencyCode ?: tx.originalCurrency
            val amount = if (flowType == FlowType.EXPENSE) TransactionClassifier.bookedExpense(tx) else tx.accountAmount
            val converted = table.convert(amount, accountCurrency, targetCurrency)

            val acc = buckets.getOrPut(catId) {
                Acc(
                    id = catId,
                    name = category?.name ?: "未分类",
                    icon = category?.icon ?: "more",
                    color = category?.colorArgb ?: 0xFF607D8BL,
                )
            }
            acc.total += converted
            acc.count += 1
        }

        val grandTotal = buckets.values.fold(Money.ZERO) { sum, item -> sum + item.total }
        if (grandTotal.isZero) return emptyList()

        return buckets.values
            .sortedByDescending { it.total.scaled }
            .map { item ->
                CategoryStat(
                    categoryId = item.id,
                    categoryName = item.name,
                    categoryIcon = item.icon,
                    colorArgb = item.color,
                    amount = item.total,
                    ratio = (item.total.scaled.toDouble() / grandTotal.scaled.toDouble()).toFloat(),
                    count = item.count,
                )
            }
    }

    fun computeAssetOverview(
        accounts: List<Account>,
        baseCurrency: String,
        fxRates: List<FxRate>,
        includeIsolatedLedgerId: Long? = null,
        holdings: List<Holding> = emptyList(),
    ): AssetOverview {
        val visibleAccounts = accounts.filter { account ->
            !account.isArchived && (
                (includeIsolatedLedgerId == null && account.scopeLedgerId == null) ||
                    (includeIsolatedLedgerId != null && account.scopeLedgerId == includeIsolatedLedgerId)
                )
        }
        val visibleAccountIds = visibleAccounts.map { it.id }.toSet()
        val consideredAccounts = visibleAccounts.filter {
            it.includeInNetWorth || includeIsolatedLedgerId != null
        }
        val table = FxRateTable.of(fxRates)

        var totalAssets = Money.ZERO
        var totalLiabilities = Money.ZERO

        for (account in consideredAccounts) {
            val converted = table.convert(account.balance, account.currencyCode, baseCurrency)
            if (converted.scaled >= 0L) {
                totalAssets += converted
            } else {
                totalLiabilities += converted.abs()
            }
        }

        // Live market value of holdings sitting inside the visible investment accounts.
        for (holding in holdings) {
            if (holding.accountId !in visibleAccountIds) continue
            val acc = consideredAccounts.firstOrNull { it.id == holding.accountId } ?: continue
            if (!acc.includeInNetWorth && includeIsolatedLedgerId == null) continue
            val mvInBase = table.convert(holding.marketValue, holding.currencyCode, baseCurrency)
            if (mvInBase.isPositive) {
                totalAssets += mvInBase
            }
        }

        val grouped = visibleAccounts.groupBy { it.displayGroup }
        return AssetOverview(
            baseCurrency = baseCurrency,
            totalAssets = totalAssets,
            totalLiabilities = totalLiabilities,
            groupedAccounts = grouped,
        )
    }

    fun computePortfolioOverview(
        holdings: List<Holding>,
        baseCurrency: String,
        fxRates: List<FxRate>,
    ): PortfolioOverview {
        val table = FxRateTable.of(fxRates)
        var totalMarketValue = Money.ZERO
        var totalCost = Money.ZERO
        var totalDividends = Money.ZERO

        for (h in holdings) {
            totalMarketValue += table.convert(h.marketValue, h.currencyCode, baseCurrency)
            totalCost += table.convert(h.costBasis, h.currencyCode, baseCurrency)
            totalDividends += table.convert(h.totalDividends, h.currencyCode, baseCurrency)
        }

        val totalPnL = (totalMarketValue - totalCost) + totalDividends
        val returnRate = if (totalCost.scaled > 0L) {
            (totalPnL.scaled.toDouble() / totalCost.scaled.toDouble() * 100.0).toFloat()
        } else {
            0f
        }

        return PortfolioOverview(
            baseCurrency = baseCurrency,
            totalMarketValue = totalMarketValue,
            totalCostBasis = totalCost,
            totalDividends = totalDividends,
            totalPnL = totalPnL,
            returnRatePercent = returnRate,
            holdings = holdings,
        )
    }
}
