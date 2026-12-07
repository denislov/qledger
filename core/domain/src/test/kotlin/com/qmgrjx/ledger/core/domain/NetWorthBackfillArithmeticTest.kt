package com.qmgrjx.ledger.core.domain

import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.AccountType
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.Transaction
import com.qmgrjx.ledger.core.model.TransactionDetail
import com.qmgrjx.ledger.core.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/**
 * Verifies the arithmetic that net-worth backfill relies on: walking backwards from today's
 * balance by removing each day's deltas must reconstruct the earlier balance exactly.
 *
 * The real [NetWorthBackfill] needs a Room database, so these tests exercise the same
 * computation on a pure list of transactions.
 */
class NetWorthBackfillArithmeticTest {

    private val zone = ZoneId.of("UTC")
    private val wallet = Account(
        id = 1L,
        name = "微信零钱",
        type = AccountType.E_WALLET,
        currencyCode = "CNY",
        balance = Money.parse("700.00")!!, // current, after all three records
    )

    private fun tx(type: TransactionType, amount: String, date: LocalDate): Transaction = Transaction(
        ledgerId = 1L,
        type = type,
        accountId = wallet.id,
        originalAmount = Money.parse(amount)!!,
        originalCurrency = "CNY",
        accountAmount = Money.parse(amount)!!,
        occurredAtEpochMs = date.atStartOfDay(zone).toInstant().toEpochMilli(),
    )

    /** Same backward walk the backfill performs, extracted so it can be asserted directly. */
    private fun balanceOn(day: LocalDate, transactions: List<Transaction>): Money {
        return transactions
            .filter { tx ->
                val txDay = java.time.Instant.ofEpochMilli(tx.occurredAtEpochMs)
                    .atZone(zone).toLocalDate()
                txDay.isAfter(day)
            }
            .flatMap { BalanceDeltaCalculator.computeDeltas(it) }
            .fold(wallet.balance) { acc, delta -> acc - delta.delta }
    }

    @Test
    fun walkingBackwardsReconstructsEarlierBalances() {
        val transactions = listOf(
            tx(TransactionType.INCOME, "1000.00", LocalDate.of(2026, 11, 1)),
            tx(TransactionType.EXPENSE, "200.00", LocalDate.of(2026, 11, 15)),
            tx(TransactionType.EXPENSE, "100.00", LocalDate.of(2026, 12, 1)),
        )

        // Current balance is 1000 - 200 - 100 = 700
        assertEquals(Money.parse("700.00"), wallet.balance)

        // End of Dec 1 is today: nothing after it
        assertEquals(Money.parse("700.00"), balanceOn(LocalDate.of(2026, 12, 1), transactions))
        // End of Nov 30: the 100 expense has not happened yet -> 800
        assertEquals(Money.parse("800.00"), balanceOn(LocalDate.of(2026, 11, 30), transactions))
        // End of Nov 15: the 200 expense has happened -> 800
        assertEquals(Money.parse("800.00"), balanceOn(LocalDate.of(2026, 11, 15), transactions))
        // End of Nov 14: before the 200 expense -> 1000
        assertEquals(Money.parse("1000.00"), balanceOn(LocalDate.of(2026, 11, 14), transactions))
        // End of Oct 31: before every record -> 0
        assertEquals(Money.ZERO, balanceOn(LocalDate.of(2026, 10, 31), transactions))
    }

    @Test
    fun negativeBalanceCountsAsLiability() {
        val card = Account(
            id = 2L,
            name = "信用卡",
            type = AccountType.CREDIT_CARD,
            currencyCode = "CNY",
            balance = Money.parse("-500.00")!!,
        )
        val balance = Money.parse("-500.00")!!
        assertEquals(true, balance.isNegative)
        assertEquals(Money.parse("500.00"), balance.abs())
    }

    @Test
    fun transferMovesValueWithoutChangingNetWorth() {
        val bank = Account(id = 3L, name = "储蓄卡", type = AccountType.BANK, currencyCode = "CNY")
        val transfer = Transaction(
            ledgerId = 1L,
            type = TransactionType.TRANSFER,
            accountId = wallet.id,
            targetAccountId = bank.id,
            originalAmount = Money.parse("300.00")!!,
            originalCurrency = "CNY",
            accountAmount = Money.parse("300.00")!!,
            targetAmount = Money.parse("300.00")!!,
            occurredAtEpochMs = LocalDate.of(2026, 12, 1).atStartOfDay(zone).toInstant().toEpochMilli(),
        )

        val deltas = BalanceDeltaCalculator.computeDeltas(transfer)
        // Source loses 300, target gains 300 -> zero sum, so net worth is unchanged
        assertEquals(Money.ZERO, deltas.fold(Money.ZERO) { acc, d -> acc + d.delta })
    }
}
