package com.qmgrjx.ledger.core.capture.bill

import com.qmgrjx.ledger.core.capture.CaptureContext
import com.qmgrjx.ledger.core.capture.guessAccountTypeForImportedName
import com.qmgrjx.ledger.core.capture.isTwoSided
import com.qmgrjx.ledger.core.capture.resolveMappings
import com.qmgrjx.ledger.core.domain.FxRateTable
import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.AccountType
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.TransactionDraft
import com.qmgrjx.ledger.core.model.TransactionType
import com.qmgrjx.ledger.core.model.UserPreferences
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * The reference export, parsed for real.
 *
 * Skipped rather than failed when the file is absent: it holds real financial data and is
 * deliberately not in the repository, so CI cannot have it. When it is present — on the machine
 * that built this — the numbers here are the ones the migration is judged against.
 */
class BillImportReferenceExportTest {

    /**
     * Looked up rather than assumed: the export holds real financial data and never enters the
     * repository, so it lives wherever this machine keeps it.
     *
     * Override with `-Dqledger.fixtures=<dir>` or `QLEDGER_FIXTURES=<dir>`; anywhere else the tests
     * skip instead of failing, so CI stays green without the file.
     */
    private fun referenceFile(name: String): File {
        val candidates = buildList {
            System.getProperty("qledger.fixtures")?.let { add(File(it, name)) }
            System.getenv("QLEDGER_FIXTURES")?.let { add(File(it, name)) }
            add(File(System.getProperty("user.home"), ".qledger-fixtures/$name"))
            add(
                File(
                    "C:/Users/adrian/.gemini/antigravity-cli/brain/" +
                        "659a9e03-0a63-4dc8-bff3-a90b4a412866/yimu-data-samples/fixture/$name",
                ),
            )
        }
        return candidates.firstOrNull { it.exists() } ?: candidates.last()
    }

    private fun parseFixture(name: String): BillImportPreview {
        val file = referenceFile(name)
        assumeTrue("脱敏夹具不在本机，跳过", file.exists())
        val text = BillImportParser.decodeTextSmart(file.readBytes())
        return BillImportParser.parseTableRows(BillImportParser.parseCsvRows(text))
    }

    /**
     * 842 rows in, 54 duplicated fees dropped, 788 stored.
     *
     * The 54 is the number that matters: 一木 records repayment interest and transfer fees both as
     * bill-sheet expense rows and as the `手续费` of the matching transfer-export row. Keeping both
     * overstates spending by 3,907.08.
     */
    @Test
    fun theReferenceBillSheetKeeps788OfIts842Rows() {
        val preview = parseFixture("yimu-bills-desensitized.csv")

        assertEquals("一木记账导出的账单", preview.formatLabel)
        assertEquals(842 - 788, preview.skippedDuplicateFeeRows)
        assertEquals(788, preview.drafts.size)
        assertEquals("格式本身没有读不懂的行", 0, preview.skippedRows)
    }

    /**
     * The 37 balance corrections must net to −5,114.11, not to their absolute sum of 157,417.55.
     *
     * This is the whole P0 in one assertion. A 162,531.66 swing is not something a user would
     * overlook, and it comes entirely from 12 negative rows losing their minus sign.
     */
    @Test
    fun theBalanceCorrectionsNetToMinusFiveThousandOneHundredFourteen() {
        val preview = parseFixture("yimu-bills-desensitized.csv")
        val corrections = preview.drafts.filter { it.typeName == TransactionType.BALANCE_ADJUSTMENT.name }

        assertEquals(37, corrections.size)
        val net = corrections.sumOf { it.amountScaled }
        assertEquals(
            "校准行必须带符号净和；取绝对值会得到 157417.55",
            Money.parse("-5114.11")!!.scaled,
            net,
        )
        assertEquals(12, corrections.count { it.amountScaled < 0L })
        assertEquals(25, corrections.count { it.amountScaled > 0L })
    }

    /**
     * Income and spending, per the frozen anchors. A correction is neither, so it must not appear
     * in either total — that is what made a 15,112.65 income year read as 91,264.37.
     */
    @Test
    fun theStoredRowsSplitIntoTheFrozenIncomeAndExpenseTotals() {
        val preview = parseFixture("yimu-bills-desensitized.csv")

        val income = preview.drafts
            .filter { it.typeName == TransactionType.INCOME.name }
            .sumOf { it.amountScaled }
        val expense = preview.drafts
            .filter { it.typeName == TransactionType.EXPENSE.name }
            .sumOf { it.amountScaled }

        assertEquals(Money.parse("15112.65")!!.scaled, income)
        assertEquals(Money.parse("96493.12")!!.scaled, expense)
    }

