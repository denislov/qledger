package com.qmgrjx.ledger.core.capture.bill

import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Direction and sign, which is where this parser silently went wrong.
 *
 * Every assertion here would pass on a ledger that looks perfectly healthy: the rows land, the
 * counts look right, and only the net worth is wrong by 162,531.66. That is the whole reason these
 * are pinned separately from the row-count tests.
 */
class BillImportSignTest {

    private val header = listOf(
        "日期", "收支类型", "金额", "类别", "二级分类", "账户", "账本",
        "退款", "退款明细", "优惠", "备注", "标签",
    )

    private fun parse(vararg rows: List<String>): BillImportPreview {
        val table = mutableListOf(header)
        table.addAll(rows)
        return BillImportParser.parseTableRows(table)
    }

    private fun row(
        date: String,
        flow: String,
        amount: String,
        category: String,
        subCategory: String,
        account: String,
        note: String,
    ): List<String> = listOf(
        date, flow, amount, category, subCategory, account, "日常账本",
        "", "", "", note, "",
    )

    /**
     * The bug: `Money.parse(raw).abs()` threw away the direction of every balance correction.
     *
     * A correction says "the account really holds this much, not what the ledger thinks", so its
     * sign *is* the movement. 12 of the 37 corrections in the reference export are negative; forcing
     * them positive turned a net worth of −75,748.81 into +86,782.85.
     */
    @Test
    fun aNegativeBalanceCorrectionKeepsItsMinusSign() {
        val preview = parse(
            row("2026-11-16 11:20", "支出", "-2602.63", "其他", "", "储蓄银行B", "储蓄银行B 账户余额补齐"),
        )

        assertEquals(1, preview.drafts.size)
        val draft = preview.drafts.single()
        assertEquals(TransactionType.BALANCE_ADJUSTMENT.name, draft.typeName)
        assertEquals(
            "余额校准必须带符号：它是余额往哪边动的唯一信息",
            Money.parse("-2602.63")!!.scaled,
            draft.amountScaled,
        )
    }

    @Test
    fun aPositiveBalanceCorrectionKeepsItsPlusSign() {
        val preview = parse(
            row("2026-11-16 11:20", "收入", "16206.06", "其他", "", "储蓄银行B", "储蓄银行B 账户余额补齐"),
        )

        val draft = preview.drafts.single()
        assertEquals(TransactionType.BALANCE_ADJUSTMENT.name, draft.typeName)
        assertEquals(Money.parse("16206.06")!!.scaled, draft.amountScaled)
    }

    /**
     * A correction is neither income nor spending. Copying its 收支类型 through is what made a
     * 15,112.65 income year read as 91,264.37.
     */
    @Test
    fun aBalanceCorrectionIsNotCountedAsIncomeOrExpense() {
        val preview = parse(
            row("2026-11-16 11:20", "收入", "16206.06", "其他", "", "储蓄银行B", "储蓄银行B 账户余额补齐"),
            row("2026-11-16 11:21", "支出", "-2602.63", "其他", "", "储蓄银行B", "储蓄银行B 账户余额补齐"),
            row("2026-11-16 12:00", "支出", "-30.00", "食品餐饮", "午餐", "储蓄银行B", "便利店"),
        )

        assertEquals(3, preview.drafts.size)
        val types = preview.drafts.map { it.typeName }
        assertEquals(2, types.count { it == TransactionType.BALANCE_ADJUSTMENT.name })
        assertEquals(1, types.count { it == TransactionType.EXPENSE.name })
        assertEquals(
            "校准行不能落成收入",
            0,
            types.count { it == TransactionType.INCOME.name },
        )
    }

    /**
     * Ordinary rows are magnitudes — the direction lives in the type, so a negative expense is
     * still an expense of that size. This is the half of the rule that `.abs()` got right, and it
     * has to keep working now that the correction path is different.
     */
    @Test
    fun anOrdinaryExpenseIsStoredAsAMagnitude() {
        val preview = parse(
            row("2026-11-22 09:42", "支出", "-310.7", "购物消费", "母婴玩具", "储蓄银行A", "商户"),
            row("2026-11-22 09:43", "收入", "88.00", "收入", "工资", "储蓄银行A", "工资"),
        )

        assertEquals(Money.parse("310.70")!!.scaled, preview.drafts[0].amountScaled)
        assertEquals(TransactionType.EXPENSE.name, preview.drafts[0].typeName)
        assertEquals(Money.parse("88.00")!!.scaled, preview.drafts[1].amountScaled)
        assertEquals(TransactionType.INCOME.name, preview.drafts[1].typeName)
    }

