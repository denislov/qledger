package com.qmgrjx.ledger.core.capture.bill

import android.util.Xml
import com.qmgrjx.ledger.core.capture.CaptureAttempt
import com.qmgrjx.ledger.core.capture.CaptureFailure
import com.qmgrjx.ledger.core.capture.CaptureFailureReason
import com.qmgrjx.ledger.core.capture.CapturePipeline
import com.qmgrjx.ledger.core.capture.CaptureResult
import androidx.room.withTransaction
import com.qmgrjx.ledger.core.database.QLedgerDatabase
import com.qmgrjx.ledger.core.database.mapper.toDomain
import com.qmgrjx.ledger.core.domain.Phase2FinanceEngine
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.TransactionDraft
import com.qmgrjx.ledger.core.model.TransactionSource
import com.qmgrjx.ledger.core.model.TransactionType
import com.qmgrjx.ledger.core.security.CryptoBox
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.coroutineContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.nio.charset.Charset
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Singleton

data class BillImportPreview(
    val formatLabel: String,
    val drafts: List<TransactionDraft>,
    val skippedRows: Int,
    /**
     * Rows dropped because they repeat a fee the transfer export also carries.
     *
     * 一木 records repayment interest twice: once as an expense row in the bill sheet and once as
     * the `手续费` of the matching repayment in the separate transfer export. Keeping both counts
     * the same money as cost twice, so the bill-sheet copy is dropped — but the user has to be
     * told, because if they only import the bill sheet those costs really do go missing.
     */
    val skippedDuplicateFeeRows: Int = 0,
)

/**
 * One row that did not make it into the ledger, and why.
 *
 * [draftNumber] is 1-based among the rows this import *attempted* — not the line in the
 * spreadsheet, and it cannot be. This class is filled in by [commitDrafts], which only ever sees
 * drafts, after the parser has already dropped the rows it could not read and the 54 fee rows the
 * transfer sheet also carries. On the reference export those dropped rows sit among the 788 kept
 * ones, so the gap between a draft's position and its real file line reaches 55 — and for not one
 * of the 788 does it happen to be zero. The old documentation here claimed the opposite, and the
 * screen printed it as 「第 N 行」, sending the user to the wrong line of their own file.
 *
 * So the screen prints [amountScaled] instead: something the user can search their export for, and
 * true regardless of whether any positions line up. [draftNumber] stays for support and
 * diagnostics, and is never shown as a row.
 */
data class BillImportFailure(
    /** Position among the attempted rows. Diagnostics only — it is not a spreadsheet row. */
    val draftNumber: Int = 0,
    /** The amount of the row that did not land, so the user has something to look for. */
    val amountScaled: Long = 0L,
    val reason: CaptureFailureReason,
    val detail: String,
)

/**
 * 一木's word for "the user did not record which account paid".
 *
 * Data, not an account name: it is a value that appears in the account column of a transfer row. It
 * is declared once, here, so exactly one place can be wrong if 一木 renames it — and so the rest of
 * the import can keep treating account hints as opaque strings, which is what stops a renamed
 * sentinel from being silently matched to a real account.
 *
 * Used for one decision only: whether a missing paying account is "nobody recorded it" (offer the
 * stand-in payer) or "this is a real account we do not have" (offer to create it under that name).
 * An account may not be created with this name — see [BillImportParser].
 */
const val UNNAMED_ACCOUNT_SENTINEL = "无账户"

/**
 * True when the hint does not name an account at all — blank, or 一木's own sentinel.
 *
 * The distinction decides what the import screen offers: a stand-in payer for these, and a new
 * account under the exact name for anything else. Getting it backwards on a fresh install mapped
 * all 869 rows of the reference export onto one placeholder account and reported success.
 */
fun isUnnamedAccountHint(hint: String): Boolean {
    val trimmed = hint.trim()
    return trimmed.isEmpty() || trimmed == UNNAMED_ACCOUNT_SENTINEL
}

/**
 * An account name that appears in the file but not in this ledger.
 *
 * Grouped by name because "3 rows failed" is useless next to "你的 3000 笔里，有 214 笔写着
 * 『招行信用卡』，但钱管家里没有这个账户".
 */
data class BillImportUnmatchedAccount(
    val accountHint: String,
    val rowCount: Int,
    val isTargetSide: Boolean,
    /**
     * Fee carried by these rows, same fixed-point scale as [BillImportCommitSummary.feeScaledTotal].
     *
     * Reported alongside the row count because the count alone understates the loss: 50 of the 81
     * repayment rows in the reference export have no paying account, and they carry 6,418.09 of
     * the 8,403.73 total fee. "50 笔" reads as a rounding error; "76% of the fees" does not.
     */
    val feeScaled: Long = 0L,
    /**
     * How many of these rows actually carry a fee.
     *
     * Not the same as [rowCount], and the difference is the whole reason this field exists. The
     * group is keyed by account name only, so a name used by both sheets merges its bill-sheet
     * spending into the repayment count: `微信钱包-零钱` is 205 bill rows plus 2 transfer rows, of
     * which only the 2 have a fee. Reading "345 笔还款" off the merged count told the user that 266
     * ordinary purchases were repayments.
     */
    val feeRowCount: Int = 0,
    /**
     * True when the file simply did not record a paying account for these rows, as opposed to
     * naming one this ledger lacks.
     *
     * The two look identical in [accountHint] — 一木 writes `无账户`, which is a string like any
     * other — but they need opposite offers. A stand-in payer answers the first; an account created
     * under the exact name answers the second. This flag is what the import screen switches on, so
     * a fresh install offers to create the eighteen accounts the file names instead of quietly
     * offering to funnel all 869 rows into one placeholder.
     */
    val payerNotRecorded: Boolean = false,
)

