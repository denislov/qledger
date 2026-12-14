package com.qmgrjx.ledger.core.domain

import com.qmgrjx.ledger.core.model.AccountType
import com.qmgrjx.ledger.core.model.validateCardTerms
import androidx.room.withTransaction
import com.qmgrjx.ledger.core.database.DatabaseSeeder
import com.qmgrjx.ledger.core.database.QLedgerDatabase
import com.qmgrjx.ledger.core.database.dao.TransactionDao
import com.qmgrjx.ledger.core.database.entity.FxRateEntity
import com.qmgrjx.ledger.core.database.entity.AccountEntity
import com.qmgrjx.ledger.core.database.entity.TagEntity
import com.qmgrjx.ledger.core.database.entity.TransactionTagCrossRef
import com.qmgrjx.ledger.core.database.entity.TransactionWithTags
import com.qmgrjx.ledger.core.database.mapper.toDomain
import com.qmgrjx.ledger.core.database.mapper.toEntity
import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.AccountIdentityImpact
import com.qmgrjx.ledger.core.model.AccountLoanTerms
import com.qmgrjx.ledger.core.model.Category
import com.qmgrjx.ledger.core.model.FxRate
import com.qmgrjx.ledger.core.model.Ledger
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.Tag
import com.qmgrjx.ledger.core.model.Transaction
import com.qmgrjx.ledger.core.model.TransactionDetail
import com.qmgrjx.ledger.core.model.TransactionSource
import com.qmgrjx.ledger.core.model.TransactionType
import com.qmgrjx.ledger.core.model.editingFields
import com.qmgrjx.ledger.core.model.hasStatementCycle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Atomic accounting engine and central repository for ledger entries.
 * Every write that affects balances runs inside a single Room @Transaction.
 */
