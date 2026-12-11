package com.qmgrjx.ledger.core.domain

import com.qmgrjx.ledger.core.model.LoanContractDraft
import com.qmgrjx.ledger.core.model.LoanContractMethod
import com.qmgrjx.ledger.core.model.LoanScheduledPayment
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.RepaymentAmounts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class LoanScheduleCalculatorTest {
    private val firstDue = LocalDate.of(2026, 1, 31)
    private val principal = Money(1_200_001)

    @Test
    fun equalPrincipalUsesOpeningPrincipalForInterestAndSettlesTheLastUnit() {
        val plan = LoanScheduleCalculator.build(principal, contract(LoanContractMethod.EQUAL_PRINCIPAL))
        assertEquals(listOf(Money(400_000), Money(400_000), Money(400_001)), plan.map { it.amounts.principal })
        assertEquals(listOf(Money(12_000), Money(8_000), Money(4_000)), plan.map { it.amounts.interest })
        assertEquals(listOf(firstDue, LocalDate.of(2026, 2, 28), LocalDate.of(2026, 3, 31)), plan.map { it.dueOn })
    }

    @Test
    fun equalPaymentKeepsRegularPaymentFlatAndReconcilesTheTail() {
        val rows = LoanScheduleCalculator.build(principal, contract(LoanContractMethod.EQUAL_PAYMENT))
        assertEquals(Money(408_027), rows.first().amounts.total)
        assertEquals(rows[0].amounts.total, rows[1].amounts.total)
        assertEquals(principal.scaled, rows.sumOf { it.amounts.principal.scaled })
    }

    @Test
    fun zeroRateAndAOneUnitLoanCanStillFinishExactly() {
        val zeroRate = contract(LoanContractMethod.EQUAL_PAYMENT).copy(annualRatePercent = "0")
        val rows = LoanScheduleCalculator.build(Money(1), zeroRate)
        assertEquals(1L, rows.sumOf { it.amounts.principal.scaled })
        assertTrue(rows.all { it.amounts.interest.isZero })
    }

    @Test
    fun manualDatesMustIncreaseAndTheirPrincipalMustMatchTheBalance() {
        val payment = LoanScheduledPayment(firstDue, RepaymentAmounts(principal))
        val manual = contract(LoanContractMethod.MANUAL).copy(manualPayments = listOf(payment))
        assertEquals(listOf(payment), LoanScheduleCalculator.build(principal, manual))
        assertTrue(runCatching { LoanScheduleCalculator.build(principal, manual.copy(manualPayments = listOf(payment, payment))) }.isFailure)
        assertTrue(runCatching { LoanScheduleCalculator.build(principal + Money(1), manual) }.isFailure)
    }

    @Test
    fun shorteningKeepsRegularPrincipalAndReducingPaymentKeepsTheMaturityDate() {
        val contract = contract(LoanContractMethod.EQUAL_PRINCIPAL).copy(periodCount = 12)
        val original = LoanScheduleCalculator.build(Money.fromMajor(1200L), contract)
        val lowered = LoanScheduleCalculator.build(Money.fromMajor(700L), contract)
        val shortened = LoanScheduleCalculator.build(Money.fromMajor(700L), contract, original.first().amounts)
        assertEquals(original.last().dueOn, lowered.last().dueOn)
        assertEquals(7, shortened.size)
        assertEquals(original.first().amounts.principal, shortened.first().amounts.principal)
    }

    private fun contract(method: LoanContractMethod) = LoanContractDraft(method, firstDue, 31, 3, "12")
}
