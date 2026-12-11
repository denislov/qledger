package com.qmgrjx.ledger.core.domain

import androidx.room.withTransaction
import com.qmgrjx.ledger.core.database.QLedgerDatabase
import com.qmgrjx.ledger.core.database.entity.LoanPlanAllocationEntity
import com.qmgrjx.ledger.core.database.entity.LoanPlanPeriodEntity
import com.qmgrjx.ledger.core.database.entity.LoanPlanRevisionEntity
import com.qmgrjx.ledger.core.database.mapper.toDomain
import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.LoanContractDraft
import com.qmgrjx.ledger.core.model.LoanContractMethod
import com.qmgrjx.ledger.core.model.LoanPlan
import com.qmgrjx.ledger.core.model.LoanPlanChange
import com.qmgrjx.ledger.core.model.LoanPlanOverview
import com.qmgrjx.ledger.core.model.LoanPlanPayment
import com.qmgrjx.ledger.core.model.LoanPlanPeriod
import com.qmgrjx.ledger.core.model.LoanPlanRevision
import com.qmgrjx.ledger.core.model.LoanPlanSnapshot
import com.qmgrjx.ledger.core.model.LoanPrepayment
import com.qmgrjx.ledger.core.model.LoanScheduledPayment
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.RepaymentAmounts
import com.qmgrjx.ledger.core.model.editingFields
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import javax.inject.Inject

class LoanPlanEngine @Inject constructor(private val db: QLedgerDatabase) {
    private val dao get() = db.loanPlanDao()

    fun observe(accountId: Long): Flow<LoanPlanOverview?> = db.invalidationTracker.createFlow(
        "accounts", "loan_plan_revisions", "loan_plan_periods", "loan_plan_allocations",
    ).map {
        db.withTransaction {
            db.accountDao().getById(accountId)?.toDomain()?.takeIf { it.type.editingFields.loan }?.let {
                LoanPlanOverview(it, readPlan(accountId), LocalDate.now())
            }
        }
    }

    suspend fun saveContract(
        accountId: Long, expected: LoanPlanSnapshot, draft: LoanContractDraft,
        today: LocalDate = LocalDate.now(),
    ): Long = db.withTransaction {
        val account = checkNotNull(db.accountDao().getById(accountId)?.toDomain()) { "贷款账户不存在" }
        require(account.type.editingFields.loan && !account.isArchived) { "请使用未归档的贷款账户" }
        val overview = LoanPlanOverview(account, readPlan(account.id), today)
        require(overview.snapshot == expected) {
            "贷款余额或计划已变化，请重新预览"
        }
        store(accountId, LoanPlanPolicy.revise(overview, draft))
    }

    internal suspend fun recordPayment(
        accountBeforePayment: Account, transactionId: Long, amounts: RepaymentAmounts,
        today: LocalDate, prepayment: LoanPrepayment?,
    ) {
        val plan = readPlan(accountBeforePayment.id)
        val current = plan.latestRevision
        if (prepayment != null) {
            val revised = LoanPlanPolicy.prepay(LoanPlanOverview(accountBeforePayment, plan, today), amounts.principal, prepayment)
            checkNotNull(current)
            dao.insertAllocations(listOf(allocation(transactionId, current.id, 0, today, amounts)))
            store(accountBeforePayment.id, revised)
            return
        }
        if (current == null) return

        var rest = amounts
        val allocations = mutableListOf<LoanPlanAllocationEntity>()
        for (period in plan.activePeriods) {
            val due = period.remaining
            val applied = RepaymentAmounts(minOf(rest.principal, due.principal), minOf(rest.interest, due.interest), minOf(rest.fee, due.fee))
            if (applied.total.isPositive) allocations += allocation(transactionId, period.revisionId, period.number, today, applied)
            rest -= applied
            if (rest.total.isZero) break
        }
        if (rest.total.isPositive) allocations += allocation(transactionId, current.id, 0, today, rest)
        dao.insertAllocations(allocations)
    }

