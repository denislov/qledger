package com.qmgrjx.ledger.core.domain

import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.Transaction
import com.qmgrjx.ledger.core.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The transfer dialog on the account page now takes an optional fee. The dialog only supplies
 * the number; the split is [BalanceDeltaCalculator]'s, so this pins the split itself.
 *
 * The case that matters in practice: a migrated loan repayment recorded as "还 500，手续费 3".
 * The card must drop 503 and the receiving account must gain 500 -- if the fee landed on the
 * receiving side instead, the transfer would quietly create 3 yuan and the two sides of the
 * same transaction would no longer reconcile.
 */
class TransferFeeTest {

    private fun transfer(amount: String, fee: String) = Transaction(
        ledgerId = 1L,
        type = TransactionType.TRANSFER,
        accountId = 10L,
        targetAccountId = 20L,
        originalAmount = Money.parse(amount)!!,
        originalCurrency = "CNY",
        accountAmount = Money.parse(amount)!!,
        targetAmount = Money.parse(amount)!!,
        feeAmount = Money.parse(fee)!!,
        occurredAtEpochMs = 1_700_000_000_000L,
    )

    @Test
    fun theFeeComesOutOfTheSendingAccountOnly() {
        val deltas = BalanceDeltaCalculator.computeDeltas(transfer("500.00", "3.00"))

        assertEquals(2, deltas.size)
        assertEquals(10L, deltas[0].accountId)
        assertEquals(Money.parse("-503.00")!!, deltas[0].delta)
        assertEquals(20L, deltas[1].accountId)
        assertEquals(Money.parse("500.00")!!, deltas[1].delta)
    }

    @Test
    fun aTransferWithoutAFeeLeavesTheAmountUntouched() {
        val deltas = BalanceDeltaCalculator.computeDeltas(transfer("500.00", "0.00"))

        assertEquals(Money.parse("-500.00")!!, deltas[0].delta)
        assertEquals(Money.parse("500.00")!!, deltas[1].delta)
    }

    /**
     * The two sides must never net to anything but minus the fee: that is what makes a transfer
     * a move rather than income or expense. A fee of 0 nets to exactly 0.
     */
    @Test
    fun theTwoSidesNetToMinusTheFee() {
        val deltas = BalanceDeltaCalculator.computeDeltas(transfer("500.00", "3.00"))
        val net = deltas.fold(Money.ZERO) { acc, d -> acc + d.delta }

        assertEquals(Money.parse("-3.00")!!, net)
    }

    @Test
    fun invertingTheDeltasRestoresBothBalances() {
        val deltas = BalanceDeltaCalculator.computeDeltas(transfer("500.00", "3.00"))
        val inverted = BalanceDeltaCalculator.invert(deltas)

        assertEquals(Money.parse("503.00")!!, inverted[0].delta)
        assertEquals(Money.parse("-500.00")!!, inverted[1].delta)
    }
}