data class BillImportCommitSummary(
    val importedCount: Int,
    val duplicateCount: Int,
    val failedCount: Int,
    /**
     * True when the whole batch was rolled back, e.g. because the import was cancelled or the
     * storage layer failed. When false, everything counted in [importedCount] is on disk.
     */
    val rolledBack: Boolean = false,
    /** First [FAILURE_SAMPLE_LIMIT] failures; enough for the UI to show, not enough to hurt. */
    val failures: List<BillImportFailure> = emptyList(),
    /** Account names from the file that this ledger does not have, most rows first. */
    val unmatchedAccounts: List<BillImportUnmatchedAccount> = emptyList(),
    /**
     * Fee across every draft in this batch. Denominator for the share that [unmatchedAccounts]
     * alone would lose, so the UI never has to hardcode a number that only fits one export.
     */
    val feeScaledTotal: Long = 0L,
) {
    companion object {
        const val FAILURE_SAMPLE_LIMIT = 20
    }
}

/**
 * What the rows with no identified payer cost, and how much of the total fee that is.
 *
 * Split out of the UI so it can be pinned by a test: showing the row count alone makes the loss
 * look like a rounding error ("50 笔而已"), while the same rows carry most of the fee — the
 * unnamed payers are exactly the large monthly repayments. Both halves come from the committed
 * file, never from a constant, so the same sentence stays true on another export.
 *
 * [rowCount] counts rows that carry a fee, not every row in the group. Groups are keyed by account
 * name only, so `微信钱包-零钱` holds 205 bill-sheet purchases plus 2 transfer rows; counting all
 * 207 and calling them "笔还款" told the user that 266 purchases were repayments.
 *
 * Only groups the file left *without* a payer are counted — see
 * [BillImportUnmatchedAccount.payerNotRecorded]. A named account this ledger lacks (`花呗`) also
 * loses its fee until it is created, but it is a different question with a different answer (create
 * that account), and folding it into "no payer was recorded" is how one press used to map all 869
 * rows of the reference export onto a single placeholder.
 *
 * Null when nothing was lost on the paying side. Target-side gaps are excluded on purpose: when
 * the receiving card is unknown nothing has been charged yet, so there is no lost fee to warn
 * about and saying otherwise would be false.
 */
data class BillImportPayerlessCost(
    /** Rows carrying a fee — the ones that are genuinely unrecorded repayments. */
    val rowCount: Int,
    /** How many distinct missing accounts those rows span. */
    val accountCount: Int,
    val feeScaled: Long,
    /** 0.0..1.0 against [BillImportCommitSummary.feeScaledTotal]; null when that total is 0. */
    val shareOfFee: Double?,
) {
    val percentOfFee: Int? get() = shareOfFee?.let { (it * 100).toInt() }
}

/** Fee actually lost because the *paying* account of those rows could not be resolved. */
fun BillImportCommitSummary.payerlessCost(): BillImportPayerlessCost? {
    val lost = payerlessGroups().filter { it.feeScaled > 0L }
    if (lost.isEmpty()) return null
    val fee = lost.sumOf { it.feeScaled }
    return BillImportPayerlessCost(
        rowCount = lost.sumOf { it.feeRowCount },
        accountCount = lost.size,
        feeScaled = fee,
        shareOfFee = if (feeScaledTotal > 0L) fee.toDouble() / feeScaledTotal.toDouble() else null,
    )
}

/**
 * The unmatched groups the stand-in payer would actually take: paying side, and the file wrote no
 * account name for them at all.
 *
 * This is the whole set the import screen's stand-in button touches, so both halves of the copy
 * ("N 笔" and the fee behind it) are derived from the same list and cannot disagree. It differs
 * from [payerlessCost] in what it is asked: that one prices the fee, this one counts rows,
 * including the ones with no fee.
 */
fun BillImportCommitSummary.payerlessGroups(): List<BillImportUnmatchedAccount> =
    unmatchedAccounts.filter { !it.isTargetSide && it.payerNotRecorded }

/**
 * Which unmatched group the user should look at first.
 *
 * Fee-bearing payer-side groups lead, then the largest. Order matters because the screen shows the
 * first five: sorted by row count alone, 无账户 (50 rows carrying 6,418.09 of the 8,403.73 fee, i.e.
 * most of what the migration is actually losing) sat behind six groups of ordinary spending and was
 * cut off the end of the list, while the note below it talked about exactly those rows. The
 * costliest question goes first, so truncation can only ever hide the smaller ones.
 */
internal val UNMATCHED_ACCOUNT_ORDER: Comparator<BillImportUnmatchedAccount> =
    compareBy(
        { !(it.feeScaled > 0L && !it.isTargetSide) },
        { -it.rowCount },
    )

/**
 * Pure parser for WeChat Pay CSV/XLSX, Alipay CSV/XLSX, and generic bank statements.
 */
object BillImportParser {

    private val dateFormatters = listOf(
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
        DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm:ss"),
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"),
        DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm"),
    )

    fun decodeTextSmart(bytes: ByteArray): String {
        val utf8 = String(bytes, Charsets.UTF_8)
        // If UTF-8 decoding produces replacement characters, fallback to GBK (Alipay/Chinese banks)
        return if (utf8.contains('\uFFFD')) {
            String(bytes, Charset.forName("GB18030"))
        } else {
            utf8.removePrefix("\uFEFF")
        }
    }

