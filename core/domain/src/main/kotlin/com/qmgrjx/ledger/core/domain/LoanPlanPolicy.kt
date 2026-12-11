package com.qmgrjx.ledger.core.domain

import com.qmgrjx.ledger.core.model.LoanContractDraft
import com.qmgrjx.ledger.core.model.LoanContractMethod
import com.qmgrjx.ledger.core.model.LoanPlanChange
import com.qmgrjx.ledger.core.model.LoanPlanOverview
import com.qmgrjx.ledger.core.model.LoanPrepayment
import com.qmgrjx.ledger.core.model.LoanScheduledPayment
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.RepaymentAmounts
import java.time.LocalDate

data class LoanPlanProposal(
    val contract: LoanContractDraft,
    val change: LoanPlanChange,
    val effectiveOn: LocalDate,
    val principal: Money,
    val payments: List<LoanScheduledPayment>,
    val credits: List<RepaymentAmounts>,
)

object LoanPlanPolicy {
    fun revise(overview: LoanPlanOverview, draft: LoanContractDraft): LoanPlanProposal {
        val first = draft.manualPayments.firstOrNull()?.dueOn?.takeIf { draft.method == LoanContractMethod.MANUAL }
            ?: draft.firstDue
        val initial = overview.plan.latestRevision == null
        require(initial || first > overview.today) { "调整后的首期须在今天之后，已到期的账单将保留" }
        require(overview.bookPrincipal.isPositive || !initial && draft.method == LoanContractMethod.MANUAL) {
            "请先确认贷款的账面欠款"
        }
        val due = overview.plan.activePeriods.filter { it.payment.dueOn <= overview.today }
        val principal = overview.bookPrincipal - due.fold(Money.ZERO) { sum, item -> sum + item.remaining.principal }
        require(!principal.isNegative) { "账面欠款小于已到期本金，请先核对已到期账单" }
        val future = overview.plan.activePeriods.filter { it.payment.dueOn > overview.today }
        val cutoff = minOf(first, future.firstOrNull()?.payment?.dueOn ?: first)
        val contract = if (draft.method == LoanContractMethod.MANUAL) draft.manualContract(first, draft.manualPayments)
            else draft.copy(firstDue = first)
        val rows = LoanScheduleCalculator.build(principal, contract)
        return proposal(contract, if (initial) LoanPlanChange.INITIAL else LoanPlanChange.REVISION, cutoff, principal, rows,
            future.map { it.paid }.sumAmounts())
    }

    fun prepay(overview: LoanPlanOverview, principalPaid: Money, request: LoanPrepayment): LoanPlanProposal {
        val latest = checkNotNull(overview.plan.latestRevision) { "请先建立贷款计划" }
        require(overview.snapshot == request.expected && principalPaid == request.principalInLoanCurrency) {
            "贷款余额或计划已变化，请重新预览"
        }
        require(overview.bookPrincipal == overview.scheduledPrincipal) { "请先核对贷款余额并调整后续计划" }
        val future = overview.plan.activePeriods.filter { it.payment.dueOn > overview.today }
        val first = checkNotNull(future.firstOrNull()) { "这笔贷款没有可调整的未来期数" }
        val futurePrincipal = future.fold(Money.ZERO) { sum, row -> sum + row.remaining.principal }
        require(principalPaid.isPositive && principalPaid <= futurePrincipal) { "提前偿还本金不能超过未来各期的剩余本金" }
        val principal = futurePrincipal - principalPaid
        val cutoff = first.payment.dueOn
        val contract = when (request.change) {
            LoanPlanChange.MANUAL_PREPAYMENT -> {
                require(request.manualPayments.all { it.dueOn > overview.today }) { "调整后的期数须在今天之后" }
                latest.contract.manualContract(request.manualPayments.firstOrNull()?.dueOn ?: cutoff, request.manualPayments)
            }
            LoanPlanChange.SHORTEN_TERM, LoanPlanChange.LOWER_PAYMENT -> {
                require(latest.contract.method != LoanContractMethod.MANUAL) { "手动合同请录入调整后的各期金额" }
                latest.contract.copy(firstDue = cutoff, periodCount = future.size)
            }
            else -> throw IllegalArgumentException("请选择提前还款后的调整方式")
        }
        val oldAmounts = first.payment.amounts.takeIf { request.change == LoanPlanChange.SHORTEN_TERM }
        val rows = LoanScheduleCalculator.build(principal, contract, oldAmounts)
        return proposal(contract, request.change, minOf(cutoff, contract.firstDue), principal, rows, future.map { it.paid }.sumAmounts())
    }

    private fun proposal(
        contract: LoanContractDraft, change: LoanPlanChange, effectiveOn: LocalDate, principal: Money,
        rows: List<LoanScheduledPayment>, priorPaid: RepaymentAmounts,
    ): LoanPlanProposal {
        // Manual amounts entered from the new contract are the currently payable amounts.
        var interestCredit = if (contract.method == LoanContractMethod.MANUAL) Money.ZERO else priorPaid.interest
        var feeCredit = if (contract.method == LoanContractMethod.MANUAL) Money.ZERO else priorPaid.fee
        val credits = rows.map { row ->
            val applied = RepaymentAmounts(interest = minOf(row.amounts.interest, interestCredit), fee = minOf(row.amounts.fee, feeCredit))
            interestCredit -= applied.interest
            feeCredit -= applied.fee
            applied
        }
        return LoanPlanProposal(contract, change, effectiveOn, principal, rows, credits)
    }

    private fun LoanContractDraft.manualContract(firstDue: LocalDate, rows: List<LoanScheduledPayment>) = copy(
        method = LoanContractMethod.MANUAL, firstDue = firstDue, paymentDay = firstDue.dayOfMonth, periodCount = rows.size,
        annualRatePercent = "", recurringFee = Money.ZERO, manualPayments = rows,
    )
}

internal fun Iterable<RepaymentAmounts>.sumAmounts() = fold(RepaymentAmounts()) { total, item -> total + item }
