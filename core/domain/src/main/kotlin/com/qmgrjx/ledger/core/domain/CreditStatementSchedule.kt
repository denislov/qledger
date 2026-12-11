package com.qmgrjx.ledger.core.domain

import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.CreditStatementRule
import com.qmgrjx.ledger.core.model.DEFAULT_BILLING_DAY
import com.qmgrjx.ledger.core.model.DEFAULT_REPAYMENT_DAY
import java.time.LocalDate
import java.time.YearMonth

class CreditStatementSchedule(account: Account, history: List<CreditStatementRule> = emptyList()) {
    data class Window(val start: LocalDate, val end: LocalDate, val dueOn: LocalDate)

    private val rules = history.ifEmpty { listOf(account.statementRule(LocalDate.MIN)) }.sortedBy { it.startsOn }

    fun windowFor(date: LocalDate): Window {
        val index = rules.indexOfLast { it.startsOn <= date }.coerceAtLeast(0)
        val rule = rules[index]
        val month = YearMonth.from(date)
        val billThisMonth = month.onDay(rule.billingDay)
        val closingMonth = if (date <= billThisMonth) month else month.plusMonths(1)
        val regularEnd = closingMonth.onDay(rule.billingDay)
        val regularStart = closingMonth.minusMonths(1).onDay(rule.billingDay).plusDays(1)
        val start = if (index == 0) regularStart else maxOf(regularStart, rule.startsOn)
        val end = rules.getOrNull(index + 1)?.startsOn?.minusDays(1)?.let { minOf(it, regularEnd) } ?: regularEnd
        val endMonth = YearMonth.from(end)
        val due = endMonth.onDay(rule.repaymentDay).takeIf { it > end }
            ?: endMonth.plusMonths(1).onDay(rule.repaymentDay)
        return Window(start, end, due)
    }

    private fun YearMonth.onDay(day: Int): LocalDate = atDay(day.coerceAtMost(lengthOfMonth()))
}

internal fun Account.statementRule(startsOn: LocalDate) = CreditStatementRule(
    startsOn, (billingDay ?: DEFAULT_BILLING_DAY).coerceIn(1, 31), (repaymentDay ?: DEFAULT_REPAYMENT_DAY).coerceIn(1, 31),
)
