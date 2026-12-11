package com.qmgrjx.ledger

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.qmgrjx.ledger.core.capture.sync.WebDavBackupEngine
import com.qmgrjx.ledger.core.database.DatabaseSeeder
import com.qmgrjx.ledger.core.database.QLedgerDatabase
import com.qmgrjx.ledger.core.datastore.UserPreferencesRepository
import com.qmgrjx.ledger.core.domain.LedgerEngine
import com.qmgrjx.ledger.core.domain.LoanPlanEngine
import com.qmgrjx.ledger.core.domain.LoanPlanPolicy
import com.qmgrjx.ledger.core.domain.Phase2FinanceEngine
import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.AccountType
import com.qmgrjx.ledger.core.model.FxRate
import com.qmgrjx.ledger.core.model.Ledger
import com.qmgrjx.ledger.core.model.LoanContractDraft
import com.qmgrjx.ledger.core.model.LoanContractMethod
import com.qmgrjx.ledger.core.model.LoanPlanChange
import com.qmgrjx.ledger.core.model.LoanPlanOverview
import com.qmgrjx.ledger.core.model.LoanPrepayment
import com.qmgrjx.ledger.core.model.LoanScheduledPayment
import com.qmgrjx.ledger.core.model.MarketType
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.QuoteResult
import com.qmgrjx.ledger.core.model.RepaymentAmounts
import com.qmgrjx.ledger.core.network.FxRateProvider
import com.qmgrjx.ledger.core.network.QuoteRouter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.ZoneId

@RunWith(AndroidJUnit4::class)
class LoanPlanIntegrationTest {
    private lateinit var db: QLedgerDatabase
    private lateinit var ledger: LedgerEngine
    private lateinit var plans: LoanPlanEngine
    private lateinit var finance: Phase2FinanceEngine
    private var accountId = 0L
    private var bankId = 0L
    private var ledgerId = 0L
    private val opened = LocalDate.of(2026, 1, 15)
    private val firstDue = LocalDate.of(2026, 1, 31)

