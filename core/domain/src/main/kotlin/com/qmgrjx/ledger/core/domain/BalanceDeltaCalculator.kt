package com.qmgrjx.ledger.core.domain

import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.Transaction
import com.qmgrjx.ledger.core.model.TransactionType

/**
 * Pure accounting balance delta engine.
 * Uses signed-balance convention across all account types:
 * - Positive balance = asset owned (e.g. +¥15,000 in Bank, or credit card overpayment)
 * - Negative balance = liability owed (e.g. -¥350 on Credit Card means ¥350 debt)
 *
 * This guarantees every transaction type (Expense, Income, Transfer, Repayment, Refund,
 * Balance Adjustment) has exact, reversible, drift-free account deltas.
 */
object BalanceDeltaCalculator {

    data class AccountDelta(
        val accountId: Long,
        val delta: Money,
    )

    fun computeDeltas(transaction: Transaction): List<AccountDelta> = computeDeltas(
        transaction.type, transaction.accountId, transaction.targetAccountId,
        transaction.accountAmount, transaction.targetAmount, transaction.feeAmount,
    )

    internal fun computeDeltas(
        type: TransactionType,
        accountId: Long,
        targetAccountId: Long?,
        accountAmount: Money,
        targetAmount: Money?,
        feeAmount: Money,
    ): List<AccountDelta> {
        val source = when (type) {
            TransactionType.INCOME, TransactionType.REFUND, TransactionType.REIMBURSE_SETTLE,
            TransactionType.INVESTMENT_DIVIDEND, TransactionType.LOAN_COLLECT -> accountAmount - feeAmount
            TransactionType.LOAN_IN, TransactionType.INVESTMENT_SELL ->
                if (targetAccountId == null) accountAmount - feeAmount else -(accountAmount + feeAmount)
            TransactionType.BALANCE_ADJUSTMENT -> accountAmount
            TransactionType.EXPENSE, TransactionType.REIMBURSE_EXPENSE, TransactionType.INSTALLMENT_BUY,
            TransactionType.LOAN_REPAY, TransactionType.TRANSFER, TransactionType.REPAYMENT, TransactionType.LOAN_OUT,
            TransactionType.INSTALLMENT_PAY, TransactionType.INVESTMENT_BUY -> -(accountAmount + feeAmount)
        }
        val target = when (type) {
            TransactionType.TRANSFER, TransactionType.REPAYMENT, TransactionType.LOAN_OUT, TransactionType.LOAN_IN,
            TransactionType.INSTALLMENT_PAY, TransactionType.INVESTMENT_SELL -> targetAmount ?: accountAmount
            // The holding carries the value. Older buys only debited the cash account.
            TransactionType.INVESTMENT_BUY -> targetAmount
            else -> null
        }
        val sourceLeg = AccountDelta(accountId, source)
        return if (targetAccountId != null && target != null) listOf(sourceLeg, AccountDelta(targetAccountId, target))
        else listOf(sourceLeg)
    }

    fun invert(deltas: List<AccountDelta>): List<AccountDelta> =
        deltas.map { it.copy(delta = -it.delta) }
}
