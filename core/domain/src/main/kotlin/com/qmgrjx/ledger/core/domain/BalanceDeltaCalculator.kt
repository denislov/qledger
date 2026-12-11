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

    fun computeDeltas(transaction: Transaction): List<AccountDelta> = when (transaction.type) {
        TransactionType.EXPENSE,
        TransactionType.REIMBURSE_EXPENSE,
        TransactionType.INSTALLMENT_BUY,
        -> listOf(
            AccountDelta(
                accountId = transaction.accountId,
                delta = -(transaction.accountAmount + transaction.feeAmount),
            ),
        )

        TransactionType.INCOME,
        TransactionType.REFUND,
        TransactionType.REIMBURSE_SETTLE,
        TransactionType.INVESTMENT_DIVIDEND,
        TransactionType.LOAN_COLLECT,
        -> listOf(
            AccountDelta(
                accountId = transaction.accountId,
                delta = transaction.accountAmount - transaction.feeAmount,
            ),
        )

        TransactionType.LOAN_REPAY -> listOf(
            AccountDelta(
                accountId = transaction.accountId,
                delta = -(transaction.accountAmount + transaction.feeAmount),
            ),
        )

        TransactionType.LOAN_IN,
        TransactionType.INVESTMENT_SELL,
        -> if (transaction.targetAccountId == null) {
            listOf(AccountDelta(transaction.accountId, transaction.accountAmount - transaction.feeAmount))
        } else {
            transferDeltas(transaction)
        }

        TransactionType.TRANSFER,
        TransactionType.REPAYMENT,
        TransactionType.LOAN_OUT,
        TransactionType.INSTALLMENT_PAY,
        TransactionType.INVESTMENT_BUY,
        -> transferDeltas(transaction)

        TransactionType.BALANCE_ADJUSTMENT -> listOf(
            AccountDelta(
                accountId = transaction.accountId,
                delta = transaction.accountAmount,
            ),
        )
    }

    private fun transferDeltas(transaction: Transaction): List<AccountDelta> = buildList {
        add(
            AccountDelta(
                accountId = transaction.accountId,
                delta = -(transaction.accountAmount + transaction.feeAmount),
            ),
        )
        transaction.targetAccountId?.let { targetId ->
            // A holding already carries the value of the purchase. Older buys only debited the cash account.
            val credited = transaction.targetAmount ?: transaction.accountAmount.takeUnless {
                transaction.type == TransactionType.INVESTMENT_BUY
            }
            if (credited != null) add(AccountDelta(targetId, credited))
        }
    }

    fun invert(deltas: List<AccountDelta>): List<AccountDelta> =
        deltas.map { it.copy(delta = -it.delta) }
}
