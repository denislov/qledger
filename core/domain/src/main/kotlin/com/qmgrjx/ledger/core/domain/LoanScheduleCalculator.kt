package com.qmgrjx.ledger.core.domain

import com.qmgrjx.ledger.core.model.LoanContractDraft
import com.qmgrjx.ledger.core.model.LoanContractMethod
import com.qmgrjx.ledger.core.model.LoanScheduledPayment
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.RepaymentAmounts
import java.math.BigDecimal
import java.math.MathContext
import java.time.YearMonth

object LoanScheduleCalculator {
    const val MAX_PERIODS = 600
    private val math = MathContext.DECIMAL128

    /** [regularAmounts] keeps the regular payment of the previous contract when shortening the term. */
    fun build(principal: Money, draft: LoanContractDraft, regularAmounts: RepaymentAmounts? = null): List<LoanScheduledPayment> {
        require(!principal.isNegative) { "计划本金不能小于零" }
        if (draft.method == LoanContractMethod.MANUAL) return validateManual(principal, draft.manualPayments)

        require(draft.periodCount in 1..MAX_PERIODS && draft.paymentDay in 1..31 && !draft.recurringFee.isNegative) {
            "请检查期数、还款日和每期费用"
        }
        val annual = draft.annualRatePercent.trim().takeIf { it.matches(Regex("[0-9]{1,6}(\\.[0-9]{1,8})?")) }
            ?.toBigDecimalOrNull() ?: throw IllegalArgumentException("请输入有效的年利率百分比")
        val monthlyRate = annual.movePointLeft(2).divide(BigDecimal.valueOf(12), math)
        if (principal.isZero) return emptyList()

        val amortizedPayment = draft.method == LoanContractMethod.EQUAL_PAYMENT && monthlyRate.signum() != 0
        val fixedPrincipal = regularAmounts?.principal ?: Money(principal.scaled / draft.periodCount)
        val fixedPayment = if (!amortizedPayment) Money.ZERO else regularAmounts?.let { it.principal + it.interest }
            ?: annuity(principal, monthlyRate, draft.periodCount)
        val startMonth = YearMonth.from(draft.firstDue)
        val rows = mutableListOf<LoanScheduledPayment>()
        var remaining = principal
        for (index in 0 until draft.periodCount) {
            val interest = Money.fromBigDecimal(remaining.toBigDecimal().multiply(monthlyRate, math))
            val regularPrincipal = if (amortizedPayment) maxOf(Money.ZERO, fixedPayment - interest) else fixedPrincipal
            val tail = index == draft.periodCount - 1 && regularAmounts == null
            val paid = if (tail) remaining else minOf(remaining, regularPrincipal)
            val month = startMonth.plusMonths(index.toLong())
            val due = if (index == 0) draft.firstDue else month.atDay(minOf(draft.paymentDay, month.lengthOfMonth()))
            rows += LoanScheduledPayment(due, RepaymentAmounts(paid, interest, draft.recurringFee))
            remaining -= paid
            if (regularAmounts != null && remaining.isZero) break
        }
        require(remaining.isZero) { "按原月供无法在剩余期数内还清，请核对合同" }
        return rows
    }

    private fun validateManual(principal: Money, rows: List<LoanScheduledPayment>): List<LoanScheduledPayment> {
        require(rows.size <= MAX_PERIODS && rows.zipWithNext().all { (a, b) -> a.dueOn < b.dueOn }) {
            "请按日期顺序录入每期账单，每个日期只出现一次"
        }
        val total = rows.fold(Money.ZERO) { sum, row ->
            val amount = row.amounts
            require(!amount.principal.isNegative && !amount.interest.isNegative && !amount.fee.isNegative && amount.total.isPositive) {
                "每期金额必须大于零，各分项不能为负数"
            }
            sum + amount.principal
        }
        require(total == principal) { "计划各期本金之和须等于剩余本金" }
        return rows
    }

    private fun annuity(principal: Money, monthlyRate: BigDecimal, periods: Int): Money {
        val growth = BigDecimal.ONE.add(monthlyRate, math).pow(periods, math)
        val discount = BigDecimal.ONE.subtract(BigDecimal.ONE.divide(growth, math), math)
        return Money.fromBigDecimal(principal.toBigDecimal().multiply(monthlyRate, math).divide(discount, math))
    }
}
