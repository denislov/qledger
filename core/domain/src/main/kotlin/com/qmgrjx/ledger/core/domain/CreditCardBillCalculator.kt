package com.qmgrjx.ledger.core.domain

import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.CreditCardBillSummary
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.Transaction
import com.qmgrjx.ledger.core.model.TransactionType
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Pure credit card statement cycle calculator.
 */
object CreditCardBillCalculator {

    fun calculate(
        account: Account,
        transactions: List<Transaction>,
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): CreditCardBillSummary {
        val billDay = (account.billingDay ?: 1).coerceIn(1, 28)
        val repayDay = (account.repaymentDay ?: 20).coerceIn(1, 28)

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

            when {
                tx.accountId == account.id && tx.type in setOf(
                    TransactionType.EXPENSE,
                    TransactionType.REIMBURSE_EXPENSE,
                    TransactionType.INSTALLMENT_BUY,
                    TransactionType.INSTALLMENT_PAY,
                ) -> {
                    val amt = tx.accountAmount + tx.feeAmount
                    if (!txDate.isBefore(cycleStartDate) && !txDate.isAfter(cycleEndDate)) {
                        billedSpend += amt
                    } else if (txDate.isAfter(cycleEndDate)) {
                        unbilledSpend += amt
                    }
                }

                tx.targetAccountId == account.id && tx.type in setOf(
                    TransactionType.REPAYMENT,
                    TransactionType.TRANSFER,
                ) -> {
                    if (!txDate.isBefore(cycleStartDate)) {
                        paymentsAfterCycleStart += (tx.targetAmount ?: tx.accountAmount)
                    }
                }

                tx.accountId == account.id && tx.type in setOf(
                    TransactionType.REFUND,
                    TransactionType.INCOME,
                ) -> {
                    if (!txDate.isBefore(cycleStartDate)) {
                        paymentsAfterCycleStart += tx.accountAmount
                    }
                }
            }
        }

        val totalDebt = if (account.balance.isNegative) account.balance.abs() else Money.ZERO
        val rawBilledDue = (billedSpend - paymentsAfterCycleStart).let { if (it.isNegative) Money.ZERO else it }
        val billedDue = if (rawBilledDue > totalDebt) totalDebt else rawBilledDue
        val availableCredit = (account.creditLimit - totalDebt).let { if (it.isNegative) Money.ZERO else it }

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
        )
    }

    private fun safeDate(year: Int, month: Int, day: Int): LocalDate {
        val ym = YearMonth.of(year, month)
        return ym.atDay(day.coerceAtMost(ym.lengthOfMonth()))
    }
}