    /**
     * Every stored row must have its own identity.
     *
     * Hashing the content alone collapsed this export from 788 rows to 786: two genuine payments
     * were byte-identical to others and would have been rejected by the unique index as duplicates,
     * and reported to the user as "already there". The occurrence counter is what keeps them apart.
     */
    @Test
    fun all788RowsCarryDistinctIdentities() {
        val preview = parseFixture("yimu-bills-desensitized.csv")
        val hashes = preview.drafts.map { it.dedupHash.orEmpty() }

        assertEquals(788, hashes.size)
        assertEquals("没有哈希的行会被当成无身份反复插入", 0, hashes.count { it.isBlank() })
        assertEquals(
            "任何一行都不能与另一行同哈希，否则它会被静默当成重复丢掉",
            hashes.size,
            hashes.toSet().size,
        )
    }

    /** Re-parsing the same export must reproduce every hash, or re-importing would double the ledger. */
    @Test
    fun reparsingTheExportReproducesEveryHash() {
        val first = parseFixture("yimu-bills-desensitized.csv").drafts.map { it.dedupHash }
        val second = parseFixture("yimu-bills-desensitized.csv").drafts.map { it.dedupHash }

        assertEquals("同一文件重导必须幂等", first, second)
    }

    /**
     * The transfer sheet cannot be reconstructed from the bill sheet, so it has to parse on its own.
     *
     * Its header has no 收支类型 — direction comes from 转出账户 → 转入账户 — so every earlier header
     * predicate missed it and all 81 rows vanished as an unrecognised file. That made the "81 rows
     * stored" anchor unreachable, and a user who imported only the bill sheet would have had every
     * repayment silently absent from their debt.
     */
    @Test
    fun theReferenceTransferSheetKeepsAllEightyOneRows() {
        val preview = parseFixture("yimu-transfers-desensitized.csv")

        assertEquals("一木记账导出的转账还款", preview.formatLabel)
        assertEquals(81, preview.drafts.size)
        assertEquals(0, preview.skippedRows)
        assertEquals(
            "75 还款 + 6 转账",
            75,
            preview.drafts.count { it.typeName == TransactionType.REPAYMENT.name },
        )
        assertEquals(6, preview.drafts.count { it.typeName == TransactionType.TRANSFER.name })
    }

    /**
     * Every transfer row must be two-sided, and 还款 must never be INSTALLMENT_PAY.
     *
     * INSTALLMENT_PAY sits in `expenseTypes` while REPAYMENT sits in `neutralTypes`. They move
     * balances identically, so mapping one as the other is invisible on every balance assertion and
     * only doubles the spending total (96,493.12 → 190,482.97). 一木's export cannot express an
     * installment plan at all, so an INSTALLMENT_* type here can only be a mapping mistake.
     */
    @Test
    fun everyTransferRowCarriesBothSidesAndNeverLooksLikeAnInstallment() {
        val drafts = parseFixture("yimu-transfers-desensitized.csv").drafts

        assertEquals(
            "还款/转账 must never be stored one-sided",
            0,
            drafts.count { it.targetAccountHint.isBlank() },
        )
        assertEquals(
            "一木 expresses no installment plan, so INSTALLMENT_* can only be a mapping error",
            0,
            drafts.count { it.typeName.startsWith("INSTALLMENT") || it.typeName == "REIMBURSE_EXPENSE" },
        )
    }

    /** The money totals the acceptance anchors are built on. */
    @Test
    fun theTransferSheetTotalsMatchTheReference() {
        val drafts = parseFixture("yimu-transfers-desensitized.csv").drafts

        assertEquals(
            Money.parse("94636.12")!!.scaled,
            drafts.sumOf { it.amountScaled },
        )
        assertEquals(
            Money.parse("8403.73")!!.scaled,
            drafts.sumOf { it.feeScaled },
        )
        assertEquals(
            "no fee may be clamped away or turned negative",
            0,
            drafts.count { it.feeScaled < 0L },
        )
        assertEquals("the amount is a magnitude, direction comes from the two accounts", 0, drafts.count { it.amountScaled <= 0L })
    }