    /**
     * A zero-amount row is a real row, not a broken one.
     *
     * 一木 exports `-0.0` placeholders and lets a user record a genuine 0.00 entry. Rejecting zero
     * as "not positive" is a different rule from rejecting a bad amount, and it drops rows the
     * user can see in their own spreadsheet.
     */
    @Test
    fun aZeroAmountExpenseIsStillARow() {
        val preview = parse(
            row("2020-01-01 10:01", "支出", "-0.0", "其他", "", "储蓄银行A", ""),
            row("2020-01-01 10:02", "收入", "0.0", "收入", "其他", "储蓄银行A", ""),
        )

        assertEquals("0 元行不能被当成坏数据丢掉", 2, preview.drafts.size)
        assertEquals(Money.ZERO.scaled, preview.drafts[0].amountScaled)
        assertEquals(Money.ZERO.scaled, preview.drafts[1].amountScaled)
    }

    /**
     * 一木 records repayment interest and transfer fees twice: as an expense row in the bill sheet,
     * and as the `手续费` of the matching row in its separate transfer export. Keeping both counts
     * the same money twice — 3,907.08 in the reference export.
     */
    @Test
    fun interestAndTransferFeeRowsAreDroppedAndCounted() {
        val preview = parse(
            row("2026-11-16 12:11", "支出", "-352.42", "其他", "", "", "分期M 还款利息"),
            row("2026-11-16 12:11", "支出", "-0.0", "其他", "", "", "分期M 还款利息"),
            row("2026-05-02 22:11", "支出", "-1.4", "其他", "", "钱包I-零钱", "钱包I-零钱 转账手续费"),
            row("2026-05-02 22:12", "支出", "-30.00", "食品餐饮", "午餐", "储蓄银行B", "便利店"),
        )

        assertEquals("只有便利店那一条该留下", 1, preview.drafts.size)
        assertEquals(3, preview.skippedDuplicateFeeRows)
        assertTrue(
            "丢掉的利息不能算进「没看懂」——那是两件不同的事",
            preview.skippedRows == 0,
        )
    }

    /**
     * The row-kind predicates match on the trailing phrase, so a renamed source app degrades to
     * "no rows matched" instead of dropping or converting the wrong rows.
     */
    @Test
    fun theRowKindMarkersAreTrailingPhrasesNotExactStrings() {
        assertTrue(BillImportParser.isBalanceAdjustmentRow("储蓄银行B5777 账户余额补齐"))
        assertTrue(BillImportParser.isDuplicatedFeeRow("工商银行7232 还款利息"))
        assertTrue(BillImportParser.isDuplicatedFeeRow("钱包I-零钱 转账手续费"))

        assertEquals(false, BillImportParser.isBalanceAdjustmentRow(""))
        assertEquals(false, BillImportParser.isBalanceAdjustmentRow("买了点东西"))
        assertEquals(false, BillImportParser.isDuplicatedFeeRow("备注里提到还款利息但结尾不是"))
        assertEquals(
            "不能因为含「手续费」三个字就丢，那只在转账导出里重复",
            false,
            BillImportParser.isDuplicatedFeeRow("刷卡手续费 30 元"),
        )
    }

    /**
     * 一木's header row uses 日期 / 收支类型 / 金额 / 类别 / 二级分类. None of them contains 时间, so the
     * old time-column predicate scored -1 and every single row was skipped as unparseable — while
     * the screen still said "通用银行/表格账单", which looks like a file problem, not a parser one.
     */
    @Test
    fun aYimuHeaderIsRecognisedAndItsColumnsAreFound() {
        val preview = parse(
            row("2026-11-22 09:42", "支出", "-310.7", "购物消费", "母婴玩具", "储蓄银行A", "商户"),
        )

        assertEquals("一木记账导出的账单", preview.formatLabel)
        assertEquals("日期列必须能找到，否则整张表 0 条", 1, preview.drafts.size)
    }

    /**
     * 类别 is the parent, 二级分类 the child. A `contains("分类")` predicate matches 二级分类 first and
     * loses the top level entirely, so the exact name has to win.
     */
    @Test
    fun theTopLevelCategoryWinsOverTheSubCategory() {
        val preview = parse(
            row("2026-11-22 09:42", "支出", "-310.7", "购物消费", "母婴玩具", "储蓄银行A", "商户"),
        )

        assertEquals("二级分类更具体，优先用它", "母婴玩具", preview.drafts.single().suggestedCategoryHint)
    }

    @Test
    fun theSubCategoryFallsBackToTheTopLevelOne() {
        val preview = parse(
            row("2026-11-22 09:42", "支出", "-310.7", "购物消费", "", "储蓄银行A", "商户"),
        )

        assertEquals("购物消费", preview.drafts.single().suggestedCategoryHint)
    }

    /** The old header forms still have to work; this reader also serves WeChat and Alipay exports. */
    @Test
    fun aWechatStyleHeaderStillParses() {
        val rows = listOf(
            listOf("交易时间", "交易类型", "交易对方", "商品", "收/支", "金额(元)", "支付方式", "备注"),
            listOf("2026-11-22 09:42", "商户消费", "便利店", "水", "支出", "¥3.00", "零钱", "/"),
        )

        val preview = BillImportParser.parseTableRows(rows)

        assertEquals("微信账单", preview.formatLabel)
        assertEquals(1, preview.drafts.size)
        assertEquals(Money.parse("3.00")!!.scaled, preview.drafts.single().amountScaled)
    }
}
