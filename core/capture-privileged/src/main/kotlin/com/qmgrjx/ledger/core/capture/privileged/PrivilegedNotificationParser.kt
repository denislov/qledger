package com.qmgrjx.ledger.core.capture.privileged

import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.TransactionDraft
import com.qmgrjx.ledger.core.model.TransactionSource
import com.qmgrjx.ledger.core.model.TransactionType
import java.security.MessageDigest

data class RawNotificationRecord(
    val packageName: String,
    val key: String,
    val postTimeMs: Long,
    val title: String,
    val text: String,
)

/**
 * Pure parser for privileged `dumpsys notification --noredact` output and Chinese bank/payment alerts.
 * Supports WeChat Pay, Alipay, UnionPay, and major Chinese bank App/SMS transaction alerts.
 */
object PrivilegedNotificationParser {

    private val recordHeaderRegex = Regex("""NotificationRecord\(.*?pkg=([^\s]+).*?key=([^\s\)]+)""")
    private val postTimeRegex = Regex("""postTime=(\d+)""")
    private val titleRegex = Regex("""android\.title=String\s*\((.+?)\)""")
    private val textRegex = Regex("""android\.text=String\s*\((.+?)\)""")

    private val bankMoneyRegex = Regex("""(?:人民币|RMB|CNY|¥|￥)\s*(\d+(?:,\d{3})*(?:\.\d{1,2})?)""")
    private val yuanMoneyRegex = Regex("""(\d+(?:,\d{3})*(?:\.\d{1,2})?)\s*元""")
    private val cardTailRegex = Regex("""尾号\s*(\d{4})""")
    private val merchantBracketRegex = Regex("""[（(]([^（）()]{2,24})[）)]""")
    private val paidToRegex = Regex("""(?:向|收款方[:：]?|商户[:：]?)\s*([^\s，,。；;（(]{2,20})""")

    private val expenseKeywords = listOf("消费", "支出", "付款", "支付", "扣款", "转出", "刷卡", "快捷支付")
    private val incomeKeywords = listOf("收入", "收款", "转入", "入账", "到账", "工资", "退款", "分红")

    private val knownBanks = listOf(
        "招商银行" to "招行",
        "工商银行" to "工行",
        "建设银行" to "建行",
        "农业银行" to "农行",
        "中国银行" to "中行",
        "交通银行" to "交行",
        "中信银行" to "中信",
        "广发银行" to "广发",
        "平安银行" to "平安",
        "浦发银行" to "浦发",
        "兴业银行" to "兴业",
        "民生银行" to "民生",
        "邮政储蓄" to "邮储",
    )

    fun parseDumpsysOutput(dumpsysOutput: String): List<RawNotificationRecord> {
        val records = mutableListOf<RawNotificationRecord>()
        var currentPkg = ""
        var currentKey = ""
        var currentPostTime = 0L
        var currentTitle = ""
        var currentText = ""

        fun flush() {
            if (currentPkg.isNotBlank() && (currentTitle.isNotBlank() || currentText.isNotBlank())) {
                records.add(
                    RawNotificationRecord(
                        packageName = currentPkg,
                        key = currentKey,
                        postTimeMs = currentPostTime.takeIf { it > 0L } ?: System.currentTimeMillis(),
                        title = currentTitle,
                        text = currentText,
                    ),
                )
            }
        }

        dumpsysOutput.lineSequence().forEach { line ->
            val header = recordHeaderRegex.find(line)
            if (header != null) {
                flush()
                currentPkg = header.groupValues[1]
                currentKey = header.groupValues[2]
                currentPostTime = 0L
                currentTitle = ""
                currentText = ""
                return@forEach
            }
            if (currentPkg.isEmpty()) return@forEach

            if (currentPostTime == 0L) {
                postTimeRegex.find(line)?.groupValues?.get(1)?.toLongOrNull()?.let { currentPostTime = it }
            }
            if (currentTitle.isEmpty()) {
                titleRegex.find(line)?.groupValues?.get(1)?.trim()?.let { currentTitle = it }
            }
            if (currentText.isEmpty()) {
                textRegex.find(line)?.groupValues?.get(1)?.trim()?.let { currentText = it }
            }
        }
        flush()
        return records
    }

    fun parseNotificationToDraft(record: RawNotificationRecord): TransactionDraft? {
        val combined = "${record.title} ${record.text}".trim()
        if (combined.isBlank()) return null

        // Strip brand names like "微信支付" / "支付宝" before checking expense vs income verbs
        val verbHaystack = combined
            .replace("微信支付", "")
            .replace("支付宝", "")
            .replace("云闪付", "")

        val isExpense = expenseKeywords.any { verbHaystack.contains(it) }
        val isIncome = incomeKeywords.any { verbHaystack.contains(it) }
        if (!isExpense && !isIncome) return null

        // Ignore OTP / verification code messages
        if (combined.contains("验证码") || combined.contains("动态密码")) return null

        val amount = extractAmount(combined) ?: return null
        if (!amount.isPositive) return null

        val txType = if (isIncome && !isExpense) TransactionType.INCOME else TransactionType.EXPENSE
        val accountHint = extractAccountHint(record.packageName, combined)
        val merchant = extractMerchant(combined, record.title)
        val dedupHash = sha256("priv|${record.packageName}|${record.key}|${record.postTimeMs}|${amount.scaled}")

        return TransactionDraft(
            typeName = txType.name,
            amountScaled = amount.scaled,
            currencyCode = "CNY",
            occurredAtEpochMs = record.postTimeMs,
            merchant = merchant,
            note = "[高权限捕获] ${record.text.take(60)}",
            suggestedAccountHint = accountHint,
            suggestedCategoryHint = merchant.ifBlank { combined },
            sourceName = TransactionSource.SHIZUKU_ROOT.name,
            dedupHash = dedupHash,
            confidence = 0.92f,
        )
    }

    private fun extractAmount(text: String): Money? {
        bankMoneyRegex.find(text)?.groupValues?.get(1)?.let { raw ->
            Money.parse(raw)?.takeIf { it.isPositive }?.let { return it }
        }
        yuanMoneyRegex.find(text)?.groupValues?.get(1)?.let { raw ->
            Money.parse(raw)?.takeIf { it.isPositive }?.let { return it }
        }
        return null
    }

    private fun extractAccountHint(pkg: String, text: String): String {
        val bankShort = knownBanks.firstOrNull { (full, short) ->
            text.contains(full) || text.contains(short)
        }?.second

        if (bankShort != null) {
            val cardType = if (text.contains("信用卡")) "信用卡" else "储蓄卡"
            val tail = cardTailRegex.find(text)?.groupValues?.get(1)
            return if (tail != null) "$bankShort$cardType" else "$bankShort$cardType"
        }

        return when {
            pkg == "com.tencent.mm" || text.contains("微信") -> "微信零钱"
            pkg == "com.eg.android.AlipayGphone" || text.contains("支付宝") || text.contains("花呗") -> "支付宝"
            text.contains("信用卡") -> "信用卡"
            else -> ""
        }
    }

    private fun extractMerchant(text: String, title: String): String {
        merchantBracketRegex.find(text)?.groupValues?.get(1)?.trim()?.let { cand ->
            if (!cand.contains("人民币") && !cand.contains("尾号") && !cand.contains("银行")) {
                return cand
            }
        }
        paidToRegex.find(text)?.groupValues?.get(1)?.trim()?.let { cand ->
            if (cand.length >= 2) return cand
        }
        return title.takeIf {
            it.isNotBlank() && it != "微信支付" && it != "支付宝" && !it.contains("银行")
        }.orEmpty()
    }

    private fun sha256(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
