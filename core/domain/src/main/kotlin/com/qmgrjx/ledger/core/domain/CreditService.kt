package com.qmgrjx.ledger.core.domain

import androidx.room.withTransaction
import com.qmgrjx.ledger.core.database.QLedgerDatabase
import com.qmgrjx.ledger.core.database.mapper.toDomain
import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.CreditCardBillSummary
import com.qmgrjx.ledger.core.model.CreditStatementRule
import com.qmgrjx.ledger.core.model.LoanPrepayment
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.RepaymentAmounts
import com.qmgrjx.ledger.core.model.Transaction
import com.qmgrjx.ledger.core.model.TransactionType
import com.qmgrjx.ledger.core.model.editingFields
import com.qmgrjx.ledger.core.model.hasStatementCycle
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

internal class CreditService(
    private val db: QLedgerDatabase,
    private val ledgerEngine: LedgerEngine,
    private val clock: Clock,
    private val loanPlans: LoanPlanEngine,
    private val captureTodayNetWorthSnapshot: suspend () -> Unit,
) {
    fun observeCreditCardBills(): Flow<List<CreditCardBillSummary>> =
        statementInvalidations().map {
            db.withTransaction {
                db.accountDao().getAllOnce().filter { !it.isArchived }.map { it.toDomain() }
                    .filter { it.type.hasStatementCycle }.map { readStatement(it) }
            }.map { it.calculate(clock).summary }
        }.flowOn(Dispatchers.Default)

    fun observeAccountStatement(accountId: Long): Flow<CreditStatementHistory?> =
        statementInvalidations().map {
            db.withTransaction {
                db.accountDao().getById(accountId)?.toDomain()?.takeIf { it.type.hasStatementCycle }?.let { readStatement(it) }
            }?.calculate(clock)
        }.flowOn(Dispatchers.Default)

    private fun statementInvalidations() = db.invalidationTracker.createFlow("accounts", "transactions", "account_statement_rules")

    private suspend fun readStatement(account: Account) = StatementInput(
        account,
        db.transactionDao().getStatementTransactions(account.id, account.type.editingFields.loan).map { it.toDomain() },
        db.accountDao().getStatementRules(account.id).map { it.toDomain() },
    )

    private data class StatementInput(val account: Account, val transactions: List<Transaction>, val rules: List<CreditStatementRule>) {
        fun calculate(clock: Clock): CreditStatementHistory {
            val zone = clock.zone
            return CreditCardBillCalculator.history(account, transactions, rules, LocalDate.now(clock), zone)
        }
    }

    // --- Credit Card Repayment ---

    suspend fun repayCreditCard(
        fromAccountId: Long,
        creditCardAccountId: Long,
        amounts: RepaymentAmounts,
        ledgerId: Long,
        requestId: String,
        prepayment: LoanPrepayment? = null,
        occurredAtMs: Long = clock.millis(),
    ) = db.withTransaction {
        val amount = amounts.principal
        require(!amount.isNegative && !amounts.interest.isNegative && !amounts.fee.isNegative && amounts.total.isPositive) { "请检查还款金额" }
        val dedupHash = "credit-repayment:$creditCardAccountId:$requestId"
        if (db.transactionDao().countByDedupHash(dedupHash) > 0) return@withTransaction
        val from = checkNotNull(db.accountDao().getById(fromAccountId)?.toDomain()) { "付款账户已不存在" }
        val card = checkNotNull(db.accountDao().getById(creditCardAccountId)?.toDomain()) { "还款账户已不存在" }
        require(!from.type.isLiability && card.type.hasStatementCycle) { "请选择可用于还款的账户" }
        val rates = db.fxRateDao().getAllOnce().map { it.toDomain() }
        fun inLoanCurrency(value: Money) = FxConverter.convert(value, from.currencyCode, card.currencyCode, rates)
        val targetAmount = inLoanCurrency(amount)
        require(!amount.isPositive || targetAmount.isPositive) { "折算后的本金须大于 0" }
        val loan = card.type.editingFields.loan
        if (loan) {
            val debt = if (card.balance.isNegative) card.balance.abs() else Money.ZERO
            require(targetAmount <= debt) { "偿还本金不能超过当前贷款欠款" }
        } else {
            require(targetAmount.isPositive && amounts.interest.isZero && amounts.fee.isZero && prepayment == null) {
                "信用还款需要填写还款金额"
            }
        }
        val postingLedger = ledgerEngine.postingLedgerId(card.id, ledgerId)
        val repayment = ledgerEngine.saveTransaction(
            Transaction(
                ledgerId = postingLedger, type = TransactionType.REPAYMENT, accountId = from.id,
                targetAccountId = card.id, originalAmount = amount, originalCurrency = from.currencyCode,
                exchangeRate = FxConverter.resolveRate(from.currencyCode, card.currencyCode, rates).stripTrailingZeros().toPlainString(),
                accountAmount = amount, targetAmount = targetAmount, feeAmount = amounts.fee,
                occurredAtEpochMs = occurredAtMs, note = when {
                    prepayment != null -> "提前偿还贷款本金"
                    loan && targetAmount.isZero -> "结算贷款利息或费用"
                    loan -> "偿还贷款本金"
                    else -> "信用还款"
                },
                dedupHash = dedupHash,
            ),
        )
        if (amounts.interest.isPositive) {
            ledgerEngine.saveTransaction(
                Transaction(
                    ledgerId = postingLedger, type = TransactionType.EXPENSE, accountId = from.id,
                    originalAmount = amounts.interest, originalCurrency = from.currencyCode, accountAmount = amounts.interest,
                    occurredAtEpochMs = occurredAtMs, note = "贷款利息 · ${card.name}", linkedTransactionId = repayment,
                    dedupHash = "$dedupHash:interest",
                ),
            )
        }
        if (loan) {
            val postedOn = Instant.ofEpochMilli(occurredAtMs).atZone(clock.zone).toLocalDate()
            loanPlans.recordPayment(card, repayment, RepaymentAmounts(targetAmount, inLoanCurrency(amounts.interest), inLoanCurrency(amounts.fee)),
                postedOn, prepayment)
        }
        captureTodayNetWorthSnapshot()
    }
}