    fun parseCsvRows(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        text.lineSequence().forEach { line ->
            if (line.isBlank()) return@forEach
            val cols = mutableListOf<String>()
            val cur = StringBuilder()
            var inQuotes = false
            var i = 0
            while (i < line.length) {
                val ch = line[i]
                when {
                    ch == '"' -> {
                        if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                            cur.append('"')
                            i++
                        } else {
                            inQuotes = !inQuotes
                        }
                    }
                    ch == ',' && !inQuotes -> {
                        cols.add(cur.toString().trim())
                        cur.clear()
                    }
                    else -> cur.append(ch)
                }
                i++
            }
            cols.add(cur.toString().trim())
            rows.add(cols)
        }
        return rows
    }

    fun parseTableRows(rows: List<List<String>>): BillImportPreview {
        val headerIdx = rows.indexOfFirst { row ->
            val joined = row.joinToString(",")
            (joined.contains("交易时间") && joined.contains("金额")) ||
                (joined.contains("时间") && joined.contains("收/支")) ||
                // 一木's bill sheet: 日期 / 收支类型 / 金额 / 类别 … No column contains 时间, so
                // the two rules above match nothing and the whole file came back as an
                // unrecognised format with zero rows.
                (joined.contains("日期") && joined.contains("收支类型") && joined.contains("金额")) ||
                // 一木's transfer/repayment sheet. It has no 收支类型 at all — its direction comes
                // from 转出账户 → 转入账户 — so none of the rules above match it either, and its
                // 81 rows used to disappear as an unrecognised file.
                isTransferSheetHeader(row)
        }
        if (headerIdx < 0) {
            return BillImportPreview("未识别账单格式", emptyList(), rows.size)
        }

        val headers = rows[headerIdx].map { it.trim().replace("\uFEFF", "") }
        if (isTransferSheetHeader(headers)) {
            return parseTransferRows(rows, headerIdx, headers)
        }

        val isWeChat = headers.any { it.contains("微信") } ||
            (headers.any { it == "交易类型" } && headers.any { it == "支付方式" })
        val isAlipay = headers.any { it == "交易分类" } || headers.any { it == "收/付款方式" }
        val isYimuBill = headers.any { it == "收支类型" } && headers.any { it == "类别" }
        val label = when {
            isYimuBill -> "一木记账导出的账单"
            isWeChat -> "微信账单"
            isAlipay -> "支付宝账单"
            else -> "通用银行/表格账单"
        }

        // Column predicates. Exact names are tried before the legacy contains-forms, because
        // this reader serves WeChat / Alipay / bank exports as well as 一木's. 一木 calls its
        // top-level category `类别` and its sub-category `二级分类`, so a naive contains("分类")
        // would silently pick the sub-category and lose the parent level.
        //
        // The 时间 → 日期 rename matters most: no column in 一木's export contains 时间 at all, so
        // the old predicate scored -1 and every single row was skipped as unparseable.
        val timeCol = headers.firstIndexOf("日期", "交易时间")
            .takeIf { it >= 0 } ?: headers.indexOfFirst { it.contains("时间") }
        val flowCol = headers.firstIndexOf("收支类型", "收/支")
            .takeIf { it >= 0 } ?: headers.indexOfFirst { it.contains("收支") }
        val amountCol = headers.firstIndexOf("金额")
            .takeIf { it >= 0 } ?: headers.indexOfFirst { it.contains("金额") }
        val merchantCol = headers.indexOfFirst { it.contains("交易对方") || it.contains("商户") }
        val goodsCol = headers.indexOfFirst { it.contains("商品") || it.contains("摘要") }
        val subCategoryCol = headers.firstIndexOf("二级分类")
        val categoryCol = headers.firstIndexOf("类别", "交易分类")
            .takeIf { it >= 0 } ?: headers.indexOfFirst { it.contains("分类") || it.contains("交易类型") }
        val accountCol = headers.firstIndexOf("账户", "支付方式", "收/付款方式")
            .takeIf { it >= 0 } ?: headers.indexOfFirst { it.contains("账户") }
        val orderIdCol = headers.indexOfFirst { it.contains("交易单号") || it.contains("交易订单号") || it.contains("订单号") }
        val noteCol = headers.indexOfFirst { it.contains("备注") }

        val drafts = mutableListOf<TransactionDraft>()
        var skipped = 0
        var skippedDuplicateFees = 0
        /*
         * How many times a given row content has been seen in this file so far.
         *
         * 一木's export has no order number, so the only thing available to de-duplicate on is the
         * content — and identical content is common and legitimate: three 500.00 installment rows
         * in the same minute are three real payments, not one recorded thrice. Hashing the content
         * alone would collapse them (842 rows → 823 on the reference export, losing 19 real ones).
         *
         * The count is assigned here, as each row is *read*, and not when it is committed. That is
         * what keeps the hash stable across imports: a row that fails to import still consumes its
         * ordinal, so the second attempt gives it the same number instead of colliding with the
         * first row's hash and being skipped forever.
         *
         * This also makes "import part of the range, then the whole range" correct: the fragment's
         * single row hashes as #0, and in the full import #0 is already present (skipped) while
         * #1 and #2 are added — ending at three rows, not four.
         */
        val seenContentCounts = mutableMapOf<String, Int>()

        for (r in (headerIdx + 1) until rows.size) {
            val row = rows[r]
            if (row.size <= maxOf(timeCol, amountCol)) {
                skipped++
                continue
            }
            // Identifies this row's content, and how many identical rows came before it in this
            // file. Assigned before any row can be skipped, so it depends only on the file.
            val contentKey = contentHashOf(row)
            val occurrence = seenContentCounts.getOrDefault(contentKey, 0)
            seenContentCounts[contentKey] = occurrence + 1

            val rawTime = row.getOrNull(timeCol)?.trim().orEmpty()
            val occurredMs = parseTimestampMs(rawTime)
            if (occurredMs == null) {
                skipped++
                continue
            }

            /*
             * The sign is read, not thrown away.
             *
             * A balance correction is an ordinary-looking row whose *direction* is the only
             * thing that says which way the money moved. `abs()` here erased that: 12 of the 37
             * correction rows are negative, and flipping them all positive swung net worth by
             * 162,531.66. So the number is parsed as written, and the direction is decided per
             * type below — expense and income are magnitudes, a correction keeps its sign.
             */
            val rawAmount = row.getOrNull(amountCol).orEmpty()
                .replace("¥", "")
                .replace("￥", "")
                .replace(",", "")
                .trim()
            val parsedAmount = Money.parse(rawAmount)
            if (parsedAmount == null) {
                skipped++
                continue
            }

            val rowNote = row.getOrNull(noteCol).orEmpty().trim()
            val flowText = row.getOrNull(flowCol).orEmpty()

            // 一木 writes both interest and transfer fees as ordinary expense rows *and* as the
            // `手续费` of the matching row in its separate transfer export. Keeping both counts
            // the same money twice (3,907.08 in the reference ledger), so the bill-sheet copy
            // goes; the fee is taken from the transfer export instead.
            if (isDuplicatedFeeRow(rowNote)) {
                skippedDuplicateFees++
                continue
            }
            // A balance correction is neither income nor spending: it is the user telling the app
            // what the account really holds. Counting it as either is what made a 15,112.65
            // income year look like 91,264.37.
            val isBalanceAdjustment = isBalanceAdjustmentRow(rowNote)

            val txType = when {
                isBalanceAdjustment -> TransactionType.BALANCE_ADJUSTMENT
                flowText.contains("收入") -> TransactionType.INCOME
                flowText.contains("支出") -> TransactionType.EXPENSE
                flowText.contains("不计收支") || flowText.contains("/") -> {
                    skipped++
                    continue
                }
                else -> TransactionType.EXPENSE
            }

            // Expense and income are magnitudes — the direction lives in the type. A correction
            // carries its direction in the number itself.
            val amount = if (txType == TransactionType.BALANCE_ADJUSTMENT) {
                parsedAmount
            } else {
                parsedAmount.abs()
            }
            // A negative magnitude only reaches here for an expense/income row whose sign was
            // already moved into the type, which cannot happen; a correction keeps its sign and is
            // allowed to be negative, because that is the whole point.
            if (amount.isNegative && txType != TransactionType.BALANCE_ADJUSTMENT) {
                skipped++
                continue
            }

            val merchant = row.getOrNull(merchantCol).orEmpty().trim()
            val goods = row.getOrNull(goodsCol).orEmpty().trim().takeIf { it != "/" }.orEmpty()
            val subCategory = row.getOrNull(subCategoryCol).orEmpty().trim()
            val rawCat = row.getOrNull(categoryCol).orEmpty().trim()
            val rawAcc = row.getOrNull(accountCol).orEmpty().trim()
            val orderId = row.getOrNull(orderIdCol).orEmpty().trim()
            val rawNote = rowNote.takeIf { it != "/" }.orEmpty()

            val combinedNote = listOf(goods, rawNote).filter { it.isNotBlank() }.joinToString(" · ")
            // An order number is globally unique, so when the export has one it stays the identity.
            // 一木's sheets do not, and they fall back to content plus occurrence.
            val dedupHash = if (orderId.isNotBlank()) {
                CryptoBox.sha256Hex("$label|$orderId".toByteArray())
            } else {
                CryptoBox.sha256Hex("bill-import|$contentKey|$occurrence".toByteArray())
            }

            /*
             * The hint as it will be written, which is not always the cell as it was read: a
             * WeChat or Alipay export sometimes leaves its own wallet blank, and the wallet is
             * known from the file itself. Deciding here, once, is what lets
             * [payingAccountRecorded] keep the exact invariant `isUnnamedAccountHint(hint) ==
             * !payingAccountRecorded` — a rule the import screen relies on when it chooses between
             * offering the stand-in payer and offering to create the account the file named.
             */
            val payerHint = rawAcc.ifBlank {
                when {
                    isWeChat -> "微信零钱"
                    isAlipay -> "支付宝"
                    else -> ""
                }
            }

            drafts.add(
                TransactionDraft(
                    typeName = txType.name,
                    amountScaled = amount.scaled,
                    currencyCode = "CNY",
                    occurredAtEpochMs = occurredMs,
                    merchant = merchant,
                    note = combinedNote,
                    suggestedAccountHint = payerHint,
                    suggestedCategoryHint = subCategory.ifBlank { rawCat }.ifBlank { merchant },
                    sourceName = TransactionSource.BILL_IMPORT.name,
                    dedupHash = dedupHash,
                    confidence = 0.95f,
                    // A blank account cell is not "we do not know who paid" — it is "一木 did not
                    // record it", which is the stand-in payer's job. A WeChat or Alipay wallet
                    // inferred above is a recorded payer, because the hint says so.
                    payingAccountRecorded = payerHint.isNotBlank(),
                ),
            )
        }

        return BillImportPreview(
            formatLabel = label,
            drafts = drafts,
            skippedRows = skipped,
            skippedDuplicateFeeRows = skippedDuplicateFees,
        )
    }

    /**
     * A stable digest of everything this row says, used as the basis of its de-duplication hash.
     *
     * Every column participates rather than a hand-picked few. The previous fallback hashed only
     * type, amount, minute and merchant, so two genuinely different rows — same amount in the same
     * minute, different merchant or note — collapsed into one and the second was dropped as a
     * duplicate. On the reference export that lost 19 of 842 rows, and the loss was invisible
     * because the import reported them as "already there" rather than as errors.
     *
     * Trailing blanks are ignored so a row that omits the empty attachment columns still matches
     * the same row written with all of them.
     */
    internal fun contentHashOf(row: List<String>): String {
        val normalized = row.map { it.trim() }
            .dropLastWhile { it.isEmpty() }
            .joinToString("\u001F")
        return CryptoBox.sha256Hex(normalized.toByteArray())
    }

    /**
     * True for 一木's separate 「转账还款」 sheet.
     *
     * Recognised by the presence of both sides of the movement plus the type column, rather than by
     * any single name, so a renamed sheet still lands here as long as it describes two accounts.
     */
    internal fun isTransferSheetHeader(headers: List<String>): Boolean {
        val names = headers.map { it.trim().replace("\uFEFF", "") }
        return names.any { it == "转出账户" } &&
            names.any { it == "转入账户" } &&
            names.any { it == "金额" }
    }

    /**
     * Parses 一木's 「转账还款」 sheet into two-sided drafts.
     *
     * This is the half of the migration that cannot be reconstructed from the bill sheet: a
     * repayment moves money out of one account and into a debt account, and the bill sheet only
     * ever shows its fee — if it shows anything. Storing these one-sided would deduct from the
     * paying account and never credit the debt, which is the single most damaging outcome of a
     * migration and the reason [TransactionDraft.targetAccountHint] exists.
     */
    private fun parseTransferRows(
        rows: List<List<String>>,
        headerIdx: Int,
        headers: List<String>,
    ): BillImportPreview {
        val timeCol = headers.firstIndexOf("日期", "交易时间")
            .takeIf { it >= 0 } ?: headers.indexOfFirst { it.contains("时间") }
        val typeCol = headers.firstIndexOf("类型")
            .takeIf { it >= 0 } ?: headers.indexOfFirst { it.contains("类型") }
        val fromCol = headers.firstIndexOf("转出账户")
        val toCol = headers.firstIndexOf("转入账户")
        val amountCol = headers.firstIndexOf("金额")
            .takeIf { it >= 0 } ?: headers.indexOfFirst { it.contains("金额") }
        val feeCol = headers.firstIndexOf("手续费")
            .takeIf { it >= 0 } ?: headers.indexOfFirst { it.contains("手续费") }
        val noteCol = headers.indexOfFirst { it.contains("备注") }

        val drafts = mutableListOf<TransactionDraft>()
        var skipped = 0
        val seenContentCounts = mutableMapOf<String, Int>()

        for (r in (headerIdx + 1) until rows.size) {
            val row = rows[r]
            if (row.size <= maxOf(timeCol, amountCol)) {
                skipped++
                continue
            }
            // Assigned while reading, not on success, so the hash depends only on the file.
            val contentKey = contentHashOf(row)
            val occurrence = seenContentCounts.getOrDefault(contentKey, 0)
            seenContentCounts[contentKey] = occurrence + 1

            val occurredMs = parseTimestampMs(row.getOrNull(timeCol)?.trim().orEmpty())
            if (occurredMs == null) {
                skipped++
                continue
            }
            // The amount is a magnitude: 一木 writes it positive and the direction is carried by
            // 转出账户 → 转入账户. Signing it here would double-apply the direction.
            val amount = Money.parse(
                row.getOrNull(amountCol).orEmpty()
                    .replace("¥", "").replace("￥", "").replace(",", "").trim(),
            )?.abs()
            if (amount == null || amount.isZero) {
                skipped++
                continue
            }
            // Not clamped: 一木 lets the user type a negative fee as a discount, and
            // BalanceDeltaCalculator already reads a negative fee as "deduct less".
            val fee = Money.parse(
                row.getOrNull(feeCol).orEmpty()
                    .replace("¥", "").replace("￥", "").replace(",", "").trim(),
            ) ?: Money.ZERO

            val typeText = row.getOrNull(typeCol).orEmpty().trim()
            /*
             * 还款 is REPAYMENT, never INSTALLMENT_PAY.
             *
             * REPAYMENT is in TransactionClassifier.neutralTypes — it does not count as spending.
             * INSTALLMENT_PAY is in expenseTypes, so its principal would be added to totalExpense:
             * on the reference export that turns 96,493.12 into 190,482.97. Both types produce the
             * same balance movement, so the mistake is completely invisible on the balance side and
             * only the spending total catches it.
             */
            val txType = when {
                typeText.contains("还款") -> TransactionType.REPAYMENT
                typeText.contains("转账") -> TransactionType.TRANSFER
                else -> {
                    skipped++
                    continue
                }
            }

            val from = row.getOrNull(fromCol).orEmpty().trim()
            val to = row.getOrNull(toCol).orEmpty().trim()
            if (to.isEmpty()) {
                // Without a destination this row can only be stored one-sided, which is exactly
                // what must not happen to a repayment.
                skipped++
                continue
            }
            val note = row.getOrNull(noteCol).orEmpty().trim().takeIf { it != "/" }.orEmpty()

            drafts.add(
                TransactionDraft(
                    typeName = txType.name,
                    amountScaled = amount.scaled,
                    currencyCode = "CNY",
                    occurredAtEpochMs = occurredMs,
                    // 一木 leaves 备注 empty on every transfer row, so the destination is the only
                    // thing that describes it.
                    merchant = "",
                    note = note,
                    suggestedAccountHint = from,
                    targetAccountHint = to,
                    feeScaled = fee.scaled,
                    suggestedCategoryHint = "",
                    sourceName = TransactionSource.BILL_IMPORT.name,
                    dedupHash = CryptoBox.sha256Hex("bill-import-xfer|$contentKey|$occurrence".toByteArray()),
                    confidence = 0.95f,
                    // `无账户` and a blank cell both mean the export never named a payer. Kept as
                    // the hint so the row still reaches the unmatched list with its own label, but
                    // flagged here so the UI offers the stand-in payer rather than offering to
                    // create an account literally called 无账户.
                    payingAccountRecorded = !isUnnamedAccountHint(from),
                ),
            )
        }

        return BillImportPreview(
            formatLabel = "一木记账导出的转账还款",
            drafts = drafts,
            skippedRows = skipped,
        )
    }

    /**
     * True for the two row kinds that repeat a fee the transfer export already carries.
     *
     * Matched on the trailing phrase rather than the whole note, because 一木 prefixes the
     * account name (`工商银行7232 还款利息`). A renamed source app then matches nothing, instead
     * of silently dropping the wrong rows.
     */
    internal fun isDuplicatedFeeRow(note: String): Boolean {
        val trimmed = note.trim()
        if (trimmed.isEmpty()) return false
        return trimmed.endsWith("还款利息") || trimmed.endsWith("转账手续费")
    }

    /** True for 一木's `<账户> 账户余额补齐` marker: a correction, not income or spending. */
    internal fun isBalanceAdjustmentRow(note: String): Boolean =
        note.trim().endsWith("账户余额补齐")

    /** Index of the first header matching any of [names] exactly, or -1. */
    private fun List<String>.firstIndexOf(vararg names: String): Int =
        indexOfFirst { header -> names.any { it == header } }

    private fun parseTimestampMs(raw: String): Long? {
        for (fmt in dateFormatters) {
            val parsed = runCatching {
                LocalDateTime.parse(raw.trim(), fmt).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return null
    }
}

/**
 * Dependency-free lightweight XLSX reader (standard ZipInputStream + Android XmlPullParser).
 */
object XlsxTableReader {
    fun readFirstSheet(bytes: ByteArray): List<List<String>> {
        var sharedStringsXml: ByteArray? = null
        var sheet1Xml: ByteArray? = null

        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                when (entry.name) {
                    "xl/sharedStrings.xml" -> sharedStringsXml = zis.readBytes()
                    "xl/worksheets/sheet1.xml" -> sheet1Xml = zis.readBytes()
                }
                zis.closeEntry()
            }
        }
        val sheetBytes = sheet1Xml ?: return emptyList()
        val sharedStrings = sharedStringsXml?.let(::parseSharedStrings).orEmpty()
        return parseSheet(sheetBytes, sharedStrings)
    }

    private fun parseSharedStrings(xmlBytes: ByteArray): List<String> {
        val result = mutableListOf<String>()
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
        var inSi = false
        val current = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    if (parser.name == "si") {
                        inSi = true
                        current.clear()
                    } else if (inSi && parser.name == "t") {
                        current.append(parser.nextText())
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "si") {
                        result.add(current.toString())
                        inSi = false
                    }
                }
            }
            event = parser.next()
        }
        return result
    }

    private fun parseSheet(xmlBytes: ByteArray, sharedStrings: List<String>): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

        var currentRow: MutableList<String>? = null
        var cellType: String? = null
        var cellColIndex = 0
        var event = parser.eventType

        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "row" -> currentRow = mutableListOf()
                        "c" -> {
                            cellType = parser.getAttributeValue(null, "t")
                            val ref = parser.getAttributeValue(null, "r").orEmpty()
                            cellColIndex = columnIndexFromRef(ref)
                        }
                        "v", "t" -> {
                            val raw = parser.nextText()
                            val value = if (cellType == "s") {
                                raw.toIntOrNull()?.let { sharedStrings.getOrNull(it) }.orEmpty()
                            } else {
                                raw
                            }
                            currentRow?.let { row ->
                                while (row.size < cellColIndex) row.add("")
                                if (row.size == cellColIndex) row.add(value) else row[cellColIndex] = value
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "row") {
                        currentRow?.takeIf { r -> r.any { it.isNotBlank() } }?.let(rows::add)
                        currentRow = null
                    }
                }
            }
            event = parser.next()
        }
        return rows
    }

    private fun columnIndexFromRef(ref: String): Int {
        var idx = 0
        for (ch in ref) {
            if (!ch.isLetter()) break
            idx = idx * 26 + (ch.uppercaseChar() - 'A' + 1)
        }
        return (idx - 1).coerceAtLeast(0)
    }
}

