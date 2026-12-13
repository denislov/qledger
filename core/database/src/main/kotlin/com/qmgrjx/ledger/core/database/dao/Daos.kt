package com.qmgrjx.ledger.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.qmgrjx.ledger.core.database.entity.AccountEntity
import com.qmgrjx.ledger.core.database.entity.AccountStatementRuleEntity
import com.qmgrjx.ledger.core.database.entity.CategoryEntity
import com.qmgrjx.ledger.core.database.entity.FxRateEntity
import com.qmgrjx.ledger.core.database.entity.LedgerEntity
import com.qmgrjx.ledger.core.database.entity.NetWorthSnapshotEntity
import com.qmgrjx.ledger.core.database.entity.TagEntity
import com.qmgrjx.ledger.core.database.entity.TransactionEntity
import com.qmgrjx.ledger.core.database.entity.TransactionTagCrossRef
import com.qmgrjx.ledger.core.database.entity.TransactionWithTags
import kotlinx.coroutines.flow.Flow

data class TransactionLifetimeStats(
    val transactionCount: Int,
    val activeDays: Int,
)

data class AccountBalancePosting(
    val id: Long,
    val occurredAtEpochMs: Long,
    val type: String,
    val accountId: Long,
    val targetAccountId: Long?,
    val accountAmountScaled: Long,
    val targetAmountScaled: Long?,
    val feeAmountScaled: Long,
)

@Dao
interface LedgerDao {
    @Query("SELECT * FROM ledgers WHERE isArchived = 0 ORDER BY sortOrder ASC, id ASC")
    fun observeActive(): Flow<List<LedgerEntity>>

    @Query("SELECT * FROM ledgers ORDER BY sortOrder ASC, id ASC")
    fun observeAll(): Flow<List<LedgerEntity>>

    @Query("SELECT * FROM ledgers WHERE id = :id")
    suspend fun getById(id: Long): LedgerEntity?

    @Query("SELECT COUNT(*) FROM ledgers")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: LedgerEntity): Long

    @Query("SELECT * FROM ledgers ORDER BY sortOrder ASC, id ASC")
    suspend fun getAllOnce(): List<LedgerEntity>

    @Query("DELETE FROM ledgers")
    suspend fun deleteAll()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<LedgerEntity>)

    @Update
    suspend fun update(entity: LedgerEntity)
}

