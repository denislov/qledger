package com.qmgrjx.ledger.core.capture.bill

import android.util.Xml
import com.qmgrjx.ledger.core.capture.CapturePipeline
import com.qmgrjx.ledger.core.capture.CaptureResult
import com.qmgrjx.ledger.core.database.QLedgerDatabase
import com.qmgrjx.ledger.core.database.mapper.toDomain
import com.qmgrjx.ledger.core.domain.Phase2FinanceEngine
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.TransactionDraft
import com.qmgrjx.ledger.core.model.TransactionSource
import com.qmgrjx.ledger.core.model.TransactionType
import com.qmgrjx.ledger.core.security.CryptoBox
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
)

data class BillImportCommitSummary(
    val importedCount: Int,
    val duplicateCount: Int,
    val failedCount: Int,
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
                (joined.contains("时间") && joined.contains("收/支"))
        }
        if (headerIdx < 0) {
            return BillImportPreview("未识别账单格式", emptyList(), rows.size)
        }

        val headers = rows[headerIdx].map { it.trim().replace("\uFEFF", "") }
        val isWeChat = headers.any { it.contains("微信") } ||
            (headers.any { it == "交易类型" } && headers.any { it == "支付方式" })
        val isAlipay = headers.any { it == "交易分类" } || headers.any { it == "收/付款方式" }
        val label = when {
            isWeChat -> "微信账单"
            isAlipay -> "支付宝账单"
            else -> "通用银行/表格账单"
        }

        val timeCol = headers.indexOfFirst { it.contains("时间") }
        val flowCol = headers.indexOfFirst { it.contains("收/支") || it.contains("收支") }
        val amountCol = headers.indexOfFirst { it.contains("金额") }
        val merchantCol = headers.indexOfFirst { it.contains("交易对方") || it.contains("商户") }
        val goodsCol = headers.indexOfFirst { it.contains("商品") || it.contains("摘要") }
        val categoryCol = headers.indexOfFirst { it.contains("交易分类") || it.contains("交易类型") || it.contains("分类") }
        val accountCol = headers.indexOfFirst { it.contains("支付方式") || it.contains("收/付款方式") || it.contains("账户") }
        val orderIdCol = headers.indexOfFirst { it.contains("交易单号") || it.contains("交易订单号") || it.contains("订单号") }
        val noteCol = headers.indexOfFirst { it.contains("备注") }

        val drafts = mutableListOf<TransactionDraft>()
        var skipped = 0

        for (r in (headerIdx + 1) until rows.size) {
            val row = rows[r]
            if (row.size <= maxOf(timeCol, amountCol)) {
                skipped++
                continue
            }
            val rawTime = row.getOrNull(timeCol)?.trim().orEmpty()
            val occurredMs = parseTimestampMs(rawTime)
            if (occurredMs == null) {
                skipped++
                continue
            }

            val rawAmount = row.getOrNull(amountCol).orEmpty()
                .replace("¥", "")
                .replace("￥", "")
                .replace(",", "")
                .trim()
            val amount = Money.parse(rawAmount)?.abs()
            if (amount == null || !amount.isPositive) {
                skipped++
                continue
            }

            val flowText = row.getOrNull(flowCol).orEmpty()
            val txType = when {
                flowText.contains("收入") -> TransactionType.INCOME
                flowText.contains("支出") -> TransactionType.EXPENSE
                flowText.contains("不计收支") || flowText.contains("/") -> {
                    skipped++
                    continue
                }
                else -> TransactionType.EXPENSE
            }

            val merchant = row.getOrNull(merchantCol).orEmpty().trim()
            val goods = row.getOrNull(goodsCol).orEmpty().trim().takeIf { it != "/" }.orEmpty()
            val rawCat = row.getOrNull(categoryCol).orEmpty().trim()
            val rawAcc = row.getOrNull(accountCol).orEmpty().trim()
            val orderId = row.getOrNull(orderIdCol).orEmpty().trim()
            val rawNote = row.getOrNull(noteCol).orEmpty().trim().takeIf { it != "/" }.orEmpty()

            val combinedNote = listOf(goods, rawNote).filter { it.isNotBlank() }.joinToString(" · ")
            val dedupHash = if (orderId.isNotBlank()) {
                CryptoBox.sha256Hex("$label|$orderId".toByteArray())
            } else {
                CapturePipeline.computeFallbackHash(txType.name, amount.scaled, occurredMs, merchant)
            }

            drafts.add(
                TransactionDraft(
                    typeName = txType.name,
                    amountScaled = amount.scaled,
                    currencyCode = "CNY",
                    occurredAtEpochMs = occurredMs,
                    merchant = merchant,
                    note = combinedNote,
                    suggestedAccountHint = rawAcc.ifBlank { if (isWeChat) "微信零钱" else if (isAlipay) "支付宝" else "" },
                    suggestedCategoryHint = rawCat.ifBlank { merchant },
                    sourceName = TransactionSource.BILL_IMPORT.name,
                    dedupHash = dedupHash,
                    confidence = 0.95f,
                ),
            )
        }

        return BillImportPreview(formatLabel = label, drafts = drafts, skippedRows = skipped)
    }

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
        val rows = if (fileName.lowercase().endsWith(".xlsx")) {
            XlsxTableReader.readFirstSheet(bytes)
        } else {
            val text = BillImportParser.decodeTextSmart(bytes)
            BillImportParser.parseCsvRows(text)
        }
        BillImportParser.parseTableRows(rows)
    }

    /**
     * Commits parsed bill rows.
     *
     * Net worth is recomputed once at the end rather than per row: importing ~800 statements
     * previously triggered ~800 full account + holding + FX recomputes and ~800 writes to the
     * same snapshot row.
     */
    suspend fun commitDrafts(drafts: List<TransactionDraft>): BillImportCommitSummary {
        var imported = 0
        var duplicates = 0
        var failed = 0
        for (draft in drafts) {
            when (capturePipeline.submitDraft(draft, forceAutoCommit = true, skipSnapshot = true)) {
                CaptureResult.COMMITTED_AUTO, CaptureResult.SAVED_AS_DRAFT -> imported++
                CaptureResult.SKIPPED_DUPLICATE -> duplicates++
                CaptureResult.INVALID -> failed++
            }
        }
        if (imported > 0) phase2Engine.captureTodayNetWorthSnapshot()
        return BillImportCommitSummary(imported, duplicates, failed)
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
}
