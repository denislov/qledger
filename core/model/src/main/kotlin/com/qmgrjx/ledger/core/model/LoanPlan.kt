package com.qmgrjx.ledger.core.model

import java.time.LocalDate

enum class LoanContractMethod(val label: String) {
    EQUAL_PRINCIPAL("等额本金"), EQUAL_PAYMENT("等额本息"), MANUAL("按合同录入"),
}

enum class LoanPlanChange(val label: String) {
    INITIAL("初始计划"), REVISION("合同调整"), SHORTEN_TERM("提前还款 · 缩短期数"),
    LOWER_PAYMENT("提前还款 · 降低月供"), MANUAL_PREPAYMENT("提前还款 · 按合同调整"),
}

data class LoanScheduledPayment(val dueOn: LocalDate, val amounts: RepaymentAmounts)

data class LoanContractDraft(
    val method: LoanContractMethod,
    val firstDue: LocalDate,
    val paymentDay: Int,
    val periodCount: Int,
    val annualRatePercent: String,
    val recurringFee: Money = Money.ZERO,
    val manualPayments: List<LoanScheduledPayment> = emptyList(),
)

data class LoanPlanRevision(
    val id: Long,
    val effectiveOn: LocalDate,
    val change: LoanPlanChange,
    val contract: LoanContractDraft,
    val openingPrincipal: Money,
)

data class LoanPlanPeriod(
    val revisionId: Long,
    val number: Int,
    val payment: LoanScheduledPayment,
    val paid: RepaymentAmounts,
    val superseded: Boolean,
) {
    val remaining: RepaymentAmounts get() = payment.amounts - paid
}

data class LoanPlanPayment(
    val transactionId: Long,
    val revisionId: Long,
    val periodNumber: Int,
    val amounts: RepaymentAmounts,
    val postedOn: LocalDate,
)

data class LoanPlan(
    val revisions: List<LoanPlanRevision> = emptyList(),
    val periods: List<LoanPlanPeriod> = emptyList(),
    val payments: List<LoanPlanPayment> = emptyList(),
) {
    val latestRevision: LoanPlanRevision? get() = revisions.lastOrNull()
    val activePeriods: List<LoanPlanPeriod> get() = periods.filterNot { it.superseded }
}

data class LoanPrepayment(
    val change: LoanPlanChange,
    val expected: LoanPlanSnapshot,
    val principalInLoanCurrency: Money,
    val manualPayments: List<LoanScheduledPayment> = emptyList(),
)

data class LoanPlanSnapshot(val revisionId: Long?, val balance: Money, val lastPaymentId: Long?, val date: LocalDate)

data class LoanPlanOverview(val account: Account, val plan: LoanPlan, val today: LocalDate) {
    val bookPrincipal: Money get() = if (account.balance.isNegative) account.balance.abs() else Money.ZERO

    val scheduledPrincipal: Money get() = plan.activePeriods.fold(Money.ZERO) { total, period -> total + period.remaining.principal }

    val snapshot: LoanPlanSnapshot get() = LoanPlanSnapshot(plan.latestRevision?.id, account.balance, plan.payments.maxOfOrNull { it.transactionId }, today)
}