    /**
     * 50 of the 81 rows name 无账户 as the paying side: the user never recorded which account paid.
     *
     * They must stay unresolved rather than landing on account #1, and they must stay unresolved
     * generically — no literal for that sentinel appears anywhere in the import.
     */
    @Test
    fun theFiftyRowsWithNoPayingAccountStayUnresolved() {
        val drafts = parseFixture("yimu-transfers-desensitized.csv").drafts

        assertEquals(
            50,
            drafts.count { it.suggestedAccountHint.trim() == "无账户" },
        )
        assertEquals(
            "其余 31 行必须有真实账户名，否则它们也会一起落到未匹配里",
            31,
            drafts.count { it.suggestedAccountHint.trim() != "无账户" },
        )
    }

    /**
     * The two sheets together are the whole migration: 788 + 81 = 869.
     *
     * Neither file alone is enough. Importing only the bill sheet loses every repayment (the debt
     * accounts never move); importing only the transfer sheet loses all the spending.
     */
    @Test
    fun theTwoSheetsTogetherReachTheTotalsTheAnchorsAssume() {
        val bill = parseFixture("yimu-bills-desensitized.csv")
        val transfer = parseFixture("yimu-transfers-desensitized.csv")

        assertEquals(788, bill.drafts.size)
        assertEquals(81, transfer.drafts.size)
        assertEquals(869, bill.drafts.size + transfer.drafts.size)
        assertEquals(
            "一张表都不许被当成未识别格式",
            0,
            listOf(bill, transfer).count { it.formatLabel == "未识别账单格式" },
        )
    }

    /** The two sheets must not share identities, or a repayment would cancel out a payment. */
    @Test
    fun theTwoSheetsNeverCollideOnIdentity() {
        val bill = parseFixture("yimu-bills-desensitized.csv").drafts.map { it.dedupHash }
        val transfer = parseFixture("yimu-transfers-desensitized.csv").drafts.map { it.dedupHash }

        assertEquals(
            "账单表与转账表的哈希空间必须不相交",
            0,
            bill.toSet().intersect(transfer.toSet()).size,
        )
    }

    /** The transfer sheet is the one place a fee rides along with the movement. */
    @Test
    fun someTransferRowsCarryAFeeAndSomeDoNot() {
        val drafts = parseFixture("yimu-transfers-desensitized.csv").drafts

        assertEquals(53, drafts.count { it.feeScaled > 0L })
        assertEquals(28, drafts.count { it.feeScaled == 0L })
    }

    /**
     * The bill sheet is not a mirror of the transfer sheet, so the fee must come from exactly one
     * side — and it has to be the transfer side.
     *
     * 一木 records the same payment differently in the two sheets. For 2026-11-16 11:10 with 20.00 to
     * 微信钱包-分付, the transfer sheet has 7 rows and the bill sheet has 1. Treating the bill sheet
     * as authoritative would store 20.00 where the user actually paid 140.00 — and because the
     * missing rows are fees, every balance assertion would still pass.
     *
     * So the direction is: drop every bill-sheet fee row, keep every transfer-sheet row, and never
     * try to reconcile the two.
     */
    @Test
    fun theBillSheetNeverContributesAFeeEvenWhenItRecordsFewerRows() {
        val billWithOneFee = listOf(
            listOf("日期", "收支类型", "金额", "类别", "二级分类", "账户", "账本", "备注"),
            listOf("2026-11-16 11:10", "支出", "-20.00", "其他", "", "", "日常账本", "微信钱包-分付 还款利息"),
        )
        val transferWithSeven = buildList {
            add(listOf("日期", "类型", "转出账户", "转入账户", "金额", "手续费", "备注"))
            repeat(7) {
                add(listOf("2026-11-16 11:10", "还款", "无账户", "微信钱包-分付", "20.00", "0.00", ""))
            }
        }

        val bill = BillImportParser.parseTableRows(billWithOneFee)
        val transfer = BillImportParser.parseTableRows(transferWithSeven)

        assertEquals("账单侧的费用行一律不进流水", 0, bill.drafts.size)
        assertEquals("这一行被记为丢弃的费用，不是一个没看懂的行", 1, bill.skippedDuplicateFeeRows)
        assertEquals(
            "转账侧 7 行全留：一木实际收了 140，只留 1 行会少 120",
            7,
            transfer.drafts.size,
        )
        val total = transfer.drafts.sumOf { it.amountScaled }
        assertEquals(Money.parse("140.00")!!.scaled, total)
    }

