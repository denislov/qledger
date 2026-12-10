package com.qmgrjx.ledger.feature.assets

import com.qmgrjx.ledger.core.model.AccountType
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.hasStatementCycle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The form used to end with a block headed 保存后是这样 and a sentence built from eleven parts,
 * which made the dialog taller than the settings it described. It is now one line under the title,
 * truncated when it does not fit — so the parts have to be ordered and worded for a line that will
 * be cut, not for a block that can wrap.
 *
 * The failure this guards against: the read-back disagreeing with the field above it. A loan whose
 * amount field is 借款总额 must not come back as 总额度, and a liability with nothing owed must say
 * 已经还清 rather than printing a bare ¥0.00.
 */
class DraftSummaryTest {

    private fun summary(
        type: AccountType = AccountType.BANK,
        name: String = "招商储蓄卡",
        balance: Money = Money.fromMajor(15_000),
        limit: Money = Money.ZERO,
        billDay: Int? = null,
        repayDay: Int? = null,
        hasStatement: Boolean = type.hasStatementCycle,
        pinned: Boolean = false,
    ) = draftSummary(
        name = name,
        type = type,
        currency = "CNY",
        balance = balance,
        limit = limit,
        billDay = billDay,
        repayDay = repayDay,
        hasStatement = hasStatement,
        pinned = pinned,
    )

    /** The name leads, because it is the only part the user is sure about while typing. */
    @Test
    fun theSummaryStartsWithTheName() {
        assertTrue(summary(name = "招商储蓄卡").startsWith("招商储蓄卡"))
    }

    @Test
    fun aBlankNameStillSaysSomething() {
        assertTrue(summary(name = "  ").startsWith("未命名账户"))
    }

    /**
     * The loan case, which the previous round fixed in the field label and must not regress here:
     * 借款总额 in, 借款总额 out.
     */
    @Test
    fun aLoansAmountIsCalledBorrowedNotALimit() {
        val line = summary(
            type = AccountType.LOAN,
            name = "分期乐",
            balance = Money.fromMajor(-25_000),
            limit = Money.fromMajor(50_000),
        )
        assertTrue(line, line.contains("借款总额"))
        assertFalse(line, line.contains("总额度"))
    }

    @Test
    fun aCardsAmountIsStillALimit() {
        val line = summary(
            type = AccountType.CREDIT_CARD,
            name = "招行信用卡",
            limit = Money.fromMajor(30_000),
            billDay = 5,
            repayDay = 23,
        )
        assertTrue(line, line.contains("总额度"))
        assertTrue(line, line.contains("每月 5 号出账 / 23 号还款"))
    }

    /** Nothing owed on a liability is 已经还清, never a bare 0. */
    @Test
    fun aPaidOffLiabilitySaysSo() {
        val line = summary(type = AccountType.CREDIT_CARD, balance = Money.ZERO, limit = Money.fromMajor(30_000))
        assertTrue(line, line.contains("已经还清"))
    }

    @Test
    fun aLiabilityThatOwesSaysHowMuch() {
        val line = summary(type = AccountType.CREDIT_CARD, balance = Money.fromMajor(-12_500), limit = Money.fromMajor(20_000))
        assertTrue(line, line.contains("还欠"))
    }

    /** An overdrawn wallet is money in the negative, not a debt to a lender. */
    @Test
    fun anOverdrawnAssetIsSaidOutLoud() {
        val line = summary(type = AccountType.PREPAID, balance = Money.fromMajor(-50))
        assertTrue(line, line.contains("透支"))
        assertTrue(line, line.contains("这笔算负债"))
    }

    /** A statement type with no days filled in must not claim a cycle it does not have. */
    @Test
    fun aStatementTypeWithNoDaysSaysNothingAboutThem() {
        val line = summary(type = AccountType.CREDIT_CARD, limit = Money.fromMajor(30_000))
        assertFalse(line, line.contains("出账"))
    }

    @Test
    fun pinnedIsMentionedSoTheUserSeesThatItTook() {
        assertTrue(summary(pinned = true).contains("置顶"))
        assertFalse(summary(pinned = false).contains("置顶"))
    }

    /**
     * Four parts is already more than fits on one line at font scale 1.3. The summary is truncated
     * rather than wrapped, so the order decides what survives: name, type, money, then the rest.
     */
    @Test
    fun thePartsThatMatterMostComeFirst() {
        val parts = summary(
            type = AccountType.CREDIT_CARD,
            name = "招行信用卡",
            balance = Money.fromMajor(-12_500),
            limit = Money.fromMajor(30_000),
            billDay = 5,
            repayDay = 23,
            pinned = true,
        ).split(" · ")
        assertEquals("招行信用卡", parts[0])
        assertEquals("信用卡", parts[1])
        assertEquals("CNY", parts[2])
        assertTrue(parts[3].contains("总额度"))
        assertEquals("置顶", parts.last())
    }
}
