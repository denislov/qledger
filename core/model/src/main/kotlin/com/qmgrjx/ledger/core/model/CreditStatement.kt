package com.qmgrjx.ledger.core.model

import java.time.LocalDate

data class CreditStatementRule(val startsOn: LocalDate, val billingDay: Int, val repaymentDay: Int) {
    init {
        require(billingDay in 1..31 && repaymentDay in 1..31)
    }
}

enum class BillCycleStatus(val label: String) {
    UNBILLED("未出账"), PENDING("待还"), PARTIAL("部分已还"), PAID("已结清"), OVERDUE("逾期"),
}

data class CreditStatementPeriod(
    val start: LocalDate,
    val end: LocalDate,
    val dueOn: LocalDate,
    val purchases: Money,
    val refunded: Money,
    val paid: Money,
    val remaining: Money,
    val status: BillCycleStatus,
)

data class RepaymentAmounts(val principal: Money = Money.ZERO, val interest: Money = Money.ZERO, val fee: Money = Money.ZERO) {
    val total: Money get() = principal + interest + fee

    operator fun plus(other: RepaymentAmounts) = RepaymentAmounts(principal + other.principal, interest + other.interest, fee + other.fee)

    operator fun minus(other: RepaymentAmounts) = RepaymentAmounts(principal - other.principal, interest - other.interest, fee - other.fee)
}

data class LoanRepaymentTotals(val principal: Money, val costsByCurrency: Map<String, LoanCosts>)

data class LoanCosts(val interest: Money = Money.ZERO, val fee: Money = Money.ZERO)
