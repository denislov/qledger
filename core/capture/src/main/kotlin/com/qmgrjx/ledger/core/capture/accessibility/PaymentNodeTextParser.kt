package com.qmgrjx.ledger.core.capture.accessibility

import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.TransactionDraft
import com.qmgrjx.ledger.core.model.TransactionSource
import com.qmgrjx.ledger.core.model.TransactionType

/**
 * Pure text parser for WeChat Pay, Alipay, and UnionPay payment completion screens.
 * Kept Android-free for fast JVM unit testing.
 */
object PaymentNodeTextParser {

    val supportedPackages = setOf(
        "com.tencent.mm",
        "com.eg.android.AlipayGphone",
        "com.unionpay",
    )

    private val triggerPhrases = listOf(
        "支付成功", "付款成功", "交易成功", "已支付", "已付款", "收款成功",
    )

    private val amountRegex = Regex("""[¥￥]\s*(\d+(?:,\d{3})*(?:\.\d{1,2})?)""")
    private val plainDecimalRegex = Regex("""^(\d+(?:,\d{3})*\.\d{2})$""")

    private val ignoreMerchantWords = setOf(
        "支付成功", "付款成功", "交易成功", "完成", "确定", "返回商家", "查看账单",
        "付款方式", "支付方式", "优惠", "已优惠", "订单信息", "收款方", "微信支付", "支付宝",
    )

    fun parse(
        packageName: String,
        nodeTexts: List<String>,
        nowMs: Long = System.currentTimeMillis(),
    ): TransactionDraft? {
        if (packageName !in supportedPackages) return null
        val cleaned = nodeTexts.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleaned.none { line -> triggerPhrases.any { line.contains(it) } }) return null

        val isIncome = cleaned.any { it.contains("收款成功") || it.contains("已存入零钱") }
        val amount = extractAmount(cleaned) ?: return null
        if (!amount.isPositive) return null

        val merchant = extractMerchant(cleaned)
        val accountHint = extractAccountHint(packageName, cleaned)

        return TransactionDraft(
            typeName = if (isIncome) TransactionType.INCOME.name else TransactionType.EXPENSE.name,
            amountScaled = amount.scaled,
            currencyCode = "CNY",
            occurredAtEpochMs = nowMs,
            merchant = merchant,
            note = "无障碍自动识别",
            suggestedAccountHint = accountHint,
            suggestedCategoryHint = merchant,
            sourceName = TransactionSource.ACCESSIBILITY.name,
            confidence = 0.88f,
        )
    }

    private fun extractAmount(lines: List<String>): Money? {
        for (line in lines) {
            val match = amountRegex.find(line)
            if (match != null) {
                val parsed = Money.parse(match.groupValues[1])
                if (parsed != null && parsed.isPositive) return parsed
            }
        }
        for (line in lines) {
            val match = plainDecimalRegex.find(line)
            if (match != null) {
                val parsed = Money.parse(match.groupValues[1])
                if (parsed != null && parsed.isPositive) return parsed
            }
        }
        return null
    }

    private fun extractMerchant(lines: List<String>): String {
        val labelIdx = lines.indexOfFirst { it == "收款方" || it == "商户全称" || it == "付款给" }
        if (labelIdx >= 0 && labelIdx + 1 < lines.size) {
            val next = lines[labelIdx + 1]
            if (next.length in 2..32 && !amountRegex.containsMatchIn(next)) return next
        }
        val triggerIdx = lines.indexOfFirst { line -> triggerPhrases.any { line.contains(it) } }
        if (triggerIdx >= 0) {
            for (i in (triggerIdx + 1) until minOf(lines.size, triggerIdx + 5)) {
                val cand = lines[i]
                if (cand.length in 2..28 &&
                    cand !in ignoreMerchantWords &&
                    !amountRegex.containsMatchIn(cand) &&
                    !plainDecimalRegex.matches(cand) &&
                    !cand.contains("元") &&
                    !cand.contains("银行") &&
                    !cand.contains("零钱") &&
                    !cand.contains("花呗")
                ) {
                    return cand
                }
            }
        }
        return ""
    }

    private fun extractAccountHint(packageName: String, lines: List<String>): String {
        val joined = lines.joinToString(" ")
        return when {
            joined.contains("招行信用卡") || joined.contains("招商银行信用卡") -> "招行信用卡"
            joined.contains("信用卡") -> "信用卡"
            joined.contains("招商银行") -> "招商储蓄卡"
            joined.contains("零钱") -> "微信零钱"
            joined.contains("余额宝") || joined.contains("花呗") || joined.contains("账户余额") -> "支付宝"
            packageName == "com.tencent.mm" -> "微信零钱"
            packageName == "com.eg.android.AlipayGphone" -> "支付宝"
            else -> ""
        }
    }
}
