package com.qmgrjx.ledger.feature.assets

import androidx.lifecycle.SavedStateHandle
import com.qmgrjx.ledger.core.domain.BalanceDeltaCalculator
import com.qmgrjx.ledger.core.domain.TransactionClassifier
import com.qmgrjx.ledger.core.domain.isAccountReconciliation
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.PeriodSummary
import com.qmgrjx.ledger.core.model.Transaction
import com.qmgrjx.ledger.core.model.TransactionDetail
import com.qmgrjx.ledger.core.model.TransactionType
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset

data class AccountDateRange(val start: LocalDate, val end: LocalDate) {
    init {
        require(!end.isBefore(start))
    }

    internal fun epochBounds(zone: ZoneId): Pair<Long, Long> =
        start.atStartOfDay(zone).toInstant().toEpochMilli() to
            end.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

    companion object {
        fun forMonth(month: YearMonth) = AccountDateRange(month.atDay(1), month.atEndOfMonth())
    }
}

data class AccountActivitySelection(val ledgerId: Long? = null, val dates: AccountDateRange? = null)

internal const val NO_ACCOUNT_DATE = Long.MIN_VALUE

internal fun accountDateRange(startDay: Long, endDay: Long): AccountDateRange? {
    if (startDay == NO_ACCOUNT_DATE || endDay == NO_ACCOUNT_DATE || endDay < startDay) return null
    return runCatching {
        AccountDateRange(LocalDate.ofEpochDay(startDay), LocalDate.ofEpochDay(endDay)).also {
            it.epochBounds(ZoneOffset.UTC)
        }
    }.getOrNull()
}

internal fun SavedStateHandle.accountActivitySelection(): AccountActivitySelection = AccountActivitySelection(
    ledgerId = get<Long>("ledgerId")?.takeIf { it > 0L },
    dates = accountDateRange(get<Long>("startDay") ?: NO_ACCOUNT_DATE, get<Long>("endDay") ?: NO_ACCOUNT_DATE),
)

internal fun accountRecord(detail: TransactionDetail, accountId: Long, zone: ZoneId, balanceAfter: Money? = null): AccountRecord {
    val tx = detail.transaction
    val local = Instant.ofEpochMilli(tx.occurredAtEpochMs).atZone(zone)
    val delta = BalanceDeltaCalculator.computeDeltas(tx)
        .filter { it.accountId == accountId }.fold(Money.ZERO) { total, leg -> total + leg.delta }
    val from = detail.account?.name ?: "原账户"
    val to = detail.targetAccount?.name ?: "对方账户"
    val title = when (tx.type) {
        TransactionType.TRANSFER -> if (tx.accountId == accountId) "转出至 $to" else "来自 $from 的转入"
        TransactionType.REPAYMENT -> if (tx.accountId == accountId) "还款给 $to" else "收到 $from 的还款"
        TransactionType.BALANCE_ADJUSTMENT -> when {
            tx.isAccountReconciliation -> "流水对账"
            tx.dedupHash?.startsWith("asset-event:disposal:") == true -> "资产处置"
            detail.account?.type?.isPhysicalAsset == true -> "资产估值"
            else -> tx.type.displayNameZh
        }
        TransactionType.INCOME, TransactionType.EXPENSE -> {
            val category = detail.category?.name ?: when {
                tx.dedupHash?.startsWith("asset-event:deposit:") == true -> "定期利息"
                tx.dedupHash?.startsWith("asset-event:yield:") == true -> "钱包收益"
                else -> tx.type.displayNameZh
            }
            val parent = detail.parentCategory?.name
            if (parent != null && parent != category) "$parent · $category" else category
        }
        else -> tx.type.displayNameZh
    }
    val subtitle = buildList {
        if (tx.merchant.isNotBlank()) add(tx.merchant)
        if (tx.note.isNotBlank()) add(tx.note)
        if (detail.tags.isNotEmpty()) add(detail.tags.joinToString(" ") { "#${it.name}" })
    }.joinToString(" · ")
    val direction = when {
        delta.isPositive -> RecordDirection.IN
        delta.isNegative -> RecordDirection.OUT
        else -> RecordDirection.NEUTRAL
    }
    return AccountRecord(detail, local.toLocalDate(), local.toLocalTime(), delta, direction, title, subtitle, balanceAfter)
}

internal fun groupAccountDays(records: List<AccountRecord>): List<AccountDayGroup> =
    records.groupBy { it.date }.toSortedMap(reverseOrder()).map { (date, items) ->
        var inflow = Money.ZERO
        var outflow = Money.ZERO
        for (record in items) {
            if (record.delta.isPositive) inflow += record.delta
            if (record.delta.isNegative) outflow -= record.delta
        }
        val sorted = items.sortedWith(
            compareByDescending<AccountRecord> { it.detail.transaction.occurredAtEpochMs }
                .thenByDescending { it.detail.transaction.id },
        )
        AccountDayGroup(date, inflow, outflow, sorted)
    }

internal data class AccountDailyTotal(val income: Money = Money.ZERO, val expense: Money = Money.ZERO)

internal data class AccountActivityTotals(
    val summary: PeriodSummary,
    val transferIn: Money = Money.ZERO,
    val transferOut: Money = Money.ZERO,
    val daily: Map<LocalDate, AccountDailyTotal> = emptyMap(),
)

internal fun summarizeAccountActivity(
    transactions: List<Transaction>, accountId: Long, currency: String, zone: ZoneId,
): AccountActivityTotals {
    var transferIn = Money.ZERO
    var transferOut = Money.ZERO
    var income = Money.ZERO
    var expense = Money.ZERO
    val daily = mutableMapOf<LocalDate, AccountDailyTotal>()

    for (tx in transactions) {
        if (tx.type == TransactionType.TRANSFER) {
            if (tx.accountId == accountId) transferOut += tx.accountAmount
            if (tx.targetAccountId == accountId) transferIn += tx.targetAmount ?: tx.accountAmount
        }
        if (tx.accountId != accountId) continue

        val day = Instant.ofEpochMilli(tx.occurredAtEpochMs).atZone(zone).toLocalDate()
        val dayTotal = daily[day] ?: AccountDailyTotal()
        when (TransactionClassifier.flowOf(tx.type)) {
            TransactionClassifier.Flow.INCOME -> {
                income += tx.accountAmount
                daily[day] = dayTotal.copy(income = dayTotal.income + tx.accountAmount)
            }
            TransactionClassifier.Flow.EXPENSE, TransactionClassifier.Flow.NONE -> {
                val cost = when {
                    TransactionClassifier.isExpenseOffset(tx.type) -> -tx.accountAmount
                    TransactionClassifier.isExpense(tx.type) -> TransactionClassifier.bookedExpense(tx)
                    tx.feeAmount.isPositive -> tx.feeAmount
                    else -> Money.ZERO
                }
                expense += cost
                daily[day] = dayTotal.copy(expense = dayTotal.expense + cost)
            }
        }
    }
    return AccountActivityTotals(PeriodSummary(currency, income, maxOf(expense, Money.ZERO)), transferIn, transferOut, daily)
}