@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts WHERE isArchived = 0 ORDER BY sortOrder ASC, id ASC")
    fun observeActive(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts ORDER BY sortOrder ASC, id ASC")
    fun observeAll(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts WHERE id = :id")
    suspend fun getById(id: Long): AccountEntity?

    @Query("SELECT * FROM accounts WHERE id = :id")
    fun observeById(id: Long): Flow<AccountEntity?>

    @Query("SELECT * FROM account_statement_rules WHERE accountId = :id ORDER BY startsEpochDay")
    suspend fun getStatementRules(id: Long): List<AccountStatementRuleEntity>

    @Query("SELECT * FROM account_statement_rules ORDER BY accountId, startsEpochDay")
    suspend fun getAllStatementRules(): List<AccountStatementRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putStatementRules(rules: List<AccountStatementRuleEntity>)

    @Query("DELETE FROM account_statement_rules WHERE accountId = :id")
    suspend fun clearStatementRules(id: Long)

    @Query("SELECT COUNT(*) FROM transactions WHERE accountId = :id OR targetAccountId = :id")
    suspend fun countTransactions(id: Long): Int

    @Query(
        """
        SELECT
          (SELECT COUNT(*) FROM holdings WHERE accountId = :id) +
          (SELECT COUNT(*) FROM recurring_rules WHERE accountId = :id OR targetAccountId = :id) +
          (SELECT COUNT(*) FROM debt_records WHERE accountId = :id) +
          (SELECT COUNT(*) FROM installment_plans WHERE accountId = :id) +
          (SELECT COUNT(*) FROM auto_capture_rules WHERE targetAccountId = :id) +
          (SELECT COUNT(*) FROM pending_drafts WHERE suggestedAccountId = :id OR suggestedTargetAccountId = :id) +
          (SELECT COUNT(*) FROM loan_plan_revisions WHERE accountId = :id)
        """,
    )
    suspend fun countOtherReferences(id: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: AccountEntity): Long

    @Update
    suspend fun update(entity: AccountEntity)

    @Query("UPDATE accounts SET isArchived = :archived WHERE id = :accountId")
    suspend fun setArchived(accountId: Long, archived: Boolean)

    @Query(
        """
        UPDATE accounts SET balanceScaled = balanceScaled + :deltaScaled
        WHERE id = :accountId AND typeof(balanceScaled + :deltaScaled) = 'integer'
        """,
    )
    suspend fun adjustBalance(accountId: Long, deltaScaled: Long): Int

    @Query("SELECT * FROM accounts ORDER BY sortOrder ASC, id ASC")
    suspend fun getAllOnce(): List<AccountEntity>

    @Query("DELETE FROM accounts")
    suspend fun deleteAll()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<AccountEntity>)

    @Query("UPDATE accounts SET balanceScaled = :newBalanceScaled WHERE id = :accountId")
    suspend fun setBalance(accountId: Long, newBalanceScaled: Long)
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories WHERE isArchived = 0 ORDER BY sortOrder ASC, id ASC")
    fun observeActive(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE flowType = :flowType AND isArchived = 0 ORDER BY sortOrder ASC, id ASC")
    fun observeByFlowType(flowType: String): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE id = :id")
    suspend fun getById(id: Long): CategoryEntity?

    @Query("SELECT COUNT(*) FROM categories")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: CategoryEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<CategoryEntity>): List<Long>

    @Query("SELECT * FROM categories ORDER BY sortOrder ASC, id ASC")
    suspend fun getAllOnce(): List<CategoryEntity>

    @Query("DELETE FROM categories")
    suspend fun deleteAll()

    @Update
    suspend fun update(entity: CategoryEntity)
}

@Dao
interface TagDao {
    @Query("SELECT * FROM tags ORDER BY name ASC")
    fun observeAll(): Flow<List<TagEntity>>

    @Query("SELECT * FROM tags WHERE name = :name LIMIT 1")
    suspend fun findByName(name: String): TagEntity?

    @Query("SELECT * FROM tags ORDER BY name ASC")
    suspend fun getAllOnce(): List<TagEntity>

    @Query("DELETE FROM tags")
    suspend fun deleteAll()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<TagEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entity: TagEntity): Long
}

const val ACCOUNT_PAGE_SQL = """
        SELECT * FROM transactions
        WHERE (accountId = :accountId OR targetAccountId = :accountId)
          AND (:ledgerId IS NULL OR ledgerId = :ledgerId)
          AND occurredAtEpochMs >= :startMs AND occurredAtEpochMs < :endMs
          AND (occurredAtEpochMs < :beforeMs OR (occurredAtEpochMs = :beforeMs AND id < :beforeId))
        ORDER BY occurredAtEpochMs DESC, id DESC
        LIMIT :limit
        """

@Dao
interface TransactionDao {
    @Transaction
    @Query(
        """
        SELECT * FROM transactions
        WHERE ledgerId = :ledgerId
          AND occurredAtEpochMs >= :startMs
          AND occurredAtEpochMs < :endMs
        ORDER BY occurredAtEpochMs DESC, id DESC
        """,
    )
    fun observeByLedgerAndRange(
        ledgerId: Long,
        startMs: Long,
        endMs: Long,
    ): Flow<List<TransactionWithTags>>

    @Transaction
    @Query(ACCOUNT_PAGE_SQL)
    suspend fun getAccountPage(
        accountId: Long,
        ledgerId: Long?,
        startMs: Long,
        endMs: Long,
        beforeMs: Long,
        beforeId: Long,
        limit: Int,
    ): List<TransactionWithTags>

