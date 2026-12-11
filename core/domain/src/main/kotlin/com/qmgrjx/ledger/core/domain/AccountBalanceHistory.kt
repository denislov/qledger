package com.qmgrjx.ledger.core.domain

import com.qmgrjx.ledger.core.database.dao.AccountBalancePosting
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.Transaction
import com.qmgrjx.ledger.core.model.TransactionType
import java.math.BigInteger

internal const val RECONCILIATION_PREFIX = "account-reconcile:"

val Transaction.isAccountReconciliation: Boolean
    get() = type == TransactionType.BALANCE_ADJUSTMENT && dedupHash?.startsWith(RECONCILIATION_PREFIX) == true

internal data class BalancePosition(val epochMs: Long, val transactionId: Long = Long.MAX_VALUE) : Comparable<BalancePosition> {
    override fun compareTo(other: BalancePosition): Int = compareValuesBy(this, other, BalancePosition::epochMs, BalancePosition::transactionId)
}

internal data class AccountBalanceChange(val position: BalancePosition, val delta: Money)

/** [newestFirst] contains every account movement after the oldest requested position, regardless of filters. */
internal fun projectAccountBalances(
    currentBalance: Money,
    newestFirst: List<AccountBalanceChange>,
    positions: List<BalancePosition>,
): Map<BalancePosition, Money> = buildMap {
    var balance = BigInteger.valueOf(currentBalance.scaled)
    var index = 0
    for (position in positions.sortedDescending()) {
        while (index < newestFirst.size && newestFirst[index].position > position) {
            balance -= BigInteger.valueOf(newestFirst[index].delta.scaled)
            index++
        }
        // Backdated records may make an intermediate historical balance larger than Money can represent.
        if (balance.bitLength() < Long.SIZE_BITS) put(position, Money(balance.toLong()))
    }
}

internal fun AccountBalancePosting.toChange(forAccountId: Long): AccountBalanceChange {
    val delta = BalanceDeltaCalculator.computeDeltas(
        runCatching { TransactionType.valueOf(type) }.getOrDefault(TransactionType.EXPENSE),
        accountId, targetAccountId, Money(accountAmountScaled),
        targetAmountScaled?.let(::Money), Money(feeAmountScaled),
    ).fold(Money.ZERO) { sum, leg -> if (leg.accountId == forAccountId) sum + leg.delta else sum }
    return AccountBalanceChange(BalancePosition(occurredAtEpochMs, id), delta)
}
