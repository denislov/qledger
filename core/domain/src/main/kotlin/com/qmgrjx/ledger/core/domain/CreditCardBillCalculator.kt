package com.qmgrjx.ledger.core.domain

import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.BillCycleStatus
import com.qmgrjx.ledger.core.model.CreditCardBillSummary
import com.qmgrjx.ledger.core.model.CreditStatementPeriod
import com.qmgrjx.ledger.core.model.CreditStatementRule
import com.qmgrjx.ledger.core.model.LoanCosts
import com.qmgrjx.ledger.core.model.LoanRepaymentTotals
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.Transaction
import com.qmgrjx.ledger.core.model.TransactionType
import com.qmgrjx.ledger.core.model.editingFields
import com.qmgrjx.ledger.core.model.hasRevolvingLimit
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

data class CreditStatementHistory(
    val summary: CreditCardBillSummary,
    val periods: Map<LocalDate, CreditStatementPeriod>,
    val schedule: CreditStatementSchedule,
)

object CreditCardBillCalculator {
    fun calculate(
        account: Account,
        transactions: List<Transaction>,
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): CreditCardBillSummary = history(account, transactions, emptyList(), today, zoneId).summary

    fun history(
        account: Account,
        transactions: List<Transaction>,
        rules: List<CreditStatementRule>,
        today: LocalDate,
        zoneId: ZoneId,
    ): CreditStatementHistory {
        val schedule = CreditStatementSchedule(account, rules)
        val current = schedule.windowFor(today)
        val latestClosed = if (current.end <= today) current else schedule.windowFor(current.start.minusDays(1))
        val windows = mutableMapOf(latestClosed.end to latestClosed)
        val chargesByPeriod = mutableMapOf<LocalDate, MutableList<Charge>>()
        val chargesById = mutableMapOf<Long, Charge>()
        val unpaid = ArrayDeque<Charge>()
        val rows = transactions.filter { it.accountId == account.id || it.targetAccountId == account.id }
            .sortedWith(compareBy<Transaction> { it.occurredAtEpochMs }.thenBy { it.id })
        val futureStart = today.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
        var opening = account.balance
        var balanceOnDate = account.balance
        for (tx in rows) {
            val delta = BalanceDeltaCalculator.computeDeltas(tx).firstOrNull { it.accountId == account.id }?.delta ?: Money.ZERO
            opening -= delta
            if (tx.occurredAtEpochMs >= futureStart) balanceOnDate -= delta
        }
        var credit = maxOf(opening, Money.ZERO)
        var openingDebt = if (opening.isNegative) opening.abs() else Money.ZERO

        fun allocateCredit() {
            val paymentTowardOpening = minOf(credit, openingDebt)
            credit -= paymentTowardOpening
            openingDebt -= paymentTowardOpening
            while (credit.isPositive && unpaid.isNotEmpty()) {
                val first = unpaid.first()
                val payment = minOf(credit, first.remaining)
                first.paid += payment
                credit -= payment
                if (first.remaining.isZero) unpaid.removeFirst()
            }
        }

        for (tx in rows) {
            val date = Instant.ofEpochMilli(tx.occurredAtEpochMs).atZone(zoneId).toLocalDate()
            val window = schedule.windowFor(date)
            windows[window.end] = window
            if (date > today) continue
            if (tx.accountId == account.id && TransactionClassifier.countsInCardSpend(tx.type)) {
                val amount = tx.accountAmount + tx.feeAmount
                if (!amount.isPositive) continue
                val charge = Charge(amount, tx.accountAmount)
                chargesByPeriod.getOrPut(window.end) { mutableListOf() }.add(charge)
                if (tx.id > 0L) chargesById[tx.id] = charge
                unpaid.addLast(charge)
            } else {
                val received = creditToAccount(tx, account.id)
                if (!received.isPositive) continue
                val original = tx.linkedTransactionId?.takeIf { tx.type == TransactionType.REFUND }?.let(chargesById::get)
                credit += original?.refund(received) ?: received
            }
            allocateCredit()
        }

        val debt = if (balanceOnDate.isNegative) balanceOnDate.abs() else Money.ZERO
        val tracked = unpaid.fold(Money.ZERO) { total, charge -> total + charge.remaining }
        // Some historical movements only have a balance effect. Reconcile without inventing a transaction date.
        if (tracked > debt) {
            credit += tracked - debt + openingDebt
            allocateCredit()
        }
        val periods = windows.mapValues { (end, window) ->
            val items = chargesByPeriod[end].orEmpty()
            val purchases = items.fold(Money.ZERO) { sum, item -> sum + item.gross }
            val refunded = items.fold(Money.ZERO) { sum, item -> sum + item.refunded }
            val paid = items.fold(Money.ZERO) { sum, item -> sum + item.paid }
            val remaining = purchases - refunded - paid
            val status = when {
                end > today -> BillCycleStatus.UNBILLED
                remaining.isZero -> BillCycleStatus.PAID
                window.dueOn < today -> BillCycleStatus.OVERDUE
                paid.isPositive -> BillCycleStatus.PARTIAL
                else -> BillCycleStatus.PENDING
            }
            CreditStatementPeriod(window.start, end, window.dueOn, purchases, refunded, paid, remaining, status)
        }
        val outstandingClosed = periods.values.filter { it.end <= today && it.remaining.isPositive }
        val billed = outstandingClosed.fold(Money.ZERO) { sum, period -> sum + period.remaining }
        val unbilled = periods.values.filter { it.end > today }.fold(Money.ZERO) { sum, period -> sum + period.remaining }
        val nextDue = outstandingClosed.minOfOrNull { it.dueOn } ?: latestClosed.dueOn
        val summary = CreditCardBillSummary(
            account, latestClosed.start, latestClosed.end, nextDue, ChronoUnit.DAYS.between(today, nextDue),
            billed, unbilled, debt,
            if (account.type.hasRevolvingLimit && account.creditLimit > debt) account.creditLimit - debt else Money.ZERO,
            periods.getValue(latestClosed.end).purchases,
            debt - billed - unbilled,
            if (balanceOnDate.isPositive) balanceOnDate else Money.ZERO,
            if (account.type.editingFields.loan) loanRepayments(account.id, transactions, futureStart) else null,
        )
        return CreditStatementHistory(summary, periods, schedule)
    }

