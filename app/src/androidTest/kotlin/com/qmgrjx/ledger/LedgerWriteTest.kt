package com.qmgrjx.ledger

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.qmgrjx.ledger.core.capture.CapturePipeline
import com.qmgrjx.ledger.core.capture.CaptureResult
import com.qmgrjx.ledger.core.capture.sync.AccountProfileDto
import com.qmgrjx.ledger.core.capture.sync.BackupPayload
import com.qmgrjx.ledger.core.capture.sync.WebDavBackupEngine
import com.qmgrjx.ledger.core.database.DatabaseSeeder
import com.qmgrjx.ledger.core.database.QLedgerDatabase
import com.qmgrjx.ledger.core.database.entity.AutoCaptureRuleEntity
import com.qmgrjx.ledger.core.database.mapper.toDomain
import com.qmgrjx.ledger.core.datastore.UserPreferencesRepository
import com.qmgrjx.ledger.core.domain.AssetOperations
import com.qmgrjx.ledger.core.domain.LedgerEngine
import com.qmgrjx.ledger.core.domain.Phase2FinanceEngine
import com.qmgrjx.ledger.core.domain.TransactionClassifier
import com.qmgrjx.ledger.core.domain.WalletIncome
import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.AccountLoanTerms
import com.qmgrjx.ledger.core.model.AccountProfile
import com.qmgrjx.ledger.core.model.AccountType
import com.qmgrjx.ledger.core.model.DebtDirection
import com.qmgrjx.ledger.core.model.DebtStatus
import com.qmgrjx.ledger.core.model.FxRate
import com.qmgrjx.ledger.core.model.InstallmentPlan
import com.qmgrjx.ledger.core.model.Ledger
import com.qmgrjx.ledger.core.model.MarketType
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.QuoteResult
import com.qmgrjx.ledger.core.model.RepaymentAmounts
import com.qmgrjx.ledger.core.model.TermDeposit
import com.qmgrjx.ledger.core.model.Transaction
import com.qmgrjx.ledger.core.model.TransactionDraft
import com.qmgrjx.ledger.core.model.TransactionSource
import com.qmgrjx.ledger.core.model.TransactionType
import com.qmgrjx.ledger.core.model.sharedCreditByAccount
import com.qmgrjx.ledger.core.network.FxRateProvider
import com.qmgrjx.ledger.core.network.QuoteRouter
import com.qmgrjx.ledger.core.security.CryptoBox
import java.io.ByteArrayOutputStream
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LedgerWriteTest {
    private lateinit var db: QLedgerDatabase
    private lateinit var engine: LedgerEngine
    private var ledgerId = 0L

    private fun finance(): Phase2FinanceEngine = Phase2FinanceEngine(
        db,
        engine,
        UserPreferencesRepository(InstrumentationRegistry.getInstrumentation().context),
        object : FxRateProvider {
            override suspend fun fetchRatesToCny() = Result.success(emptyList<FxRate>())
        },
        object : QuoteRouter {
            override suspend fun fetchQuotes(requests: Map<MarketType, List<String>>) =
                emptyMap<Pair<MarketType, String>, QuoteResult>()
        },
    )

    @Before
    fun setup() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().context
        db = Room.inMemoryDatabaseBuilder(context, QLedgerDatabase::class.java).build()
        engine = LedgerEngine(db, DatabaseSeeder(db, seedDemoData = false))
        ledgerId = engine.saveLedger(Ledger(name = "Test ledger"))
    }

    @After
    fun close() {
        db.close()
    }

    @Test
    fun savingAccountDetailsPreservesTransactionsPostedAfterTheFormOpened() = runBlocking {
        val form = createAccount(Money.fromMajor(100))
        engine.saveTransaction(expense(form.id))

        engine.saveAccount(form.copy(name = "New name"))

        val saved = requireNotNull(db.accountDao().getById(form.id))
        assertEquals("New name", saved.name)
        assertEquals(Money.fromMajor(90).scaled, saved.balanceScaled)
    }

    @Test
    fun savingADeletedTransactionDoesNotChangeBalance() = runBlocking {
        val account = createAccount(Money.fromMajor(100))
        val expense = expense(account.id)
        val saved = expense.copy(id = engine.saveTransaction(expense))
        engine.deleteTransaction(saved.id)

        assertTrue(runCatching { engine.saveTransaction(saved) }.isFailure)
        assertEquals(Money.fromMajor(100).scaled, db.accountDao().getById(account.id)?.balanceScaled)
        assertTrue(db.transactionDao().getAllOnce().isEmpty())
    }

    @Test
    fun transferWithMissingOrIdenticalTargetCannotDebitTheSource() = runBlocking {
        val account = createAccount(Money.fromMajor(100))
        val transfer = expense(account.id).copy(type = TransactionType.TRANSFER)

        for (invalidTarget in listOf(null, Long.MAX_VALUE, account.id)) {
            val rejected = runCatching {
                engine.saveTransaction(transfer.copy(targetAccountId = invalidTarget))
            }
            assertTrue("Accepted target $invalidTarget", rejected.isFailure)
            assertEquals(Money.fromMajor(100).scaled, db.accountDao().getById(account.id)?.balanceScaled)
            assertTrue(db.transactionDao().getAllOnce().isEmpty())
        }
    }

    @Test
    fun balanceOverflowRollsBackBothTransferLegs() = runBlocking {
        val source = createAccount(Money.fromMajor(100))
        val target = createAccount(Money(Long.MAX_VALUE))
        val transfer = expense(source.id).copy(
            type = TransactionType.TRANSFER,
            targetAccountId = target.id,
        )

        assertTrue(runCatching { engine.saveTransaction(transfer) }.isFailure)
        assertEquals(Money.fromMajor(100).scaled, db.accountDao().getById(source.id)?.balanceScaled)
        assertEquals(Long.MAX_VALUE, db.accountDao().getById(target.id)?.balanceScaled)
        assertTrue(db.transactionDao().getAllOnce().isEmpty())
    }

    @Test
    fun archiveRestoreAndCalibrationKeepTheirOwnFields() = runBlocking {
        val account = createAccount(Money.fromMajor(100))
        engine.saveTransaction(expense(account.id))
        engine.archiveAccount(account.id)
        engine.saveAccount(account.copy(name = "Archived name"))
        assertTrue(requireNotNull(db.accountDao().getById(account.id)).isArchived)
        engine.restoreAccount(account.id)
        engine.calibrateAccountBalance(account.id, ledgerId, Money.fromMajor(95))

        val saved = requireNotNull(db.accountDao().getById(account.id))
        assertEquals("Archived name", saved.name)
        assertEquals(false, saved.isArchived)
        assertEquals(Money.fromMajor(95).scaled, saved.balanceScaled)
        val adjustment = db.transactionDao().getAllOnce().single { it.type == TransactionType.BALANCE_ADJUSTMENT.name }
        assertEquals(Money.fromMajor(5).scaled, adjustment.accountAmountScaled)
    }

    @Test
    fun accountIdentityCanChangeUntilTheFirstReferenceAndIsRecheckedAtWriteTime() = runBlocking {
        val source = createAccount(Money.fromMajor(100))
        val account = createAccount(Money.ZERO)
        val isolatedId = engine.saveLedger(Ledger(name = "Private", isIsolatedAssets = true))
        assertTrue(engine.inspectAccountIdentity(account.id).canChange)
        assertTrue(runCatching { engine.saveAccount(account.copy(scopeLedgerId = ledgerId)) }.isFailure)
        val changed = account.copy(type = AccountType.E_WALLET, currencyCode = "USD", scopeLedgerId = isolatedId)
        engine.saveAccount(changed)
        assertEquals(changed, db.accountDao().getById(account.id)?.toDomain())
        engine.saveAccount(account)

        assertTrue(engine.inspectAccountIdentity(account.id).canChange)
        val transferId = engine.saveTransaction(expense(source.id).copy(
            type = TransactionType.TRANSFER, targetAccountId = account.id,
        ))
        engine.calibrateAccountBalance(account.id, ledgerId, Money.ZERO)
        val impact = engine.inspectAccountIdentity(account.id)
        assertEquals(2, impact.transactions)
        assertEquals(false, impact.hasBalance)
        assertEquals(false, impact.canChange)
        assertTrue(runCatching { engine.saveAccount(changed) }.isFailure)

        val edited = account.copy(profile = AccountProfile(alias = " Savings ", note = "Travel", displayGroup = "Daily"))
        engine.saveAccount(edited)
        assertEquals(edited.copy(profile = edited.profile.copy(alias = "Savings")), db.accountDao().getById(account.id)?.toDomain())
        assertEquals(account.id, db.transactionDao().getById(transferId)?.targetAccountId)
    }

    @Test
    fun captureRulesProtectAnAccountWithNoBalanceOrTransactions() = runBlocking {
        val account = createAccount(Money.ZERO)
        db.autoCaptureRuleDao().insert(AutoCaptureRuleEntity(
            name = "Test rule", packageFilter = "", keywordRegex = "coffee", targetFlowType = "EXPENSE",
            targetCategoryId = null, targetAccountId = account.id, targetLedgerId = ledgerId, priority = 0, isEnabled = true,
        ))

        val impact = engine.inspectAccountIdentity(account.id)
        assertEquals(0, impact.transactions)
        assertEquals(1, impact.otherReferences)
        assertEquals(false, impact.hasBalance)
        assertTrue(runCatching { engine.saveAccount(account.copy(currencyCode = "USD")) }.isFailure)
        assertEquals(account, db.accountDao().getById(account.id)?.toDomain())
    }

    @Test
    fun isolatedLedgerRejectsSharedAccountAndDuplicatePostingIsIdempotent() = runBlocking {
        val shared = createAccount(Money.fromMajor(100))
        val isolatedId = engine.saveLedger(Ledger(name = "Isolated ledger", isIsolatedAssets = true))
        val isolatedAccount = db.accountDao().getAllOnce().single { it.scopeLedgerId == isolatedId }
        assertEquals(ledgerId, engine.postingLedgerId(shared.id, isolatedId))
        assertEquals(isolatedId, engine.postingLedgerId(isolatedAccount.id, ledgerId))
        assertTrue(runCatching { engine.saveTransaction(expense(shared.id).copy(ledgerId = isolatedId)) }.isFailure)

        val first = expense(isolatedAccount.id).copy(ledgerId = isolatedId, dedupHash = "test-import")
        assertTrue(engine.saveTransaction(first) > 0L)
        assertEquals(LedgerEngine.DUPLICATE_TRANSACTION_ID, engine.saveTransaction(first))
        assertEquals(Money.fromMajor(100).scaled, db.accountDao().getById(shared.id)?.balanceScaled)
        assertEquals(Money.fromMajor(-10).scaled, db.accountDao().getById(isolatedAccount.id)?.balanceScaled)
        assertEquals(1, db.transactionDao().getAllOnce().size)
    }

    @Test
    fun simultaneousRefundsRespectTheOriginalCurrencyAndAccountBalance() = runBlocking {
        val account = createAccount(Money.fromMajor(1_000))
        val original = expense(account.id).copy(
            originalCurrency = "USD",
            originalAmount = Money.fromMajor(100),
            accountAmount = Money.fromMajor(700),
            exchangeRate = "7",
        )
        val id = engine.saveTransaction(original)
        val finance = finance()
        val outcomes = List(2) {
            async(Dispatchers.Default) { finance.postRefund(id, Money.fromMajor(60)) }
        }.awaitAll()

        assertEquals(1, outcomes.count { it.isSuccess })
        val refund = requireNotNull(db.transactionDao().getById(outcomes.single { it.isSuccess }.getOrThrow()))
        assertEquals("USD", refund.originalCurrency)
        assertEquals(Money.fromMajor(60).scaled, refund.originalAmountScaled)
        assertEquals(Money.fromMajor(420).scaled, refund.accountAmountScaled)
        assertEquals(Money.fromMajor(720).scaled, db.accountDao().getById(account.id)?.balanceScaled)
        assertTrue(runCatching { engine.deleteTransaction(id) }.isFailure)
        assertTrue(engine.saveTransaction(original.copy(id = id, note = "Updated note")) > 0L)
    }

    @Test
    fun encryptedBackupIsConsistentAndInvalidRestoreKeepsExistingRecords() = runBlocking {
        val account = createAccount(Money.fromMajor(1_000))
        val backup = WebDavBackupEngine(db, OkHttpClient(), Json)
        val passphrase = "test fixture"
        val writer = async(Dispatchers.Default) { repeat(20) { engine.saveTransaction(expense(account.id)) } }
        val (data, manifest) = backup.exportEncryptedLocal(passphrase)
        writer.await()
        backup.importEncryptedLocal(data, passphrase)

        assertEquals(manifest.transactionCount, db.transactionDao().getAllOnce().size)
        val expected = Money.fromMajor(1_000L - 10L * manifest.transactionCount)
        assertEquals(expected.scaled, db.accountDao().getById(account.id)?.balanceScaled)

        val json = GZIPInputStream(CryptoBox.decrypt(data, passphrase).inputStream())
            .bufferedReader().use { it.readText() }
        val payload = Json.decodeFromString<BackupPayload>(json)
        val badReference = payload.copy(accounts = payload.accounts.map { it.copy(scopeLedgerId = Long.MAX_VALUE) })
        for (invalid in listOf(payload.copy(formatVersion = 99), badReference)) {
            val incompatible = encryptBackup(invalid, passphrase)
            assertTrue(runCatching { backup.importEncryptedLocal(incompatible, passphrase) }.isFailure)
            assertEquals(expected.scaled, db.accountDao().getById(account.id)?.balanceScaled)
            assertEquals(manifest.transactionCount, db.transactionDao().getAllOnce().size)
        }
    }

    @Test
    fun accountProfilesSurviveNewBackupsAndOlderBackupsRestoreLoanPrincipal() = runBlocking {
        val terms = AccountLoanTerms(Money(998_765_432L), LocalDate.of(2025, 11, 25), 48, "3.85")
        val loan = Account(
            name = "Mortgage", type = AccountType.MORTGAGE, balance = Money(-876_543_219L),
            loanTerms = terms, profile = AccountProfile("Home", "Fixed rate", "Property", "Test bank"),
        ).let { it.copy(id = engine.saveAccount(it)) }
        val card = Account(
            name = "Credit card", type = AccountType.CREDIT_CARD, creditLimit = Money(222_222_223L),
            profile = AccountProfile(
                institution = "Test bank", cardLastFour = "0042", creditGroup = "Family",
                annualFee = Money(123_456L), annualFeeDay = "02-29",
            ),
        ).let { it.copy(id = engine.saveAccount(it)) }
        val backup = WebDavBackupEngine(db, OkHttpClient(), Json)
        val passphrase = "test fixture"
        val (data, _) = backup.exportEncryptedLocal(passphrase)
        backup.importEncryptedLocal(data, passphrase)
        assertEquals(loan, db.accountDao().getById(loan.id)?.toDomain())
        assertEquals(card, db.accountDao().getById(card.id)?.toDomain())

        val json = GZIPInputStream(CryptoBox.decrypt(data, passphrase).inputStream())
            .bufferedReader().use { it.readText() }
        val payload = Json.decodeFromString<BackupPayload>(json)
        assertEquals(terms.principal.scaled, payload.accounts.single { it.id == loan.id }.creditLimitScaled)
        val legacy = payload.copy(
            accounts = payload.accounts.map { it.copy(profile = AccountProfileDto(), loan = null) },
            statementRules = emptyList(),
        )
        backup.importEncryptedLocal(encryptBackup(legacy, passphrase), passphrase)
        assertEquals(
            loan.copy(loanTerms = AccountLoanTerms(principal = terms.principal), profile = AccountProfile()),
            db.accountDao().getById(loan.id)?.toDomain(),
        )
        assertEquals(card.copy(profile = AccountProfile()), db.accountDao().getById(card.id)?.toDomain())
    }

    @Test
    fun sharedCreditTracksRepaymentWithoutChangingTheOtherCardOrPostingAnnualFees() = runBlocking {
        val cash = createAccount(Money.fromMajor(500))
        val card = Account(
            name = "First", type = AccountType.CREDIT_CARD, balance = Money.fromMajor(-200),
            creditLimit = Money.fromMajor(1000),
            profile = AccountProfile(creditGroup = " Family ", annualFee = Money.fromMajor(120), annualFeeDay = "02-29"),
        )
        val first = engine.saveAccount(card)
        val second = engine.saveAccount(card.copy(name = "Second", balance = Money.fromMajor(-300)))
        suspend fun available() = sharedCreditByAccount(engine.observeAllAccounts().first()).getValue(second).usage.leftToSpend
        assertEquals(Money.fromMajor(500), available())
        assertTrue(db.transactionDao().getAllOnce().isEmpty())
        finance().repayCreditCard(cash.id, first, RepaymentAmounts(Money.fromMajor(70)), ledgerId, "group")
        assertEquals(Money.fromMajor(570), available())
        assertEquals(Money.fromMajor(-300).scaled, db.accountDao().getById(second)?.balanceScaled)
        val saved = checkNotNull(db.accountDao().getById(first)).toDomain()
        assertEquals("Family", saved.profile.creditGroup)
        engine.saveAccount(saved.copy(profile = saved.profile.copy(creditGroup = "")))
        assertEquals(Money.fromMajor(700), available())
        assertEquals(1, db.transactionDao().getAllOnce().size)
    }

    @Test
    fun changingStatementDaysKeepsHistoryAndSurvivesAnEncryptedRestore() = runBlocking {
        val card = Account(name = "Card", type = AccountType.CREDIT_CARD, billingDay = 5, repaymentDay = 23)
            .let { it.copy(id = engine.saveAccount(it)) }
        engine.saveAccount(card.copy(billingDay = 30, repaymentDay = 31))
        engine.saveAccount(card.copy(billingDay = 31, repaymentDay = 31))
        val rules = db.accountDao().getStatementRules(card.id)
        assertEquals(2, rules.size)
        assertEquals(listOf(5, 31), rules.map { it.billingDay })
        assertTrue(rules.last().startsEpochDay > LocalDate.now().toEpochDay())
        val backup = WebDavBackupEngine(db, OkHttpClient(), Json)
        val passphrase = "test fixture"
        val (bytes, _) = backup.exportEncryptedLocal(passphrase)
        backup.importEncryptedLocal(bytes, passphrase)
        assertEquals(rules, db.accountDao().getStatementRules(card.id))
    }

    @Test
    fun loanRepaymentSeparatesPrincipalInterestAndFeeAndIsIdempotent() = runBlocking {
        val cash = createAccount(Money.fromMajor(500))
        val loanId = engine.saveAccount(Account(name = "Loan", type = AccountType.LOAN, balance = Money.fromMajor(-100)))
        val service = finance()
        val amounts = RepaymentAmounts(Money.fromMajor(40), Money.fromMajor(3), Money.fromMajor(2))
        List(2) { async(Dispatchers.Default) { service.repayCreditCard(cash.id, loanId, amounts, ledgerId, "same-form") } }.awaitAll()
        val rows = db.transactionDao().getAllOnce().map { it.toDomain() }
        val repayment = rows.single { it.type == TransactionType.REPAYMENT }
        val interest = rows.single { it.type == TransactionType.EXPENSE }
        assertEquals(2, rows.size)
        assertEquals(Money.fromMajor(455).scaled, db.accountDao().getById(cash.id)?.balanceScaled)
        assertEquals(Money.fromMajor(-60).scaled, db.accountDao().getById(loanId)?.balanceScaled)
        assertEquals(repayment.id, interest.linkedTransactionId)
        assertEquals(Money.fromMajor(2), repayment.feeAmount)
        assertEquals(Money.fromMajor(3), interest.accountAmount)
        val totals = service.observeAccountStatement(loanId).first()?.summary?.loanRepayments
        assertEquals(Money.fromMajor(40), totals?.principal)
        assertEquals(Money.fromMajor(3), totals?.costsByCurrency?.get("CNY")?.interest)
        assertEquals(Money.fromMajor(2), totals?.costsByCurrency?.get("CNY")?.fee)
        assertTrue(runCatching { service.repayCreditCard(cash.id, loanId, RepaymentAmounts(Money.fromMajor(61)), ledgerId, "another") }.isFailure)
        assertTrue(runCatching { engine.deleteTransaction(interest.id) }.isFailure)
    }

    @Test
    fun debtRepaymentChecksCurrencyAndScopeAndKeepsTheCashRecordLinked() = runBlocking {
        val wallet = createAccount(Money.fromMajor(100))
        val usd = engine.saveAccount(Account(name = "USD bank", type = AccountType.BANK, currencyCode = "USD"))
        val isolated = engine.saveLedger(Ledger(name = "Other scope", isIsolatedAssets = true))
        val isolatedAccount = db.accountDao().getAllOnce().single { it.scopeLedgerId == isolated }
        val service = finance()
        service.createDebt(DebtDirection.BORROWED_IN, "Lender", wallet.id, ledgerId, Money.fromMajor(50), null)
        val debt = db.debtRecordDao().getAllOnce().single()
        assertEquals(Money.fromMajor(150).scaled, db.accountDao().getById(wallet.id)?.balanceScaled)
        for (invalid in listOf(usd, isolatedAccount.id)) {
            assertTrue(runCatching { service.recordDebtRepayment(debt.id, Money.fromMajor(10), invalid) }.isFailure)
            assertEquals(0L, db.debtRecordDao().getById(debt.id)?.repaidScaled)
        }
        repeat(2) { service.recordDebtRepayment(debt.id, Money.fromMajor(30), wallet.id, "same-form") }
        service.recordDebtRepayment(debt.id, Money.fromMajor(20), wallet.id, "last")
        assertEquals(Money.fromMajor(100).scaled, db.accountDao().getById(wallet.id)?.balanceScaled)
        assertEquals(DebtStatus.SETTLED.name, db.debtRecordDao().getById(debt.id)?.status)
        val rows = service.observeDebtTransactions(debt.id).first()
        assertEquals(listOf(TransactionType.LOAN_IN, TransactionType.LOAN_REPAY, TransactionType.LOAN_REPAY), rows.map { it.type })
        assertTrue(runCatching { engine.deleteTransaction(rows.first().id) }.isFailure)
    }

    @Test
    fun holdingTradeAndDividendPostCashInTheRecordedDirection() = runBlocking {
        val cash = createAccount(Money.fromMajor(100))
        val investment = engine.saveAccount(Account(name = "Portfolio", type = AccountType.INVESTMENT))
        val service = finance()
        service.buyHolding(investment, MarketType.CN_STOCK, "123456", "Holding", "2", "20", deductCashAccountId = cash.id, ledgerId = ledgerId)
        val holding = db.holdingDao().getAllOnce().single()
        assertEquals(Money.fromMajor(60).scaled, db.accountDao().getById(cash.id)?.balanceScaled)
        assertEquals(0L, db.accountDao().getById(investment)?.balanceScaled)
        service.sellHolding(holding.id, "1", "30", cash.id, ledgerId)
        service.recordDividend(holding.id, Money.fromMajor(3), cash.id, ledgerId)
        assertEquals(Money.fromMajor(93).scaled, db.accountDao().getById(cash.id)?.balanceScaled)
        val sale = db.transactionDao().getAllOnce().single { it.type == TransactionType.INVESTMENT_SELL.name }
        assertTrue(runCatching { engine.deleteTransaction(sale.id) }.isFailure)
    }

    @Test
    fun installmentPostsEachPeriodOnceAndOnlyCountsLinkedFeesAsNewExpenses() = runBlocking {
        val bank = createAccount(Money.fromMajor(1_000))
        val cardId = engine.saveAccount(Account(name = "Card", type = AccountType.CREDIT_CARD))
        val principal = Money(1_000_001L)
        val fee = Money.fromMajor(1)
        val original = engine.saveTransaction(expense(cardId).copy(
            type = TransactionType.INSTALLMENT_BUY, originalAmount = principal, accountAmount = principal,
        ))
        val firstDue = LocalDate.parse("2026-01-31").toEpochDay()
        val service = finance()
        val planId = service.createInstallmentPlan(InstallmentPlan(
            ledgerId = ledgerId, accountId = bank.id, title = "Test plan", totalPrincipal = principal, feePerPeriod = fee,
            totalPeriods = 3, startEpochDay = firstDue, nextDueEpochDay = firstDue, originalTransactionId = original,
        ))
        assertTrue(runCatching { engine.deleteTransaction(original) }.isFailure)
        val firstRace = List(2) { async(Dispatchers.Default) { service.postNextInstallmentPeriod(planId, 0) } }.awaitAll()
        assertEquals(1, firstRace.count { it })
        assertEquals(LocalDate.parse("2026-02-28").toEpochDay(), db.installmentPlanDao().getById(planId)?.nextDueEpochDay)
        assertTrue(service.postNextInstallmentPeriod(planId, 1))
        assertEquals(LocalDate.parse("2026-03-31").toEpochDay(), db.installmentPlanDao().getById(planId)?.nextDueEpochDay)
        assertTrue(service.postNextInstallmentPeriod(planId, 2))
        assertEquals(principal.scaled, db.installmentPlanDao().getById(planId)?.postedPrincipalScaled)
        assertEquals(0L, db.accountDao().getById(cardId)?.balanceScaled)
        val postings = db.transactionDao().getAllOnce().map { it.toDomain() }.filter { it.type == TransactionType.INSTALLMENT_PAY }
        assertEquals(principal.scaled, postings.sumOf { it.accountAmount.scaled })
        assertEquals(fee.scaled * 3, postings.sumOf { TransactionClassifier.bookedExpense(it).scaled })
        assertEquals(setOf(original), postings.map { it.linkedTransactionId }.toSet())
    }

    @Test
    fun unresolvedTransferDraftKeepsItsFeeAndOnlyPostsAfterBothAccountsAreKnown() = runBlocking {
        val bank = createAccount(Money.fromMajor(100))
        val destination = engine.saveAccount(Account(name = "Destination", type = AccountType.BANK))
        val prefs = UserPreferencesRepository(InstrumentationRegistry.getInstrumentation().context)
        val capture = CapturePipeline(db, engine, finance(), prefs)
        val base = capture.buildContext()
        val context = base.copy(autoCaptureSilent = false, prefs = base.prefs.copy(activeLedgerId = ledgerId))
        val draft = TransactionDraft(
            typeName = TransactionType.TRANSFER.name, amountScaled = Money.fromMajor(10).scaled,
            occurredAtEpochMs = 1_700_000_000_000L, suggestedAccountHint = bank.name, targetAccountHint = "Unmatched",
            sourceName = TransactionSource.AI_VOICE.name, dedupHash = "draft-transfer-fixture", feeScaled = Money.fromMajor(1).scaled,
        )
        assertEquals(CaptureResult.SAVED_AS_DRAFT, capture.submitDraft(draft, ctx = context))
        val pending = capture.observePendingDrafts().first().single()
        assertEquals(false, capture.confirmDraft(pending.id))
        assertEquals(Money.fromMajor(100).scaled, db.accountDao().getById(bank.id)?.balanceScaled)
        assertTrue(capture.confirmDraft(pending.id, overrideTargetAccountId = destination))
        assertEquals(Money.fromMajor(89).scaled, db.accountDao().getById(bank.id)?.balanceScaled)
        assertEquals(Money.fromMajor(10).scaled, db.accountDao().getById(destination)?.balanceScaled)
        assertTrue(capture.observePendingDrafts().first().isEmpty())
    }

    private fun operations(day: String = "2026-02-28") = AssetOperations(
        db, engine, Clock.fixed(Instant.parse("${day}T12:00:00Z"), ZoneOffset.UTC),
    )

    @Test
    fun depositSurvivesBackupAndPaysInterestExactlyOnceWithoutAddingPrincipal() = runBlocking {
        val bank = createAccount(Money.fromMajor(1200))
        val terms = TermDeposit(Money.fromMajor(1000), LocalDate.of(2026, 1, 31), 1, "2.4")
        operations().setDeposit(bank, terms)
        engine.saveAccount(bank.copy(name = "Renamed"))
        val backup = WebDavBackupEngine(db, OkHttpClient(), Json)
        val (data, _) = backup.exportEncryptedLocal("fixture-pass")
        backup.importEncryptedLocal(data, "fixture-pass")
        val current = checkNotNull(engine.observeAccount(bank.id).first())
        assertEquals(terms, current.deposit)
        assertTrue(runCatching { operations("2026-02-27").settleDeposit(current, ledgerId) }.isFailure)
        val results = List(2) {
            async(Dispatchers.Default) { runCatching { operations().settleDeposit(current, ledgerId) }.isSuccess }
        }.awaitAll()
        assertEquals(1, results.count { it })
        val settled = checkNotNull(engine.observeAccount(bank.id).first())
        assertEquals(Money.fromMajor(1202), settled.balance)
        assertEquals(null, settled.deposit)
        assertTrue(runCatching { operations().setDeposit(settled, terms) }.isFailure)
        assertEquals(Money.fromMajor(2).scaled, db.transactionDao().getAllOnce().single().accountAmountScaled)
    }

    @Test
    fun disposalArchivesAndTransfersOnlySaleValueAndProtectsBothLegs() = runBlocking {
        val cash = createAccount(Money.fromMajor(10))
        val asset = Account(name = "Vehicle", type = AccountType.FIXED_ASSET, balance = Money.fromMajor(1000))
            .let { it.copy(id = engine.saveAccount(it)) }
        val service = operations()
        val price = Money.fromMajor(750)
        val foreign = engine.saveAccount(Account(name = "USD", type = AccountType.BANK, currencyCode = "USD"))
        assertTrue(runCatching { service.dispose(asset, ledgerId, price, foreign) }.isFailure)
        assertTrue(db.transactionDao().getAllOnce().isEmpty())
        service.dispose(asset, ledgerId, price, cash.id)
        assertTrue(runCatching { service.dispose(asset, ledgerId, price, cash.id) }.isFailure)
        val closed = checkNotNull(engine.observeAccount(asset.id).first())
        assertTrue(closed.isArchived)
        assertEquals(Money.ZERO, closed.balance)
        assertEquals(Money.fromMajor(760), engine.observeAccount(cash.id).first()?.balance)
        val rows = db.transactionDao().getAllOnce()
        assertEquals(setOf("BALANCE_ADJUSTMENT", "TRANSFER"), rows.map { it.type }.toSet())
        for (row in rows) assertTrue(runCatching { engine.deleteTransaction(row.id) }.isFailure)
        val item = asset.copy(id = 0, name = "Used", type = AccountType.VALUABLE)
        val id = engine.saveAccount(item)
        service.dispose(item.copy(id = id), ledgerId, Money.ZERO, null)
        assertEquals(Money.ZERO, engine.observeAccount(id).first()?.balance)
        assertEquals(Money.fromMajor(760), engine.observeAccount(cash.id).first()?.balance)
    }

    @Test
    fun walletSyncDeduplicatesAndRollsBackAnEntireConflictingFile() = runBlocking {
        val wallet = Account(name = "Wallet", type = AccountType.E_WALLET)
            .let { it.copy(id = engine.saveAccount(it)) }
        val service = operations()
        val first = WalletIncome("a1", service.today(), Money(1234))
        assertEquals(1, service.syncIncome(wallet, ledgerId, listOf(first)))
        val current = checkNotNull(engine.observeAccount(wallet.id).first())
        assertEquals(0, service.syncIncome(current, ledgerId, listOf(first)))
        val new = first.copy(reference = "a2")
        assertTrue(runCatching {
            service.syncIncome(current, ledgerId, listOf(new, first.copy(amount = Money(3333))))
        }.isFailure)
        assertTrue(runCatching { service.syncIncome(current, ledgerId, listOf(new.copy(day = first.day.plusDays(1)))) }.isFailure)
        assertEquals(Money(1234), engine.observeAccount(wallet.id).first()?.balance)
        assertEquals(1, db.transactionDao().getAllOnce().size)
    }

    private fun encryptBackup(payload: BackupPayload, passphrase: String): ByteArray {
        val compressed = ByteArrayOutputStream().apply {
            GZIPOutputStream(this).use { it.write(Json.encodeToString(payload).encodeToByteArray()) }
        }.toByteArray()
        return CryptoBox.encrypt(compressed, passphrase)
    }

    private suspend fun createAccount(balance: Money): Account {
        val account = Account(name = "Test account", type = AccountType.BANK, balance = balance)
        return account.copy(id = engine.saveAccount(account))
    }

    private fun expense(accountId: Long): Transaction = Transaction(
        ledgerId = ledgerId,
        type = TransactionType.EXPENSE,
        accountId = accountId,
        originalAmount = Money.fromMajor(10),
        originalCurrency = "CNY",
        accountAmount = Money.fromMajor(10),
        occurredAtEpochMs = 1_700_000_000_000L,
    )
}
