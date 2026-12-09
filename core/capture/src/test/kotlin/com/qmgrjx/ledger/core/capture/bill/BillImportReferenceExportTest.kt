package com.qmgrjx.ledger.core.capture.bill

import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.TransactionType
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