    @Before
    fun createLedger() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().context
        db = Room.inMemoryDatabaseBuilder(context, QLedgerDatabase::class.java).build()
        ledger = LedgerEngine(db, DatabaseSeeder(db, seedDemoData = false))
        plans = LoanPlanEngine(db)
        finance = Phase2FinanceEngine(db, ledger, UserPreferencesRepository(context),
            object : FxRateProvider { override suspend fun fetchRatesToCny() = Result.success(emptyList<FxRate>()) },
            object : QuoteRouter {
                override suspend fun fetchQuotes(requests: Map<MarketType, List<String>>) = emptyMap<Pair<MarketType, String>, QuoteResult>()
            }, plans,
        )
        ledgerId = ledger.saveLedger(Ledger(name = "Loans fixture"))
        bankId = ledger.saveAccount(Account(name = "Bank", type = AccountType.BANK, balance = money(5_000)))
        accountId = ledger.saveAccount(Account(name = "Mortgage", type = AccountType.MORTGAGE, balance = money(-1_200)))
    }

    @After
    fun close() { db.close() }

    @Test
    fun prepaymentAndBackupKeepOldDueItemsActualPaymentsAndExactFuturePrincipal() = runBlocking {
        val initialId = saveContract(opened)
        repay(firstDue, RepaymentAmounts(money(60), money(6), money(2)), "first-payment")
        val earlyDay = LocalDate.of(2026, 2, 15)
        val firstProposal = current(earlyDay)
        val early = LoanPrepayment(LoanPlanChange.SHORTEN_TERM, firstProposal.snapshot, money(400))
        List(2) {
            async(Dispatchers.Default) { repay(earlyDay, RepaymentAmounts(money(400), fee = money(5)), "early", early) }
        }.awaitAll()
        val stored = current(earlyDay)
        val historic = stored.plan.activePeriods.first()
        assertEquals(initialId, historic.revisionId)
        assertEquals(money(40), historic.remaining.principal)
        assertEquals(money(6), historic.remaining.interest)
        assertEquals(money(740), stored.scheduledPrincipal)
        assertEquals(stored.bookPrincipal, stored.scheduledPrincipal)
        assertEquals(7, stored.plan.activePeriods.count { it.payment.dueOn > earlyDay })
        assertEquals(11, stored.plan.periods.count { it.superseded })
        assertEquals(2, stored.plan.payments.map { it.transactionId }.distinct().size)
        assertEquals(1, stored.plan.payments.count { it.periodNumber == 0 })
        assertEquals(money(4_527).scaled, db.accountDao().getById(bankId)?.balanceScaled)

        val backup = WebDavBackupEngine(db, OkHttpClient(), Json)
        val (encrypted, _) = backup.exportEncryptedLocal("loan fixture")
        backup.importEncryptedLocal(encrypted, "loan fixture")
        assertEquals(stored, current(earlyDay))
    }

    @Test
    fun stalePlanAfterInterestPaymentRejectsEarlyTransferAtomically() = runBlocking {
        saveContract(opened)
        val earlyDay = LocalDate.of(2026, 2, 15)
        val stale = current(earlyDay)
        val request = LoanPrepayment(LoanPlanChange.LOWER_PAYMENT, stale.snapshot, money(100))
        repay(earlyDay, RepaymentAmounts(interest = money(5)), "interest-only")
        assertTrue(runCatching { repay(earlyDay, RepaymentAmounts(money(100)), "stale", request) }.isFailure)
        assertEquals(money(-1200).scaled, db.accountDao().getById(accountId)?.balanceScaled)
        assertEquals(money(4995).scaled, db.accountDao().getById(bankId)?.balanceScaled)
        assertEquals(1, current(earlyDay).plan.revisions.size)
        assertEquals(money(5), current(earlyDay).plan.activePeriods.first().paid.interest)
        assertEquals(2, db.transactionDao().getAllOnce().size)
    }

    @Test
    fun manualScheduleCanBeReplacedByLenderAmountsWithoutMovingPastDuePeriods() = runBlocking {
        val nextDue = LocalDate.of(2026, 2, 28)
        val manual = LoanContractDraft(LoanContractMethod.MANUAL, firstDue, 31, 2, "", manualPayments = listOf(
            LoanScheduledPayment(firstDue, RepaymentAmounts(money(200), money(10))),
            LoanScheduledPayment(nextDue, RepaymentAmounts(money(1000), money(50))),
        ))
        val originalId = plans.saveContract(accountId, current(opened).snapshot, manual, opened)
        val earlyDay = LocalDate.of(2026, 2, 5)
        val before = current(earlyDay)
        val request = LoanPrepayment(LoanPlanChange.MANUAL_PREPAYMENT, before.snapshot, money(250), listOf(
            LoanScheduledPayment(nextDue, RepaymentAmounts(money(750), money(39), money(3))),
        ))
        val proposal = LoanPlanPolicy.prepay(before, money(250), request)
        assertEquals(money(750), proposal.principal)
        repay(earlyDay, RepaymentAmounts(money(250)), "manual", request)
        val result = current(earlyDay)
        assertEquals(originalId, result.plan.activePeriods.first().revisionId)
        assertEquals(request.manualPayments.single(), result.plan.activePeriods.last().payment)
        assertEquals(money(950), result.scheduledPrincipal)
        assertEquals(1, result.plan.periods.count { it.superseded })
    }

    @Test
    fun lowerPaymentKeepsMaturityAndCreditsInterestPaidAhead() = runBlocking {
        saveContract(opened)
        val earlyDay = LocalDate.of(2026, 2, 5)
        repay(earlyDay, RepaymentAmounts(money(100), money(15), money(2)), "scheduled")
        val original = current(earlyDay)
        val oldFuture = original.plan.activePeriods.filter { it.payment.dueOn > earlyDay }
        assertEquals(money(3), oldFuture.first().paid.interest)
        val request = LoanPrepayment(LoanPlanChange.LOWER_PAYMENT, original.snapshot, money(300))
        repay(earlyDay, RepaymentAmounts(money(300)), "reduce-payment", request)
        val revised = current(earlyDay)
        val replacement = revised.plan.activePeriods.filter { it.payment.dueOn > earlyDay }
        assertEquals(oldFuture.size, replacement.size)
        assertEquals(oldFuture.last().payment.dueOn, replacement.last().payment.dueOn)
        assertTrue(replacement.first().payment.amounts.total < oldFuture.first().payment.amounts.total)
        assertEquals(money(3), replacement.first().paid.interest)
        assertEquals(money(800), revised.scheduledPrincipal)
    }

    private suspend fun saveContract(today: LocalDate): Long = plans.saveContract(accountId, current(today).snapshot,
        LoanContractDraft(LoanContractMethod.EQUAL_PRINCIPAL, firstDue, 31, 12, "12", money(2)), today)

    private suspend fun current(today: LocalDate): LoanPlanOverview = checkNotNull(plans.observe(accountId).first()).copy(today = today)

    private suspend fun repay(day: LocalDate, amounts: RepaymentAmounts, id: String, request: LoanPrepayment? = null) {
        val instant = day.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        finance.repayCreditCard(bankId, accountId, amounts, ledgerId, id, request, instant)
    }

    private fun money(major: Long) = Money.fromMajor(major)
}