    /**
     * The two sheets are read independently, so importing both never double-counts a fee.
     *
     * The bill sheet contributes 0 fees because it drops them all; the transfer sheet contributes
     * every fee. Their sum is therefore exactly the transfer sheet's total, which is what the
     * `SUM(feeAmountScaled) == 8403.73` anchor measures.
     */
    @Test
    fun onlyTheTransferSheetCanContributeAFee() {
        val bill = parseFixture("yimu-bills-desensitized.csv")
        val transfer = parseFixture("yimu-transfers-desensitized.csv")

        assertEquals("账单侧不得贡献任何手续费", 0L, bill.drafts.sumOf { it.feeScaled })
        assertEquals(
            "全部手续费必须来自转账表，且一分不少",
            Money.parse("8403.73")!!.scaled,
            transfer.drafts.sumOf { it.feeScaled },
        )
    }

    /**
     * The 50 payerless rows carry 6,418.09 of the 8,403.73 fee — the number the UI must report.
     *
     * This is why the guidance card is priced rather than counted: losing 50 rows sounds trivial,
     * losing three quarters of the fee does not. Pinned here so the split cannot drift when the
     * parser changes.
     */
    @Test
    fun thePayerlessRowsCarryThreeQuartersOfTheFee() {
        val drafts = parseFixture("yimu-transfers-desensitized.csv").drafts
        val payerless = drafts.filter { it.suggestedAccountHint.trim() == "无账户" }

        assertEquals(50, payerless.size)
        assertEquals(
            "这 50 行的手续费合计，改一位数字用户就会看到不一样的金额",
            Money.parse("6418.09")!!.scaled,
            payerless.sumOf { it.feeScaled },
        )
        assertEquals(
            "剩下 31 行的手续费",
            Money.parse("1985.64")!!.scaled,
            drafts.filter { it.suggestedAccountHint.trim() != "无账户" }.sumOf { it.feeScaled },
        )
    }

    /**
     * Every imported row carries its own identity, so none of them may be judged by the fuzzy
     * four-field heuristic.
     *
     * That heuristic (type + account + amount + three minutes) misfires on exactly what a real
     * ledger produces: several equal installments repaid in one minute, or one bill split into two
     * payments. Applied to imported rows it swallowed 19 of the 81 repayment rows and 8 of the 788
     * bill rows in this export, and reported every one of them to the user as 「已跳过重复」 — the
     * dedupe looking like it worked while 1,617.53 of fee and 13,642.78 of principal never landed.
     *
     * The invariant is asserted from the file itself, not from a hand-built case: if this export
     * ever gains a row without an identity, the rule stops protecting it and this fails.
     */
    @Test
    fun noImportedRowIsLeftToTheFuzzyHeuristic() {
        val drafts = parseFixture("yimu-bills-desensitized.csv").drafts +
            parseFixture("yimu-transfers-desensitized.csv").drafts

        assertEquals(869, drafts.size)
        assertEquals(
            "每一行都必须自带身份，否则模糊判重会接管它",
            0,
            drafts.count {
                com.qmgrjx.ledger.core.capture.CapturePipeline.shouldConsultFuzzyDedupe(it.dedupHash)
            },
        )
    }

    /**
     * The shapes the heuristic cannot tell apart, measured by running it.
     *
     * The check is sequential, not a group-by: a row is swallowed only when a row that already
     * *landed* matches it, so the outcome depends on order. Simulated that way, the 81 repayment
     * rows collapse to 62 — 19 lost. Two of the losing shapes are exactly what a real ledger
     * produces: eight equal 500.00 repayments to 分付 in one minute, and five equal 1,111.11
     * installments in another.
     *
     * Asserted so the protection above cannot become vacuous: if the export ever stops containing
     * these shapes, this test fails and says so rather than passing for the wrong reason.
     */
    @Test
    fun theExportContainsTheRepeatedShapesThatTheHeuristicCannotTellApart() {
        val drops = simulateFuzzyDedupe(parseFixture("yimu-transfers-desensitized.csv").drafts)

        assertEquals(
            "这 19 行是启发式会吞掉的量，修好之后必须全部落库",
            19,
            drops.size,
        )
        assertEquals(
            "被吞掉的手续费，这些钱真的花了",
            Money.parse("1617.53")!!.scaled,
            drops.sumOf { it.feeScaled },
        )
        assertEquals(
            "被吞掉的本金——净资产上基本无痕，因为还款两边同时减",
            Money.parse("13642.78")!!.scaled,
            drops.sumOf { it.amountScaled },
        )
        assertEquals(
            "其中 10 行是没有写付款账户的那些",
            10,
            drops.count { it.suggestedAccountHint.trim() == "无账户" },
        )
    }

