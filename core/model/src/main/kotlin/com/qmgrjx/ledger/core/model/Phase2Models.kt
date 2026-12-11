package com.qmgrjx.ledger.core.model

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

enum class MarketType(val displayNameZh: String, val defaultCurrency: String) {
    CN_STOCK("A 股", "CNY"),
    CN_ETF("场内 ETF", "CNY"),
    CN_FUND("场外基金", "CNY"),
    CRYPTO("加密货币", "USD"),
}

enum class BudgetPeriod(val displayNameZh: String) {
    MONTHLY("月度"),
    YEARLY("年度"),
}

enum class RecurrenceFrequency(val displayNameZh: String) {
    DAILY("每天"),
    WEEKLY("每周"),
    MONTHLY("每月"),
    YEARLY("每年"),
}

enum class DebtDirection(val displayNameZh: String) {
    LENT_OUT("借出（应收）"),
    BORROWED_IN("借入（应付）"),
}

enum class DebtStatus(val displayNameZh: String) {
    OPEN("未结清"),
    SETTLED("已结清"),
}

data class Holding(
    val id: Long = 0L,
    val accountId: Long,
    val marketType: MarketType,
    val symbol: String,
    val name: String,
    val sharesDecimal: String,
    val avgCostDecimal: String,
    val currencyCode: String = marketType.defaultCurrency,
    val latestPriceDecimal: String = avgCostDecimal,
    val totalDividends: Money = Money.ZERO,
    val priceUpdatedAtMs: Long = 0L,
) {
    val shares: BigDecimal get() = sharesDecimal.toBigDecimalOrNull() ?: BigDecimal.ZERO
    val avgCost: BigDecimal get() = avgCostDecimal.toBigDecimalOrNull() ?: BigDecimal.ZERO
    val latestPrice: BigDecimal get() = latestPriceDecimal.toBigDecimalOrNull() ?: avgCost

    val costBasis: Money get() = Money.fromBigDecimal(shares.multiply(avgCost))
    val marketValue: Money get() = Money.fromBigDecimal(shares.multiply(latestPrice))
    val unrealizedPnL: Money get() = marketValue - costBasis
    val totalPnL: Money get() = unrealizedPnL + totalDividends

    val returnRatePercent: Float
        get() {
            val cost = costBasis.scaled
            if (cost <= 0L) return 0f
            return (totalPnL.scaled.toDouble() / cost.toDouble() * 100.0).toFloat()
        }
}

data class QuoteResult(
    val symbol: String,
    val name: String?,
    val priceDecimal: String,
    val changePercent: Float? = null,
    val currencyCode: String,
    val updatedAtMs: Long = System.currentTimeMillis(),
)

data class PortfolioOverview(
    val baseCurrency: String,
    val totalMarketValue: Money,
    val totalCostBasis: Money,
    val totalDividends: Money,
    val totalPnL: Money,
    val returnRatePercent: Float,
    val holdings: List<Holding>,
)

data class Budget(
    val id: Long = 0L,
    val ledgerId: Long,
    val categoryId: Long? = null, // null = ledger-wide total budget
    val period: BudgetPeriod = BudgetPeriod.MONTHLY,
    val limitAmount: Money,
    /** Currency the limit is expressed in; keeps the amount meaningful if the ledger currency changes. */
    val currencyCode: String = "CNY",
    val rolloverEnabled: Boolean = false,
    /** First month the budget applies to (epoch month index, i.e. year*12+month-1). */
    val startYearMonth: Int = 0,
)

data class BudgetProgress(
    val budget: Budget,
    val categoryName: String,
    val currencyCode: String,
    val rolloverCarry: Money = Money.ZERO,
    val effectiveLimit: Money,
    val spent: Money,
) {
    val remaining: Money get() = effectiveLimit - spent
    val isOverBudget: Boolean get() = spent > effectiveLimit
    val progressRatio: Float
        get() = if (effectiveLimit.scaled <= 0L) 0f
        else (spent.scaled.toFloat() / effectiveLimit.scaled.toFloat()).coerceAtLeast(0f)
}

