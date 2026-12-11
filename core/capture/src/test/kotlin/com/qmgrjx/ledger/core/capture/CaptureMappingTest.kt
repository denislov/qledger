package com.qmgrjx.ledger.core.capture

import com.qmgrjx.ledger.core.domain.BalanceDeltaCalculator
import com.qmgrjx.ledger.core.domain.FxRateTable
import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.AccountProfile
import com.qmgrjx.ledger.core.model.AccountType
import com.qmgrjx.ledger.core.model.Category
import com.qmgrjx.ledger.core.model.FlowType
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.TransactionDraft
import com.qmgrjx.ledger.core.model.TransactionSource
import com.qmgrjx.ledger.core.model.TransactionType
import com.qmgrjx.ledger.core.model.UserPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Covers the two things that go wrong silently when a real ledger is migrated from another app:
 * a transfer stored as a one-sided row, and an account name that does not exist here being
 * quietly redirected somewhere else.
 */
class CaptureMappingTest {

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

    private fun ctx(
        accountMapping: Map<String, Long> = emptyMap(),
        autoCaptureSilent: Boolean = false,
    ) = CaptureContext(
        prefs = UserPreferences(activeLedgerId = 1L),
        accounts = accounts,
        categories = categories,
        rules = emptyList(),
        fxRates = FxRateTable.EMPTY,
        autoCaptureSilent = autoCaptureSilent,
        accountMapping = accountMapping,
    )

    private fun transferDraft(
        from: String = "招商银行储蓄卡",
        to: String = "招行信用卡",
        fee: Long = 0L,
    ) = TransactionDraft(
        typeName = TransactionType.REPAYMENT.name,
        amountScaled = Money.parse("1000.00")!!.scaled,
        occurredAtEpochMs = 1_784_000_000_000L,
        merchant = "信用卡还款",
        suggestedAccountHint = from,
        targetAccountHint = to,
        sourceName = TransactionSource.BILL_IMPORT.name,
        feeScaled = fee,
        confidence = 0.95f,
    )

    @Test
    fun exactNamesTakePriorityAndOnlyUniqueAliasesAreMatched() {
        val alias = AccountProfile(alias = "工资卡")
        val bank = accounts[0].copy(profile = alias)
        val card = accounts[1].copy(profile = alias)
        val withAlias = ctx().copy(accounts = listOf(bank, accounts[1]))
        assertEquals(bank.id, resolveAccountId(" 工资卡 ", "", withAlias))

        val ambiguous = withAlias.copy(accounts = listOf(bank, card))
        assertNull(resolveAccountId("工资卡", "", ambiguous))
        val named = withAlias.copy(accounts = listOf(bank, card.copy(name = alias.alias)))
        assertEquals(card.id, resolveAccountId("工资卡", "", named))
        val isolated = withAlias.copy(accounts = listOf(bank.copy(scopeLedgerId = 8L), accounts[1]))
        assertNull(resolveAccountId("工资卡", "", isolated))
    }

    @Test
    fun transferDraftIsStoredAsTwoSidedTransaction() {
        val draft = transferDraft(from = "招商银行储蓄卡", to = "招行信用卡")
        val mapping = resolveMappings(
            raw = draft,
            txType = TransactionType.REPAYMENT,
            packageName = "",
            defaultLedgerId = 1L,
            ctx = ctx(),
        )

        assertEquals("转出账户应命中储蓄卡", 1L, mapping.accountId)
        assertEquals("转入账户应命中信用卡", 2L, mapping.targetAccountId)

        val transaction = buildTransaction(
            type = TransactionType.REPAYMENT,
            amount = Money(draft.amountScaled),
            currencyCode = draft.currencyCode,
            occurredAtEpochMs = draft.occurredAtEpochMs,
            merchant = draft.merchant,
            note = draft.note,
            accountId = mapping.accountId!!,
            accountCurrencyCode = "CNY",
            targetAccountId = mapping.targetAccountId,
            feeAmount = Money(draft.feeScaled),
            categoryId = mapping.categoryId,
            ledgerId = mapping.ledgerId,
            source = TransactionSource.BILL_IMPORT,
            dedupHash = null,
            ctx = ctx(),
        )

        assertEquals(2L, transaction.targetAccountId)
        assertEquals(Money.parse("1000.00"), transaction.accountAmount)
    }

