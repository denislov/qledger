package com.qmgrjx.ledger.core.domain

import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.Transaction
import com.qmgrjx.ledger.core.model.TransactionType

/**
 * Single source of truth for how a [TransactionType] maps onto accounting semantics.
 *
 * Every calculator and every screen MUST go through this class instead of keeping its own
 * `when (type)` list. Historically the analytics summary, the budget calculator, the daily
 * running totals and the credit-card statement each carried their own copy, which drifted
 * apart (installments counted in budgets but not in statistics; debt collection counted as
 * income; daily totals ignored FX and refunds).
 *
 * Conventions
 * -----------
 * - **flowOf** answers "does this move the income statement?" (reports & budgets)
 * - **countsInStatistics** answers "is this part of 收入/支出 totals?"
 * - **countsInBudget** answers "does this consume an expense budget?"
 * - **countsInCardSpend** answers "does this draw down a credit limit?"
 * - **isNeutralCashMovement** marks money that changes an account balance without touching
 *   the income statement (transfers, card repayment, loan principal, balance adjustments).
 */
object TransactionClassifier {

    /** Income-statement direction. [NONE] means the record must not affect 收入/支出 totals. */
    enum class Flow { EXPENSE, INCOME, NONE }

    /** Records that increase reported spending (and therefore reduce 结余). */
    private val expenseTypes: Set<TransactionType> = setOf(
        TransactionType.EXPENSE,
        TransactionType.REIMBURSE_EXPENSE,
        TransactionType.INSTALLMENT_BUY,
        TransactionType.INSTALLMENT_PAY,
    )

    /** Records that reduce reported spending (money comes back against a prior purchase). */
    private val expenseOffsetTypes: Set<TransactionType> = setOf(
        TransactionType.REFUND,
    )

    /** Records that increase reported income. */
    private val incomeTypes: Set<TransactionType> = setOf(
        TransactionType.INCOME,
        TransactionType.INVESTMENT_DIVIDEND,
    )

    /**
     * Draws down a credit limit: a purchase on the card.
     * [INSTALLMENT_BUY] is included even though it is currently never persisted.
     */
    private val cardSpendTypes: Set<TransactionType> = setOf(
        TransactionType.EXPENSE,
        TransactionType.REIMBURSE_EXPENSE,
        TransactionType.INSTALLMENT_BUY,
    )

    /** Repayment / credit that reduces the outstanding card balance. */
    private val cardCreditTypes: Set<TransactionType> = setOf(
        TransactionType.REPAYMENT,
        TransactionType.REFUND,
        TransactionType.INCOME,
    )

    /**
     * Balance-only movements: real cash moves between the user's own buckets, no P&L impact.
     * Loan principal lives here so that "借出 1000" and "收回 1000" cancel out instead of
     * fabricating a month of income.
     */
    private val neutralTypes: Set<TransactionType> = setOf(
        TransactionType.TRANSFER,
        TransactionType.REPAYMENT,
        TransactionType.BALANCE_ADJUSTMENT,
        TransactionType.LOAN_OUT,
        TransactionType.LOAN_IN,
        TransactionType.LOAN_COLLECT,
        TransactionType.LOAN_REPAY,
        TransactionType.INVESTMENT_BUY,
        TransactionType.INVESTMENT_SELL,
        TransactionType.REIMBURSE_SETTLE,
    )

    fun flowOf(type: TransactionType): Flow = when (type) {
        in expenseTypes -> Flow.EXPENSE
        in expenseOffsetTypes -> Flow.EXPENSE
        in incomeTypes -> Flow.INCOME
        in neutralTypes -> Flow.NONE
        else -> Flow.NONE
    }

    fun isExpense(type: TransactionType): Boolean = type in expenseTypes

    fun bookedExpense(transaction: Transaction): Money = if (
        transaction.type == TransactionType.INSTALLMENT_PAY && transaction.linkedTransactionId != null
    ) transaction.feeAmount else transaction.accountAmount

    fun isExpenseOffset(type: TransactionType): Boolean = type in expenseOffsetTypes

    fun isIncome(type: TransactionType): Boolean = type in incomeTypes

    fun isNeutralCashMovement(type: TransactionType): Boolean = type in neutralTypes

    fun countsInStatistics(type: TransactionType): Boolean = flowOf(type) != Flow.NONE

    fun countsInBudget(type: TransactionType): Boolean = flowOf(type) == Flow.EXPENSE

    fun countsInCardSpend(type: TransactionType): Boolean = type in cardSpendTypes

    fun countsInCardCredit(type: TransactionType): Boolean = type in cardCreditTypes

    /** True when the record matches the requested report flow (支出 / 收入). */
    fun matchesFlow(type: TransactionType, flow: com.qmgrjx.ledger.core.model.FlowType): Boolean =
        when (flow) {
            com.qmgrjx.ledger.core.model.FlowType.EXPENSE -> flowOf(type) == Flow.EXPENSE
            com.qmgrjx.ledger.core.model.FlowType.INCOME -> flowOf(type) == Flow.INCOME
        }
}
