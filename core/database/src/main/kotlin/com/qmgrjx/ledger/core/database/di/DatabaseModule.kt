package com.qmgrjx.ledger.core.database.di

import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.room.Room
import com.qmgrjx.ledger.core.database.QLedgerDatabase
import com.qmgrjx.ledger.core.database.SeedDemoData
import com.qmgrjx.ledger.core.database.dao.AccountDao
import com.qmgrjx.ledger.core.database.dao.AutoCaptureRuleDao
import com.qmgrjx.ledger.core.database.dao.BudgetDao
import com.qmgrjx.ledger.core.database.dao.CategoryDao
import com.qmgrjx.ledger.core.database.dao.DebtRecordDao
import com.qmgrjx.ledger.core.database.dao.FxRateDao
import com.qmgrjx.ledger.core.database.dao.HoldingDao
import com.qmgrjx.ledger.core.database.dao.InstallmentPlanDao
import com.qmgrjx.ledger.core.database.dao.LedgerDao
import com.qmgrjx.ledger.core.database.dao.NetWorthSnapshotDao
import com.qmgrjx.ledger.core.database.dao.PendingDraftDao
import com.qmgrjx.ledger.core.database.dao.RecurringRuleDao
import com.qmgrjx.ledger.core.database.dao.TagDao
import com.qmgrjx.ledger.core.database.dao.TransactionDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): QLedgerDatabase =
        Room.databaseBuilder(
            context,
            QLedgerDatabase::class.java,
            "qledger.db",
        )
            .addMigrations(
                QLedgerDatabase.MIGRATION_1_2,
                QLedgerDatabase.MIGRATION_2_3,
                QLedgerDatabase.MIGRATION_3_4,
                QLedgerDatabase.MIGRATION_4_5,
                QLedgerDatabase.MIGRATION_5_6,
                QLedgerDatabase.MIGRATION_6_7,
                QLedgerDatabase.MIGRATION_7_8,
                QLedgerDatabase.MIGRATION_8_9,
                QLedgerDatabase.MIGRATION_9_10,
                QLedgerDatabase.MIGRATION_10_11,
                QLedgerDatabase.MIGRATION_11_12,
            )
            .build()

    @Provides
    @SeedDemoData
    fun provideSeedDemoData(@ApplicationContext context: Context): Boolean =
        (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

    @Provides fun provideLedgerDao(db: QLedgerDatabase): LedgerDao = db.ledgerDao()
    @Provides fun provideAccountDao(db: QLedgerDatabase): AccountDao = db.accountDao()
    @Provides fun provideCategoryDao(db: QLedgerDatabase): CategoryDao = db.categoryDao()
    @Provides fun provideTagDao(db: QLedgerDatabase): TagDao = db.tagDao()
    @Provides fun provideTransactionDao(db: QLedgerDatabase): TransactionDao = db.transactionDao()
    @Provides fun provideFxRateDao(db: QLedgerDatabase): FxRateDao = db.fxRateDao()
    @Provides fun provideNetWorthSnapshotDao(db: QLedgerDatabase): NetWorthSnapshotDao = db.netWorthSnapshotDao()
    @Provides fun provideHoldingDao(db: QLedgerDatabase): HoldingDao = db.holdingDao()
    @Provides fun provideBudgetDao(db: QLedgerDatabase): BudgetDao = db.budgetDao()
    @Provides fun provideRecurringRuleDao(db: QLedgerDatabase): RecurringRuleDao = db.recurringRuleDao()
    @Provides fun provideDebtRecordDao(db: QLedgerDatabase): DebtRecordDao = db.debtRecordDao()
    @Provides fun provideInstallmentPlanDao(db: QLedgerDatabase): InstallmentPlanDao = db.installmentPlanDao()
    @Provides fun provideAutoCaptureRuleDao(db: QLedgerDatabase): AutoCaptureRuleDao = db.autoCaptureRuleDao()
    @Provides fun providePendingDraftDao(db: QLedgerDatabase): PendingDraftDao = db.pendingDraftDao()
}