    /**
     * The actual accounting proof: a 1000 元 repayment moves 1000 元 out of the source account
     * and 1000 元 into the credit card, instead of only debiting one side.
     */
    @Test
    fun twoSidedTransactionMovesMoneyOutOfOneAccountAndIntoTheOther() {
        val draft = transferDraft(from = "招商银行储蓄卡", to = "招行信用卡")
        val mapping = resolveMappings(
            raw = draft,
            txType = TransactionType.REPAYMENT,
            packageName = "",
            defaultLedgerId = 1L,
            ctx = ctx(),
        )
        val transaction = buildTransaction(
            type = TransactionType.REPAYMENT,
            amount = Money(draft.amountScaled),
            currencyCode = draft.currencyCode,
            occurredAtEpochMs = draft.occurredAtEpochMs,
            merchant = draft.merchant,
            note = draft.note,
            accountId = mapping.accountId!!,
            accountCurrencyCode = "CNY",
            targetAccountId = mapping.targetAccountId,
            feeAmount = Money(draft.feeScaled),
            categoryId = mapping.categoryId,
            ledgerId = mapping.ledgerId,
            source = TransactionSource.BILL_IMPORT,
            dedupHash = null,
            ctx = ctx(),
        )

        // Replay the deltas the ledger engine applies on insert.
        val balances = mutableMapOf(1L to Money.fromMajor(10_000), 2L to Money.fromMajor(-1_000))
        BalanceDeltaCalculator.computeDeltas(transaction).forEach { delta ->
            balances[delta.accountId] = balances.getValue(delta.accountId) + delta.delta
        }

        assertEquals("储蓄卡应减少 1000 元", Money.fromMajor(9_000), balances.getValue(1L))
        assertEquals("信用卡欠款应减少 1000 元（-1000 -> 0）", Money.ZERO, balances.getValue(2L))
    }

    @Test
    fun feeIsChargedOnTopOfTheTransferredAmount() {
        val draft = transferDraft(from = "招商银行储蓄卡", to = "招行信用卡", fee = Money.parse("2.00")!!.scaled)
        val mapping = resolveMappings(
            raw = draft,
            txType = TransactionType.REPAYMENT,
            packageName = "",
            defaultLedgerId = 1L,
            ctx = ctx(),
        )
        val transaction = buildTransaction(
            type = TransactionType.REPAYMENT,
            amount = Money(draft.amountScaled),
            currencyCode = draft.currencyCode,
            occurredAtEpochMs = draft.occurredAtEpochMs,
            merchant = draft.merchant,
            note = draft.note,
            accountId = mapping.accountId!!,
            accountCurrencyCode = "CNY",
            targetAccountId = mapping.targetAccountId,
            feeAmount = Money(draft.feeScaled),
            categoryId = mapping.categoryId,
            ledgerId = mapping.ledgerId,
            source = TransactionSource.BILL_IMPORT,
            dedupHash = null,
            ctx = ctx(),
        )

        val deltas = BalanceDeltaCalculator.computeDeltas(transaction).associateBy { it.accountId }
        assertEquals("手续费也要从转出账户扣", -(Money.fromMajor(1_002)), deltas.getValue(1L).delta)
        assertEquals("转入账户只收到转账本金", Money.fromMajor(1_000), deltas.getValue(2L).delta)
    }

    /**
     * The behaviour this replaced: `?: globalAccounts.firstOrNull()?.id`. A hint from another
     * app's account list must not become a row on account #1.
     */
    @Test
    fun unknownAccountHintIsNotSilentlyRedirectedToTheFirstAccount() {
        val draft = transferDraft(from = "招行信用卡", to = "不存在的转入账户")
        val draftWithUnknownSource = draft.copy(
            typeName = TransactionType.EXPENSE.name,
            suggestedAccountHint = "一木独有的账户",
        )

        val mapping = resolveMappings(
            raw = draftWithUnknownSource,
            txType = TransactionType.EXPENSE,
            packageName = "",
            defaultLedgerId = 1L,
            ctx = ctx(),
        )

        assertNull("匹配不上就应该留空，让调用方去报告", mapping.accountId)
    }

    @Test
    fun explicitAccountMappingWinsOverNameMatching() {
        val draft = transferDraft(from = "一木里的招行", to = "招行信用卡")
        val mapping = resolveMappings(
            raw = draft,
            txType = TransactionType.REPAYMENT,
            packageName = "",
            defaultLedgerId = 1L,
            ctx = ctx(accountMapping = mapOf("一木里的招行" to 1L)),
        )

        assertEquals(1L, mapping.accountId)
        assertEquals(2L, mapping.targetAccountId)
    }

    @Test
    fun accountMappingIsCaseAndWhitespaceInsensitive() {
        val draft = transferDraft(from = "  MIXED  ", to = "")
        val mapping = resolveMappings(
            raw = draft,
            txType = TransactionType.EXPENSE,
            packageName = "",
            defaultLedgerId = 1L,
            ctx = ctx(accountMapping = mapOf("mixed" to 3L)),
        )

        assertEquals(3L, mapping.accountId)
    }

