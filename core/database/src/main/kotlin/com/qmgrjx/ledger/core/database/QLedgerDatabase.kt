package com.qmgrjx.ledger.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import com.qmgrjx.ledger.core.database.dao.AccountDao
import com.qmgrjx.ledger.core.database.dao.AutoCaptureRuleDao
import com.qmgrjx.ledger.core.database.dao.BudgetDao
import com.qmgrjx.ledger.core.database.dao.CategoryDao
import com.qmgrjx.ledger.core.database.dao.DebtRecordDao
import com.qmgrjx.ledger.core.database.dao.FxRateDao
import com.qmgrjx.ledger.core.database.dao.HoldingDao
import com.qmgrjx.ledger.core.database.dao.InstallmentPlanDao
import com.qmgrjx.ledger.core.database.dao.LedgerDao
import com.qmgrjx.ledger.core.database.dao.LoanPlanDao
import com.qmgrjx.ledger.core.database.dao.NetWorthSnapshotDao
import com.qmgrjx.ledger.core.database.dao.PendingDraftDao
import com.qmgrjx.ledger.core.database.dao.RecurringRuleDao
import com.qmgrjx.ledger.core.database.dao.TagDao
import com.qmgrjx.ledger.core.database.dao.TransactionDao
import com.qmgrjx.ledger.core.database.entity.AccountEntity
import com.qmgrjx.ledger.core.database.entity.AccountStatementRuleEntity
import com.qmgrjx.ledger.core.database.entity.AutoCaptureRuleEntity
import com.qmgrjx.ledger.core.database.entity.BudgetEntity
import com.qmgrjx.ledger.core.database.entity.CategoryEntity
import com.qmgrjx.ledger.core.database.entity.DebtRecordEntity
import com.qmgrjx.ledger.core.database.entity.FxRateEntity
import com.qmgrjx.ledger.core.database.entity.HoldingEntity
import com.qmgrjx.ledger.core.database.entity.InstallmentPlanEntity
import com.qmgrjx.ledger.core.database.entity.LedgerEntity
import com.qmgrjx.ledger.core.database.entity.LoanPlanAllocationEntity
import com.qmgrjx.ledger.core.database.entity.LoanPlanPeriodEntity
import com.qmgrjx.ledger.core.database.entity.LoanPlanRevisionEntity
import com.qmgrjx.ledger.core.database.entity.NetWorthSnapshotEntity
import com.qmgrjx.ledger.core.database.entity.PendingDraftEntity
import com.qmgrjx.ledger.core.database.entity.RecurringRuleEntity
import com.qmgrjx.ledger.core.database.entity.TagEntity
import com.qmgrjx.ledger.core.database.entity.TransactionEntity
import com.qmgrjx.ledger.core.database.entity.TransactionFtsEntity
import com.qmgrjx.ledger.core.database.entity.TransactionTagCrossRef
import com.qmgrjx.ledger.core.model.AccountType
import com.qmgrjx.ledger.core.model.CurrencyCatalog
import com.qmgrjx.ledger.core.model.FlowType
import com.qmgrjx.ledger.core.model.Money
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class SeedDemoData

@Database(
    entities = [
        LedgerEntity::class,
        AccountEntity::class,
        AccountStatementRuleEntity::class,
        CategoryEntity::class,
        TagEntity::class,
        TransactionEntity::class,
        TransactionTagCrossRef::class,
        FxRateEntity::class,
        NetWorthSnapshotEntity::class,
        HoldingEntity::class,
        BudgetEntity::class,
        RecurringRuleEntity::class,
        DebtRecordEntity::class,
        InstallmentPlanEntity::class,
        AutoCaptureRuleEntity::class,
        PendingDraftEntity::class,
        TransactionFtsEntity::class,
        LoanPlanRevisionEntity::class,
        LoanPlanPeriodEntity::class,
        LoanPlanAllocationEntity::class,
    ],
    version = 12,
    exportSchema = true,
)
abstract class QLedgerDatabase : RoomDatabase() {
    abstract fun ledgerDao(): LedgerDao
    abstract fun accountDao(): AccountDao
    abstract fun categoryDao(): CategoryDao
    abstract fun tagDao(): TagDao
    abstract fun transactionDao(): TransactionDao
    abstract fun fxRateDao(): FxRateDao
    abstract fun netWorthSnapshotDao(): NetWorthSnapshotDao
    abstract fun holdingDao(): HoldingDao
    abstract fun budgetDao(): BudgetDao
    abstract fun recurringRuleDao(): RecurringRuleDao
    abstract fun debtRecordDao(): DebtRecordDao
    abstract fun installmentPlanDao(): InstallmentPlanDao
    abstract fun autoCaptureRuleDao(): AutoCaptureRuleDao
    abstract fun pendingDraftDao(): PendingDraftDao
    abstract fun loanPlanDao(): LoanPlanDao