    private suspend fun store(accountId: Long, proposal: LoanPlanProposal): Long {
        val contract = proposal.contract
        val id = dao.insertRevision(LoanPlanRevisionEntity(
            accountId = accountId, effectiveEpochDay = proposal.effectiveOn.toEpochDay(), change = proposal.change.name,
            method = contract.method.name, openingPrincipalScaled = proposal.principal.scaled,
            firstDueEpochDay = contract.firstDue.toEpochDay(), paymentDay = contract.paymentDay,
            periodCount = proposal.payments.size, annualRatePercent = contract.annualRatePercent.trim(), recurringFeeScaled = contract.recurringFee.scaled,
        ))
        dao.insertPeriods(proposal.payments.mapIndexed { index, payment ->
            val credit = proposal.credits[index]
            LoanPlanPeriodEntity(id, index + 1, payment.dueOn.toEpochDay(), payment.amounts.principal.scaled,
                payment.amounts.interest.scaled, payment.amounts.fee.scaled, credit.interest.scaled, credit.fee.scaled)
        })
        return id
    }

    private suspend fun readPlan(accountId: Long): LoanPlan {
        val revisions = dao.revisions(accountId)
        if (revisions.isEmpty()) return LoanPlan()
        val periods = dao.periods(accountId)
        val periodRows = periods.groupBy { it.revisionId }
        val payments = dao.allocations(accountId).map {
            LoanPlanPayment(it.transactionId, it.revisionId, it.periodNumber,
                amounts(it.principalScaled, it.interestScaled, it.feeScaled), LocalDate.ofEpochDay(it.postedEpochDay))
        }
        val paid = payments.groupBy { it.revisionId to it.periodNumber }.mapValues { (_, rows) -> rows.map { it.amounts }.sumAmounts() }
        // A later revision can restart earlier than a previously scheduled revision. Use the earliest later cutoff.
        var cutoff = Long.MAX_VALUE
        val replacementDays = revisions.asReversed().associate { revision ->
            (revision.id to cutoff).also { cutoff = minOf(cutoff, revision.effectiveEpochDay) }
        }
        val history = revisions.map { row ->
            val method = LoanContractMethod.valueOf(row.method)
            LoanPlanRevision(row.id, LocalDate.ofEpochDay(row.effectiveEpochDay), LoanPlanChange.valueOf(row.change),
                LoanContractDraft(method, LocalDate.ofEpochDay(row.firstDueEpochDay), row.paymentDay, row.periodCount,
                    row.annualRatePercent, Money(row.recurringFeeScaled),
                    if (method == LoanContractMethod.MANUAL) periodRows[row.id].orEmpty().map { it.scheduled() } else emptyList()),
                Money(row.openingPrincipalScaled))
        }
        val obligations = periods.map { row ->
            val credited = amounts(0, row.interestCreditScaled, row.feeCreditScaled)
            LoanPlanPeriod(row.revisionId, row.number, row.scheduled(), credited + (paid[row.revisionId to row.number] ?: RepaymentAmounts()),
                row.dueEpochDay >= replacementDays.getValue(row.revisionId))
        }.sortedWith(compareBy<LoanPlanPeriod> { it.payment.dueOn }.thenBy { it.revisionId })
        return LoanPlan(history, obligations, payments)
    }

    private fun LoanPlanPeriodEntity.scheduled() = LoanScheduledPayment(LocalDate.ofEpochDay(dueEpochDay),
        amounts(principalScaled, interestScaled, feeScaled))

    private fun amounts(principal: Long, interest: Long, fee: Long) = RepaymentAmounts(Money(principal), Money(interest), Money(fee))

    private fun allocation(transactionId: Long, revisionId: Long, period: Int, date: LocalDate, amounts: RepaymentAmounts) =
        LoanPlanAllocationEntity(transactionId, revisionId, period, date.toEpochDay(), amounts.principal.scaled, amounts.interest.scaled, amounts.fee.scaled)
}