    /**
     * Runs `isFuzzyDuplicate`'s rule over a batch in order, returning the rows it would swallow.
     *
     * Same four fields and same three-minute window as the real query; what makes it a faithful
     * simulation is that each accepted row joins the pool for the rows after it.
     */
    private fun simulateFuzzyDedupe(drafts: List<TransactionDraft>): List<TransactionDraft> {
        val landed = mutableListOf<TransactionDraft>()
        val dropped = mutableListOf<TransactionDraft>()
        for (draft in drafts) {
            val collides = landed.any {
                it.typeName == draft.typeName &&
                    it.suggestedAccountHint.trim() == draft.suggestedAccountHint.trim() &&
                    it.amountScaled == draft.amountScaled &&
                    kotlin.math.abs(it.occurredAtEpochMs - draft.occurredAtEpochMs) <= 3 * 60 * 1000L
            }
            if (collides) dropped += draft else landed += draft
        }
        return dropped
    }

    /**
     * The rows that cannot land until the missing account exists, and the arithmetic that has to close.
     *
     * 869 = 817 landed + 52 reported. The 52 splits into 50 `无账户` rows on the transfer sheet plus
     * 2 blank-account rows on the bill sheet, so the landed halves are 786 + 31. An earlier version
     * of this figure said 738, which comes from subtracting the transfer sheet's 50 from the bill
     * sheet's 788 — the two sheets' unmatched rows are easy to attribute to the wrong one, and the
     * only thing that catches that is writing the sum down.
     *
     * Everything here is derived from the files, so it holds with no database and no device.
     */
    @Test
    fun theUnmatchedRowsSplitFiftyOnTheTransferSheetAndTwoOnTheBillSheet() {
        val bill = parseFixture("yimu-bills-desensitized.csv").drafts
        val transfer = parseFixture("yimu-transfers-desensitized.csv").drafts

        fun isUnmatched(hint: String): Boolean = hint.trim().isEmpty() || hint.trim() == "无账户"

        val billUnmatched = bill.count { isUnmatched(it.suggestedAccountHint) }
        val transferUnmatched = transfer.count { isUnmatched(it.suggestedAccountHint) }

        assertEquals("账单表里的空账户行", 2, billUnmatched)
        assertEquals("转账表里的「无账户」行", 50, transferUnmatched)
        assertEquals(52, billUnmatched + transferUnmatched)

        val landed = (bill.size - billUnmatched) + (transfer.size - transferUnmatched)
        assertEquals("786 + 31", 817, landed)
        assertEquals(
            "landed + failed 必须回到总数，否则两表的未匹配行被记混了",
            869,
            landed + billUnmatched + transferUnmatched,
        )
    }

    /**
     * What the stand-in payer holds once every unresolved row has been pointed at it.
     *
     * 62,033.24 of repayments (principal + fee) is the number that comes to mind, and it is 118.00
     * short. The two bill-sheet rows whose account cell is blank are ordinary spending with no fee,
     * and a blank hint is mappable on purpose, so they land on the same account. Nothing else moves:
     * those two rows were already inside the 842, which is why a balance anchor off by 118.00 still
     * closes every total — the one error this test exists to catch.
     */
    @Test
    fun theStandInPayerCarriesTheTwoBlankAccountRowsTooNotJustTheRepayments() {
        val transfer = parseFixture("yimu-transfers-desensitized.csv").drafts
        val bill = parseFixture("yimu-bills-desensitized.csv").drafts

        val payerless = transfer.filter { it.suggestedAccountHint.trim() == "无账户" }
        val repaymentOut = payerless.sumOf { it.amountScaled + it.feeScaled }
        assertEquals("50 笔还款的本金 + 手续费", Money.parse("62033.24")!!.scaled, repaymentOut)

        val blankExpense = bill.filter { it.suggestedAccountHint.isBlank() }
        assertEquals("账单表里账户为空的那 2 行", 2, blankExpense.size)
        assertEquals(
            "两笔都是普通支出，没有手续费",
            0L,
            blankExpense.sumOf { it.feeScaled },
        )
        assertEquals(Money.parse("118.00")!!.scaled, blankExpense.sumOf { it.amountScaled })

        assertEquals(
            "承接账户余额 = −(62,033.24 + 118.00)",
            Money.parse("-62151.24")!!.scaled,
            -(repaymentOut + blankExpense.sumOf { it.amountScaled }),
        )
    }