    @Query(
        """
        SELECT * FROM transactions
        WHERE (accountId = :accountId OR targetAccountId = :accountId)
          AND (:ledgerId IS NULL OR ledgerId = :ledgerId)
          AND occurredAtEpochMs >= :startMs AND occurredAtEpochMs < :endMs
        """,
    )
    suspend fun getAccountStatistics(accountId: Long, ledgerId: Long?, startMs: Long, endMs: Long): List<TransactionEntity>

    @Query(
        """
        SELECT id, occurredAtEpochMs, type, accountId, targetAccountId, accountAmountScaled, targetAmountScaled, feeAmountScaled
        FROM transactions
        WHERE (accountId = :accountId OR targetAccountId = :accountId) AND occurredAtEpochMs >= :sinceMs
          AND (occurredAtEpochMs > :sinceMs OR id >= :sinceId)
        ORDER BY occurredAtEpochMs DESC, id DESC
        """,
    )
    suspend fun getAccountBalancePostings(accountId: Long, sinceMs: Long, sinceId: Long): List<AccountBalancePosting>

    @Query("SELECT MIN(occurredAtEpochMs) FROM transactions WHERE accountId = :accountId OR targetAccountId = :accountId")
    suspend fun firstAccountPostingTime(accountId: Long): Long?

    @Transaction
    @Query(
        """
        SELECT * FROM transactions
        WHERE ledgerId = :ledgerId
          AND (
              id IN (SELECT rowid FROM transactions_fts WHERE transactions_fts MATCH :ftsQuery)
              OR merchant LIKE :likePattern
              OR note LIKE :likePattern
              OR member LIKE :likePattern
              OR project LIKE :likePattern
          )
        ORDER BY occurredAtEpochMs DESC, id DESC
        LIMIT 200
        """,
    )
    fun searchByLedgerFts(
        ledgerId: Long,
        ftsQuery: String,
        likePattern: String,
    ): Flow<List<TransactionWithTags>>

    @Transaction
    @Query("SELECT * FROM transactions ORDER BY occurredAtEpochMs DESC, id DESC")
    fun observeAll(): Flow<List<TransactionWithTags>>

    @Transaction
    @Query(
        """
        SELECT * FROM transactions
        WHERE type = 'REIMBURSE_EXPENSE'
          AND reimbursementStatus IN ('PENDING', 'PARTIAL')
        ORDER BY occurredAtEpochMs DESC, id DESC
        """,
    )
    fun observePendingReimbursements(): Flow<List<TransactionWithTags>>

    @Query(
        """
        SELECT COALESCE(SUM(accountAmountScaled), 0)
        FROM transactions
        WHERE type = 'REFUND' AND linkedTransactionId = :originalTxId
        """,
    )
    suspend fun getRefundedScaledFor(originalTxId: Long): Long

    @Query("SELECT EXISTS(SELECT 1 FROM transactions WHERE linkedTransactionId = :transactionId)")
    suspend fun hasLinkedTransactions(transactionId: Long): Boolean

    @Query("SELECT COUNT(*) FROM transactions WHERE dedupHash = :hash")
    suspend fun countByDedupHash(hash: String): Int

    @Query("SELECT id FROM transactions WHERE dedupHash = :hash")
    suspend fun findIdByDedupHash(hash: String): Long?

    @Query("SELECT * FROM transactions WHERE dedupHash LIKE 'debt:' || :debtId || ':%' ORDER BY occurredAtEpochMs, id")
    fun observeDebtPostings(debtId: Long): Flow<List<TransactionEntity>>

    /**
     * Cheap totals for the profile banner. Aggregating in SQL avoids materialising every
     * transaction plus its ledger/account/category/tag joins just to show two numbers.
     */
    @Query(
        """
        SELECT
            COUNT(*) AS transactionCount,
            COUNT(DISTINCT date(occurredAtEpochMs / 1000, 'unixepoch', 'localtime')) AS activeDays
        FROM transactions
        """,
    )
    fun observeLifetimeStats(): Flow<TransactionLifetimeStats>

