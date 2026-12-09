package com.qmgrjx.ledger.core.capture.bill

import com.qmgrjx.ledger.core.model.Money
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * The identity of an imported row, and whether re-importing the same file twice stays idempotent.
 *
 * The ledger enforces this with a unique index on `dedupHash`, so the hash *is* the answer to
 * "have I seen this row before". Getting it wrong is silent in both directions: too loose and real
 * payments vanish as "already there", too tight and the ledger quietly doubles.
 *
 * Numbers here come from the reference export: hashing the content alone collapses 842 rows to 823.
 */
class BillImportDedupHashTest {

    private fun draftHashesFor(input: List<List<String>>): List<String> =
        BillImportParser.parseTableRows(input).drafts.map { it.dedupHash.orEmpty() }

    private fun header() = listOf(
        "日期", "收支类型", "金额", "类别", "二级分类", "账户", "账本",
        "退款", "退款明细", "优惠", "备注", "标签",
    )

    private fun row(
        date: String,
        flow: String,
        amount: String,
        category: String,
        sub: String,
        account: String,
        note: String,
        merchant: String = "",
    ): List<String> = listOf(
        date, flow, amount, category, sub, account, "日常账本",
        "", "", "", note, merchant,
    )

    /**
     * Three byte-identical rows are three real payments.
     *
     * 一木 has no order number, and its installment card records several equal payments in the same
     * minute. A content-only hash would store one and drop two as duplicates — reported as "already
     * there", so the user would never see anything wrong.
     */
    @Test
    fun threeIdenticalRowsGetThreeDistinctHashes() {
        val identical = row("2026-04-05 00:55", "支出", "-500.00", "金融", "分期", "分期乐", "还款")
        val hashes = draftHashesFor(
            listOf(header(), identical, identical, identical),
        )

        assertEquals("三行都得留下", 3, hashes.size)
        assertEquals("三个哈希必须互不相同，否则唯一索引会把两条当重复拒掉", 3, hashes.toSet().size)
    }

    /**
     * The exact scenario that `file + rowIndex` gets wrong: import a slice of the date range, then
     * import the whole range.
     *
     * With `file + rowIndex` the slice's row 1 and the full export's row 1 differ, so every row
     * inserts again and the ledger doubles. With content + occurrence, the slice's single row is
     * #0 and the full import's #0 is the same hash — already present, skipped — while #1 and #2 are
     * new. Three rows total, not four.
     */
    @Test
    fun importingASliceThenTheWholeRangeEndsAtThreeRowsNotFour() {
        val a = row("2026-04-05 00:55", "支出", "-500.00", "金融", "分期", "分期乐", "还款")

        // The slice: one of the three identical rows.
        val sliceHashes = draftHashesFor(listOf(header(), a))
        // The full export: all three.
        val fullHashes = draftHashesFor(listOf(header(), a, a, a))

        assertEquals(1, sliceHashes.size)
        assertEquals(3, fullHashes.size)
        assertEquals(
            "片段里的那一条必须与全量里的第一条同哈希，重导时才会被跳过",
            sliceHashes[0],
            fullHashes[0],
        )
        assertNotEquals(
            "全量里的其余两条必须是新行",
            sliceHashes[0],
            fullHashes[1],
        )
        val union = (sliceHashes + fullHashes).toSet()
        assertEquals("并集 = 3 条，不是 4 条", 3, union.size)
    }

    /** Importing the same file twice must produce the same hashes, or nothing is ever a duplicate. */
    @Test
    fun theSameFileImportedTwiceProducesIdenticalHashes() {
        val a = row("2026-04-05 00:55", "支出", "-500.00", "金融", "分期", "分期乐", "还款")
        val b = row("2026-04-06 12:11", "支出", "-30.00", "食品餐饮", "午餐", "储蓄银行B", "便利店")

        val first = draftHashesFor(listOf(header(), a, a, b))
        val second = draftHashesFor(listOf(header(), a, a, b))

        assertEquals("同一文件重导必须逐条同哈希，否则幂等不成立", first, second)
    }

    /**
     * The old fallback hashed only (type, amount, minute, merchant), so two different rows in the
     * same minute with the same amount collapsed. The note and category are part of the identity.
     */
    @Test
    fun rowsDifferingOnlyInNoteOrCategoryAreDistinct() {
        val lunchA = row("2026-11-22 09:42", "支出", "-30.00", "食品餐饮", "午餐", "储蓄银行A", "便利店")
        val lunchB = row("2026-11-22 09:42", "支出", "-30.00", "食品餐饮", "午餐", "储蓄银行A", "食堂")

        val hashes = draftHashesFor(listOf(header(), lunchA, lunchB))

        assertEquals(2, hashes.size)
        assertEquals("同分钟内同金额但备注不同，是两笔", 2, hashes.toSet().size)
    }

