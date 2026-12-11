package com.qmgrjx.ledger.core.capture.sync

import com.qmgrjx.ledger.core.database.dao.LoanPlanDao
import com.qmgrjx.ledger.core.database.entity.LoanPlanAllocationEntity
import com.qmgrjx.ledger.core.database.entity.LoanPlanPeriodEntity
import com.qmgrjx.ledger.core.database.entity.LoanPlanRevisionEntity
import com.qmgrjx.ledger.core.domain.LoanScheduleCalculator
import com.qmgrjx.ledger.core.model.AccountType
import com.qmgrjx.ledger.core.model.LoanContractMethod
import com.qmgrjx.ledger.core.model.LoanPlanChange
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.RepaymentAmounts
import com.qmgrjx.ledger.core.model.TransactionType
import com.qmgrjx.ledger.core.model.editingFields
import kotlinx.serialization.Serializable
import java.time.LocalDate

@Serializable
data class LoanPlanBackup(
    val revisions: List<LoanPlanRevisionDto> = emptyList(),
    val periods: List<LoanPlanPeriodDto> = emptyList(),
    val allocations: List<LoanPlanAllocationDto> = emptyList(),
)

@Serializable
data class LoanPlanRevisionDto(
    val id: Long, val accountId: Long, val effectiveDay: Long, val change: String, val method: String,
    val openingPrincipal: Long, val firstDue: Long, val paymentDay: Int, val periodCount: Int,
    val annualRate: String, val recurringFee: Long,
)

@Serializable
data class LoanPlanPeriodDto(
    val revisionId: Long, val number: Int, val dueDay: Long, val principal: Long, val interest: Long, val fee: Long,
    val interestCredit: Long, val feeCredit: Long,
)

@Serializable
data class LoanPlanAllocationDto(
    val transactionId: Long, val revisionId: Long, val periodNumber: Int, val postedDay: Long,
    val principal: Long, val interest: Long, val fee: Long,
)

internal suspend fun LoanPlanDao.exportPlans() = LoanPlanBackup(
    allRevisions().map {
        LoanPlanRevisionDto(it.id, it.accountId, it.effectiveEpochDay, it.change, it.method, it.openingPrincipalScaled,
            it.firstDueEpochDay, it.paymentDay, it.periodCount, it.annualRatePercent, it.recurringFeeScaled)
    },
    allPeriods().map {
        LoanPlanPeriodDto(it.revisionId, it.number, it.dueEpochDay, it.principalScaled, it.interestScaled, it.feeScaled,
            it.interestCreditScaled, it.feeCreditScaled)
    },
    allAllocations().map {
        LoanPlanAllocationDto(it.transactionId, it.revisionId, it.periodNumber, it.postedEpochDay,
            it.principalScaled, it.interestScaled, it.feeScaled)
    },
)

internal suspend fun LoanPlanDao.importPlans(backup: LoanPlanBackup) {
    insertRevisions(backup.revisions.map {
        LoanPlanRevisionEntity(it.id, it.accountId, it.effectiveDay, it.change, it.method, it.openingPrincipal,
            it.firstDue, it.paymentDay, it.periodCount, it.annualRate, it.recurringFee)
    })
    insertPeriods(backup.periods.map {
        LoanPlanPeriodEntity(it.revisionId, it.number, it.dueDay, it.principal, it.interest, it.fee, it.interestCredit, it.feeCredit)
    })
    insertAllocations(backup.allocations.map {
        LoanPlanAllocationEntity(it.transactionId, it.revisionId, it.periodNumber, it.postedDay, it.principal, it.interest, it.fee)
    })
}

internal fun LoanPlanBackup.validate(accounts: List<AccountDto>, transactions: List<TransactionDto>) {
    if (revisions.isEmpty() && periods.isEmpty() && allocations.isEmpty()) return
    val loanNames = AccountType.entries.filter { it.editingFields.loan }.mapTo(hashSetOf()) { it.name }
    val loanIds = accounts.filter { it.type in loanNames }.mapTo(hashSetOf()) { it.id }
    val byRevision = revisions.associateBy { it.id }
    val byPeriod = periods.associateBy { it.revisionId to it.number }
    val repayment = transactions.filter { it.type == TransactionType.REPAYMENT.name }.associateBy { it.id }
    val calendar = LocalDate.MIN.toEpochDay()..LocalDate.MAX.toEpochDay()
    require(byRevision.size == revisions.size && byPeriod.size == periods.size && revisions.all {
        it.id > 0 && it.accountId in loanIds && it.effectiveDay in calendar && it.firstDue in calendar &&
            it.firstDue >= it.effectiveDay && it.openingPrincipal >= 0L && it.periodCount in 0..LoanScheduleCalculator.MAX_PERIODS &&
            it.recurringFee >= 0 && LoanPlanChange.entries.any { value -> value.name == it.change } &&
            LoanContractMethod.entries.any { value -> value.name == it.method } && it.paymentDay in 1..31
    }) { "备份中有无效的贷款计划版本" }
    require(periods.all {
        it.revisionId in byRevision && it.dueDay in calendar && it.principal >= 0 && it.interest >= 0 && it.fee >= 0 &&
            it.interestCredit in 0..it.interest && it.feeCredit in 0..it.fee
    }) { "备份中有无效的贷款账期" }
    val rowsByVersion = periods.groupBy { it.revisionId }
    for (revision in revisions) {
        val rows = rowsByVersion[revision.id].orEmpty().sortedBy { it.number }
        require(rows.size == revision.periodCount && rows.indices.all { rows[it].number == it + 1 } &&
            rows.zipWithNext().all { (a, b) -> a.dueDay < b.dueDay } &&
            (rows.isEmpty() || rows.first().dueDay == revision.firstDue) &&
            rows.fold(Money.ZERO) { sum, it -> sum + Money(it.principal) }.scaled == revision.openingPrincipal
        ) { "备份中贷款计划的账期与本金无法核对" }
    }
    require(allocations.distinctBy { Triple(it.transactionId, it.revisionId, it.periodNumber) }.size == allocations.size && allocations.all {
        val revision = byRevision[it.revisionId]
        revision != null && repayment[it.transactionId]?.targetAccountId == revision.accountId &&
            (it.periodNumber == 0 || (it.revisionId to it.periodNumber) in byPeriod) &&
            it.postedDay in calendar && it.principal >= 0 && it.interest >= 0 && it.fee >= 0
    }) { "备份中有贷款还款缺少原流水或账期" }
    for ((id, rows) in allocations.groupBy { it.transactionId }) {
        val transaction = repayment.getValue(id)
        require(rows.fold(Money.ZERO) { sum, row -> sum + Money(row.principal) }.scaled ==
            (transaction.targetAmountScaled ?: transaction.accountAmountScaled)) { "备份中贷款还款的本金无法核对" }
    }
    for ((key, rows) in allocations.filter { it.periodNumber > 0 }.groupBy { it.revisionId to it.periodNumber }) {
        val period = byPeriod.getValue(key)
        val paid = rows.fold(RepaymentAmounts()) { sum, row -> sum + RepaymentAmounts(Money(row.principal), Money(row.interest), Money(row.fee)) }
        require(paid.principal.scaled <= period.principal && paid.interest.scaled <= period.interest - period.interestCredit &&
            paid.fee.scaled <= period.fee - period.feeCredit) { "备份中贷款账期的实还金额超过应还金额" }
    }
}