    /**
     * The retry loop the UI drives: import once, get told which names are missing, map one, import
     * again. The second pass must place the previously-dropped rows without undoing the first —
     * which works because the dedup hash index skips what already landed.
     */
    @Test
    fun mappingAnUnmatchedNameAfterwardsResolvesTheRowsThatWouldHaveBeenDropped() {
        val draft = transferDraft(from = "无账户", to = "招行信用卡")

        val firstPass = resolveMappings(
            raw = draft,
            txType = TransactionType.REPAYMENT,
            packageName = "",
            defaultLedgerId = 1L,
            ctx = ctx(),
        )
        assertNull("第一遍：这个名字钱管家里没有，不能落到第一个账户上", firstPass.accountId)

        // The user then maps it to an existing account from the import result screen.
        val secondPass = resolveMappings(
            raw = draft,
            txType = TransactionType.REPAYMENT,
            packageName = "",
            defaultLedgerId = 1L,
            ctx = ctx(accountMapping = mapOf("无账户" to 1L)),
        )

        assertEquals("第二遍：对应上之后就要能落库", 1L, secondPass.accountId)
        assertEquals(2L, secondPass.targetAccountId)
    }

    @Test
    fun twoSidedTypesRequireATargetAccount() {
        assertNull(
            "转入账户匹配不上时不能落成单边流水",
            resolveMappings(
                raw = transferDraft(from = "招商银行储蓄卡", to = "查无此账户"),
                txType = TransactionType.TRANSFER,
                packageName = "",
                defaultLedgerId = 1L,
                ctx = ctx(),
            ).targetAccountId,
        )
    }

    @Test
    fun expenseDraftKeepsBeingSingleSided() {
        val draft = TransactionDraft(
            typeName = TransactionType.EXPENSE.name,
            amountScaled = Money.parse("38.00")!!.scaled,
            occurredAtEpochMs = 1_784_000_000_000L,
            merchant = "瑞幸咖啡",
            suggestedAccountHint = "微信零钱",
            suggestedCategoryHint = "餐饮",
        )
        val mapping = resolveMappings(
            raw = draft,
            txType = TransactionType.EXPENSE,
            packageName = "",
            defaultLedgerId = 1L,
            ctx = ctx(),
        )

        assertEquals(3L, mapping.accountId)
        assertNull(mapping.targetAccountId)
        assertEquals(10L, mapping.categoryId)
    }

    @Test
    fun walletKeywordsStillMatchBuiltInAccounts() {
        val draft = TransactionDraft(
            typeName = TransactionType.EXPENSE.name,
            amountScaled = Money.parse("12.00")!!.scaled,
            occurredAtEpochMs = 1_784_000_000_000L,
            merchant = "地铁",
            suggestedAccountHint = "微信支付零钱",
        )
        val mapping = resolveMappings(
            raw = draft,
            txType = TransactionType.EXPENSE,
            packageName = "com.tencent.mm",
            defaultLedgerId = 1L,
            ctx = ctx(),
        )

        assertNotNull(mapping.accountId)
        assertEquals(3L, mapping.accountId)
    }

    /**
     * A migrated file names accounts this ledger does not have. The keyword step used to answer
     * anyway, and every answer was wrong: `微信钱包-零钱` is not `微信零钱`, and `花呗` is not
     * `支付宝`. Six names on the reference export matched that way and 682 rows landed in three
     * seeded accounts while the result screen reported no unmatched accounts at all.
     *
     * `信用卡` is checked too, but from the other side: `招行信用卡` really does contain it, so the
     * strict path must still resolve it. Guessing and containment have to stay distinguishable.
     */
    @Test
    fun aBillHintThatOnlyLooksLikeASeededAccountStaysUnmatched() {
        fun strict(hint: String): Long? = resolveMappings(
            raw = TransactionDraft(
                typeName = TransactionType.EXPENSE.name,
                amountScaled = Money.parse("20.00")!!.scaled,
                occurredAtEpochMs = 1_784_000_000_000L,
                merchant = "商户",
                suggestedAccountHint = hint,
            ),
            txType = TransactionType.EXPENSE,
            packageName = "",
            defaultLedgerId = 1L,
            ctx = ctx(),
            allowKeywordFallback = false,
        ).accountId

        assertNull("微信钱包-零钱 不是 微信零钱", strict("微信钱包-零钱"))
        assertNull("花呗 不是 支付宝", strict("花呗"))
        assertNull("余额宝 不是 支付宝", strict("余额宝"))
        assertEquals("包含匹配是命中，不是猜", 2L, strict("信用卡"))
    }