@Singleton
class LedgerEngine @Inject constructor(
    private val db: QLedgerDatabase,
    private val seeder: DatabaseSeeder,
) {
    suspend fun ensureInitialized() {
        seeder.ensureSeeded()
    }

    fun observeLedgers(): Flow<List<Ledger>> =
        db.ledgerDao().observeActive().map { list -> list.map { it.toDomain() } }

    fun observeAccounts(): Flow<List<Account>> =
        db.accountDao().observeActive().map { list -> list.map { it.toDomain() } }

    fun observeAccount(accountId: Long): Flow<Account?> =
        db.accountDao().observeById(accountId).map { it?.toDomain() }

    /** Archived cards can still have outstanding shared debt. */
    fun observeAllAccounts(): Flow<List<Account>> =
        db.accountDao().observeAll().map { rows -> rows.map { it.toDomain() } }

    fun observeAccountsForLedger(ledger: Ledger): Flow<List<Account>> =
        observeAccounts().map { all ->
            if (ledger.isIsolatedAssets) {
                all.filter { it.scopeLedgerId == ledger.id }
            } else {
                all.filter { it.scopeLedgerId == null }
            }
        }

    suspend fun postingLedgerId(accountId: Long, preferredLedgerId: Long): Long {
        val account = checkNotNull(db.accountDao().getById(accountId)) { "账户已不存在" }
        require(!account.isArchived) { "请使用一个未归档的账户" }
        val ledgers = db.ledgerDao().getAllOnce().filterNot { it.isArchived }
        val ledger = if (account.scopeLedgerId != null) {
            ledgers.firstOrNull { it.id == account.scopeLedgerId && it.isIsolatedAssets }
        } else {
            ledgers.firstOrNull { it.id == preferredLedgerId && !it.isIsolatedAssets }
                ?: ledgers.firstOrNull { !it.isIsolatedAssets }
        }
        return checkNotNull(ledger) { "账户缺少可用账本" }.id
    }

    fun observeCategories(): Flow<List<Category>> =
        db.categoryDao().observeActive().map { list -> list.map { it.toDomain() } }

    fun observeTags(): Flow<List<Tag>> =
        db.tagDao().observeAll().map { list -> list.map { it.toDomain() } }

    fun observeFxRates(): Flow<List<FxRate>> =
        db.fxRateDao().observeAll().map { list -> list.map { it.toDomain() } }

    /** Lifetime totals for the profile banner, aggregated in SQLite instead of in memory. */
    fun observeLifetimeStats(): Flow<LifetimeStats> =
        db.transactionDao().observeLifetimeStats().map { stats ->
            LifetimeStats(
                transactionCount = stats.transactionCount,
                activeDays = stats.activeDays.coerceAtLeast(1),
            )
        }

    fun observeTransactions(
        ledgerId: Long,
        startMs: Long,
        endMs: Long,
    ): Flow<List<TransactionDetail>> = combine(
        db.transactionDao().observeByLedgerAndRange(ledgerId, startMs, endMs),
        observeLedgers(),
        observeAccounts(),
        observeCategories(),
    ) { rows, ledgers, accounts, categories ->
        val ledgerMap = ledgers.associateBy { it.id }
        val accountMap = accounts.associateBy { it.id }
        val categoryMap = categories.associateBy { it.id }

        rows.map { row ->
            val tx = row.transaction.toDomain()
            val cat = tx.categoryId?.let { categoryMap[it] }
            val parentCat = cat?.parentId?.let { categoryMap[it] }
            TransactionDetail(
                transaction = tx,
                ledger = ledgerMap[tx.ledgerId],
                account = accountMap[tx.accountId],
                targetAccount = tx.targetAccountId?.let { accountMap[it] },
                category = cat,
                parentCategory = parentCat,
                tags = row.tags.map { it.toDomain() },
            )
        }
    }

    fun searchTransactionsFts(
        ledgerId: Long,
        rawQuery: String,
    ): Flow<List<TransactionDetail>> {
        val cleaned = rawQuery.trim()
        val ftsTokens = cleaned
            .replace("\"", "")
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .joinToString(" ") { "\"$it*\"" }
            .ifBlank { "\"\"" }
        val likePattern = "%$cleaned%"

        return combine(
            db.transactionDao().searchByLedgerFts(ledgerId, ftsTokens, likePattern),
            observeLedgers(),
            observeAccounts(),
            observeCategories(),
        ) { rows, ledgers, accounts, categories ->
            val ledgerMap = ledgers.associateBy { it.id }
            val accountMap = accounts.associateBy { it.id }
            val categoryMap = categories.associateBy { it.id }
            rows.map { row ->
                val tx = row.transaction.toDomain()
                val cat = tx.categoryId?.let { categoryMap[it] }
                val parentCat = cat?.parentId?.let { categoryMap[it] }
                TransactionDetail(
                    transaction = tx,
                    ledger = ledgerMap[tx.ledgerId],
                    account = accountMap[tx.accountId],
                    targetAccount = tx.targetAccountId?.let { accountMap[it] },
                    category = cat,
                    parentCategory = parentCat,
                    tags = row.tags.map { it.toDomain() },
                )
            }
        }
    }

    fun observeAccountTransactions(
        accountId: Long,
        ledgerId: Long? = null,
        startMs: Long = Long.MIN_VALUE,
        endMs: Long = Long.MAX_VALUE,
        pageCount: Int? = null,
    ): Flow<AccountTransactionWindow> = db.invalidationTracker.createFlow(
        "transactions", "transaction_tag_xref", "tags", "accounts", "ledgers", "categories",
    ).map { readAccountTransactions(accountId, ledgerId, startMs, endMs, pageCount) }

    suspend fun readAccountTransactions(
        accountId: Long, ledgerId: Long?, startMs: Long, endMs: Long, pageCount: Int? = null,
    ): AccountTransactionWindow = db.withTransaction {
        val (rows, nextTime) = readAccountWindow(accountId, ledgerId, startMs, endMs, pageCount)
        val accounts = db.accountDao().getAllOnce().associate { it.id to it.toDomain() }
        val account = accounts[accountId] ?: return@withTransaction AccountTransactionWindow(emptyList())
        val ledgers = db.ledgerDao().getAllOnce().associate { it.id to it.toDomain() }
        val categories = db.categoryDao().getAllOnce().filterNot { it.isArchived }.associate { it.id to it.toDomain() }
        val balances = readAccountBalances(accountId, account.balance, rows.map {
            BalancePosition(it.transaction.occurredAtEpochMs, it.transaction.id)
        }).mapKeys { it.key.transactionId }
        val records = rows.map { row ->
            val tx = row.transaction.toDomain()
            val category = tx.categoryId?.let(categories::get)
            TransactionDetail(
                transaction = tx, ledger = ledgers[tx.ledgerId], account = accounts[tx.accountId],
                targetAccount = tx.targetAccountId?.let(accounts::get), category = category,
                parentCategory = category?.parentId?.let(categories::get), tags = row.tags.map { it.toDomain() },
            )
        }
        AccountTransactionWindow(records, nextTime, account, balances)
    }

    fun observeAccountStatistics(accountId: Long, ledgerId: Long?, startMs: Long, endMs: Long): Flow<List<Transaction>> =
        observeAccountReport(accountId, ledgerId, startMs, endMs, emptyList(), includeCurrent = false).map { it.transactions }

    fun observeAccountReport(
        accountId: Long, ledgerId: Long?, startMs: Long, endMs: Long, balanceCutoffs: List<Long>, includeCurrent: Boolean,
    ): Flow<AccountReport> = db.invalidationTracker.createFlow("accounts", "transactions").map {
        db.withTransaction {
            val dao = db.transactionDao()
            val records = dao.getAccountStatistics(accountId, ledgerId, startMs, endMs).map { it.toDomain() }
            val account = db.accountDao().getById(accountId)
            val now = System.currentTimeMillis()
            val earliest = if (balanceCutoffs.isEmpty()) null else dao.firstAccountPostingTime(accountId)
            val known = balanceCutoffs.filter { earliest != null && it >= earliest && it < now } +
                listOfNotNull(now.takeIf { includeCurrent && it in startMs until endMs })
            val balances = if (account == null) emptyMap() else readAccountBalances(
                accountId, Money(account.balanceScaled), known.map { BalancePosition(it) },
            ).mapKeys { it.key.epochMs }.toSortedMap()
            AccountReport(records, balances)
        }
    }

    private suspend fun readAccountBalances(
        accountId: Long, current: Money, positions: List<BalancePosition>,
    ): Map<BalancePosition, Money> {
        val oldest = positions.minOrNull() ?: return emptyMap()
        val movements = db.transactionDao().getAccountBalancePostings(accountId, oldest.epochMs, oldest.transactionId)
        return projectAccountBalances(current, movements.map { it.toChange(accountId) }, positions)
    }

    private suspend fun readAccountWindow(
        accountId: Long, ledgerId: Long?, startMs: Long, endMs: Long, pageCount: Int?,
    ): Pair<List<TransactionWithTags>, Long?> = db.withTransaction {
        val dao = db.transactionDao()
        if (pageCount == null) {
            return@withTransaction dao.getAccountPage(
                accountId, ledgerId, startMs, endMs, Long.MAX_VALUE, Long.MAX_VALUE, Int.MAX_VALUE,
            ) to null
        }
        val loaded = mutableListOf<TransactionWithTags>()
        var cursorTime = Long.MAX_VALUE
        var cursorId = Long.MAX_VALUE
        repeat(pageCount) { index ->
            val lastPage = index == pageCount - 1
            val limit = if (lastPage) ACCOUNT_PAGE_SIZE + 1 else ACCOUNT_PAGE_SIZE
            val page = dao.getAccountPage(accountId, ledgerId, startMs, endMs, cursorTime, cursorId, limit)
            loaded.addAll(if (page.size > ACCOUNT_PAGE_SIZE) page.take(ACCOUNT_PAGE_SIZE) else page)
            if (lastPage || page.size < ACCOUNT_PAGE_SIZE) {
                return@withTransaction loaded to page.getOrNull(ACCOUNT_PAGE_SIZE)?.transaction?.occurredAtEpochMs
            }
            cursorTime = page.last().transaction.occurredAtEpochMs
            cursorId = page.last().transaction.id
        }
        loaded to null
    }

    suspend fun getRecordedCategory(id: Long): Category? =
        db.categoryDao().getById(id)?.toDomain()

    suspend fun getTransactionWithTags(id: Long): Pair<Transaction, List<Tag>>? {
        val row = db.transactionDao().getWithTagsById(id) ?: return null
        return row.transaction.toDomain() to row.tags.map { it.toDomain() }
    }

    /**
     * Inserts a new transaction OR updates an existing one atomically with exact balance linkage.
     *
     * New rows carrying a `dedupHash` go through `insertIgnoringDuplicates`, so the unique index
     * decides whether this is a fresh record. Concurrent writers (accessibility capture, manual
     * entry, bill import) can therefore no longer both pass a "does it exist?" check and store
     * the same payment twice.
     *
     * @return the stored row id, or -1 when the row was rejected as an auto-capture duplicate.
     */
    suspend fun saveTransaction(
        transaction: Transaction,
        tagNames: List<String> = emptyList(),
    ): Long = db.withTransaction {
        val txDao = db.transactionDao()
        val previous = if (transaction.id > 0L) {
            checkNotNull(txDao.getById(transaction.id)?.toDomain()) { "这笔账单已不存在" }
        } else {
            null
        }
        val postingChanged = previous == null || !transaction.hasSamePostingAs(previous)
        if (previous?.isManagedFinancePosting() == true) {
            require(!postingChanged && previous.occurredAtEpochMs == transaction.occurredAtEpochMs &&
                previous.dedupHash == transaction.dedupHash && previous.source == transaction.source &&
                (!previous.isAccountReconciliation || previous.note == transaction.note)
            ) { "专项记录的金额、账户和日期须在对应业务中处理" }
        }
        if (previous != null && postingChanged) {
            require(!txDao.hasLinkedTransactions(previous.id)) { "这笔账单已有退款或关联记录，无法修改入账信息" }
            require(!db.installmentPlanDao().hasOriginalTransaction(previous.id)) { "这笔账单已经关联分期计划" }
            require(previous.linkedTransactionId == null) { "请先撤销这笔关联记录，再重新入账" }
        }

        val savedId = when {
            previous != null -> {
                check(txDao.update(transaction.toEntity()) == 1) { "这笔账单已不存在" }
                transaction.id
            }
            transaction.dedupHash != null -> {
                val insertedId = txDao.insertIgnoringDuplicates(transaction.toEntity())
                if (insertedId <= 0L) return@withTransaction DUPLICATE_TRANSACTION_ID
                insertedId
            }
            else -> txDao.insert(transaction.toEntity())
        }

        if (postingChanged) {
            validatePosting(transaction.copy(id = savedId), previous)
            previous?.let { reverseBalance(it) }
            BalanceDeltaCalculator.computeDeltas(transaction)
                .forEach { adjustAccountBalance(it.accountId, it.delta) }
        }
        attachTags(txDao, savedId, tagNames)
        savedId
    }

    private fun Transaction.hasSamePostingAs(previous: Transaction): Boolean =
        ledgerId == previous.ledgerId && type == previous.type && accountId == previous.accountId &&
            targetAccountId == previous.targetAccountId && originalAmount == previous.originalAmount &&
            originalCurrency == previous.originalCurrency && hasSameRateAs(previous) &&
            accountAmount == previous.accountAmount && targetAmount == previous.targetAmount &&
            feeAmount == previous.feeAmount && linkedTransactionId == previous.linkedTransactionId

    private fun Transaction.hasSameRateAs(previous: Transaction): Boolean =
        exchangeRate == previous.exchangeRate ||
            previous.exchangeRate.toBigDecimalOrNull()?.let { exchangeRate.toBigDecimalOrNull()?.compareTo(it) } == 0

    private suspend fun validatePosting(transaction: Transaction, previous: Transaction?) {
        val ledger = checkNotNull(db.ledgerDao().getById(transaction.ledgerId)) { "账本已不存在" }
        val sameLedger = previous?.ledgerId == ledger.id
        require(!ledger.isArchived || sameLedger) { "请使用一个未归档的账本" }
        val scopeId = ledger.id.takeIf { ledger.isIsolatedAssets }

        suspend fun checkAccount(id: Long, previousId: Long?) {
            val account = checkNotNull(db.accountDao().getById(id)) { "交易使用的账户已不存在" }
            // Keep existing historical relationships when editing a transaction.
            if (!sameLedger || id != previousId) {
                require(!account.isArchived) { "请使用一个未归档的账户" }
                require(account.scopeLedgerId == scopeId) { "账户不属于当前账本的资产范围" }
            }
        }

        if (transaction.type == TransactionType.TRANSFER || transaction.type == TransactionType.REPAYMENT) {
            require(transaction.targetAccountId != null) { "请选择转入或还款账户" }
        }
        if (transaction.type != TransactionType.BALANCE_ADJUSTMENT) {
            require(!transaction.originalAmount.isNegative && !transaction.accountAmount.isNegative &&
                transaction.targetAmount?.isNegative != true
            ) { "账单金额不能小于 0" }
        }
        require(transaction.accountId != transaction.targetAccountId) { "转出和转入账户必须不同" }
        checkAccount(transaction.accountId, previous?.accountId)
        transaction.targetAccountId?.let { checkAccount(it, previous?.targetAccountId) }
        transaction.linkedTransactionId?.let { linkedId ->
            require(linkedId != transaction.id && db.transactionDao().getById(linkedId) != null) {
                "关联的原账单已不存在"
            }
        }
        require(transaction.exchangeRate.toBigDecimalOrNull()?.signum() == 1) { "汇率必须为正数" }
    }

    private suspend fun reverseBalance(transaction: Transaction) {
        BalanceDeltaCalculator.invert(BalanceDeltaCalculator.computeDeltas(transaction))
            .forEach { adjustAccountBalance(it.accountId, it.delta) }
    }

    internal suspend fun adjustAccountBalance(accountId: Long, delta: Money) {
        check(db.accountDao().adjustBalance(accountId, delta.scaled) == 1) {
            "账户已不存在或余额超出可记录范围"
        }
    }

    private suspend fun attachTags(
        txDao: TransactionDao,
        transactionId: Long,
        tagNames: List<String>,
    ) {
        txDao.clearTags(transactionId)
        val normalizedNames = tagNames.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (normalizedNames.isEmpty()) return
        val tagDao = db.tagDao()
        val refs = normalizedNames.map { name ->
            val existingTag = tagDao.findByName(name)
            val tagId = existingTag?.id ?: tagDao.insert(TagEntity(name = name, colorArgb = 0xFF4F6D7AL))
            TransactionTagCrossRef(transactionId = transactionId, tagId = tagId)
        }
        txDao.insertTagCrossRefs(refs)
    }

    /**
     * Deletes a transaction and atomically reverses all affected account balances.
     */
    suspend fun deleteTransaction(transactionId: Long) = db.withTransaction {
        val txDao = db.transactionDao()
        val existing = txDao.getById(transactionId)?.toDomain() ?: return@withTransaction
        require(!existing.isAccountReconciliation) { "对账记录保留校准历史，可再次对账修正差额" }
        require(!existing.isManagedFinancePosting()) { "专项记录不能直接删除，请在对应业务中处理" }
        require(!txDao.hasLinkedTransactions(transactionId)) { "请先处理关联账单，再删除这笔账单" }
        require(!db.installmentPlanDao().hasOriginalTransaction(transactionId)) { "这笔账单已经关联分期计划" }
        reverseBalance(existing)
        txDao.deleteById(transactionId)
    }

    private fun Transaction.isManagedFinancePosting(): Boolean = dedupHash?.startsWith("asset-event:") == true || when (type) {
        TransactionType.LOAN_IN, TransactionType.LOAN_OUT, TransactionType.LOAN_COLLECT, TransactionType.LOAN_REPAY,
        TransactionType.INVESTMENT_BUY, TransactionType.INVESTMENT_SELL, TransactionType.INVESTMENT_DIVIDEND ->
            source == TransactionSource.MANUAL
        TransactionType.INSTALLMENT_PAY -> source == TransactionSource.RECURRING
        TransactionType.BALANCE_ADJUSTMENT -> isAccountReconciliation
        else -> dedupHash?.startsWith("credit-repayment:") == true
    }

    /**
     * Calibrates an account balance to [targetBalance] by posting an explicit BALANCE_ADJUSTMENT record.
     */
    suspend fun calibrateAccountBalance(
        accountId: Long,
        ledgerId: Long,
        targetBalance: Money,
        note: String = "余额校准",
    ) = db.withTransaction {
        val account = checkNotNull(db.accountDao().getById(accountId)?.toDomain()) { "账户已不存在" }
        val delta = targetBalance - account.balance
        if (delta.isZero) return@withTransaction

        postBalanceAdjustment(account, ledgerId, delta, System.currentTimeMillis(), note)
        Unit
    }

    suspend fun previewAccountReconciliation(
        accountId: Long, bankBalance: Money, cutoffMs: Long? = null, zone: ZoneId = ZoneId.systemDefault(),
    ): AccountReconciliation = db.withTransaction {
        val account = checkNotNull(db.accountDao().getById(accountId)?.toDomain()) { "账户已不存在" }
        val now = System.currentTimeMillis()
        accountReconciliation(account, bankBalance, cutoffMs ?: now, cutoffMs == null, now, zone)
    }

    suspend fun confirmAccountReconciliation(preview: AccountReconciliation, ledgerId: Long, requestId: String): Long? = db.withTransaction {
        val hash = "$RECONCILIATION_PREFIX${preview.accountId}:$requestId"
        val existing = db.transactionDao().findIdByDedupHash(hash)
        if (existing != null) return@withTransaction existing
        val account = checkNotNull(db.accountDao().getById(preview.accountId)?.toDomain()) { "账户已不存在" }
        val actual = accountReconciliation(account, preview.bankBalance, preview.cutoffMs, preview.capturedNow,
            System.currentTimeMillis(), preview.zone)
        require(actual == preview) { "账面余额已变化，请重新预览对账" }
        if (actual.difference.isZero) return@withTransaction null
        val timestamp = Instant.ofEpochMilli(actual.cutoffMs).atZone(actual.zone).toOffsetDateTime()
        val note = "余额对账 · 时点 $timestamp · 银行余额 ${actual.bankBalance.formatPlain(4)} ${actual.currency} · " +
            "校准前账面 ${actual.bookBalance.formatPlain(4)} ${actual.currency} · 差额 ${actual.difference.formatPlain(4)} ${actual.currency}"
        postBalanceAdjustment(account, ledgerId, actual.difference, actual.cutoffMs, note, hash)
    }

    private suspend fun accountReconciliation(
        account: Account, bankBalance: Money, cutoffMs: Long, observedNow: Boolean, now: Long, zone: ZoneId,
    ): AccountReconciliation {
        require(!account.isArchived) { "请使用未归档的账户对账" }
        require(cutoffMs <= now) { "请选择当前或过去的对账时点" }
        if (!observedNow) {
            val first = db.transactionDao().firstAccountPostingTime(account.id)
            require(first != null && cutoffMs >= first) { "该时点缺少可核对的流水，请选择较晚的时点" }
        }
        val cutoff = BalancePosition(cutoffMs)
        val book = checkNotNull(readAccountBalances(account.id, account.balance, listOf(cutoff))[cutoff]) { "该时点的余额超出可记录范围" }
        return AccountReconciliation(account.id, account.currencyCode, account.scopeLedgerId, cutoffMs, bankBalance, book, zone, observedNow)
    }

    private suspend fun postBalanceAdjustment(
        account: Account, ledgerId: Long, delta: Money, time: Long, note: String, hash: String? = null,
    ): Long = saveTransaction(
        Transaction(
            ledgerId = postingLedgerId(account.id, ledgerId), type = TransactionType.BALANCE_ADJUSTMENT, accountId = account.id,
            originalAmount = delta, originalCurrency = account.currencyCode, exchangeRate = "1.0000", accountAmount = delta,
            occurredAtEpochMs = time, note = note, dedupHash = hash,
        ),
    )

    suspend fun inspectAccountIdentity(accountId: Long): AccountIdentityImpact = db.withTransaction {
        val account = checkNotNull(db.accountDao().getById(accountId)) { "账户已不存在" }
        accountIdentityImpact(account)
    }

    private suspend fun accountIdentityImpact(account: AccountEntity): AccountIdentityImpact = AccountIdentityImpact(
        transactions = db.accountDao().countTransactions(account.id),
        otherReferences = db.accountDao().countOtherReferences(account.id),
        hasBalance = account.balanceScaled != 0L,
    )

    /** Saves opening balances for new accounts and profile details for existing accounts. */
    suspend fun saveAccount(account: Account): Long = db.withTransaction {
        val dao = db.accountDao()
        val current = if (account.id > 0L) checkNotNull(dao.getById(account.id)) { "账户已不存在" } else null
        // Only the dedicated deposit workflow can change a live contract.
        val candidate = normalizeAccount(account, current).copy(deposit = current?.toDomain()?.deposit)
        if (current != null) {
            val unchanged = current.type == candidate.type.name && current.currencyCode.equals(candidate.currencyCode, true) &&
                current.scopeLedgerId == candidate.scopeLedgerId
            if (!unchanged) {
                require(current.deposit == null) { "请先结算或取消定期存款" }
                require(accountIdentityImpact(current).canChange) { "账户已有余额或关联记录，无法变更类型、币种或归属账本" }
                validateAccountScope(candidate.scopeLedgerId)
            }
            dao.update(
                candidate.toEntity().copy(
                    balanceScaled = current.balanceScaled,
                    isArchived = current.isArchived,
                ),
            )
            saveStatementRules(current.toDomain(), candidate)
            account.id
        } else {
            validateAccountScope(candidate.scopeLedgerId)
            val id = dao.insert(candidate.toEntity())
            saveStatementRules(null, candidate.copy(id = id))
            id
        }
    }

    private suspend fun saveStatementRules(previous: Account?, candidate: Account, today: LocalDate = LocalDate.now()) {
        val dao = db.accountDao()
        if (previous == null || previous.type != candidate.type) {
            if (previous?.type?.hasStatementCycle == true) dao.clearStatementRules(candidate.id)
            if (candidate.type.hasStatementCycle) {
                dao.putStatementRules(listOf(candidate.statementRule(LocalDate.MIN).toEntity(candidate.id)))
            }
            return
        }
        if (!candidate.type.hasStatementCycle || previous.billingDay == candidate.billingDay &&
            previous.repaymentDay == candidate.repaymentDay
        ) return
        val history = dao.getStatementRules(candidate.id).map { it.toDomain() }
            .ifEmpty { listOf(previous.statementRule(LocalDate.MIN)) }
        val pending = history.lastOrNull { it.startsOn > today }
        val start = pending?.startsOn ?: CreditStatementSchedule(previous, history).windowFor(today).end.plusDays(1)
        dao.putStatementRules(listOf(history.first(), candidate.statementRule(start)).map { it.toEntity(candidate.id) })
    }

    private fun normalizeAccount(account: Account, current: AccountEntity?): Account {
        val fields = account.type.editingFields
        val billingDay = account.billingDay
        val repaymentDay = account.repaymentDay
        require(billingDay == null || billingDay in 1..31 || billingDay == current?.billingDay) { "账单日须为 1 至 31 日" }
        require(repaymentDay == null || repaymentDay in 1..31 || repaymentDay == current?.repaymentDay) { "还款日须为 1 至 31 日" }
        val terms = account.loanTerms.takeIf { fields.loan } ?: AccountLoanTerms()
        val profile = account.profile
        val card = account.type == AccountType.CREDIT_CARD
        val group = if (card) profile.creditGroup.trim() else ""
        val annualFee = profile.annualFee.takeIf { card }
        val feeDay = if (card) profile.annualFeeDay.trim() else ""
        validateCardTerms(card, account.creditLimit.scaled, group, annualFee?.scaled, feeDay)
        val lastFour = profile.cardLastFour.trim().takeIf { fields.cardLastFour }.orEmpty()
        require(lastFour.isEmpty() || lastFour.matches(Regex("[0-9]{4}"))) { "卡号末四位须为四位数字" }
        require(terms.termMonths?.let { it > 0 } != false) { "贷款期数须为正整数" }
        val annualInterest = terms.annualInterestPercent?.trim()?.takeIf { it.isNotEmpty() }
        require(annualInterest == null || (annualInterest.toBigDecimalOrNull()?.signum() ?: -1) >= 0) {
            "年利率须为非负数字"
        }
        val acquisitionCost = profile.acquisitionCost.takeIf { fields.acquisition }
        require(acquisitionCost?.isNegative != true) { "购置成本不能小于 0" }
        require(!terms.principal.isNegative || terms.principal.scaled == current?.loanTerms?.loanPrincipalScaled) {
            "贷款本金不能小于 0"
        }
        require(!account.creditLimit.isNegative || account.creditLimit.scaled == current?.creditLimitScaled) {
            "信用额度不能小于 0"
        }
        return account.copy(
            name = account.name.trim(),
            currencyCode = account.currencyCode.trim().uppercase(),
            creditLimit = when {
                fields.revolvingCredit -> account.creditLimit
                !fields.loan && current?.type == account.type.name -> Money(current.creditLimitScaled)
                else -> Money.ZERO
            },
            loanTerms = terms.copy(annualInterestPercent = annualInterest),
            profile = profile.copy(
                alias = profile.alias.trim(),
                note = profile.note.trim(),
                displayGroup = profile.displayGroup.trim(),
                institution = profile.institution.trim().takeIf { fields.institutionLabel != null }.orEmpty(),
                cardLastFour = lastFour,
                creditGroup = group,
                annualFee = annualFee,
                annualFeeDay = feeDay,
                expiresOn = profile.expiresOn.takeIf { fields.expiration },
                acquiredOn = profile.acquiredOn.takeIf { fields.acquisition },
                acquisitionCost = acquisitionCost,
            ),
        )
    }

    private suspend fun validateAccountScope(scopeLedgerId: Long?) {
        if (scopeLedgerId == null) return
        val ledger = db.ledgerDao().getById(scopeLedgerId)
        require(ledger != null && ledger.isIsolatedAssets && !ledger.isArchived) { "账户需要归属有效的独立账本" }
    }

    suspend fun archiveAccount(accountId: Long) {
        db.accountDao().setArchived(accountId, archived = true)
    }

    suspend fun restoreAccount(accountId: Long) {
        db.accountDao().setArchived(accountId, archived = false)
    }

    suspend fun saveLedger(ledger: Ledger): Long = db.withTransaction {
        val id = if (ledger.id > 0L) {
            db.ledgerDao().update(ledger.toEntity())
            ledger.id
        } else {
            db.ledgerDao().insert(ledger.toEntity())
        }
        // If newly created isolated ledger has no accounts yet, create a default account for smooth UX
        if (ledger.id == 0L && ledger.isIsolatedAssets) {
            db.accountDao().insert(
                Account(
                    name = "${ledger.name}专用账户",
                    type = AccountType.BANK,
                    currencyCode = ledger.defaultCurrency,
                    scopeLedgerId = id,
                    includeInNetWorth = false,
                    icon = "work",
                    colorArgb = 0xFF546E7AL,
                ).toEntity(),
            )
        }
        id
    }

    suspend fun upsertFxRate(baseCurrency: String, quoteCurrency: String, rateDecimal: String) {
        db.fxRateDao().upsert(
            FxRateEntity(
                baseCurrency = baseCurrency.uppercase(),
                quoteCurrency = quoteCurrency.uppercase(),
                rateDecimal = rateDecimal.trim(),
                updatedAtMs = System.currentTimeMillis(),
            ),
        )
    }

    companion object {
        private const val ACCOUNT_PAGE_SIZE = 80
        /** Returned by [saveTransaction] when the unique dedup index rejected the row. */
        const val DUPLICATE_TRANSACTION_ID: Long = -1L
    }
}

data class AccountTransactionWindow(
    val records: List<TransactionDetail>, val nextRecordTime: Long? = null, val account: Account? = null,
    val balancesAfter: Map<Long, Money> = emptyMap(),
) {
    val hasMore: Boolean get() = nextRecordTime != null
}


data class AccountReport(val transactions: List<Transaction>, val balances: Map<Long, Money>)

@ConsistentCopyVisibility
data class AccountReconciliation internal constructor(
    val accountId: Long, val currency: String, val scopeLedgerId: Long?, val cutoffMs: Long,
    val bankBalance: Money, val bookBalance: Money, val zone: ZoneId, internal val capturedNow: Boolean,
) {
    val difference: Money = try {
        bankBalance - bookBalance
    } catch (error: ArithmeticException) {
        throw IllegalArgumentException("余额差额超出可记录范围", error)
    }
}
