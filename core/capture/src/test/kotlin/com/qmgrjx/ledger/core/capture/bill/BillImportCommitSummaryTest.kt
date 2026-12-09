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

    /**
     * The guidance card is priced, not just counted, and every number in it comes from the file.
     *
     * On the reference export this is the shape: 50 unnamed payers carrying 6,418.09 of 8,403.73.
     * "50 笔" alone reads as a rounding error and users skip it; "占这次手续费的 76%" is what makes
     * them go and create the account.
     */
    @Test
    fun payerlessFeeIsPricedAgainstTheWholeImport() {
        val summary = BillImportCommitSummary(
            importedCount = 31,
            duplicateCount = 0,
            failedCount = 50,
            unmatchedAccounts = listOf(
                BillImportUnmatchedAccount(
                    accountHint = "无账户",
                    rowCount = 50,
                    isTargetSide = false,
                    feeScaled = Money.parse("6418.09")!!.scaled,
                    // 50 rows say 无账户 but only 39 of them charge a fee, and the priced count is
                    // the fee-bearing subset: reading rowCount here said 50 repayments for 39.
                    feeRowCount = 39,
                    // What makes this group the stand-in payer's job rather than a missing account
                    // to create: 一木 wrote its sentinel, so nobody recorded a payer.
                    payerNotRecorded = true,
                ),
                BillImportUnmatchedAccount(
                    accountHint = "",
                    rowCount = 2,
                    isTargetSide = false,
                    feeScaled = 0L,
                    payerNotRecorded = true,
                ),
            ),
            feeScaledTotal = Money.parse("8403.73")!!.scaled,
        )

        val cost = summary.payerlessCost()

        assertEquals(
            "带手续费的只有 39 行，50 行里 11 行免息；说 50 笔还款会把还款数说多", 39, cost?.rowCount,
        )
        assertEquals(Money.parse("6418.09")!!.scaled, cost?.feeScaled)
        assertEquals("76% 的手续费长在这 50 行上", 76, cost?.percentOfFee)
    }

    /** A fee-less unknown account is still worth reporting, just not worth pricing. */
    @Test
    fun anUnmatchedAccountWithoutAFeeIsNotPriced() {
        val summary = BillImportCommitSummary(
            importedCount = 700,
            duplicateCount = 0,
            failedCount = 2,
            unmatchedAccounts = listOf(
                BillImportUnmatchedAccount(
                    accountHint = "",
                    rowCount = 2,
                    isTargetSide = false,
                    feeScaled = 0L,
                    payerNotRecorded = true,
                ),
            ),
            feeScaledTotal = 0L,
        )

        assertEquals(null, summary.payerlessCost())
    }

    /**
     * A gap on the receiving side has not charged anything yet, so it must never be counted as
     * lost fee — that would invent a number the user cannot find anywhere in their statement.
     */
    @Test
    fun aMissingReceivingAccountIsNotCountedAsLostFee() {
        val summary = BillImportCommitSummary(
            importedCount = 60,
            duplicateCount = 0,
            failedCount = 3,
            unmatchedAccounts = listOf(
                BillImportUnmatchedAccount("招商银行", 3, isTargetSide = true, feeScaled = Money.parse("120.00")!!.scaled),
            ),
            feeScaledTotal = Money.parse("120.00")!!.scaled,
        )

        assertEquals(null, summary.payerlessCost())
    }

    /** A share with no denominator must be absent, not 0% or a divide-by-zero. */
    @Test
    fun aShareWithoutATotalIsUnknownRatherThanZero() {
        val summary = BillImportCommitSummary(
            importedCount = 10,
            duplicateCount = 0,
            failedCount = 1,
            unmatchedAccounts = listOf(
                BillImportUnmatchedAccount(
                    accountHint = "无账户",
                    rowCount = 1,
                    isTargetSide = false,
                    feeScaled = 500L,
                    feeRowCount = 1,
                    payerNotRecorded = true,
                ),
            ),
            feeScaledTotal = 0L,
        )

        val cost = summary.payerlessCost()
        assertEquals(1, cost?.rowCount)
        assertEquals(null, cost?.shareOfFee)
        assertEquals("没有分母时不能写成 0%", null, cost?.percentOfFee)
    }

    /**
     * A named account this ledger lacks is **not** an unrecorded payer, and must never be priced as
     * one.
     *
     * This is the regression guard for the bug that put 682 rows of a fresh install into three
     * seeded accounts and then an entire 869-row file onto one placeholder on a single press:
     * `花呗` carries a fee, so a price computed from "any payer-side group with a fee" cheerfully
     * folded it into 「这些记录没写付款账户」 and offered to send its rows to the stand-in.
     */
    @Test
    fun aNamedAccountTheLedgerLacksIsNotAnUnrecordedPayer() {
        val summary = BillImportCommitSummary(
            importedCount = 31,
            duplicateCount = 0,
            failedCount = 52,
            unmatchedAccounts = listOf(
                BillImportUnmatchedAccount(
                    "花呗",
                    209,
                    isTargetSide = false,
                    feeScaled = Money.parse("1500.00")!!.scaled,
                    feeRowCount = 20,
                    payerNotRecorded = false,
                ),
                BillImportUnmatchedAccount(
                    "无账户",
                    50,
                    isTargetSide = false,
                    feeScaled = Money.parse("6418.09")!!.scaled,
                    feeRowCount = 39,
                    payerNotRecorded = true,
                ),
            ),
            feeScaledTotal = Money.parse("8403.73")!!.scaled,
        )

        assertEquals(
            "只有没记付款账户的组算承接账户的账",
            listOf("无账户"),
            summary.payerlessGroups().map { it.accountHint },
        )
        val cost = summary.payerlessCost()
        assertEquals(39, cost?.rowCount)
        assertEquals(1, cost?.accountCount)
        assertEquals(
            "花呗的 1,500.00 手续费不属于「不知道从哪张卡出去」，它有自己的账户可建",
            Money.parse("6418.09")!!.scaled,
            cost?.feeScaled,
        )
    }

    /**
     * Every row the stand-in would take, including the ones with no fee.
     *
     * Two numbers answer two questions and the copy uses both: 「一共 N 笔」 (rows, so the user knows
     * the size of the hole) and 「带手续费的 M 笔合计 X」 (the money, so they know it is worth
     * fixing). They differ by the fee-less rows — 11 on the reference export.
     */
    @Test
    fun theStandInTakesEveryUnrecordedRowNotJustTheFeeBearingOnes() {
        val summary = BillImportCommitSummary(
            importedCount = 817,
            duplicateCount = 0,
            failedCount = 52,
            unmatchedAccounts = listOf(
                BillImportUnmatchedAccount(
                    "无账户", 50, isTargetSide = false,
                    feeScaled = Money.parse("6418.09")!!.scaled, feeRowCount = 39, payerNotRecorded = true,
                ),
                BillImportUnmatchedAccount("", 2, isTargetSide = false, payerNotRecorded = true),
                // Target-side, so it is a different question entirely: nothing has been charged.
                BillImportUnmatchedAccount(
                    "招商银行", 3, isTargetSide = true, feeScaled = 120L, payerNotRecorded = true,
                ),
            ),
            feeScaledTotal = Money.parse("8403.73")!!.scaled,
        )

        assertEquals(52, summary.payerlessGroups().sumOf { it.rowCount })
        assertEquals(2, summary.payerlessGroups().size)
        assertEquals("转入方一行都不该进来", 0, summary.payerlessGroups().count { it.isTargetSide })
        assertEquals(39, summary.payerlessCost()?.rowCount)
    }

    /**
     * The list on screen is truncated at five, so order decides what the user never sees.
     *
     * Sorted by size alone, the 50-row `无账户` group — most of the lost fee in the export — sat
     * behind six bigger groups of ordinary spending and was cut off, while the note underneath it
     * described exactly those rows. Fee-bearing payer-side groups must come first.
     */
    @Test
    fun theCostliestUnmatchedGroupSortsFirstSoTruncationCannotHideIt() {
        val groups = listOf(
            BillImportUnmatchedAccount("微信钱包-零钱", 207, isTargetSide = false),
            BillImportUnmatchedAccount("支付宝", 190, isTargetSide = false),
            BillImportUnmatchedAccount("花呗", 180, isTargetSide = false),
            BillImportUnmatchedAccount("招商银行", 160, isTargetSide = true, feeScaled = 900L),
            BillImportUnmatchedAccount("农业银行5777", 120, isTargetSide = false),
            BillImportUnmatchedAccount(
                "无账户", 50, isTargetSide = false,
                feeScaled = Money.parse("6418.09")!!.scaled, feeRowCount = 39, payerNotRecorded = true,
            ),
        ).sortedWith(UNMATCHED_ACCOUNT_ORDER)

        assertEquals("最贵的那个问题必须排第一", "无账户", groups.first().accountHint)
        assertEquals(
            "其余按笔数倒序，顺序对用户仍然是「先看大的」",
            listOf("微信钱包-零钱", "支付宝", "花呗", "招商银行", "农业银行5777"),
            groups.drop(1).map { it.accountHint },
        )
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
