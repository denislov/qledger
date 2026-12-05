package com.qmgrjx.ledger.core.domain

import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.AssetOverview
import com.qmgrjx.ledger.core.model.CategoryStat
import com.qmgrjx.ledger.core.model.DailyStat
import com.qmgrjx.ledger.core.model.FlowType
import com.qmgrjx.ledger.core.model.FxRate
import com.qmgrjx.ledger.core.model.Holding
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.PeriodSummary
import com.qmgrjx.ledger.core.model.PortfolioOverview
import com.qmgrjx.ledger.core.model.TransactionDetail
import com.qmgrjx.ledger.core.model.TransactionType
import java.time.Instant
import java.time.ZoneId

object AnalyticsCalculator {

    fun computePeriodSummary(
        transactions: List<TransactionDetail>,
        targetCurrency: String,
        fxRates: List<FxRate>,
    ): PeriodSummary {
        var income = Money.ZERO
        var expense = Money.ZERO

        for (detail in transactions) {
            val tx = detail.transaction
            val accountCurrency = detail.account?.currencyCode ?: tx.originalCurrency
            val amountInTarget = FxConverter.convert(
                amount = tx.accountAmount,
                fromCurrency = accountCurrency,
                toCurrency = targetCurrency,
                rates = fxRates,
            )
            when (tx.type) {
                TransactionType.EXPENSE -> expense += amountInTarget
                TransactionType.INCOME -> income += amountInTarget
                TransactionType.REFUND -> expense -= amountInTarget
                TransactionType.TRANSFER, TransactionType.REPAYMENT -> {
                    if (tx.feeAmount.isPositive) {
                        expense += FxConverter.convert(tx.feeAmount, accountCurrency, targetCurrency, fxRates)
                    }
                }
                else -> Unit
            }
        }

        if (expense.isNegative) expense = Money.ZERO
        return PeriodSummary(
            currencyCode = targetCurrency,
            totalIncome = income,
            totalExpense = expense,
        )
    }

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

        for (detail in transactions) {
            val tx = detail.transaction
            val matches = when (flowType) {
                FlowType.EXPENSE -> tx.type == TransactionType.EXPENSE
                FlowType.INCOME -> tx.type == TransactionType.INCOME
            }
            if (!matches) continue

            val category = if (groupByParent && detail.parentCategory != null) {
                detail.parentCategory!!
            } else {
                detail.category
            }
            val catId = category?.id ?: -1L
            val accountCurrency = detail.account?.currencyCode ?: tx.originalCurrency
            val converted = FxConverter.convert(tx.accountAmount, accountCurrency, targetCurrency, fxRates)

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

    fun computeDailyStats(
        transactions: List<TransactionDetail>,
        daysInMonth: Int,
        targetCurrency: String,
        fxRates: List<FxRate>,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): List<DailyStat> {
        val expenses = LongArray(daysInMonth + 1)
        val incomes = LongArray(daysInMonth + 1)

        for (detail in transactions) {
            val tx = detail.transaction
            val day = Instant.ofEpochMilli(tx.occurredAtEpochMs).atZone(zoneId).dayOfMonth
            if (day !in 1..daysInMonth) continue
            val accountCurrency = detail.account?.currencyCode ?: tx.originalCurrency
            val converted = FxConverter.convert(tx.accountAmount, accountCurrency, targetCurrency, fxRates)
            when (tx.type) {
                TransactionType.EXPENSE -> expenses[day] += converted.scaled
                TransactionType.INCOME -> incomes[day] += converted.scaled
                else -> Unit
            }
        }

        return (1..daysInMonth).map { day ->
            DailyStat(
                dayOfMonth = day,
                expense = Money(expenses[day]),
                income = Money(incomes[day]),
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

        var totalAssets = Money.ZERO
        var totalLiabilities = Money.ZERO

        for (account in visibleAccounts) {
            if (!account.includeInNetWorth && includeIsolatedLedgerId == null) continue
            val converted = FxConverter.convert(account.balance, account.currencyCode, baseCurrency, fxRates)
            if (converted.scaled >= 0L) {
                totalAssets += converted
            } else {
                totalLiabilities += converted.abs()
            }
        }

        // Include live investment holdings market value belonging to visible accounts
        for (holding in holdings) {
            if (holding.accountId !in visibleAccountIds) continue
            val acc = visibleAccounts.firstOrNull { it.id == holding.accountId } ?: continue
            if (!acc.includeInNetWorth && includeIsolatedLedgerId == null) continue
            val mvInBase = FxConverter.convert(holding.marketValue, holding.currencyCode, baseCurrency, fxRates)
            if (mvInBase.isPositive) {
                totalAssets += mvInBase
            }
        }

        val grouped = visibleAccounts.groupBy { it.type.groupNameZh }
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
        var totalMarketValue = Money.ZERO
        var totalCost = Money.ZERO
        var totalDividends = Money.ZERO

        for (h in holdings) {
            totalMarketValue += FxConverter.convert(h.marketValue, h.currencyCode, baseCurrency, fxRates)
            totalCost += FxConverter.convert(h.costBasis, h.currencyCode, baseCurrency, fxRates)
            totalDividends += FxConverter.convert(h.totalDividends, h.currencyCode, baseCurrency, fxRates)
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
