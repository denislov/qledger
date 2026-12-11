package com.qmgrjx.ledger.feature.assets

import com.qmgrjx.ledger.core.domain.AccountTransactionWindow
import com.qmgrjx.ledger.core.model.Money
import java.io.Writer
import java.time.Instant
import java.time.ZoneId

internal fun writeAccountCsv(
    output: Writer, window: AccountTransactionWindow, zone: ZoneId, filter: FlowFilter,
): Int {
    val account = checkNotNull(window.account) { "账户已不存在" }
    output.write("\uFEFF")
    output.csvRow(listOf("时间", "流水编号", "账户", "账本", "类型", "流向", "账户币种", "账户变动", "记账后余额", "原币种",
        "原币金额", "对方账户", "分类", "商家", "备注", "标签"))
    var count = 0
    for (detail in window.records) {
        val tx = detail.transaction
        val record = accountRecord(detail, account.id, zone, window.balancesAfter[tx.id])
        if (!filter.accepts(record.direction)) continue
        val counterparty = if (tx.accountId == account.id) detail.targetAccount else detail.account
        output.csvRow(listOf(
            Instant.ofEpochMilli(tx.occurredAtEpochMs).atZone(zone).toOffsetDateTime().toString(), tx.id.toString(),
            csvText(account.name), csvText(detail.ledger?.name.orEmpty()), tx.type.displayNameZh,
            when (record.direction) {
                RecordDirection.IN -> "流入"
                RecordDirection.OUT -> "流出"
                RecordDirection.NEUTRAL -> "无变动"
            },
            csvText(account.currencyCode), record.delta.formatPlain(Money.SCALE), record.balanceAfter?.formatPlain(Money.SCALE).orEmpty(),
            csvText(tx.originalCurrency), tx.originalAmount.formatPlain(Money.SCALE), csvText(counterparty?.name.orEmpty()),
            csvText(listOfNotNull(detail.parentCategory?.name, detail.category?.name).joinToString(" / ")),
            csvText(tx.merchant), csvText(tx.note), csvText(detail.tags.joinToString(" ") { it.name }),
        ))
        count++
    }
    return count
}

private fun Writer.csvRow(values: List<String>) {
    write(values.joinToString(",") { value -> "\"${value.replace("\"", "\"\"")}\"" })
    write("\r\n")
}

private fun csvText(value: String): String = when (value.trimStart().firstOrNull()) {
    '=', '+', '-', '@' -> "'$value"
    else -> value
}
