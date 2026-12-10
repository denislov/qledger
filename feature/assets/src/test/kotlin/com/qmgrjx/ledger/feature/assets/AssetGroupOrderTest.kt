package com.qmgrjx.ledger.feature.assets

import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.AccountType
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The reference app puts the credit group above the cash group, and this pins that order.
 *
 * Why above: the credit group is the only one with a date attached to it (出账日, 还款日) and an
 * amount that has to be paid; the cash group is a total nobody has to act on. The order the
 * overview happens to arrive in follows the account list, which follows creation order, so
 * whether the bill sits on the first screen depended on which account was added first.
 *
 * Only groups that actually hold money owed move up. An empty group, or one whose accounts are
 * all cash, must keep the position the overview gave it — otherwise a stray empty "信用账户"
 * would jump over every real account.
 */
class AssetGroupOrderTest {

    private fun account(id: Long, name: String, type: AccountType) = Account(
        id = id,
        name = name,
        type = type,
    )

    private fun titlesOf(groups: Map<String, List<Account>>) = orderedAssetGroups(groups).map { it.first }

    @Test
    fun theCreditGroupComesBeforeTheCashGroup() {
        val groups = linkedMapOf(
            "流动资金" to listOf(
                account(1L, "招商储蓄卡", AccountType.BANK),
                account(2L, "零钱", AccountType.E_WALLET),
            ),
            "信用账户" to listOf(
                account(3L, "招行信用卡", AccountType.CREDIT_CARD),
            ),
        )

        assertEquals(listOf("信用账户", "流动资金"), titlesOf(groups))
    }

    @Test
    fun aLoanIsAlsoADebtAndMovesUp() {
        val groups = linkedMapOf(
            "流动资金" to listOf(account(1L, "现金", AccountType.CASH)),
            "信用账户" to listOf(account(2L, "某网贷", AccountType.LOAN)),
        )

        assertEquals(listOf("信用账户", "流动资金"), titlesOf(groups))
    }

    /** Two debt groups keep the order the overview gave them. */
    @Test
    fun groupsOfTheSameKindKeepTheirOrder() {
        val groups = linkedMapOf(
            "A 组" to listOf(account(1L, "信用卡", AccountType.CREDIT_CARD)),
            "B 组" to listOf(account(2L, "网贷", AccountType.LOAN)),
            "C 组" to listOf(account(3L, "现金", AccountType.CASH)),
            "D 组" to listOf(account(4L, "储蓄卡", AccountType.BANK)),
        )

        assertEquals(listOf("A 组", "B 组", "C 组", "D 组"), titlesOf(groups))
    }

    /** An empty group has no account saying it is a debt, so it must not be promoted. */
    @Test
    fun anEmptyGroupStaysWhereItWas() {
        val groups = linkedMapOf(
            "流动资金" to listOf(account(1L, "现金", AccountType.CASH)),
            "信用账户" to emptyList(),
        )

        assertEquals(listOf("流动资金", "信用账户"), titlesOf(groups))
    }

    @Test
    fun everyGroupSurvivesTheReorder() {
        val groups = linkedMapOf(
            "流动资金" to listOf(account(1L, "现金", AccountType.CASH)),
            "信用账户" to listOf(account(2L, "信用卡", AccountType.CREDIT_CARD)),
        )

        assertEquals(groups.keys.toSet(), titlesOf(groups).toSet())
    }
}
