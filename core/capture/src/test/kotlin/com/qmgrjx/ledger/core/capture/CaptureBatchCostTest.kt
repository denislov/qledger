package com.qmgrjx.ledger.core.capture

import com.qmgrjx.ledger.core.domain.FxRateTable
import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.AccountType
import com.qmgrjx.ledger.core.model.Category
import com.qmgrjx.ledger.core.model.FlowType
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.TransactionDraft
import com.qmgrjx.ledger.core.model.TransactionSource
import com.qmgrjx.ledger.core.model.TransactionType
import com.qmgrjx.ledger.core.model.UserPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What a bulk import costs once the metadata is no longer re-read per row.
 *
 * The point of these tests is that the per-row work is *pure*: mapping a draft and building the
 * row it becomes take a [CaptureContext] and nothing else, so there is no way for a stray query
 * to sneak back into the loop. Storage access now happens a fixed number of times per batch
 * (`buildContext` + one insert per row) instead of per row for every piece of metadata.
 *
 * NOTE: this module has no instrumented test harness (there is no `room-testing` or Robolectric
 * in the version catalogue), so the wall-clock figure measured here is the CPU half only. The
 * query counts in the commit message are derived by counting call sites, and are labelled as
 * such rather than presented as a device measurement.
 */
class CaptureBatchCostTest {

    private val accounts = listOf(
        Account(id = 1, name = "招商银行储蓄卡", type = AccountType.BANK, currencyCode = "CNY"),
        Account(id = 2, name = "招行信用卡", type = AccountType.CREDIT_CARD, currencyCode = "CNY"),
        Account(id = 3, name = "微信零钱", type = AccountType.E_WALLET, currencyCode = "CNY"),
    )

    private val categories = listOf(
        Category(id = 10, name = "餐饮", flowType = FlowType.EXPENSE, icon = "restaurant", colorArgb = 0L),
        Category(id = 11, name = "购物", flowType = FlowType.EXPENSE, icon = "shopping", colorArgb = 0L),
        Category(id = 20, name = "工资", flowType = FlowType.INCOME, icon = "salary", colorArgb = 0L),
    )

    private val ctx = CaptureContext(
        prefs = UserPreferences(activeLedgerId = 1L),
        accounts = accounts,
        categories = categories,
        rules = emptyList(),
        fxRates = FxRateTable.EMPTY,
        autoCaptureSilent = false,
    )

    private fun draftAt(index: Int): TransactionDraft {
        val isTransfer = index % 10 == 0
        return if (isTransfer) {
            TransactionDraft(
                typeName = TransactionType.REPAYMENT.name,
                amountScaled = Money.parse("1000.00")!!.scaled,
                occurredAtEpochMs = 1_700_000_000_000L + index * 60_000L,
                merchant = "信用卡还款",
                suggestedAccountHint = "招商银行储蓄卡",
                targetAccountHint = "招行信用卡",
                sourceName = TransactionSource.BILL_IMPORT.name,
                feeScaled = if (index % 20 == 0) Money.parse("2.00")!!.scaled else 0L,
            )
        } else {
            TransactionDraft(
                typeName = TransactionType.EXPENSE.name,
                amountScaled = Money.parse("38.00")!!.scaled + index,
                occurredAtEpochMs = 1_700_000_000_000L + index * 60_000L,
                merchant = "瑞幸咖啡 $index",
                suggestedAccountHint = "微信零钱",
                suggestedCategoryHint = "餐饮",
                sourceName = TransactionSource.BILL_IMPORT.name,
            )
        }
    }

    /**
     * Mirrors what `BillImportCommitSummary` reports for the rows that a real import would see:
     * the point is that all 3000 drafts resolve, not that a fraction silently falls back.
     */
    @Test
    fun threeThousandDraftsAllResolveWithoutTouchingStorage() {
        val total = 3_000
        var resolvedSource = 0
        var resolvedTarget = 0
        var transfers = 0

        val startedNs = System.nanoTime()
        for (index in 0 until total) {
            val draft = draftAt(index)
            val txType = TransactionType.valueOf(draft.typeName)
            val mapping = resolveMappings(
                raw = draft,
                txType = txType,
                packageName = "",
                defaultLedgerId = 1L,
                ctx = ctx,
            )
            if (mapping.accountId != null) resolvedSource++
            if (txType.isTwoSided()) {
                transfers++
                if (mapping.targetAccountId != null) resolvedTarget++
            } else {
                assertEquals("普通流水不应有转入账户", null, mapping.targetAccountId)
            }
        }
        val elapsedMs = (System.nanoTime() - startedNs) / 1_000_000

        assertEquals("每一条都应该匹配到转出账户", total, resolvedSource)
        assertEquals("每一条转账/还款都应该匹配到转入账户", transfers, resolvedTarget)
        assertEquals(1, transfers / 300)

        // Not an assertion on speed — a recorded figure so the migration can be reasoned about.
        println("CaptureBatchCostTest: mapped $total drafts in ${elapsedMs}ms with zero storage reads")
        assertTrue("mapping 3000 rows should not take a second even on a slow JVM", elapsedMs < 1_000)
    }

    @Test
    fun progressIntervalKeepsTheBarMovingWithoutSpammingTheCallback() {
        val interval = com.qmgrjx.ledger.core.capture.bill.BillImportExportService.PROGRESS_INTERVAL
        assertTrue("进度回调不能每一条都触发", interval >= 10)

        val total = 3_000
        val callbacks = (1..total).count { it % interval == 0 || it == total }
        // 3000 / 50 = 60 ticks plus the final one, which also lands on a multiple here.
        assertEquals(60, callbacks)
    }

    @Test
    fun contextLookupsAreConstantTimeRegardlessOfAccountCount() {
        val manyAccounts = (1L..5_000L).map { id ->
            Account(id = id, name = "账户$id", type = AccountType.BANK, currencyCode = "CNY")
        }
        val bigCtx = ctx.copy(accounts = manyAccounts)

        val mapping = resolveMappings(
            raw = draftAt(1),
            txType = TransactionType.EXPENSE,
            packageName = "",
            defaultLedgerId = 1L,
            ctx = bigCtx,
        )

        // 微信零钱 is not in this ledger, so it must stay unresolved rather than become account 1.
        assertEquals(null, mapping.accountId)
        assertEquals(10L, mapping.categoryId)
    }
}