    @Query(
        """
        SELECT * FROM transactions
        WHERE (accountId = :accountId OR targetAccountId = :accountId)
        UNION ALL
        SELECT * FROM transactions
        WHERE :includeLoanCosts = 1 AND dedupHash GLOB 'credit-repayment:*:interest'
          AND accountId != :accountId AND targetAccountId IS NULL
          AND linkedTransactionId IN (SELECT id FROM transactions WHERE targetAccountId = :accountId AND type = 'REPAYMENT')
        ORDER BY occurredAtEpochMs, id
        """,
    )
    suspend fun getStatementTransactions(accountId: Long, includeLoanCosts: Boolean): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE type = 'INSTALLMENT_BUY' ORDER BY occurredAtEpochMs DESC, id DESC")
    fun observeInstallmentPurchases(): Flow<List<TransactionEntity>>

    @Query(
        """
        SELECT COUNT(*) FROM transactions
        WHERE type = :type
          AND accountId = :accountId
          AND originalAmountScaled = :amountScaled
          AND occurredAtEpochMs BETWEEN :minMs AND :maxMs
        """,
    )
    suspend fun countFuzzyDuplicate(
        type: String,
        accountId: Long,
        amountScaled: Long,
        minMs: Long,
        maxMs: Long,
    ): Int

    /**
     * Atomic auto-capture insert.
     *
     * Returns -1 when the unique `dedupHash` index rejected the row, which lets callers tell
     * "already captured" apart from "newly stored" without a check-then-write race.
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnoringDuplicates(entity: TransactionEntity): Long

    @Query("SELECT * FROM transactions ORDER BY occurredAtEpochMs DESC, id DESC")
    suspend fun getAllOnce(): List<TransactionEntity>

    @Query("SELECT * FROM transaction_tag_xref")
    suspend fun getAllTagCrossRefsOnce(): List<TransactionTagCrossRef>

    @Query("DELETE FROM transactions")
    suspend fun deleteAll()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<TransactionEntity>)

    @Query("UPDATE transactions SET reimbursementStatus = :status WHERE id = :id")
    suspend fun updateReimbursementStatus(id: Long, status: String)

    @Transaction
    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun getWithTagsById(id: Long): TransactionWithTags?

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun getById(id: Long): TransactionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: TransactionEntity): Long

    @Update
    suspend fun update(entity: TransactionEntity): Int

    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTagCrossRefs(refs: List<TransactionTagCrossRef>)

    @Query("DELETE FROM transaction_tag_xref WHERE transactionId = :transactionId")
    suspend fun clearTags(transactionId: Long)
}

@Dao
interface FxRateDao {
    @Query("SELECT * FROM fx_rates ORDER BY baseCurrency ASC, quoteCurrency ASC")
    fun observeAll(): Flow<List<FxRateEntity>>

    @Query("SELECT * FROM fx_rates ORDER BY baseCurrency ASC, quoteCurrency ASC")
    suspend fun getAllOnce(): List<FxRateEntity>

    @Query("SELECT * FROM fx_rates WHERE baseCurrency = :base AND quoteCurrency = :quote LIMIT 1")
    suspend fun getRate(base: String, quote: String): FxRateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<FxRateEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: FxRateEntity)
}

@Dao
interface NetWorthSnapshotDao {
    @Query("SELECT * FROM net_worth_snapshots ORDER BY dateEpochDay ASC")
    fun observeAll(): Flow<List<NetWorthSnapshotEntity>>

    @Query("SELECT * FROM net_worth_snapshots ORDER BY dateEpochDay ASC")
    suspend fun getAllOnce(): List<NetWorthSnapshotEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: NetWorthSnapshotEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<NetWorthSnapshotEntity>)
}
