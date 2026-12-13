package com.qmgrjx.ledger

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.qmgrjx.ledger.core.database.QLedgerDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class AccountMigrationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @get:Rule
    val helper = MigrationTestHelper(
        instrumentation, QLedgerDatabase::class.java, emptyList(), FrameworkSQLiteOpenHelperFactory(),
    )

    @Test
    fun everyReleasedSchemaRetainsAccountsAndTransfers() {
        for (version in 1..11) {
            val databaseName = "account-migration-$version.db"
            try {
                helper.createDatabase(databaseName, version).use(::writeOldAccounts)
                helper.runMigrationsAndValidate(
                    databaseName, 12, true,
                    QLedgerDatabase.MIGRATION_1_2, QLedgerDatabase.MIGRATION_2_3, QLedgerDatabase.MIGRATION_3_4,
                    QLedgerDatabase.MIGRATION_4_5, QLedgerDatabase.MIGRATION_5_6, QLedgerDatabase.MIGRATION_6_7,
                    QLedgerDatabase.MIGRATION_7_8, QLedgerDatabase.MIGRATION_8_9, QLedgerDatabase.MIGRATION_9_10,
                    QLedgerDatabase.MIGRATION_10_11,
                    QLedgerDatabase.MIGRATION_11_12,
                ).use { migrated -> verifyMigratedAccounts(migrated, version) }
            } finally {
                instrumentation.targetContext.deleteDatabase(databaseName)
            }
        }
    }

    private fun writeOldAccounts(db: SupportSQLiteDatabase) {
        val hasSeparatePrincipal = db.version >= 8
        db.execSQL("INSERT INTO ledgers VALUES (4, 'Test ledger', '', 'CNY', 1, 0, 0)")
        db.execSQL(
            """
            INSERT INTO accounts (id, name, type, currencyCode, balanceScaled, creditLimitScaled,
                billingDay, repaymentDay, scopeLedgerId, includeInNetWorth, icon, colorArgb, isArchived, sortOrder)
            VALUES (10, 'Credit card', 'CREDIT_CARD', 'CNY', -123455, 100000001, 5, 25, 4, 1, '', 0, 0, 0),
                   (11, 'Loan', 'LOAN', 'CNY', -800000003, 1000000019, NULL, 12, 4, 1, '', 0, 0, 1),
                   (12, 'Mortgage', 'MORTGAGE', 'CNY', -12000003, 200000007, NULL, NULL, 4, 1, '', 0, 1, 2),
                   (13, 'Bank', 'BANK', 'CNY', 880005, 0, NULL, NULL, 4, 1, '', 0, 0, 3)
            """.trimIndent(),
        )
        if (hasSeparatePrincipal) {
            db.execSQL("UPDATE accounts SET loanPrincipalScaled = creditLimitScaled, creditLimitScaled = 0 WHERE type IN ('LOAN', 'MORTGAGE')")
        }
        if (db.version >= 9) {
            val baseline = LocalDate.MIN.toEpochDay()
            db.execSQL("INSERT INTO account_statement_rules VALUES (10, $baseline, 5, 25), (11, $baseline, 1, 12), (12, $baseline, 1, 20)")
        }
        db.execSQL(
            """
            INSERT INTO transactions (id, ledgerId, type, accountId, targetAccountId, originalAmountScaled,
                originalCurrency, exchangeRate, accountAmountScaled, targetAmountScaled, feeAmountScaled,
                occurredAtEpochMs, reimbursementStatus, merchant, member, project, note, source)
            VALUES (20, 4, 'TRANSFER', 13, 10, 12345, 'CNY', '1', 12345, 12345, 0,
                1700000000000, 'NONE', '', '', '', 'Old transfer', 'MANUAL')
            """.trimIndent(),
        )
        db.execSQL("INSERT INTO tags VALUES (30, 'Old tag', 0)")
        db.execSQL("INSERT INTO transaction_tag_xref VALUES (20, 30)")
    }

    private fun verifyMigratedAccounts(db: SupportSQLiteDatabase, originalVersion: Int) {
        db.query(
            """
            SELECT id, currencyCode, balanceScaled, creditLimitScaled, loanPrincipalScaled, isArchived,
                scopeLedgerId, billingDay, repaymentDay, alias, loanStartEpochDay, creditGroup, annualFeeScaled, annualFeeDay, depositPrincipal
            FROM accounts ORDER BY id
            """.trimIndent(),
        ).use { rows ->
            assertEquals("v$originalVersion account count", 4, rows.count)
            val amounts = listOf(
                listOf(10L, -123455L, 100000001L, 0L, 0L, 5L, 25L),
                listOf(11L, -800000003L, 0L, 1000000019L, 0L, null, 12L),
                listOf(12L, -12000003L, 0L, 200000007L, 1L, null, null),
                listOf(13L, 880005L, 0L, 0L, 0L, null, null),
            )
            for (expected in amounts) {
                assertTrue(rows.moveToNext())
                assertEquals("CNY", rows.getString(1))
                assertEquals(4L, rows.getLong(6))
                assertEquals("", rows.getString(9))
                assertTrue(rows.isNull(10))
                assertEquals("", rows.getString(11))
                assertTrue(rows.isNull(12))
                assertEquals("", rows.getString(13))
                assertTrue(rows.isNull(14))
                assertEquals(
                    "v$originalVersion account fields",
                    expected,
                    listOf(rows.getLong(0), rows.getLong(2), rows.getLong(3), rows.getLong(4), rows.getLong(5)) +
                        listOf(7, 8).map { if (rows.isNull(it)) null else rows.getLong(it) },
                )
            }
        }
        db.query(
            """
            SELECT t.ledgerId, t.accountId, t.targetAccountId, t.accountAmountScaled, tags.name
            FROM transactions t JOIN transaction_tag_xref ref ON t.id = ref.transactionId
            JOIN tags ON tags.id = ref.tagId WHERE t.id = 20
            """.trimIndent(),
        ).use { rows ->
            assertTrue(rows.moveToFirst())
            assertEquals(listOf(4L, 13L, 10L, 12345L), (0..3).map(rows::getLong))
            assertEquals("Old tag", rows.getString(4))
        }
        db.query("SELECT accountId, billingDay, repaymentDay FROM account_statement_rules ORDER BY accountId").use { rows ->
            assertEquals(3, rows.count)
            assertTrue(rows.moveToFirst())
            assertEquals(listOf(10L, 5L, 25L), (0..2).map(rows::getLong))
            assertTrue(rows.moveToNext())
            assertEquals(listOf(11L, 1L, 12L), (0..2).map(rows::getLong))
            assertTrue(rows.moveToNext())
            assertEquals(listOf(12L, 1L, 20L), (0..2).map(rows::getLong))
        }
        db.query("SELECT COUNT(*) FROM loan_plan_revisions").use { rows ->
            assertTrue(rows.moveToFirst())
            assertEquals(0L, rows.getLong(0))
        }
    }
}
