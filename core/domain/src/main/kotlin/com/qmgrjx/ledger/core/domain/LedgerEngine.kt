package com.qmgrjx.ledger.core.domain

import androidx.room.withTransaction
import com.qmgrjx.ledger.core.database.DatabaseSeeder
import com.qmgrjx.ledger.core.database.QLedgerDatabase
import com.qmgrjx.ledger.core.database.dao.TransactionDao
import com.qmgrjx.ledger.core.database.entity.FxRateEntity
import com.qmgrjx.ledger.core.database.entity.TagEntity
import com.qmgrjx.ledger.core.database.entity.TransactionTagCrossRef
import com.qmgrjx.ledger.core.database.mapper.toDomain
import com.qmgrjx.ledger.core.database.mapper.toEntity
import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.Category
import com.qmgrjx.ledger.core.model.FxRate
import com.qmgrjx.ledger.core.model.Ledger
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.Tag
import com.qmgrjx.ledger.core.model.Transaction
import com.qmgrjx.ledger.core.model.TransactionDetail
import com.qmgrjx.ledger.core.model.TransactionType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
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

    /**
     * Accounts the user has put away. They stop counting towards 净资产 but keep their records,
     * so the assets screen must still be able to show and restore them.
     */
    fun observeArchivedAccounts(): Flow<List<Account>> =
        db.accountDao().observeAll().map { list ->
            list.map { it.toDomain() }.filter { it.isArchived }
        }

    fun observeAccountsForLedger(ledger: Ledger): Flow<List<Account>> =
        observeAccounts().map { all ->
            if (ledger.isIsolatedAssets) {
                all.filter { it.scopeLedgerId == ledger.id }
            } else {
                all.filter { it.scopeLedgerId == null }
            }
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

    fun observeAccountTransactions(accountId: Long): Flow<List<TransactionDetail>> = combine(
        db.transactionDao().observeByAccount(accountId),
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
        val accountDao = db.accountDao()

        if (transaction.id <= 0L && transaction.dedupHash != null) {
            val insertedId = txDao.insertIgnoringDuplicates(transaction.toEntity())
            if (insertedId <= 0L) return@withTransaction DUPLICATE_TRANSACTION_ID

            BalanceDeltaCalculator.computeDeltas(transaction)
                .forEach { accountDao.adjustBalance(it.accountId, it.delta.scaled) }
            attachTags(txDao, insertedId, tagNames)
            return@withTransaction insertedId
        }

        val savedId = if (transaction.id > 0L) {
            val existing = txDao.getById(transaction.id)?.toDomain()
            if (existing != null) {
                // Reverse previous balance impact before applying updated impact
                BalanceDeltaCalculator.invert(BalanceDeltaCalculator.computeDeltas(existing))
                    .forEach { accountDao.adjustBalance(it.accountId, it.delta.scaled) }
            }
            txDao.update(transaction.toEntity())
            transaction.id
        } else {
            txDao.insert(transaction.toEntity())
        }

        // Apply new balance impact
        BalanceDeltaCalculator.computeDeltas(transaction)
            .forEach { accountDao.adjustBalance(it.accountId, it.delta.scaled) }

        attachTags(txDao, savedId, tagNames)
        savedId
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
        BalanceDeltaCalculator.invert(BalanceDeltaCalculator.computeDeltas(existing))
            .forEach { db.accountDao().adjustBalance(it.accountId, it.delta.scaled) }
        txDao.deleteById(transactionId)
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
        val account = db.accountDao().getById(accountId)?.toDomain() ?: return@withTransaction
        val delta = targetBalance - account.balance
        if (delta.isZero) return@withTransaction

        val adjustment = Transaction(
            ledgerId = account.scopeLedgerId ?: ledgerId,
            type = TransactionType.BALANCE_ADJUSTMENT,
            accountId = accountId,
            originalAmount = delta,
            originalCurrency = account.currencyCode,
            exchangeRate = "1.0000",
            accountAmount = delta,
            occurredAtEpochMs = System.currentTimeMillis(),
            note = note,
        )
        saveTransaction(adjustment)
    }

    suspend fun saveAccount(account: Account): Long = db.withTransaction {
        if (account.id > 0L) {
            db.accountDao().update(account.toEntity())
            account.id
        } else {
            db.accountDao().insert(account.toEntity())
        }
    }

    suspend fun archiveAccount(accountId: Long) = db.withTransaction {
        val entity = db.accountDao().getById(accountId) ?: return@withTransaction
        db.accountDao().update(entity.copy(isArchived = true))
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
                    type = com.qmgrjx.ledger.core.model.AccountType.BANK,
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
        /** Returned by [saveTransaction] when the unique dedup index rejected the row. */
        const val DUPLICATE_TRANSACTION_ID: Long = -1L
    }
}
