package com.qmgrjx.ledger

import android.os.SystemClock
import android.os.Debug
import com.qmgrjx.ledger.core.database.dao.ACCOUNT_PAGE_SQL
import android.util.Log
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.qmgrjx.ledger.core.database.DatabaseSeeder
import com.qmgrjx.ledger.core.database.QLedgerDatabase
import com.qmgrjx.ledger.core.database.mapper.toEntity
import com.qmgrjx.ledger.core.domain.LedgerEngine
import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.AccountType
import com.qmgrjx.ledger.core.model.Ledger
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.Transaction
import com.qmgrjx.ledger.core.model.TransactionType
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AccountHistoryTest {
    private lateinit var db: QLedgerDatabase
    private lateinit var engine: LedgerEngine
    private var ledger = 0L
    private var secondLedger = 0L
    private var account = 0L
    private var counterparty = 0L

    @Before
    fun setup() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().context
        db = Room.inMemoryDatabaseBuilder(context, QLedgerDatabase::class.java).build()
        engine = LedgerEngine(db, DatabaseSeeder(db, seedDemoData = false))
        ledger = engine.saveLedger(Ledger(name = "Daily"))
        secondLedger = engine.saveLedger(Ledger(name = "Travel"))
        account = engine.saveAccount(Account(name = "Wallet", type = AccountType.BANK))
        counterparty = engine.saveAccount(Account(name = "Other", type = AccountType.BANK))
    }

    @After
    fun close() = db.close()

    @Test
    fun selectsIncomingAndOutgoingRecordsWithinLedgerAndHalfOpenRange() = runBlocking {
        val from = post(id = 1, source = account, target = counterparty)
        val to = post(id = 2, source = counterparty, target = account)
        val otherLedger = post(id = 3, source = account, ledgerId = secondLedger)
        val before = post(id = 4, source = account, time = TIME - 1)
        val after = post(id = 5, source = account, time = TIME + 1)
        db.transactionDao().insertAll(listOf(from, to, otherLedger, before, after).map { it.toEntity() })
        engine.archiveAccount(counterparty)

        val rows = engine.observeAccountTransactions(account, ledger, TIME, TIME + 1).first().records
        assertEquals(listOf(2L, 1L), rows.map { it.transaction.id })
        val stats = engine.observeAccountStatistics(account, ledger, TIME, TIME + 1).first()
        assertEquals(setOf(1L, 2L), stats.map { it.id }.toSet())
        assertEquals("Other", rows[0].account?.name)
        assertEquals("Other", rows[1].targetAccount?.name)
        assertTrue(engine.observeAccount(counterparty).first()?.isArchived == true)
    }

    @Test
    fun pagesSameTimestampAndRefreshesWhenANewerRecordIsInserted() = runBlocking {
        for (start in 1L..100_000L step 1_000L) {
            db.transactionDao().insertAll((start until start + 1_000L).map { id ->
                post(id, if (id <= 10_000L) account else counterparty).toEntity()
            })
        }

        val plan = db.openHelper.readableDatabase.query(
            "EXPLAIN QUERY PLAN $ACCOUNT_PAGE_SQL",
            arrayOf(account, null, Long.MIN_VALUE, Long.MAX_VALUE, Long.MAX_VALUE, Long.MAX_VALUE, 81),
        ).use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.getString(3)) } }
        Log.i("AccountHistoryTest", "Page plan: $plan")
        assertTrue("Unindexed account page: $plan", plan.any { it.contains("INDEX") })
        val before = Debug.getPss()
        val timings = List(5) {
            val started = SystemClock.elapsedRealtime()
            val page = engine.observeAccountTransactions(account, pageCount = 1).first()
            assertEquals((10_000L downTo 9_921L).toList(), page.records.map { it.transaction.id })
            assertEquals(Money.fromMajor(79), page.balancesAfter[9_921L])
            assertTrue(page.hasMore)
            SystemClock.elapsedRealtime() - started
        }
        Log.i("AccountHistoryTest", "80 rows from 100000 (10000 in account), query samples ms: $timings")
        Log.i("AccountHistoryTest", "Process PSS KiB before/after 5 reads: $before/${Debug.getPss()}")

        val windows = Channel<List<Long>>(Channel.CONFLATED)
        val subscription = launch {
            engine.observeAccountTransactions(account, pageCount = 2).collect { window ->
                windows.send(window.records.map { it.transaction.id })
            }
        }
        try {
            assertEquals((10_000L downTo 9_841L).toList(), withTimeout(10_000) { windows.receive() })
            db.transactionDao().insert(post(100_001, account).toEntity())
            val updated = withTimeout(10_000) {
                var ids = windows.receive()
                while (ids.firstOrNull() != 100_001L) ids = windows.receive()
                ids
            }
            assertEquals(listOf(100_001L) + (10_000L downTo 9_842L), updated)
            assertEquals(updated.size, updated.toSet().size)
        } finally {
            subscription.cancel()
        }
        assertFalse(engine.observeAccountTransactions(account, startMs = TIME + 1, pageCount = 1).first().hasMore)
        val exportSnapshot = engine.readAccountTransactions(account, ledger, TIME, TIME + 1)
        assertEquals(10_001, exportSnapshot.records.size)
        assertFalse(exportSnapshot.hasMore)
        assertEquals(Money.fromMajor(10_000), exportSnapshot.balancesAfter[1L])
    }

    @Test
    fun balancesUseActualDeltasAcrossLedgerFiltersAndSameTimestamp() = runBlocking {
        val usd = engine.saveAccount(Account(name = "USD", type = AccountType.BANK, currencyCode = "USD"))
        val transfer = engine.saveTransaction(post(0, account, usd).copy(
            accountAmount = Money.fromMajor(10), originalAmount = Money.fromMajor(10),
            targetAmount = Money.fromMajor(2), feeAmount = Money.fromMajor(1),
        ))
        val hidden = engine.saveTransaction(post(0, account, ledgerId = secondLedger).copy(accountAmount = Money.fromMajor(5)))
        val refund = engine.saveTransaction(post(0, account, time = TIME + 2).copy(
            type = TransactionType.REFUND, originalAmount = Money.fromMajor(4), accountAmount = Money.fromMajor(4),
        ))

        val filtered = engine.observeAccountTransactions(account, ledger, TIME, TIME + 1).first()
        assertEquals(listOf(transfer), filtered.records.map { it.transaction.id })
        assertEquals(Money.fromMajor(-11), filtered.balancesAfter[transfer])
        assertEquals(Money.fromMajor(-12), filtered.account?.balance)
        assertEquals(Money.fromMajor(2), engine.observeAccountTransactions(usd).first().balancesAfter[transfer])
        val allRows = engine.observeAccountTransactions(account).first()
        assertEquals(mapOf(transfer to Money.fromMajor(-11), hidden to Money.fromMajor(-16), refund to Money.fromMajor(-12)), allRows.balancesAfter)

        val report = engine.observeAccountReport(account, ledger, TIME - 1, TIME + 2,
            listOf(TIME - 1, TIME, TIME + 1), includeCurrent = false).first()
        assertEquals(listOf(transfer), report.transactions.map { it.id })
        assertEquals(mapOf(TIME to Money.fromMajor(-16), TIME + 1 to Money.fromMajor(-16)), report.balances)
    }

    @Test
    fun historicalReconciliationKeepsLaterActivityAndIsIdempotent() = runBlocking {
        engine.saveTransaction(post(0, account))
        val later = engine.saveTransaction(post(0, account, time = TIME + 5))
        val preview = engine.previewAccountReconciliation(account, Money.fromMajor(20), cutoffMs = TIME)
        assertEquals(Money.fromMajor(-1), preview.bookBalance)
        assertEquals(Money.fromMajor(21), preview.difference)

        val results = List(2) {
            async(Dispatchers.Default) { engine.confirmAccountReconciliation(preview, ledger, "same-confirmation") }
        }.awaitAll()
        val id = checkNotNull(results.first())
        assertEquals(listOf(id, id), results)
        val rows = engine.observeAccountTransactions(account).first()
        assertEquals(listOf(later, id, 1L), rows.records.map { it.transaction.id })
        assertEquals(Money.fromMajor(20), rows.balancesAfter[id])
        assertEquals(Money.fromMajor(19), rows.balancesAfter[later])
        val audit = checkNotNull(engine.getTransactionWithTags(id)).first
        assertEquals(TIME, audit.occurredAtEpochMs)
        assertTrue(audit.note.contains("银行余额 20.0000 CNY"))
        assertTrue(runCatching { engine.saveTransaction(audit.copy(note = "changed")) }.isFailure)
        assertTrue(runCatching { engine.deleteTransaction(id) }.isFailure)

        val matches = engine.previewAccountReconciliation(account, Money.fromMajor(20), cutoffMs = TIME)
        assertEquals(null, engine.confirmAccountReconciliation(matches, ledger, "matching"))
        assertEquals(3, engine.observeAccountTransactions(account).first().records.size)
    }

    @Test
    fun stalePreviewAndDatesBeforeKnownHistoryCannotPost() = runBlocking {
        engine.saveTransaction(post(0, account))
        assertTrue(runCatching { engine.previewAccountReconciliation(account, Money.ZERO, cutoffMs = TIME - 1) }.isFailure)
        val preview = engine.previewAccountReconciliation(account, Money.ZERO, cutoffMs = TIME)
        engine.saveTransaction(post(0, account))
        assertTrue(runCatching { engine.confirmAccountReconciliation(preview, ledger, "stale") }.isFailure)
        assertEquals(Money.fromMajor(-2), engine.observeAccount(account).first()?.balance)
        assertEquals(2, db.transactionDao().getAllOnce().size)
    }

    @Test
    fun currentReconciliationExcludesFuturePostingsAndUsesTheIsolatedLedger() = runBlocking {
        val isolatedLedger = engine.saveLedger(Ledger(name = "Isolated", isIsolatedAssets = true))
        val isolatedAccount = db.accountDao().getAllOnce().single { it.scopeLedgerId == isolatedLedger }.id
        val future = System.currentTimeMillis() + 100_000L
        engine.saveTransaction(post(0, isolatedAccount, ledgerId = isolatedLedger, time = future))
        val preview = engine.previewAccountReconciliation(isolatedAccount, Money.fromMajor(15))
        assertEquals(Money.ZERO, preview.bookBalance)
        val correctionId = checkNotNull(engine.confirmAccountReconciliation(preview, ledger, "isolated"))
        val recorded = checkNotNull(engine.getTransactionWithTags(correctionId)).first
        assertEquals(isolatedLedger, recorded.ledgerId)
        assertEquals(Money.fromMajor(14), engine.observeAccount(isolatedAccount).first()?.balance)
        assertTrue(runCatching { engine.previewAccountReconciliation(isolatedAccount, Money.ZERO, cutoffMs = future) }.isFailure)
    }

    private fun post(id: Long, source: Long, target: Long? = null, ledgerId: Long = ledger, time: Long = TIME) =
        Transaction(
            id = id,
            ledgerId = ledgerId,
            type = if (target == null) TransactionType.EXPENSE else TransactionType.TRANSFER,
            accountId = source,
            targetAccountId = target,
            originalAmount = Money.fromMajor(1),
            originalCurrency = "CNY",
            accountAmount = Money.fromMajor(1),
            targetAmount = Money.fromMajor(1).takeIf { target != null },
            occurredAtEpochMs = time,
        )

    private companion object {
        const val TIME = 1_767_225_600_000L
    }
}
