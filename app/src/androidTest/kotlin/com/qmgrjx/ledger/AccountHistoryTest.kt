package com.qmgrjx.ledger

import android.os.SystemClock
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

        val timings = List(5) {
            val started = SystemClock.elapsedRealtime()
            val page = engine.observeAccountTransactions(account, pageCount = 1).first()
            assertEquals((10_000L downTo 9_921L).toList(), page.records.map { it.transaction.id })
            assertTrue(page.hasMore)
            SystemClock.elapsedRealtime() - started
        }
        Log.i("AccountHistoryTest", "80 rows from 100000 (10000 in account), query samples ms: $timings")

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