    /**
     * The point of the whole migration: with every account the file names already in the ledger,
     * all 869 rows land and nothing is left over.
     *
     * This is the shape a real user is expected to reach — the file names 18 accounts, they create
     * them from the import screen, and the second pass has nothing to report. It is asserted here
     * rather than in a comment because it is the number every acceptance anchor hangs on: 869 rows
     * only exists as an outcome if the name matching genuinely covers every row once the accounts
     * exist. If one name in the file ever stops matching, this fails and says which.
     *
     * Includes the transfers' target side: all 81 of them name a card that is also a payer
     * somewhere in the export, so a missing receiving account is never the reason a repayment
     * cannot land.
     */
    @Test
    fun whenEveryAccountTheFileNamesExistsAll869RowsResolve() {
        val bill = parseFixture("yimu-bills-desensitized.csv").drafts
        val transfer = parseFixture("yimu-transfers-desensitized.csv").drafts
        val all = bill + transfer

        val names = all
            .flatMap { listOf(it.suggestedAccountHint, it.targetAccountHint) }
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != "无账户" }
            .distinct()
            .sorted()

        assertEquals(
            "文件里出现过的账户名（不含空串与无账户），建好这些就够了",
            18,
            names.size,
        )
        assertEquals(names, names.distinct())

        val ledger = names.mapIndexed { index, name ->
            Account(
                id = (index + 1).toLong(),
                name = name,
                type = guessAccountTypeForImportedName(name),
            )
        }
        // The stand-in for the rows that name no payer at all: a blank cell and 无账户 are not
        // account names, so they land here once the user asks for it.
        val payer = Account(id = 900L, name = "未指定付款来源", type = AccountType.PAYABLE)
        val context = CaptureContext(
            prefs = UserPreferences(activeLedgerId = 1L),
            accounts = ledger + payer,
            categories = emptyList(),
            rules = emptyList(),
            fxRates = FxRateTable.EMPTY,
            autoCaptureSilent = false,
            accountMapping = names.associateWith { name ->
                ledger.first { it.name == name }.id
            } + ("" to payer.id) + ("无账户" to payer.id),
        )

        val unresolved = all.filter { draft ->
            val type = TransactionType.valueOf(draft.typeName)
            val m = resolveMappings(
                raw = draft,
                txType = type,
                packageName = "",
                defaultLedgerId = 1L,
                ctx = context,
                allowKeywordFallback = false,
            )
            m.accountId == null || (type.isTwoSided() && m.targetAccountId == null)
        }

