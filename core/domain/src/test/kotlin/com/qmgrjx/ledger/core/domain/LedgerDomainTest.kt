package com.qmgrjx.ledger.core.domain

import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.AccountType
import com.qmgrjx.ledger.core.model.Category
import com.qmgrjx.ledger.core.model.FlowType
import com.qmgrjx.ledger.core.model.FxRate
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.Transaction
import com.qmgrjx.ledger.core.model.TransactionDetail
import com.qmgrjx.ledger.core.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigDecimal

class LedgerDomainTest {

    @Test
    fun expenseAndTransferBalanceDeltasAreExactAndReversible() {
        val expense = Transaction(
            ledgerId = 1L,
            type = TransactionType.EXPENSE,
            accountId = 10L,
            originalAmount = Money.parse("58.50")!!,
            originalCurrency = "CNY",
            accountAmount = Money.parse("58.50")!!,
            occurredAtEpochMs = 1_700_000_000_000L,
        )
        val deltas = BalanceDeltaCalculator.computeDeltas(expense)
        assertEquals(1, deltas.size)
        assertEquals(Money.parse("-58.50")!!, deltas[0].delta)

        val inverted = BalanceDeltaCalculator.invert(deltas)
        assertEquals(Money.parse("58.50")!!, inverted[0].delta)

        val transferWithFee = Transaction(
            ledgerId = 1L,
            type = TransactionType.TRANSFER,
            accountId = 10L,
            targetAccountId = 20L,
            originalAmount = Money.parse("1000.00")!!,
            originalCurrency = "CNY",
            accountAmount = Money.parse("1000.00")!!,
            targetAmount = Money.parse("1000.00")!!,
            feeAmount = Money.parse("1.00")!!,
            occurredAtEpochMs = 1_700_000_000_000L,
        )
        val transferDeltas = BalanceDeltaCalculator.computeDeltas(transferWithFee)
        assertEquals(2, transferDeltas.size)
        assertEquals(Money.parse("-1001.00")!!, transferDeltas[0].delta)
        assertEquals(Money.parse("1000.00")!!, transferDeltas[1].delta)
    }

    @Test
    fun fxConverterSupportsDirectInverseAndTriangulation() {
        val rates = listOf(
            FxRate("USD", "CNY", "7.2000", 0L),
            FxRate("JPY", "CNY", "0.0500", 0L),
        )
        val usdToCny = FxConverter.convert(Money.fromMajor(100), "USD", "CNY", rates)
        assertEquals(Money.fromMajor(720), usdToCny)

        val cnyToUsd = FxConverter.convert(Money.fromMajor(720), "CNY", "USD", rates)
        assertEquals(Money.fromMajor(100), cnyToUsd)

        val usdToJpyRate = FxConverter.resolveRate("USD", "JPY", rates)
        assertEquals(BigDecimal("144.000000"), usdToJpyRate)
    }

    @Test
    fun assetOverviewSeparatesAssetsLiabilitiesAndIsolatedLedgers() {
        val rates = listOf(FxRate("USD", "CNY", "7.0000", 0L))
        val accounts = listOf(
            Account(id = 1, name = "储蓄卡", type = AccountType.BANK, currencyCode = "CNY", balance = Money.fromMajor(10_000)),
            Account(id = 2, name = "美元卡", type = AccountType.BANK, currencyCode = "USD", balance = Money.fromMajor(1_000)),
            Account(id = 3, name = "信用卡", type = AccountType.CREDIT_CARD, currencyCode = "CNY", balance = Money.fromMajor(-2_500)),
            Account(id = 4, name = "副业专户", type = AccountType.BANK, currencyCode = "CNY", balance = Money.fromMajor(50_000), scopeLedgerId = 3L, includeInNetWorth = false),
        )

        val personal = AnalyticsCalculator.computeAssetOverview(accounts, "CNY", rates)
        assertEquals(Money.fromMajor(17_000), personal.totalAssets)
        assertEquals(Money.fromMajor(2_500), personal.totalLiabilities)
        assertEquals(Money.fromMajor(14_500), personal.netWorth)

        val isolated = AnalyticsCalculator.computeAssetOverview(accounts, "CNY", rates, includeIsolatedLedgerId = 3L)
        assertEquals(Money.fromMajor(50_000), isolated.totalAssets)
        assertEquals(Money.ZERO, isolated.totalLiabilities)
    }

    @Test
    fun categoryBreakdownRollsUpChildCategoriesToParent() {
        val parent = Category(id = 1, parentId = null, name = "餐饮", flowType = FlowType.EXPENSE, icon = "restaurant", colorArgb = 0xFFE65100L)
        val child = Category(id = 2, parentId = 1, name = "咖啡", flowType = FlowType.EXPENSE, icon = "coffee", colorArgb = 0xFFE65100L)
        val account = Account(id = 1, name = "微信", type = AccountType.E_WALLET, currencyCode = "CNY")

        val details = listOf(
            TransactionDetail(
                transaction = Transaction(
                    ledgerId = 1, type = TransactionType.EXPENSE, accountId = 1, categoryId = 2,
                    originalAmount = Money.fromMajor(30), originalCurrency = "CNY",
                    accountAmount = Money.fromMajor(30), occurredAtEpochMs = 1_700_000_000_000L,
                ),
                ledger = null, account = account, targetAccount = null, category = child, parentCategory = parent,
            ),
            TransactionDetail(
                transaction = Transaction(
                    ledgerId = 1, type = TransactionType.EXPENSE, accountId = 1, categoryId = 1,
                    originalAmount = Money.fromMajor(70), originalCurrency = "CNY",
                    accountAmount = Money.fromMajor(70), occurredAtEpochMs = 1_700_000_000_000L,
                ),
                ledger = null, account = account, targetAccount = null, category = parent, parentCategory = null,
            ),
        )

        val breakdown = AnalyticsCalculator.computeCategoryBreakdown(details, FlowType.EXPENSE, "CNY", emptyList())
        assertEquals(1, breakdown.size)
        assertEquals("餐饮", breakdown[0].categoryName)
        assertEquals(Money.fromMajor(100), breakdown[0].amount)
        assertEquals(1.0f, breakdown[0].ratio, 0.001f)
    }
}