    /** An occurrence counter must not make two materially different rows collide either. */
    @Test
    fun theOccurrenceSuffixIsPerContentNotGlobal() {
        val a = row("2026-11-22 09:42", "支出", "-30.00", "食品餐饮", "午餐", "储蓄银行A", "便利店")
        val b = row("2026-11-22 09:43", "支出", "-30.00", "食品餐饮", "午餐", "储蓄银行A", "食堂")

        // Both are the "first" row of their own content.
        val hashes = draftHashesFor(listOf(header(), a, b))

        assertNotEquals(hashes[0], hashes[1])
    }

    /**
     * Dropped rows still consume their ordinal: the fee-dropping rule must not renumber the rows
     * around it, or an import that includes a dropped row would hash differently from one that
     * does not, and re-importing the same file would double it.
     */
    @Test
    fun droppedFeeRowsDoNotDisturbTheOrdinalsOfKeptRows() {
        val interest = row("2026-11-16 12:11", "支出", "-352.42", "其他", "", "", "分期M 还款利息")
        val kept = row("2026-11-16 12:12", "支出", "-30.00", "食品餐饮", "午餐", "储蓄银行A", "便利店")

        val withInterest = draftHashesFor(listOf(header(), kept, interest))
        val withoutInterest = draftHashesFor(listOf(header(), kept))

        assertEquals("利息行被丢弃后只剩一条", 1, withInterest.size)
        assertEquals(
            "被丢弃的行不能让后面的行换一个哈希",
            withoutInterest[0],
            withInterest[0],
        )
    }

    /** An unnamed-but-real row still gets a stable identity. */
    @Test
    fun aRowWithNoMerchantStillHashesStably() {
        val unnamed = row("2026-11-13 14:21", "支出", "-98.00", "购物消费", "", "", "")

        val first = draftHashesFor(listOf(header(), unnamed))
        val second = draftHashesFor(listOf(header(), unnamed))

        assertEquals(first, second)
        assertEquals("不是空哈希，否则会被当作没有身份而重复插入", true, first[0].isNotBlank())
    }

    /**
     * Two sheets that differ only in their empty trailing columns are the same row.
     *
     * 一木's transfer sheet omits the last attachment columns entirely on data rows while its header
     * has them, so the same row can arrive padded or not.
     */
    @Test
    fun trailingEmptyColumnsDoNotChangeARowsIdentity() {
        val padded = header()
        val short = row("2026-11-13 14:21", "支出", "-98.00", "购物消费", "", "储蓄银行A", "")

        assertEquals(
            BillImportParser.contentHashOf(short),
            BillImportParser.contentHashOf(short + listOf("", "", "")),
        )
    }

    /** The hash is stable against incidental whitespace, which a CSV round-trip introduces. */
    @Test
    fun surroundingWhitespaceDoesNotChangeARowsIdentity() {
        val clean = row("2026-11-13 14:21", "支出", "-98.00", "购物消费", "", "储蓄银行A", "")
        val padded = clean.map { "  $it  " }

        assertEquals(
            BillImportParser.contentHashOf(clean),
            BillImportParser.contentHashOf(padded),
        )
    }

    /** Balance corrections need a stable identity too, sign included. */
    @Test
    fun aSignFlipChangesTheIdentityOfABalanceCorrection() {
        val plus = row("2026-11-16 11:20", "收入", "16206.06", "其他", "", "储蓄银行B", "储蓄银行B 账户余额补齐")
        val minus = row("2026-11-16 11:20", "收入", "-16206.06", "其他", "", "储蓄银行B", "储蓄银行B 账户余额补齐")

        assertNotEquals(
            BillImportParser.contentHashOf(plus),
            BillImportParser.contentHashOf(minus),
        )
    }

    /** The stored amount for a correction is signed; its hash has to follow the signed value. */
    @Test
    fun aNegativeCorrectionStoresAndHashesTheSignedAmount() {
        val negative = row("2026-11-16 11:20", "支出", "-2602.63", "其他", "", "储蓄银行B", "储蓄银行B 账户余额补齐")
        val draft = BillImportParser.parseTableRows(listOf(header(), negative)).drafts.single()

        assertEquals(Money.parse("-2602.63")!!.scaled, draft.amountScaled)
    }
}
