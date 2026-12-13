package com.qmgrjx.ledger.core.domain

import androidx.room.withTransaction
import com.qmgrjx.ledger.core.database.QLedgerDatabase
import com.qmgrjx.ledger.core.database.entity.DebtRecordEntity
import com.qmgrjx.ledger.core.database.mapper.toDomain
import com.qmgrjx.ledger.core.database.mapper.toEntity
import com.qmgrjx.ledger.core.model.DebtDirection
import com.qmgrjx.ledger.core.model.DebtRecord
import com.qmgrjx.ledger.core.model.DebtStatus
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.Transaction
import com.qmgrjx.ledger.core.model.TransactionType
import java.time.Clock
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

internal class DebtService(
    private val db: QLedgerDatabase,
    private val ledgerEngine: LedgerEngine,
    private val clock: Clock,
    private val captureTodayNetWorthSnapshot: suspend () -> Unit,
) {
    fun observeDebts(): Flow<List<DebtRecord>> =
        db.debtRecordDao().observeAll().map { list -> list.map { it.toDomain() } }

    // --- Debt Tracking ---

    suspend fun createDebt(
        direction: DebtDirection,
        counterparty: String,
        accountId: Long,
        ledgerId: Long,
        principal: Money,
        dueEpochDay: Long?,
        note: String = "",
    ) {
        require(principal.isPositive && counterparty.isNotBlank()) { "请输入对手方和有效的本金" }
        dueEpochDay?.let(LocalDate::ofEpochDay)
        db.withTransaction {
            val account = checkNotNull(db.accountDao().getById(accountId)?.toDomain()) { "账户已不存在" }
            val postingLedger = ledgerEngine.postingLedgerId(accountId, ledgerId)
            val now = clock.millis()
            val debtId = db.debtRecordDao().insert(
                DebtRecordEntity(
                    ledgerId = postingLedger, direction = direction.name, counterparty = counterparty.trim(),
                    accountId = accountId, currencyCode = account.currencyCode, principalScaled = principal.scaled,
                    repaidScaled = 0L, occurredAtEpochMs = now, dueEpochDay = dueEpochDay,
                    status = DebtStatus.OPEN.name, note = note.trim(),
                ),
            )
            ledgerEngine.saveTransaction(
                Transaction(
                    ledgerId = postingLedger,
                    type = if (direction == DebtDirection.LENT_OUT) TransactionType.LOAN_OUT else TransactionType.LOAN_IN,
                    accountId = accountId, originalAmount = principal, originalCurrency = account.currencyCode,
                    accountAmount = principal, occurredAtEpochMs = now, merchant = counterparty.trim(),
                    note = note.ifBlank { "${direction.displayNameZh} · ${counterparty.trim()}" },
                    dedupHash = "debt:$debtId:opening",
                ),
            )
            captureTodayNetWorthSnapshot()
        }
    }

    suspend fun recordDebtRepayment(
        debtId: Long,
        repayAmount: Money,
        accountId: Long,
        requestId: String = UUID.randomUUID().toString(),
    ) {
        require(repayAmount.isPositive) { "请输入有效的结算金额" }
        db.withTransaction {
            val hash = "debt:$debtId:payment:$requestId"
            if (db.transactionDao().countByDedupHash(hash) > 0) return@withTransaction
            val debt = checkNotNull(db.debtRecordDao().getById(debtId)?.toDomain()) { "债务记录已不存在" }
            require(repayAmount <= debt.remainingAmount) { "结算金额不能超过剩余本金" }
            val account = checkNotNull(db.accountDao().getById(accountId)) { "账户已不存在" }
            require(account.currencyCode.equals(debt.currencyCode, ignoreCase = true)) { "请选择与债务币种一致的账户" }
            val newRepaid = debt.repaidAmount + repayAmount
            ledgerEngine.saveTransaction(
                Transaction(
                    ledgerId = debt.ledgerId,
                    type = if (debt.direction == DebtDirection.LENT_OUT) TransactionType.LOAN_COLLECT else TransactionType.LOAN_REPAY,
                    accountId = accountId, originalAmount = repayAmount, originalCurrency = debt.currencyCode,
                    accountAmount = repayAmount, occurredAtEpochMs = clock.millis(), merchant = debt.counterparty,
                    note = if (debt.direction == DebtDirection.LENT_OUT) "收回借款 · ${debt.counterparty}" else "归还借款 · ${debt.counterparty}",
                    dedupHash = hash,
                ),
            )
            db.debtRecordDao().update(debt.copy(
                repaidAmount = newRepaid,
                status = if (newRepaid == debt.principal) DebtStatus.SETTLED else DebtStatus.OPEN,
            ).toEntity())
            captureTodayNetWorthSnapshot()
        }
    }

    fun observeDebtTransactions(debtId: Long): Flow<List<Transaction>> =
        db.transactionDao().observeDebtPostings(debtId).map { rows -> rows.map { it.toDomain() } }
}