    private fun loanRepayments(accountId: Long, transactions: List<Transaction>, beforeMs: Long): LoanRepaymentTotals {
        val principalById = transactions.filter {
            it.type == TransactionType.REPAYMENT && it.targetAccountId == accountId && it.occurredAtEpochMs < beforeMs
        }.associateBy { it.id }
        val principal = principalById.values.fold(Money.ZERO) { sum, tx -> sum + (tx.targetAmount ?: tx.accountAmount) }
        val costs = mutableMapOf<String, LoanCosts>()
        for (tx in transactions) {
            val hash = tx.dedupHash ?: continue
            if (!hash.startsWith("credit-repayment:") || tx.occurredAtEpochMs >= beforeMs) continue
            val currency = tx.originalCurrency
            val current = costs[currency] ?: LoanCosts()
            when {
                tx.id in principalById && tx.feeAmount.isPositive -> costs[currency] = current.copy(fee = current.fee + tx.feeAmount)
                hash.endsWith(":interest") && tx.linkedTransactionId in principalById ->
                    costs[currency] = current.copy(interest = current.interest + tx.accountAmount)
            }
        }
        return LoanRepaymentTotals(principal, costs)
    }

    private fun creditToAccount(tx: Transaction, accountId: Long): Money = when {
        tx.targetAccountId == accountId && (tx.type == TransactionType.REPAYMENT || tx.type == TransactionType.TRANSFER) ->
            tx.targetAmount ?: tx.accountAmount
        tx.targetAccountId == accountId && tx.type == TransactionType.INSTALLMENT_PAY && tx.linkedTransactionId != null ->
            tx.targetAmount ?: tx.accountAmount
        tx.accountId == accountId && tx.type == TransactionType.REFUND -> tx.accountAmount - tx.feeAmount
        tx.accountId == accountId && tx.type == TransactionType.INCOME -> tx.accountAmount - tx.feeAmount
        else -> Money.ZERO
    }

    private class Charge(val gross: Money, private val refundable: Money) {
        var refunded = Money.ZERO
            private set
        var paid = Money.ZERO
        val remaining: Money get() = gross - refunded - paid

        /** If this purchase was already paid, use the released payment for the next unpaid purchase. */
        fun refund(amount: Money): Money {
            val applied = minOf(amount, refundable - refunded)
            refunded += applied
            val released = if (remaining.isNegative) remaining.abs() else Money.ZERO
            paid -= released
            return amount - applied + released
        }
    }
}
