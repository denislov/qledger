package com.qmgrjx.ledger.core.domain

import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.CreditCardBillSummary
import com.qmgrjx.ledger.core.model.DEFAULT_BILLING_DAY
import com.qmgrjx.ledger.core.model.DEFAULT_REPAYMENT_DAY
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.hasRevolvingLimit
import com.qmgrjx.ledger.core.model.Transaction
import com.qmgrjx.ledger.core.model.TransactionType
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Pure credit card statement cycle calculator.
 *
 * "What counts as card spend / card credit" is delegated to [TransactionClassifier] so the
 * statement, the analytics page and the budgets can never disagree about whether a record
 * drew down the limit.
 */
object CreditCardBillCalculator {

    fun calculate(
        account: Account,
        transactions: List<Transaction>,
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): CreditCardBillSummary {
        val billDay = (account.billingDay ?: DEFAULT_BILLING_DAY).coerceIn(1, 28)
        val repayDay = (account.repaymentDay ?: DEFAULT_REPAYMENT_DAY).coerceIn(1, 28)

        // Last closed statement date <= today
        val thisMonthBill = safeDate(today.year, today.monthValue, billDay)
        val cycleEndDate = if (!today.isBefore(thisMonthBill)) {
            thisMonthBill
        } else {
            val prevMonth = YearMonth.from(today).minusMonths(1)
            safeDate(prevMonth.year, prevMonth.monthValue, billDay)
        }
        val prevCycleMonth = YearMonth.from(cycleEndDate).minusMonths(1)
        val cycleStartDate = safeDate(prevCycleMonth.year, prevCycleMonth.monthValue, billDay).plusDays(1)

        // Repayment due date corresponding to cycleEndDate
        val nextRepaymentDate = if (repayDay > billDay) {
            safeDate(cycleEndDate.year, cycleEndDate.monthValue, repayDay)
        } else {
            val nextMonth = YearMonth.from(cycleEndDate).plusMonths(1)
            safeDate(nextMonth.year, nextMonth.monthValue, repayDay)
        }
        val daysUntilDue = ChronoUnit.DAYS.between(today, nextRepaymentDate)

        var billedSpend = Money.ZERO
        var unbilledSpend = Money.ZERO
        var paymentsAfterCycleStart = Money.ZERO

        for (tx in transactions) {
            val involvesAccount = tx.accountId == account.id || tx.targetAccountId == account.id
            if (!involvesAccount) continue
            val txDate = Instant.ofEpochMilli(tx.occurredAtEpochMs).atZone(zoneId).toLocalDate()

            // Purchases made on THIS card.
            if (tx.accountId == account.id && TransactionClassifier.countsInCardSpend(tx.type)) {
                val amt = tx.accountAmount + tx.feeAmount
                if (!txDate.isBefore(cycleStartDate) && !txDate.isAfter(cycleEndDate)) {
                    billedSpend += amt
                } else if (txDate.isAfter(cycleEndDate)) {
                    unbilledSpend += amt
                }
            }

            // Money arriving back on the card that pays the statement down.
            // Split by direction: an inbound transfer/repayment credits the target side,
            // while a refund or incoming record sits directly on the card account.
            val isCardCredit = TransactionClassifier.countsInCardCredit(tx.type) &&
                (tx.targetAccountId == account.id ||
                    (tx.accountId == account.id && tx.type != TransactionType.TRANSFER))
            if (isCardCredit && !txDate.isBefore(cycleStartDate)) {
                paymentsAfterCycleStart += if (tx.targetAccountId == account.id) {
                    tx.targetAmount ?: tx.accountAmount
                } else {
                    tx.accountAmount
                }
            }
        }

        val totalDebt = if (account.balance.isNegative) account.balance.abs() else Money.ZERO
        val rawBilledDue = (billedSpend - paymentsAfterCycleStart).let { if (it.isNegative) Money.ZERO else it }
        val billedDue = if (rawBilledDue > totalDebt) totalDebt else rawBilledDue
        val availableCredit = if (account.type.hasRevolvingLimit && account.creditLimit > totalDebt) {
            account.creditLimit - totalDebt
        } else {
            Money.ZERO
        }

        return CreditCardBillSummary(
            account = account,
            cycleStartDate = cycleStartDate,
            cycleEndDate = cycleEndDate,
            nextRepaymentDate = nextRepaymentDate,
            daysUntilDue = daysUntilDue,
            billedDueAmount = billedDue,
            unbilledAmount = unbilledSpend,
            totalDebt = totalDebt,
            availableCredit = availableCredit,
            billedSpend = billedSpend,
        )
    }

    private fun safeDate(year: Int, month: Int, day: Int): LocalDate {
        val ym = YearMonth.of(year, month)
        return ym.atDay(day.coerceAtMost(ym.lengthOfMonth()))
    }
}