        assertEquals(
            "全部账户建好后不应再有任何一行落不下去，未解决的：" +
                unresolved.map { it.suggestedAccountHint + "/" + it.targetAccountHint }.distinct(),
            0,
            unresolved.size,
        )
    }

    /**
     * What the two steps of the migration actually leave in the ledger, as opposed to what the two
     * files add up to.
     *
     * These are not the same number and the difference is not small. The file total is −94,898.31.
     * Before the stand-in payer exists, 50 repayments fail, and a failed two-sided row is dropped
     * whole — the paying side AND the receiving card. So the 50 rows take −62,033.24 off the payer
     * and +55,615.15 of credit off ten card accounts, i.e. +6,418.09 on the total, and the 2
     * blank-account expenses add +118.00:
     *
     *     −94,898.31 + 6,418.09 + 118.00 = −88,362.22
     *
     * That is what `SUM(balanceScaled)` minus the 5 seeded accounts shows after step 1, and it is
     * why anyone expecting −32,747.07 there will read a correct import as a 55,615.15 loss. The
     * −32,747.07 figure is the 18 named accounts only, once every row has landed.
     *
     * Both are asserted so the two numbers can never again be quoted as if they were one.
     */
    @Test
    fun theTwoStepsLeaveDifferentTotalsAndBothAreAccountedFor() {
        val bill = parseFixture("yimu-bills-desensitized.csv").drafts
        val transfer = parseFixture("yimu-transfers-desensitized.csv").drafts

        fun isPayerless(hint: String) = hint.trim().isEmpty() || hint.trim() == "无账户"

        // Step 1: the 18 named accounts exist, no stand-in. 50 repayments and 2 expenses fail.
        val step1 = bill.filter { !isPayerless(it.suggestedAccountHint) } +
            transfer.filter { !isPayerless(it.suggestedAccountHint) }
        assertEquals("786 + 31", 817, step1.size)

        val step1Total = step1.sumOf { ledgerDelta(it) }
        assertEquals(Money.parse("-88362.22")!!.scaled, step1Total)

        // Step 2: the stand-in payer exists, every row lands.
        val step2 = bill + transfer
        assertEquals(869, step2.size)
        assertEquals(
            "两表合起来的总 delta",
            Money.parse("-94898.31")!!.scaled,
            step2.sumOf { ledgerDelta(it) },
        )

        // And the difference is exactly the rows that could not land, not a rounding artefact.
        val failed = bill.filter { isPayerless(it.suggestedAccountHint) } +
            transfer.filter { isPayerless(it.suggestedAccountHint) }
        assertEquals("账单 2 行 + 转账 50 行", 52, failed.size)
        assertEquals(
            "两步的差额全部由这 52 行解释（它们落地时把总额再拉低 6,536.09）",
            Money.parse("-94898.31")!!.scaled - step1Total,
            failed.sumOf { ledgerDelta(it) },
        )
    }

    /**
     * What landing this one draft adds to the sum of every account balance — the same arithmetic
     * as `BalanceDeltaCalculator`, kept inline so the expectation does not need a database.
     */
    private fun ledgerDelta(draft: TransactionDraft): Long = when (draft.typeName) {
        TransactionType.EXPENSE.name -> -(draft.amountScaled + draft.feeScaled)
        TransactionType.INCOME.name -> draft.amountScaled - draft.feeScaled
        TransactionType.BALANCE_ADJUSTMENT.name -> draft.amountScaled
        // Two-sided: the payer loses amount + fee, the receiving card gains the principal.
        else -> -(draft.amountScaled + draft.feeScaled) + draft.amountScaled
    }

    /**
     * The flag the whole stand-in-payer fix turns on, measured on the real export.
     *
     * 无账户 is a value in the account column, so downstream code cannot tell it apart from an
     * account that happens to be called that. The parser can, because it read the row, and it
     * records the answer instead of the string. Fifty of the 81 transfer rows are the sentinel and
     * the other 31 name a real account — if that ever inverts, one press would put the whole file
     * on a placeholder account.
     */
    @Test
    fun theFiftyNoAccountRowsAreTheOnlyTransferRowsWithNoRecordedPayer() {
        val drafts = parseFixture("yimu-transfers-desensitized.csv").drafts

        assertEquals(50, drafts.count { !it.payingAccountRecorded })
        assertEquals(
            "每写了一个账户名的行都必须算「记了付款账户」，否则它会被塞进承接账户",
            31,
            drafts.count { it.payingAccountRecorded },
        )
        // The flag and the helper must agree on every single row, not just on the totals: the
        // screen switches on the flag while the parser's own reading comes from the text, so a
        // disagreement means one of the two is describing a different file.
        assertEquals(
            0,
            drafts.count { isUnnamedAccountHint(it.suggestedAccountHint) == it.payingAccountRecorded },
        )
    }

    /** The two blank-account bill rows are the second shape of "nobody recorded a payer". */
    @Test
    fun theTwoBlankAccountBillRowsAreAlsoUnrecorded() {
        val drafts = parseFixture("yimu-bills-desensitized.csv").drafts

        assertEquals(2, drafts.count { !it.payingAccountRecorded })
        assertEquals(2, drafts.count { it.suggestedAccountHint.isBlank() })
        assertEquals(
            "其余 786 行都有账户名，一行都不能被当成「没记」",
            786,
            drafts.count { it.payingAccountRecorded },
        )
    }

    /**
     * A bill row the parser *named* is a recorded payer, even though the cell was blank.
     *
     * 一木 sometimes leaves the account cell empty in its own wallet exports, and the wallet is
     * known from the file itself. The draft then carries 微信零钱 / 支付宝 as its hint, so it must be
     * "recorded" too — otherwise the screen would offer a stand-in payer for rows that already have
     * a perfectly good account name, and the account the hint names would never be created.
     */
    @Test
    fun aWalletTheParserInferredFromTheFileCountsAsARecordedPayer() {
        val drafts = BillImportParser.parseTableRows(
            listOf(
                listOf("交易时间", "交易类型", "收/支", "金额", "支付方式", "备注"),
                listOf("2026-11-16 11:10", "商户消费", "支出", "12.00", "", "便利店"),
            ),
        ).drafts

        assertEquals(1, drafts.size)
        assertEquals("微信零钱", drafts.single().suggestedAccountHint)
        assertEquals(
            "提示里已经有账户名了，就不能再当成没记付款账户",
            true,
            drafts.single().payingAccountRecorded,
        )
    }

    /** A blank cell on a plain bill row names nothing, so it stays unrecorded. */
    @Test
    fun aBlankBillCellIsUnrecordedWhileANamedOneIsNot() {
        val drafts = BillImportParser.parseTableRows(
            listOf(
                listOf("日期", "收支类型", "金额", "类别", "账户", "备注"),
                listOf("2026-11-16 11:10", "支出", "98.00", "餐饮", "", ""),
                listOf("2026-11-16 11:11", "支出", "20.00", "餐饮", "花呗", ""),
            ),
        ).drafts

        assertEquals(listOf(false, true), drafts.map { it.payingAccountRecorded })
        assertEquals(
            "「花呗」是一木写出来的真实账户名，不能因为清账里没有就当没写",
            "花呗",
            drafts[1].suggestedAccountHint,
        )
    }

    /**
     * The two blank-account rows resolve through a mapping keyed on the empty string.
     *
     * 一木 leaves the account cell empty on exactly two bill rows, and a run that ended at 867 rows
     * with those two still reported was read for a while as "the mapping chain drops the blank
     * key". It does not: an explicit mapping for the empty hint is consulted before anything is
     * normalised away, so those rows land on whatever the user pointed them at. The remaining gap
     * was the preview — only one sheet's drafts are in preview at a time, so the stand-in button
     * can only re-run the sheet it was pressed on.
     *
     * Asserted on the real rows rather than a hand-built draft, because the question is what this
     * file actually writes, and `""` versus `" "` versus a zero-width space is exactly the kind of
     * difference a hand-built case hides.
     */
    @Test
    fun theTwoBlankAccountRowsResolveThroughAMappingKeyedOnTheEmptyString() {
        val bill = parseFixture("yimu-bills-desensitized.csv").drafts
        val blank = bill.filter { it.suggestedAccountHint.isBlank() }

        assertEquals(2, blank.size)
        assertEquals(
            "两行都必须被标成「没记付款账户」，否则承接账户按钮收不到它们",
            2,
            blank.count { !it.payingAccountRecorded },
        )

        val payer = Account(id = 900L, name = "未指定付款来源", type = AccountType.PAYABLE)
        val names = bill.map { it.suggestedAccountHint.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        val context = CaptureContext(
            prefs = UserPreferences(activeLedgerId = 1L),
            accounts = names.mapIndexed { index, name ->
                Account(
                    id = (index + 1).toLong(),
                    name = name,
                    type = guessAccountTypeForImportedName(name),
                )
            } + payer,
            categories = emptyList(),
            rules = emptyList(),
            fxRates = FxRateTable.EMPTY,
            autoCaptureSilent = false,
            accountMapping = mapOf("" to payer.id),
        )

        val mapped = blank.map { draft ->
            resolveMappings(
                raw = draft,
                txType = TransactionType.valueOf(draft.typeName),
                packageName = "",
                defaultLedgerId = 1L,
                ctx = context,
                allowKeywordFallback = false,
            )
        }

        assertEquals(
            "显式映射必须能表达空字符串这个键，否则这两行永远落不下去",
            listOf(900L, 900L),
            mapped.map { it.accountId },
        )
    }

    /** Nothing that reaches a draft is allowed to carry a negative magnitude. */
    @Test
    fun noStoredMagnitudeIsNegative() {
        val preview = parseFixture("yimu-bills-desensitized.csv")

        val negative = preview.drafts.filter { it.amountScaled < 0L }
        assertEquals(
            "只有余额校准允许带符号；这些是 " + negative.map { it.typeName }.distinct(),
            0,
            negative.count { it.typeName != TransactionType.BALANCE_ADJUSTMENT.name },
        )
    }
}