    companion object {
        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE accounts ADD COLUMN depositPrincipal INTEGER")
                db.execSQL("ALTER TABLE accounts ADD COLUMN depositStart INTEGER")
                db.execSQL("ALTER TABLE accounts ADD COLUMN depositMonths INTEGER")
                db.execSQL("ALTER TABLE accounts ADD COLUMN depositRate TEXT")
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE accounts ADD COLUMN creditGroup TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE accounts ADD COLUMN annualFeeScaled INTEGER")
                db.execSQL("ALTER TABLE accounts ADD COLUMN annualFeeDay TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `loan_plan_revisions` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `accountId` INTEGER NOT NULL,
                        `effectiveEpochDay` INTEGER NOT NULL, `change` TEXT NOT NULL, `method` TEXT NOT NULL,
                        `openingPrincipalScaled` INTEGER NOT NULL, `firstDueEpochDay` INTEGER NOT NULL,
                        `paymentDay` INTEGER NOT NULL, `periodCount` INTEGER NOT NULL,
                        `annualRatePercent` TEXT NOT NULL, `recurringFeeScaled` INTEGER NOT NULL,
                        FOREIGN KEY(`accountId`) REFERENCES `accounts`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_loan_plan_revisions_accountId` ON `loan_plan_revisions` (`accountId`)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `loan_plan_periods` (
                        `revisionId` INTEGER NOT NULL, `number` INTEGER NOT NULL, `dueEpochDay` INTEGER NOT NULL,
                        `principalScaled` INTEGER NOT NULL, `interestScaled` INTEGER NOT NULL, `feeScaled` INTEGER NOT NULL,
                        `interestCreditScaled` INTEGER NOT NULL, `feeCreditScaled` INTEGER NOT NULL,
                        PRIMARY KEY(`revisionId`, `number`),
                        FOREIGN KEY(`revisionId`) REFERENCES `loan_plan_revisions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `loan_plan_allocations` (
                        `transactionId` INTEGER NOT NULL, `revisionId` INTEGER NOT NULL, `periodNumber` INTEGER NOT NULL,
                        `postedEpochDay` INTEGER NOT NULL, `principalScaled` INTEGER NOT NULL, `interestScaled` INTEGER NOT NULL,
                        `feeScaled` INTEGER NOT NULL, PRIMARY KEY(`transactionId`, `revisionId`, `periodNumber`),
                        FOREIGN KEY(`transactionId`) REFERENCES `transactions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`revisionId`) REFERENCES `loan_plan_revisions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_loan_plan_allocations_revisionId` ON `loan_plan_allocations` (`revisionId`)")
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS account_statement_rules (
                        accountId INTEGER NOT NULL, startsEpochDay INTEGER NOT NULL,
                        billingDay INTEGER NOT NULL, repaymentDay INTEGER NOT NULL,
                        PRIMARY KEY(accountId, startsEpochDay),
                        FOREIGN KEY(accountId) REFERENCES accounts(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT INTO account_statement_rules
                    SELECT id, ${LocalDate.MIN.toEpochDay()}, MIN(MAX(COALESCE(billingDay, 1), 1), 28),
                        MIN(MAX(COALESCE(repaymentDay, 20), 1), 28)
                    FROM accounts WHERE type IN ('CREDIT_CARD', 'CREDIT_PAY', 'LOAN', 'MORTGAGE')
                    """.trimIndent(),
                )
                db.execSQL("ALTER TABLE installment_plans ADD COLUMN postedPrincipalScaled INTEGER")
                db.execSQL("ALTER TABLE installment_plans ADD COLUMN originalTransactionId INTEGER")
                db.execSQL("CREATE UNIQUE INDEX index_installment_plans_originalTransactionId ON installment_plans(originalTransactionId)")
                db.execSQL("ALTER TABLE pending_drafts ADD COLUMN suggestedTargetAccountId INTEGER")
                db.execSQL("ALTER TABLE pending_drafts ADD COLUMN suggestedTargetAccountName TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE pending_drafts ADD COLUMN feeScaled INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                for (column in listOf("alias", "note", "displayGroup", "institution", "cardLastFour")) {
                    db.execSQL("ALTER TABLE accounts ADD COLUMN $column TEXT NOT NULL DEFAULT ''")
                }
                for (column in listOf("expirationEpochDay", "acquisitionEpochDay", "acquisitionCostScaled", "loanStartEpochDay", "loanTermMonths")) {
                    db.execSQL("ALTER TABLE accounts ADD COLUMN $column INTEGER")
                }
                db.execSQL("ALTER TABLE accounts ADD COLUMN loanAnnualInterestPercent TEXT")
                db.execSQL("ALTER TABLE accounts ADD COLUMN loanPrincipalScaled INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    "UPDATE accounts SET loanPrincipalScaled = creditLimitScaled, creditLimitScaled = 0 " +
                        "WHERE type IN ('LOAN', 'MORTGAGE')",
                )
            }
        }

        /**
         * Gives budgets an explicit currency and a start month.
         *
         * - `currencyCode` stops a stored limit from being silently reinterpreted when the
         *   ledger's default currency changes.
         * - `startYearMonth` lets rollover accumulate from the month the budget was created
         *   instead of only looking one month back.
         *
         * Existing rows default to CNY and month 0, which the calculator reads as "unknown",
         * so their rollover keeps the previous one-month behaviour until the budget is edited.
         */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `budgets` ADD COLUMN `currencyCode` TEXT NOT NULL DEFAULT 'CNY'",
                )
                db.execSQL(
                    "ALTER TABLE `budgets` ADD COLUMN `startYearMonth` INTEGER NOT NULL DEFAULT 0",
                )
            }
        }

        /**
         * Enforces auto-capture idempotency at the storage layer.
         *
         * Deduplication used to be "SELECT then INSERT", which lets two concurrent writers
         * (accessibility service + manual entry + bill import) both pass the check and store
         * the same payment twice. A unique index turns that race into a constraint violation
         * the writer can observe, so it becomes atomic regardless of ordering.
         *
         * Existing duplicates are collapsed first (lowest id wins) because SQLite refuses to
         * create a unique index over conflicting values. Rows with a NULL hash are unaffected:
         * NULLs are distinct in SQLite unique indexes, so manual entries never collide.
         */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    DELETE FROM `transactions`
                    WHERE `dedupHash` IS NOT NULL
                      AND `id` NOT IN (
                          SELECT MIN(`id`) FROM `transactions`
                          WHERE `dedupHash` IS NOT NULL
                          GROUP BY `dedupHash`
                      )
                    """.trimIndent(),
                )
                db.execSQL("DROP INDEX IF EXISTS `index_transactions_dedupHash`")
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_transactions_dedupHash` " +
                        "ON `transactions` (`dedupHash`)",
                )

                db.execSQL(
                    """
                    DELETE FROM `pending_drafts`
                    WHERE `dedupHash` IS NOT NULL
                      AND `id` NOT IN (
                          SELECT MIN(`id`) FROM `pending_drafts`
                          WHERE `dedupHash` IS NOT NULL
                          GROUP BY `dedupHash`
                      )
                    """.trimIndent(),
                )
                db.execSQL("DROP INDEX IF EXISTS `index_pending_drafts_dedupHash`")
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_pending_drafts_dedupHash` " +
                        "ON `pending_drafts` (`dedupHash`)",
                )
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // The home screen and analytics page both page by "this ledger, this date range,
                // newest first". Two single-column indexes force SQLite to choose between the
                // equality filter and the range filter; the composite index serves both plus the
                // ORDER BY in one seek.
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_transactions_ledgerId_occurredAtEpochMs` " +
                        "ON `transactions` (`ledgerId`, `occurredAtEpochMs`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_transactions_accountId_occurredAtEpochMs` " +
                        "ON `transactions` (`accountId`, `occurredAtEpochMs`)",
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE VIRTUAL TABLE IF NOT EXISTS `transactions_fts`
                    USING FTS4(`merchant` TEXT NOT NULL, `member` TEXT NOT NULL, `project` TEXT NOT NULL, `note` TEXT NOT NULL, content=`transactions`)
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_transactions_fts_BEFORE_UPDATE
                    BEFORE UPDATE ON `transactions` BEGIN
                        DELETE FROM `transactions_fts` WHERE `docid`=OLD.`rowid`;
                    END
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_transactions_fts_BEFORE_DELETE
                    BEFORE DELETE ON `transactions` BEGIN
                        DELETE FROM `transactions_fts` WHERE `docid`=OLD.`rowid`;
                    END
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_transactions_fts_AFTER_UPDATE
                    AFTER UPDATE ON `transactions` BEGIN
                        INSERT INTO `transactions_fts`(`docid`, `merchant`, `member`, `project`, `note`)
                        VALUES (NEW.`rowid`, NEW.`merchant`, NEW.`member`, NEW.`project`, NEW.`note`);
                    END
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_transactions_fts_AFTER_INSERT
                    AFTER INSERT ON `transactions` BEGIN
                        INSERT INTO `transactions_fts`(`docid`, `merchant`, `member`, `project`, `note`)
                        VALUES (NEW.`rowid`, NEW.`merchant`, NEW.`member`, NEW.`project`, NEW.`note`);
                    END
                    """.trimIndent(),
                )
                db.execSQL("INSERT INTO `transactions_fts`(`transactions_fts`) VALUES('rebuild')")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `auto_capture_rules` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `packageFilter` TEXT NOT NULL,
                        `keywordRegex` TEXT NOT NULL,
                        `targetFlowType` TEXT NOT NULL,
                        `targetCategoryId` INTEGER,
                        `targetAccountId` INTEGER,
                        `targetLedgerId` INTEGER,
                        `priority` INTEGER NOT NULL,
                        `isEnabled` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_auto_capture_rules_priority` ON `auto_capture_rules` (`priority`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `pending_drafts` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `type` TEXT NOT NULL,
                        `amountScaled` INTEGER NOT NULL,
                        `currencyCode` TEXT NOT NULL,
                        `occurredAtEpochMs` INTEGER NOT NULL,
                        `merchant` TEXT NOT NULL,
                        `note` TEXT NOT NULL,
                        `suggestedAccountId` INTEGER,
                        `suggestedAccountName` TEXT NOT NULL,
                        `suggestedCategoryId` INTEGER,
                        `suggestedCategoryName` TEXT NOT NULL,
                        `suggestedLedgerId` INTEGER NOT NULL,
                        `source` TEXT NOT NULL,
                        `dedupHash` TEXT,
                        `confidence` REAL NOT NULL,
                        `createdAtMs` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_pending_drafts_dedupHash` ON `pending_drafts` (`dedupHash`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_pending_drafts_createdAtMs` ON `pending_drafts` (`createdAtMs`)")
            }
        }
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `holdings` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `accountId` INTEGER NOT NULL,
                        `marketType` TEXT NOT NULL,
                        `symbol` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `sharesDecimal` TEXT NOT NULL,
                        `avgCostDecimal` TEXT NOT NULL,
                        `currencyCode` TEXT NOT NULL,
                        `latestPriceDecimal` TEXT NOT NULL,
                        `totalDividendsScaled` INTEGER NOT NULL,
                        `priceUpdatedAtMs` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_holdings_accountId` ON `holdings` (`accountId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_holdings_symbol` ON `holdings` (`symbol`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `budgets` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `ledgerId` INTEGER NOT NULL,
                        `categoryId` INTEGER,
                        `periodType` TEXT NOT NULL,
                        `limitScaled` INTEGER NOT NULL,
                        `rolloverEnabled` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_budgets_ledgerId` ON `budgets` (`ledgerId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_budgets_categoryId` ON `budgets` (`categoryId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `recurring_rules` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `ledgerId` INTEGER NOT NULL,
                        `type` TEXT NOT NULL,
                        `accountId` INTEGER NOT NULL,
                        `targetAccountId` INTEGER,
                        `categoryId` INTEGER,
                        `amountScaled` INTEGER NOT NULL,
                        `currencyCode` TEXT NOT NULL,
                        `frequency` TEXT NOT NULL,
                        `dayOfMonthOrWeek` INTEGER NOT NULL,
                        `nextRunEpochDay` INTEGER NOT NULL,
                        `autoPost` INTEGER NOT NULL,
                        `isEnabled` INTEGER NOT NULL,
                        `note` TEXT NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_recurring_rules_ledgerId` ON `recurring_rules` (`ledgerId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_recurring_rules_nextRunEpochDay` ON `recurring_rules` (`nextRunEpochDay`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `debt_records` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `ledgerId` INTEGER NOT NULL,
                        `direction` TEXT NOT NULL,
                        `counterparty` TEXT NOT NULL,
                        `accountId` INTEGER NOT NULL,
                        `currencyCode` TEXT NOT NULL,
                        `principalScaled` INTEGER NOT NULL,
                        `repaidScaled` INTEGER NOT NULL,
                        `occurredAtEpochMs` INTEGER NOT NULL,
                        `dueEpochDay` INTEGER,
                        `status` TEXT NOT NULL,
                        `note` TEXT NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_debt_records_ledgerId` ON `debt_records` (`ledgerId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_debt_records_status` ON `debt_records` (`status`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `installment_plans` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `ledgerId` INTEGER NOT NULL,
                        `accountId` INTEGER NOT NULL,
                        `categoryId` INTEGER,
                        `title` TEXT NOT NULL,
                        `currencyCode` TEXT NOT NULL,
                        `totalPrincipalScaled` INTEGER NOT NULL,
                        `feePerPeriodScaled` INTEGER NOT NULL,
                        `totalPeriods` INTEGER NOT NULL,
                        `completedPeriods` INTEGER NOT NULL,
                        `startEpochDay` INTEGER NOT NULL,
                        `nextDueEpochDay` INTEGER NOT NULL,
                        `note` TEXT NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_installment_plans_ledgerId` ON `installment_plans` (`ledgerId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_installment_plans_accountId` ON `installment_plans` (`accountId`)")
            }
        }
    }
}

@Singleton
class DatabaseSeeder @Inject constructor(
    private val db: QLedgerDatabase,
    @SeedDemoData private val seedDemoData: Boolean,
) {
    suspend fun ensureSeeded() {
        db.withTransaction {
            if (db.ledgerDao().count() > 0) return@withTransaction

            // 1. Default Ledger (always present so a fresh install has an active ledger)
            db.ledgerDao().insert(
                LedgerEntity(
                    name = "日常账本",
                    icon = "book",
                    defaultCurrency = "CNY",
                    isIsolatedAssets = false,
                    isArchived = false,
                    sortOrder = 0,
                ),
            )

            // 2. Demo ledgers & pre-funded sample accounts are ONLY seeded in debug builds.
            // Release installs start completely clean with zero accounts, balances, or records.
            if (seedDemoData) {
                seedDebugDemoData()
            }

            // 3. Default 2-level Categories
            seedCategories(db.categoryDao())

            // 4. Default Tags
            val tagDao = db.tagDao()
            listOf(
                TagEntity(name = "可报销", colorArgb = 0xFF1E88E5L),
                TagEntity(name = "刚需", colorArgb = 0xFF43A047L),
                TagEntity(name = "冲动消费", colorArgb = 0xFFE53935L),
                TagEntity(name = "家人", colorArgb = 0xFFFB8C00L),
            ).forEach { tagDao.insert(it) }

            // 5. Default FX rates (base -> CNY)
            val now = System.currentTimeMillis()
            db.fxRateDao().upsertAll(
                CurrencyCatalog.supported.map { info ->
                    FxRateEntity(
                        baseCurrency = info.code,
                        quoteCurrency = "CNY",
                        rateDecimal = info.defaultRateToCny,
                        updatedAtMs = now,
                    )
                },
            )
        }
    }

    private suspend fun seedDebugDemoData() {
        db.ledgerDao().insert(
            LedgerEntity(
                name = "旅行账本",
                icon = "flight",
                defaultCurrency = "CNY",
                isIsolatedAssets = false,
                isArchived = false,
                sortOrder = 1,
            ),
        )
        val businessLedgerId = db.ledgerDao().insert(
            LedgerEntity(
                name = "副业账本",
                icon = "work",
                defaultCurrency = "CNY",
                isIsolatedAssets = true,
                isArchived = false,
                sortOrder = 2,
            ),
        )

        val accountDao = db.accountDao()
        accountDao.insert(
            AccountEntity(
                name = "微信零钱",
                type = AccountType.E_WALLET.name,
                currencyCode = "CNY",
                balanceScaled = Money.fromMajor(1_200).scaled,
                creditLimitScaled = 0L,
                billingDay = null,
                repaymentDay = null,
                scopeLedgerId = null,
                includeInNetWorth = true,
                icon = "chat_wallet",
                colorArgb = 0xFF07C160L,
                isArchived = false,
                sortOrder = 0,
            ),
        )
        accountDao.insert(
            AccountEntity(
                name = "支付宝",
                type = AccountType.E_WALLET.name,
                currencyCode = "CNY",
                balanceScaled = Money.fromMajor(2_500).scaled,
                creditLimitScaled = 0L,
                billingDay = null,
                repaymentDay = null,
                scopeLedgerId = null,
                includeInNetWorth = true,
                icon = "pay_wallet",
                colorArgb = 0xFF1677FFL,
                isArchived = false,
                sortOrder = 1,
            ),
        )
        accountDao.insert(
            AccountEntity(
                name = "招商储蓄卡",
                type = AccountType.BANK.name,
                currencyCode = "CNY",
                balanceScaled = Money.fromMajor(15_000).scaled,
                creditLimitScaled = 0L,
                billingDay = null,
                repaymentDay = null,
                scopeLedgerId = null,
                includeInNetWorth = true,
                icon = "bank",
                colorArgb = 0xFFD93025L,
                isArchived = false,
                sortOrder = 2,
            ),
        )
        accountDao.insert(
            AccountEntity(
                name = "招行信用卡",
                type = AccountType.CREDIT_CARD.name,
                currencyCode = "CNY",
                balanceScaled = 0L,
                creditLimitScaled = Money.fromMajor(30_000).scaled,
                billingDay = 5,
                repaymentDay = 23,
                scopeLedgerId = null,
                includeInNetWorth = true,
                icon = "credit_card",
                colorArgb = 0xFF6B4EFFL,
                isArchived = false,
                sortOrder = 3,
            ),
        )
        accountDao.insert(
            AccountEntity(
                name = "现金钱包",
                type = AccountType.CASH.name,
                currencyCode = "CNY",
                balanceScaled = Money.fromMajor(500).scaled,
                creditLimitScaled = 0L,
                billingDay = null,
                repaymentDay = null,
                scopeLedgerId = null,
                includeInNetWorth = true,
                icon = "cash",
                colorArgb = 0xFF0E7C66L,
                isArchived = false,
                sortOrder = 4,
            ),
        )
        accountDao.insert(
            AccountEntity(
                name = "副业专用户",
                type = AccountType.BANK.name,
                currencyCode = "CNY",
                balanceScaled = Money.fromMajor(5_000).scaled,
                creditLimitScaled = 0L,
                billingDay = null,
                repaymentDay = null,
                scopeLedgerId = businessLedgerId,
                includeInNetWorth = false,
                icon = "work",
                colorArgb = 0xFF546E7AL,
                isArchived = false,
                sortOrder = 5,
            ),
        )
    }

    private suspend fun seedCategories(dao: CategoryDao) {
        data class CatSeed(
            val name: String,
            val icon: String,
            val color: Long,
            val children: List<Pair<String, String>> = emptyList(),
        )

        val expenseRoots = listOf(
            CatSeed(
                "餐饮", "restaurant", 0xFFE65100L,
                listOf("早午晚餐" to "restaurant", "咖啡饮品" to "coffee", "零食水果" to "fastfood", "聚餐请客" to "celebration"),
            ),
            CatSeed(
                "交通", "commute", 0xFF1565C0L,
                listOf("地铁公交" to "subway", "打车" to "taxi", "加油停车" to "gas", "高铁机票" to "flight"),
            ),
            CatSeed(
                "购物", "shopping_bag", 0xFFAD1457L,
                listOf("日用百货" to "shopping_cart", "服饰鞋包" to "checkroom", "数码家电" to "devices", "美妆护肤" to "spa"),
            ),
            CatSeed(
                "居住", "home", 0xFF2E7D32L,
                listOf("房租房贷" to "home", "水电燃气" to "bolt", "物业宽带" to "wifi", "维修家居" to "build"),
            ),
            CatSeed(
                "娱乐", "sports_esports", 0xFF6A1B9AL,
                listOf("影音会员" to "movie", "游戏" to "sports_esports", "运动健身" to "fitness", "旅游度假" to "flight"),
            ),
            CatSeed(
                "医疗", "medical", 0xFFC62828L,
                listOf("看病挂号" to "medical", "买药保健" to "medication", "体检保险" to "health"),
            ),
            CatSeed(
                "学习", "school", 0xFF00838FL,
                listOf("书籍课程" to "menu_book", "软件订阅" to "subscriptions", "考试培训" to "school"),
            ),
            CatSeed(
                "人情", "gift", 0xFFD84315L,
                listOf("红包礼金" to "gift", "孝敬长辈" to "favorite", "捐赠公益" to "volunteer"),
            ),
            CatSeed("其他支出", "more", 0xFF546E7AL),
        )

        expenseRoots.forEachIndexed { index, seed ->
            val parentId = dao.insert(
                CategoryEntity(
                    parentId = null,
                    name = seed.name,
                    flowType = FlowType.EXPENSE.name,
                    icon = seed.icon,
                    colorArgb = seed.color,
                    sortOrder = index,
                    isArchived = false,
                ),
            )
            seed.children.forEachIndexed { childIndex, (childName, childIcon) ->
                dao.insert(
                    CategoryEntity(
                        parentId = parentId,
                        name = childName,
                        flowType = FlowType.EXPENSE.name,
                        icon = childIcon,
                        colorArgb = seed.color,
                        sortOrder = childIndex,
                        isArchived = false,
                    ),
                )
            }
        }

        val incomeRoots = listOf(
            CatSeed("工资薪水", "payments", 0xFF0E7C66L, listOf("基本工资" to "payments", "绩效奖金" to "trending_up")),
            CatSeed("兼职副业", "work", 0xFF0277BDL),
            CatSeed("投资理财", "trending_up", 0xFFEF6C00L, listOf("股息分红" to "trending_up", "理财收益" to "savings")),
            CatSeed("红包礼金", "gift", 0xFFD81B60L),
            CatSeed("报销退款", "undo", 0xFF5E35B1L),
            CatSeed("其他收入", "more", 0xFF546E7AL),
        )

        incomeRoots.forEachIndexed { index, seed ->
            val parentId = dao.insert(
                CategoryEntity(
                    parentId = null,
                    name = seed.name,
                    flowType = FlowType.INCOME.name,
                    icon = seed.icon,
                    colorArgb = seed.color,
                    sortOrder = index,
                    isArchived = false,
                ),
            )
            seed.children.forEachIndexed { childIndex, (childName, childIcon) ->
                dao.insert(
                    CategoryEntity(
                        parentId = parentId,
                        name = childName,
                        flowType = FlowType.INCOME.name,
                        icon = childIcon,
                        colorArgb = seed.color,
                        sortOrder = childIndex,
                        isArchived = false,
                    ),
                )
            }
        }
    }
}