data class RecurringRule(
    val id: Long = 0L,
    val name: String,
    val ledgerId: Long,
    val type: TransactionType,
    val accountId: Long,
    val targetAccountId: Long? = null,
    val categoryId: Long? = null,
    val amount: Money,
    val currencyCode: String = "CNY",
    val frequency: RecurrenceFrequency = RecurrenceFrequency.MONTHLY,
    val dayOfMonthOrWeek: Int = 1,
    val nextRunEpochDay: Long,
    val autoPost: Boolean = true,
    val isEnabled: Boolean = true,
    val note: String = "",
)

data class DebtRecord(
    val id: Long = 0L,
    val ledgerId: Long,
    val direction: DebtDirection,
    val counterparty: String,
    val accountId: Long,
    val currencyCode: String = "CNY",
    val principal: Money,
    val repaidAmount: Money = Money.ZERO,
    val occurredAtEpochMs: Long,
    val dueEpochDay: Long? = null,
    val status: DebtStatus = DebtStatus.OPEN,
    val note: String = "",
) {
    val remainingAmount: Money
        get() = (principal - repaidAmount).let { if (it.isNegative) Money.ZERO else it }
}

data class InstallmentPlan(
    val id: Long = 0L,
    val ledgerId: Long,
    val accountId: Long,
    val categoryId: Long? = null,
    val title: String,
    val currencyCode: String = "CNY",
    val totalPrincipal: Money,
    val feePerPeriod: Money = Money.ZERO,
    val totalPeriods: Int,
    val completedPeriods: Int = 0,
    val startEpochDay: Long,
    val nextDueEpochDay: Long,
    val note: String = "",
    val postedPrincipal: Money? = null,
    val originalTransactionId: Long? = null,
) {
    val isCompleted: Boolean get() = completedPeriods >= totalPeriods
    val remainingPeriods: Int get() = (totalPeriods - completedPeriods).coerceAtLeast(0)

    val perPeriodPrincipal: Money
        get() = if (remainingPeriods == 0) Money.ZERO else Money(remainingPrincipal.scaled / remainingPeriods)

    val perPeriodTotal: Money get() = perPeriodPrincipal + feePerPeriod

    val postedPrincipalToDate: Money
        get() {
            postedPrincipal?.let { return it }
            if (totalPeriods <= 0 || completedPeriods <= 0) return Money.ZERO
            val legacyPeriod = totalPrincipal.toBigDecimal()
                .divide(BigDecimal.valueOf(totalPeriods.toLong()), Money.SCALE, RoundingMode.HALF_UP)
            val legacyPaid = legacyPeriod.multiply(BigDecimal.valueOf(completedPeriods.toLong()))
            return Money.fromBigDecimal(legacyPaid.min(totalPrincipal.toBigDecimal()))
        }

    val remainingPrincipal: Money
        get() = if (remainingPeriods == 0) Money.ZERO else maxOf(Money.ZERO, totalPrincipal - postedPrincipalToDate)
}

data class CreditCardBillSummary(
    val account: Account,
    val cycleStartDate: LocalDate,
    val cycleEndDate: LocalDate,
    val nextRepaymentDate: LocalDate,
    val daysUntilDue: Long,
    val billedDueAmount: Money,
    val unbilledAmount: Money,
    val totalDebt: Money,
    val availableCredit: Money,
    val billedSpend: Money = Money.ZERO,
    val unassignedDebt: Money = Money.ZERO,
    val overpayment: Money = Money.ZERO,
    val loanRepayments: LoanRepaymentTotals? = null,
)

data class NetWorthSnapshot(
    val dateEpochDay: Long,
    val totalAssets: Money,
    val totalLiabilities: Money,
    val netWorth: Money,
    val currencyCode: String,
)
