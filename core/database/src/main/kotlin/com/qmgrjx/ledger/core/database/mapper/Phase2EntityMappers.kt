package com.qmgrjx.ledger.core.database.mapper

import com.qmgrjx.ledger.core.database.entity.BudgetEntity
import com.qmgrjx.ledger.core.database.entity.DebtRecordEntity
import com.qmgrjx.ledger.core.database.entity.HoldingEntity
import com.qmgrjx.ledger.core.database.entity.InstallmentPlanEntity
import com.qmgrjx.ledger.core.database.entity.NetWorthSnapshotEntity
import com.qmgrjx.ledger.core.database.entity.RecurringRuleEntity
import com.qmgrjx.ledger.core.model.Budget
import com.qmgrjx.ledger.core.model.BudgetPeriod
import com.qmgrjx.ledger.core.model.DebtDirection
import com.qmgrjx.ledger.core.model.DebtRecord
import com.qmgrjx.ledger.core.model.DebtStatus
import com.qmgrjx.ledger.core.model.Holding
import com.qmgrjx.ledger.core.model.InstallmentPlan
import com.qmgrjx.ledger.core.model.MarketType
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.NetWorthSnapshot
import com.qmgrjx.ledger.core.model.RecurrenceFrequency
import com.qmgrjx.ledger.core.model.RecurringRule
import com.qmgrjx.ledger.core.model.TransactionType

fun HoldingEntity.toDomain() = Holding(
    id = id,
    accountId = accountId,
    marketType = runCatching { MarketType.valueOf(marketType) }.getOrDefault(MarketType.CN_STOCK),
    symbol = symbol,
    name = name,
    sharesDecimal = sharesDecimal,
    avgCostDecimal = avgCostDecimal,
    currencyCode = currencyCode,
    latestPriceDecimal = latestPriceDecimal,
    totalDividends = Money(totalDividendsScaled),
    priceUpdatedAtMs = priceUpdatedAtMs,
)

fun Holding.toEntity() = HoldingEntity(
    id = id,
    accountId = accountId,
    marketType = marketType.name,
    symbol = symbol,
    name = name,
    sharesDecimal = sharesDecimal,
    avgCostDecimal = avgCostDecimal,
    currencyCode = currencyCode,
    latestPriceDecimal = latestPriceDecimal,
    totalDividendsScaled = totalDividends.scaled,
    priceUpdatedAtMs = priceUpdatedAtMs,
)

fun BudgetEntity.toDomain() = Budget(
    id = id,
    ledgerId = ledgerId,
    categoryId = categoryId,
    period = runCatching { BudgetPeriod.valueOf(periodType) }.getOrDefault(BudgetPeriod.MONTHLY),
    limitAmount = Money(limitScaled),
    currencyCode = currencyCode,
    rolloverEnabled = rolloverEnabled,
    startYearMonth = startYearMonth,
)

fun Budget.toEntity() = BudgetEntity(
    id = id,
    ledgerId = ledgerId,
    categoryId = categoryId,
    periodType = period.name,
    limitScaled = limitAmount.scaled,
    currencyCode = currencyCode,
    rolloverEnabled = rolloverEnabled,
    startYearMonth = startYearMonth,
)

fun RecurringRuleEntity.toDomain() = RecurringRule(
    id = id,
    name = name,
    ledgerId = ledgerId,
    type = runCatching { TransactionType.valueOf(type) }.getOrDefault(TransactionType.EXPENSE),
    accountId = accountId,
    targetAccountId = targetAccountId,
    categoryId = categoryId,
    amount = Money(amountScaled),
    currencyCode = currencyCode,
    frequency = runCatching { RecurrenceFrequency.valueOf(frequency) }.getOrDefault(RecurrenceFrequency.MONTHLY),
    dayOfMonthOrWeek = dayOfMonthOrWeek,
    nextRunEpochDay = nextRunEpochDay,
    autoPost = autoPost,
    isEnabled = isEnabled,
    note = note,
)

fun RecurringRule.toEntity() = RecurringRuleEntity(
    id = id,
    name = name,
    ledgerId = ledgerId,
    type = type.name,
    accountId = accountId,
    targetAccountId = targetAccountId,
    categoryId = categoryId,
    amountScaled = amount.scaled,
    currencyCode = currencyCode,
    frequency = frequency.name,
    dayOfMonthOrWeek = dayOfMonthOrWeek,
    nextRunEpochDay = nextRunEpochDay,
    autoPost = autoPost,
    isEnabled = isEnabled,
    note = note,
)

fun DebtRecordEntity.toDomain() = DebtRecord(
    id = id,
    ledgerId = ledgerId,
    direction = runCatching { DebtDirection.valueOf(direction) }.getOrDefault(DebtDirection.LENT_OUT),
    counterparty = counterparty,
    accountId = accountId,
    currencyCode = currencyCode,
    principal = Money(principalScaled),
    repaidAmount = Money(repaidScaled),
    occurredAtEpochMs = occurredAtEpochMs,
    dueEpochDay = dueEpochDay,
    status = runCatching { DebtStatus.valueOf(status) }.getOrDefault(DebtStatus.OPEN),
    note = note,
)

fun DebtRecord.toEntity() = DebtRecordEntity(
    id = id,
    ledgerId = ledgerId,
    direction = direction.name,
    counterparty = counterparty,
    accountId = accountId,
    currencyCode = currencyCode,
    principalScaled = principal.scaled,
    repaidScaled = repaidAmount.scaled,
    occurredAtEpochMs = occurredAtEpochMs,
    dueEpochDay = dueEpochDay,
    status = status.name,
    note = note,
)

fun InstallmentPlanEntity.toDomain() = InstallmentPlan(
    id = id,
    ledgerId = ledgerId,
    accountId = accountId,
    categoryId = categoryId,
    title = title,
    currencyCode = currencyCode,
    totalPrincipal = Money(totalPrincipalScaled),
    feePerPeriod = Money(feePerPeriodScaled),
    totalPeriods = totalPeriods,
    completedPeriods = completedPeriods,
    startEpochDay = startEpochDay,
    nextDueEpochDay = nextDueEpochDay,
    note = note,
    postedPrincipal = postedPrincipalScaled?.let(::Money),
    originalTransactionId = originalTransactionId,
)

fun InstallmentPlan.toEntity() = InstallmentPlanEntity(
    id = id,
    ledgerId = ledgerId,
    accountId = accountId,
    categoryId = categoryId,
    title = title,
    currencyCode = currencyCode,
    totalPrincipalScaled = totalPrincipal.scaled,
    feePerPeriodScaled = feePerPeriod.scaled,
    totalPeriods = totalPeriods,
    completedPeriods = completedPeriods,
    startEpochDay = startEpochDay,
    nextDueEpochDay = nextDueEpochDay,
    note = note,
    postedPrincipalScaled = postedPrincipal?.scaled,
    originalTransactionId = originalTransactionId,
)

fun NetWorthSnapshotEntity.toDomain() = NetWorthSnapshot(
    dateEpochDay = dateEpochDay,
    totalAssets = Money(totalAssetsScaled),
    totalLiabilities = Money(totalLiabilitiesScaled),
    netWorth = Money(netWorthScaled),
    currencyCode = currencyCode,
)

fun NetWorthSnapshot.toEntity() = NetWorthSnapshotEntity(
    dateEpochDay = dateEpochDay,
    totalAssetsScaled = totalAssets.scaled,
    totalLiabilitiesScaled = totalLiabilities.scaled,
    netWorthScaled = netWorth.scaled,
    currencyCode = currencyCode,
)
