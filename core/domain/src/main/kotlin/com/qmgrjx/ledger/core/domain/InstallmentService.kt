package com.qmgrjx.ledger.core.domain

import androidx.room.withTransaction
import com.qmgrjx.ledger.core.database.QLedgerDatabase
import com.qmgrjx.ledger.core.database.mapper.toDomain
import com.qmgrjx.ledger.core.database.mapper.toEntity
import com.qmgrjx.ledger.core.model.InstallmentPlan
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.Transaction
import com.qmgrjx.ledger.core.model.TransactionSource
import com.qmgrjx.ledger.core.model.TransactionType
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

internal class InstallmentService(
    private val db: QLedgerDatabase,
    private val ledgerEngine: LedgerEngine,
    private val clock: Clock,
    private val captureTodayNetWorthSnapshot: suspend () -> Unit,
) {
    fun observeInstallmentPlans(): Flow<List<InstallmentPlan>> =
        db.installmentPlanDao().observeAll().map { list -> list.map { it.toDomain() } }

    // --- Installment Plans ---

    fun observeInstallmentPurchases(): Flow<List<Transaction>> =
        db.transactionDao().observeInstallmentPurchases().map { rows -> rows.map { it.toDomain() } }

    suspend fun createInstallmentPlan(plan: InstallmentPlan): Long = db.withTransaction {
        require(plan.totalPeriods in 1..60 && plan.totalPrincipal.scaled >= plan.totalPeriods &&
            !plan.feePerPeriod.isNegative && plan.completedPeriods == 0 && plan.title.isNotBlank()
        ) { "请检查金额、手续费和分期期数" }
        val account = checkNotNull(db.accountDao().getById(plan.accountId)) { "付款账户已不存在" }
        val postingLedger = ledgerEngine.postingLedgerId(account.id, plan.ledgerId)
        val original = plan.originalTransactionId?.let { id ->
            checkNotNull(db.transactionDao().getById(id)) { "原消费已不存在" }.also {
                val target = checkNotNull(db.accountDao().getById(it.accountId)) { "原消费账户已不存在" }
                require(it.type == TransactionType.INSTALLMENT_BUY.name && it.ledgerId == postingLedger &&
                    it.accountId != account.id && target.scopeLedgerId == account.scopeLedgerId &&
                    target.currencyCode == account.currencyCode && !target.isArchived &&
                    it.accountAmountScaled == plan.totalPrincipal.scaled
                ) { "请选择同账本、同币种且金额一致的另一账户的分期消费" }
                require(!db.installmentPlanDao().hasOriginalTransaction(id)) { "这笔消费已添加分期计划" }
            }
        }
        db.installmentPlanDao().insert(plan.copy(
            ledgerId = postingLedger, currencyCode = account.currencyCode,
            postedPrincipal = Money.ZERO, categoryId = original?.categoryId ?: plan.categoryId,
        ).toEntity())
    }

    suspend fun postNextInstallmentPeriod(planId: Long, expectedCompletedPeriods: Int): Boolean = db.withTransaction {
        val dao = db.installmentPlanDao()
        val plan = dao.getById(planId)?.toDomain() ?: return@withTransaction false
        if (plan.isCompleted || plan.completedPeriods != expectedCompletedPeriods) return@withTransaction false
        val period = plan.completedPeriods + 1
        val account = checkNotNull(db.accountDao().getById(plan.accountId)) { "付款账户已不存在" }
        require(account.currencyCode == plan.currencyCode || plan.postedPrincipal == null) { "分期计划币种与账户币种不一致" }
        val target = plan.originalTransactionId?.let { id ->
            checkNotNull(db.transactionDao().getById(id)) { "原分期消费已不存在" }.accountId
        }
        val principal = plan.perPeriodPrincipal
        val id = ledgerEngine.saveTransaction(
            Transaction(
                ledgerId = plan.ledgerId, type = TransactionType.INSTALLMENT_PAY, accountId = plan.accountId,
                targetAccountId = target, targetAmount = principal.takeIf { target != null },
                categoryId = plan.categoryId, originalAmount = principal, originalCurrency = account.currencyCode,
                accountAmount = principal, feeAmount = plan.feePerPeriod, occurredAtEpochMs = clock.millis(),
                note = "${plan.title}（第 $period/${plan.totalPeriods} 期）", source = TransactionSource.RECURRING,
                linkedTransactionId = plan.originalTransactionId, dedupHash = "installment:$planId:$period",
            ),
        )
        check(id > 0L) { "这期已入账，请刷新分期计划" }
        val month = YearMonth.from(LocalDate.ofEpochDay(plan.nextDueEpochDay)).plusMonths(1)
        val anchorDay = LocalDate.ofEpochDay(plan.startEpochDay).dayOfMonth
        val due = month.atDay(minOf(anchorDay, month.lengthOfMonth()))
        dao.update(plan.copy(
            completedPeriods = period, nextDueEpochDay = due.toEpochDay(), currencyCode = account.currencyCode,
            postedPrincipal = plan.postedPrincipalToDate + principal,
        ).toEntity())
        captureTodayNetWorthSnapshot()
        true
    }

    suspend fun deleteInstallmentPlan(id: Long) = db.withTransaction {
        val plan = db.installmentPlanDao().getById(id) ?: return@withTransaction
        require(plan.completedPeriods == 0) { "已有分期记录的计划保留历史" }
        db.installmentPlanDao().deleteById(id)
    }
}