    /**
     * The same hints still resolve when they really do name the account: the strictness above is
     * about guessing, not about matching.
     */
    @Test
    fun aBillHintThatNamesARealAccountStillLandsOnIt() {
        val mapping = resolveMappings(
            raw = TransactionDraft(
                typeName = TransactionType.EXPENSE.name,
                amountScaled = Money.parse("20.00")!!.scaled,
                occurredAtEpochMs = 1_784_000_000_000L,
                merchant = "商户",
                suggestedAccountHint = "微信零钱",
            ),
            txType = TransactionType.EXPENSE,
            packageName = "",
            defaultLedgerId = 1L,
            ctx = ctx(),
            allowKeywordFallback = false,
        )

        assertEquals(3L, mapping.accountId)
    }

    /**
     * Choosing the account by hand overrides every rule, including the strict mode above: this is
     * the path the import result screen drives, and the only way a user can fix a name we cannot
     * match.
     */
    @Test
    fun anExplicitMappingStillWinsWhenKeywordGuessingIsOff() {
        val mapping = resolveMappings(
            raw = TransactionDraft(
                typeName = TransactionType.EXPENSE.name,
                amountScaled = Money.parse("20.00")!!.scaled,
                occurredAtEpochMs = 1_784_000_000_000L,
                merchant = "商户",
                suggestedAccountHint = "微信钱包-零钱",
            ),
            txType = TransactionType.EXPENSE,
            packageName = "",
            defaultLedgerId = 1L,
            ctx = ctx(accountMapping = mapOf("微信钱包-零钱" to 3L)),
            allowKeywordFallback = false,
        )

        assertEquals(3L, mapping.accountId)
    }

    /**
     * The type an account gets when it is created from a file's account name.
     *
     * It is a guess and it is allowed to be one: nothing in the balance arithmetic reads the type,
     * only the grouping and the icon on the assets screen. What it must not do is throw a wallet
     * into 负债 or a lender into 流动资金 — the first makes net worth wrong-looking, the second
     * hides a debt.
     *
     * Names taken from the reference export; the expectation is what a person would pick.
     *
     * `美团` is deliberately not here. In this export it is a credit line (it carries a balance of
     * its own), but the name itself says only "a platform" — the same string is a wallet to most
     * people. Filing it under liabilities on that evidence would put a phantom credit limit and a
     * bill card on an account that has neither, so it lands on the wallet fallback and the user can
     * change the type afterwards. Being wrong in the direction that shows less is the cheaper error.
     *
     * `联通` and `度满满` are out for the same reason: they are liabilities in this export, but
     * nothing in the string says so. Guessing 网贷 from "联通" (a telecom) would be a coincidence
     * dressed as knowledge — right for this file and wrong for the next. They fall back to the
     * wallet, and the user can change the type in one tap. A guess is only allowed where the name
     * carries the evidence.
     */
    @Test
    fun aNameFromTheFileIsGuessedIntoAReasonableAccountType() {
        val expected = mapOf(
            "花呗" to AccountType.CREDIT_PAY,
            "白条" to AccountType.CREDIT_PAY,
            "微信钱包-分付" to AccountType.CREDIT_PAY,
            "抖音放心借" to AccountType.CREDIT_PAY,
            "招行信用卡" to AccountType.CREDIT_CARD,
            "分期乐" to AccountType.LOAN,
            "余额宝" to AccountType.INVESTMENT,
            "工商银行7232" to AccountType.BANK,
            "农业银行5777" to AccountType.BANK,
            "微信钱包-零钱" to AccountType.E_WALLET,
        )

        expected.forEach { (name, type) ->
            assertEquals("「$name」该建成 $type", type, guessAccountTypeForImportedName(name))
        }
    }

    @Test
    fun newDraftFieldsDefaultSoExistingConstructorsKeepCompiling() {
        val draft = TransactionDraft(
            typeName = TransactionType.EXPENSE.name,
            amountScaled = 1_000L,
            occurredAtEpochMs = 0L,
        )

        assertEquals("", draft.targetAccountHint)
        assertEquals(0L, draft.feeScaled)
    }

    @Test
    fun twoSidedTypeListMatchesTheBalanceEngine() {
        // BalanceDeltaCalculator is the authority on which types move money between two
        // accounts; if these two lists drift apart a transfer becomes a one-sided row again.
        val twoSided = TransactionType.entries.filter { it.isTwoSided() }
        assertEquals(
            listOf(
                TransactionType.TRANSFER,
                TransactionType.REPAYMENT,
                TransactionType.LOAN_OUT,
                TransactionType.LOAN_IN,
                TransactionType.INSTALLMENT_PAY,
                TransactionType.INVESTMENT_BUY,
                TransactionType.INVESTMENT_SELL,
            ).toSet(),
            twoSided.toSet(),
        )
    }
}