@Serializable
private data class ExportTransactionRow(
    val id: Long,
    val occurredAt: String,
    val type: String,
    val amount: String,
    val currency: String,
    val accountName: String,
    val categoryName: String,
    val merchant: String,
    val note: String,
)

@Singleton
class BillImportExportService @Inject constructor(
    private val db: QLedgerDatabase,
    private val capturePipeline: CapturePipeline,
    private val phase2Engine: Phase2FinanceEngine,
    private val json: Json,
) {
    suspend fun previewFile(bytes: ByteArray, fileName: String): BillImportPreview = withContext(Dispatchers.IO) {
        /*
         * Dispatched on the file's own first bytes, never on its extension.
         *
         * 一木 exports OLE2 `.xls`, and the previous code sent everything that was not `.xlsx` to the
         * CSV reader. A real export through that path decoded to 24,881 lines of garbage, matched no
         * column, and reported zero rows — while the screen said "通用银行/表格账单", which reads like
         * a problem with the file rather than with the reader.
         *
         * The name is still consulted when the bytes say nothing (an empty or truncated file), so a
         * clear "cannot open" is better than a silent zero.
         */
        val rows = when {
            Biff8Reader.isBiff8(bytes) -> Biff8Reader.readFirstSheet(bytes)
            isZipContainer(bytes) -> XlsxTableReader.readFirstSheet(bytes)
            fileName.lowercase().endsWith(".xlsx") -> XlsxTableReader.readFirstSheet(bytes)
            else -> {
                val text = BillImportParser.decodeTextSmart(bytes)
                BillImportParser.parseCsvRows(text)
            }
        }
        BillImportParser.parseTableRows(rows)
    }

    /** A ZIP local-file header, which is what an `.xlsx` really is. */
    private fun isZipContainer(bytes: ByteArray): Boolean =
        bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte() &&
            bytes[2] == 0x03.toByte() && bytes[3] == 0x04.toByte()

    /**
     * Commits parsed bill rows.
     *
     * The whole batch runs inside a single transaction, with the account/category/rule/FX
     * metadata read once up front instead of once per row. A few thousand rows used to mean a
     * few thousand independent write transactions, each one an fsync, plus tens of thousands of
     * redundant queries that could never return anything new.
     *
     * Cancellation is all-or-nothing: the transaction is rolled back and [BillImportCommitSummary.rolledBack]
     * is true, so a cancelled import leaves the ledger exactly as it was. Individual bad rows are
     * a different matter — they are caught per row, counted in [BillImportCommitSummary.failedCount]
     * and reported in [BillImportCommitSummary.failures] without sinking the other rows.
     *
     * @param onProgress called every [PROGRESS_INTERVAL] rows and once at the end.
     */
    suspend fun commitDrafts(
        drafts: List<TransactionDraft>,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
        accountMapping: Map<String, Long> = emptyMap(),
    ): BillImportCommitSummary {
        if (drafts.isEmpty()) return BillImportCommitSummary(0, 0, 0)

        val ctx = capturePipeline.buildContext(accountMapping)
        var imported = 0
        var duplicates = 0
        var failed = 0
        /** Row (1-based) whose storage write threw, when the batch had to be abandoned. */
        var failedRow: Int? = null
        val failures = mutableListOf<BillImportFailure>()
        /*
         * Row count and fee per unresolved account name. The fee is what makes the report
         * actionable: the 50 unnamed payers in the reference export carry 6,418.09 of 8,403.73,
         * so "50 笔" and "50 笔、占手续费七成" are different messages to a user deciding whether
         * to bother creating an account for them.
         */
        val unmatchedRows = linkedMapOf<Pair<String, Boolean>, Int>()
        val unmatchedFees = mutableMapOf<Pair<String, Boolean>, Long>()
        val unmatchedFeeRows = mutableMapOf<Pair<String, Boolean>, Int>()
        /** Groups where the file itself did not record a payer, keyed like the others. */
        val unmatchedNotRecorded = mutableSetOf<Pair<String, Boolean>>()

        fun noteUnmatched(
            hint: String,
            isTarget: Boolean,
            feeScaled: Long = 0L,
            payerNotRecorded: Boolean = false,
        ) {
            /*
             * A blank hint is recorded too. "the source app left the account column empty" is a
             * real thing on migrated data — 2 of the 788 usable rows in the reference export are
             * like that — and dropping it from the report leaves those rows failing forever with
             * nothing in the UI saying why or offering a way to fix it.
             */
            val key = hint.trim() to isTarget
            unmatchedRows[key] = (unmatchedRows[key] ?: 0) + 1
            unmatchedFees[key] = (unmatchedFees[key] ?: 0L) + feeScaled
            if (feeScaled != 0L) unmatchedFeeRows[key] = (unmatchedFeeRows[key] ?: 0) + 1
            if (payerNotRecorded) unmatchedNotRecorded += key
        }

        try {
            db.withTransaction {
                drafts.forEachIndexed { index, draft ->
                    // Cancelling mid-file must stop promptly, and must not leave half a ledger
                    // behind: leaving the block with an exception rolls the transaction back.
                    coroutineContext.ensureActive()

                    /*
                     * Two kinds of "bad row", handled differently and on purpose:
                     *
                     * - Bad *data* (zero amount, unknown account) is a CaptureResult, not an
                     *   exception. It is counted and skipped while the transaction stays healthy.
                     *   This is the case that matters for a migration: 3000 rows including 200
                     *   whose account does not exist here still land the other 2800.
                     *
                     * - A *storage* failure is an exception raised inside a nested transaction
                     *   (LedgerEngine.saveTransaction opens its own). Whether swallowing it and
                     *   committing the rest is safe depends on the nesting implementation: the
                     *   driver path uses SAVEPOINT/ROLLBACK TO SAVEPOINT, while the legacy
                     *   SupportSQLite path delegates to android's SQLiteSession. Room documents
                     *   neither. Rather than gamble 3000 rows on it, the batch stops, the
                     *   transaction rolls back and `rolledBack = true` says so. Data errors stay
                     *   skippable; a broken write path does not.
                     */
                    val attempt = try {
                        capturePipeline.submitDraftDetailed(
                            raw = draft,
                            ctx = ctx,
                            forceAutoCommit = true,
                            skipSnapshot = true,
                            // A bill file spells out each account name. Letting the keyword
                            // fallback guess here put 682 rows of the reference export into the
                            // three seeded accounts and still reported success.
                            allowKeywordFallback = false,
                        )
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (err: Throwable) {
                        failedRow = index + 1
                        throw err
                    }

                    /*
                     * Every outcome must add exactly one to exactly one counter.
                     *
                     * This is a *statement* over an enum, so a fifth `CaptureResult` added later
                     * would compile silently and count nothing: the row would vanish from
                     * imported/duplicate/failed while still occupying a slot in `drafts`, and the
                     * three numbers on screen would stop adding up to the row count with nothing
                     * anywhere to notice. [rowShortfall] is checked after the loop for that reason.
                     */
                    when (attempt.result) {
                        CaptureResult.COMMITTED_AUTO, CaptureResult.SAVED_AS_DRAFT -> imported++
                        CaptureResult.SKIPPED_DUPLICATE -> duplicates++
                        CaptureResult.INVALID -> {
                            failed++
                            val failure = attempt.failure
                                ?: CaptureFailure(CaptureFailureReason.INVALID_AMOUNT)
                            if (failure.reason == CaptureFailureReason.UNKNOWN_SOURCE_ACCOUNT) {
                                noteUnmatched(
                                    failure.accountHint,
                                    isTarget = false,
                                    feeScaled = draft.feeScaled,
                                    payerNotRecorded = !draft.payingAccountRecorded,
                                )
                            }
                            if (failure.reason == CaptureFailureReason.UNKNOWN_TARGET_ACCOUNT) {
                                noteUnmatched(
                                    failure.accountHint,
                                    isTarget = true,
                                    feeScaled = draft.feeScaled,
                                )
                            }
                            if (failures.size < BillImportCommitSummary.FAILURE_SAMPLE_LIMIT) {
                                failures += BillImportFailure(
                                    draftNumber = index + 1,
                                    amountScaled = draft.amountScaled,
                                    reason = failure.reason,
                                    detail = failure.detail.ifBlank { failure.accountHint },
                                )
                            }
                        }
                    }

                    val done = index + 1
                    if (done % PROGRESS_INTERVAL == 0 || done == drafts.size) {
                        onProgress(done, drafts.size)
                    }
                }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (err: Throwable) {
            // The transaction is gone, so nothing from this run is on disk. Say so plainly
            // rather than let the caller claim a partial import.
            return BillImportCommitSummary(
                importedCount = 0,
                duplicateCount = 0,
                failedCount = 1,
                rolledBack = true,
                failures = listOf(
                    BillImportFailure(
                        draftNumber = failedRow ?: 0,
                        reason = CaptureFailureReason.STORAGE_ERROR,
                        detail = err::class.java.simpleName +
                            (err.message?.let { ": " + it } ?: ""),
                    ),
                ),
            )
        }

        /*
         * 每一行都必须落进三个计数之一 —— imported + duplicates + failed == drafts.size。
         *
         * 这条不变式本轮用掉了三次：788 行导完屏幕上出现 `0 / 0 / 786`，三个数加起来比行数少
         * 2，而三个地方（面板、按钮、summary）没有任何一个能说明那 2 行去了哪里。它是唯一能
         * 发现「某行走了不计数分支」的判据 —— 一旦某行消失，屏幕上每个数单看都仍然像对的。
         *
         * 这里不抛异常：账已经写进去了，把成功的一批因为一句读数断言而报成失败会更糟。所以
         * failedCount 兜住差额，宁可多报一行「没进来」，也不让差额凭空不见。
         */
        val unaccounted = rowShortfall(imported, duplicates, failed, drafts.size)
        if (unaccounted != 0) {
            failed += unaccounted
            if (failures.size < BillImportCommitSummary.FAILURE_SAMPLE_LIMIT) {
                failures += BillImportFailure(
                    reason = CaptureFailureReason.STORAGE_ERROR,
                    detail = "有 $unaccounted 行没有落进任何统计，已按没进来计",
                )
            }
        }

        onProgress(drafts.size, drafts.size)
        // One net worth snapshot for the whole batch, computed after the rows are committed.
        if (imported > 0) phase2Engine.captureTodayNetWorthSnapshot()

        return BillImportCommitSummary(
            importedCount = imported,
            duplicateCount = duplicates,
            failedCount = failed,
            failures = failures,
            unmatchedAccounts = unmatchedRows.entries
                .map { (key, count) ->
                    BillImportUnmatchedAccount(
                        accountHint = key.first,
                        rowCount = count,
                        isTargetSide = key.second,
                        feeScaled = unmatchedFees[key] ?: 0L,
                        feeRowCount = unmatchedFeeRows[key] ?: 0,
                        payerNotRecorded = key in unmatchedNotRecorded,
                    )
                }
                .sortedWith(UNMATCHED_ACCOUNT_ORDER),
            feeScaledTotal = drafts.sumOf { it.feeScaled },
        )
    }

    suspend fun exportStandardCsv(): ByteArray = withContext(Dispatchers.IO) {
        val txs = db.transactionDao().getAllOnce().map { it.toDomain() }
        val accounts = db.accountDao().getAllOnce().associateBy { it.id }
        val categories = db.categoryDao().getAllOnce().associateBy { it.id }
        val ledgers = db.ledgerDao().getAllOnce().associateBy { it.id }
        val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

        val sb = StringBuilder("\uFEFF")
        sb.appendLine("时间,账本,类型,分类,账户,金额,币种,商家,成员,项目,备注,来源")
        for (tx in txs) {
            val timeStr = Instant.ofEpochMilli(tx.occurredAtEpochMs).atZone(ZoneId.systemDefault()).format(fmt)
            val cols = listOf(
                timeStr,
                ledgers[tx.ledgerId]?.name.orEmpty(),
                tx.type.displayNameZh,
                tx.categoryId?.let { categories[it]?.name }.orEmpty(),
                accounts[tx.accountId]?.name.orEmpty(),
                tx.originalAmount.formatPlain(2),
                tx.originalCurrency,
                tx.merchant,
                tx.member,
                tx.project,
                tx.note,
                tx.source.name,
            )
            sb.appendLine(cols.joinToString(",") { escapeCsv(it) })
        }
        sb.toString().toByteArray(Charsets.UTF_8)
    }

    suspend fun exportStandardJson(): ByteArray = withContext(Dispatchers.IO) {
        val txs = db.transactionDao().getAllOnce().map { it.toDomain() }
        val accounts = db.accountDao().getAllOnce().associateBy { it.id }
        val categories = db.categoryDao().getAllOnce().associateBy { it.id }
        val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

        val rows = txs.map { tx ->
            ExportTransactionRow(
                id = tx.id,
                occurredAt = Instant.ofEpochMilli(tx.occurredAtEpochMs).atZone(ZoneId.systemDefault()).format(fmt),
                type = tx.type.name,
                amount = tx.originalAmount.formatPlain(2),
                currency = tx.originalCurrency,
                accountName = accounts[tx.accountId]?.name.orEmpty(),
                categoryName = tx.categoryId?.let { categories[it]?.name }.orEmpty(),
                merchant = tx.merchant,
                note = tx.note,
            )
        }
        json.encodeToString(rows).toByteArray(Charsets.UTF_8)
    }

    private fun escapeCsv(value: String): String {
        val needsQuote = value.contains(',') || value.contains('"') || value.contains('\n')
        return if (needsQuote) "\"${value.replace("\"", "\"\"")}\"" else value
    }

    companion object {
        /**
         * How often progress is reported while committing. Small enough that the bar moves on a
         * normal phone, large enough that the callback itself is not the bottleneck.
         */
        const val PROGRESS_INTERVAL: Int = 50
    }
}

/**
 * How many rows of a batch did not land in any counter: `imported + duplicate + failed` versus the
 * batch size. Zero for every healthy commit; non-zero means a row left the loop without being
 * classified, which otherwise shows up only as three numbers on screen that do not add up.
 *
 * Pulled out as a pure function so the invariant can be asserted without a database: the loop that
 * produces these counts needs Room, but the arithmetic that has to close does not.
 */
internal fun rowShortfall(
    imported: Int,
    duplicate: Int,
    failed: Int,
    total: Int,
): Int = total - (imported + duplicate + failed)

/**
 * The same closure, asked of a finished summary: every row of the batch is in exactly one bucket.
 *
 * The screen shows these three numbers side by side — 「进账本 N 笔，之前就有、跳过 N 笔，没能导入
 * N 笔」 — and a reader is entitled to add them up. When they did not add up (788 rows reading
 * `0 + 0 + 786`), every individual number still looked right, which is why it took a board round to
 * notice. Asserting it here means the next such slip fails a test instead.
 */
internal fun BillImportCommitSummary.accountsForEveryRow(total: Int): Boolean =
    !rolledBack && importedCount + duplicateCount + failedCount == total
