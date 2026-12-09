package com.qmgrjx.ledger.core.capture.bill

import com.qmgrjx.ledger.core.capture.CaptureContext
import com.qmgrjx.ledger.core.capture.resolveMappings
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.TransactionDraft
import com.qmgrjx.ledger.core.model.TransactionSource
import com.qmgrjx.ledger.core.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The shapes the import UI reads. These are plain data classes, but their defaults are what keep
 * `commitPreview` and every other existing caller compiling, so they are worth pinning.
 */
class BillImportCommitSummaryTest {

    @Test
    fun summaryKeepsTheOldThreeArgumentConstructorWorking() {
        val summary = BillImportCommitSummary(10, 2, 1)

        assertEquals(10, summary.importedCount)
        assertEquals(2, summary.duplicateCount)
        assertEquals(1, summary.failedCount)
        assertEquals("默认不是回滚", false, summary.rolledBack)
        assertTrue(summary.failures.isEmpty())
        assertTrue(summary.unmatchedAccounts.isEmpty())
    }

    @Test
    fun progressIntervalIsSane() {
        assertTrue(BillImportExportService.PROGRESS_INTERVAL > 0)
        assertTrue(
            "3000 笔至少要更新十几次进度，否则进度条看起来就是卡住的",
            3_000 / BillImportExportService.PROGRESS_INTERVAL >= 10,
        )
    }

    @Test
    fun failureSampleLimitIsEnoughToShowButNotEnoughToHurt() {
        assertEquals(20, BillImportCommitSummary.FAILURE_SAMPLE_LIMIT)
    }

    /**
     * The three columns 一木 writes for its separate 「转账还款」 export, as established on the
     * board (#91): 日期, 类型, 转出账户, 转入账户, 金额, 手续费.
     *
     * This pins that such a row can be expressed as a single draft that carries both accounts and
     * the fee, which is the whole point of the new fields.
     */
    @Test
    fun aTransferRowFromTheSeparateExportIsExpressibleAsOneDraft() {
        val draft = TransactionDraft(
            typeName = TransactionType.REPAYMENT.name,
            amountScaled = Money.parse("2314.55")!!.scaled,
            occurredAtEpochMs = 1_784_000_000_000L,
            merchant = "",
            suggestedAccountHint = "招商银行储蓄卡",
            targetAccountHint = "招行信用卡",
            sourceName = TransactionSource.BILL_IMPORT.name,
            feeScaled = Money.parse("0.00")!!.scaled,
            confidence = 0.95f,
        )

        assertEquals(TransactionType.REPAYMENT.name, draft.typeName)
        assertEquals("招行信用卡", draft.targetAccountHint)
        assertEquals(Money.parse("2314.55")!!.scaled, draft.amountScaled)
    }

    /**
     * 一木 writes the sentinel `无账户` for "the user did not record which account paid"
     * (50 of 81 transfer rows, per #91). It must stay unresolved instead of landing on account
     * #1, and it must not be mistaken for a wallet keyword either.
     */
    @Test
    fun theNoAccountSentinelIsTreatedAsUnmatched() {
        val mapping = resolveMappings(
            raw = TransactionDraft(
                typeName = TransactionType.REPAYMENT.name,
                amountScaled = Money.parse("500.00")!!.scaled,
                occurredAtEpochMs = 1_784_000_000_000L,
                suggestedAccountHint = "无账户",
                targetAccountHint = "招行信用卡",
            ),
            txType = TransactionType.REPAYMENT,
            packageName = "",
            defaultLedgerId = 1L,
            ctx = testContext(),
        )

        assertEquals("哨兵值不能落到第一个账户上", null, mapping.accountId)
        assertEquals("转入方仍然应该正常匹配", 2L, mapping.targetAccountId)
    }

    /**
     * A row whose account column is empty must be settlable, not just reportable.
     *
     * 2 of the 788 usable rows in the reference export have no account name at all. If the empty
     * hint could not be mapped, those rows could never be imported and the UI would offer no way to
     * fix them.
     */
    @Test
    fun anEmptyAccountHintCanBeMappedToARealAccount() {
        val ctx = testContext(accountMapping = mapOf("" to 1L))

        val mapping = resolveMappings(
            raw = TransactionDraft(
                typeName = TransactionType.EXPENSE.name,
                amountScaled = Money.parse("98.00")!!.scaled,
                occurredAtEpochMs = 1_784_000_000_000L,
                suggestedAccountHint = "",
            ),
            txType = TransactionType.EXPENSE,
            packageName = "",
            defaultLedgerId = 1L,
            ctx = ctx,
        )

        assertEquals("空账户名也要能对应到真实账户", 1L, mapping.accountId)
    }

    /** Without a mapping the empty hint stays unresolved, rather than landing on the first account. */
    @Test
    fun anEmptyAccountHintDoesNotFallBackToTheFirstAccount() {
        val mapping = resolveMappings(
            raw = TransactionDraft(
                typeName = TransactionType.EXPENSE.name,
                amountScaled = Money.parse("98.00")!!.scaled,
                occurredAtEpochMs = 1_784_000_000_000L,
                suggestedAccountHint = "",
            ),
            txType = TransactionType.EXPENSE,
            packageName = "",
            defaultLedgerId = 1L,
            ctx = testContext(),
        )

        assertEquals(null, mapping.accountId)
    }

    private fun testContext(accountMapping: Map<String, Long> = emptyMap()): CaptureContext {
        val accounts = listOf(
            com.qmgrjx.ledger.core.model.Account(
                id = 1,
                name = "招商银行储蓄卡",
                type = com.qmgrjx.ledger.core.model.AccountType.BANK,
                currencyCode = "CNY",
            ),
            com.qmgrjx.ledger.core.model.Account(
                id = 2,
                name = "招行信用卡",
                type = com.qmgrjx.ledger.core.model.AccountType.CREDIT_CARD,
                currencyCode = "CNY",
            ),
        )
        return CaptureContext(
            prefs = com.qmgrjx.ledger.core.model.UserPreferences(activeLedgerId = 1L),
            accounts = accounts,
            categories = emptyList(),
            rules = emptyList(),
            fxRates = com.qmgrjx.ledger.core.domain.FxRateTable.EMPTY,
            accountMapping = accountMapping,
        )
    }
}
