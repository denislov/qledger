package com.qmgrjx.ledger.core.domain

import com.qmgrjx.ledger.core.model.Money
import java.time.LocalDate

data class WalletIncome(val reference: String, val day: LocalDate, val amount: Money) {
    init {
        require(reference.matches(Regex("[A-Za-z0-9_.-]{1,80}")) && day.year in 1900..9999 && amount.isPositive) {
            "请检查流水号、日期和正数收益金额"
        }
    }

    companion object {
        /** Strict UTF-8, three unquoted columns. Never guess a bank export's column meanings. */
        fun parse(text: String): List<WalletIncome> {
            val lines = text.removePrefix("\uFEFF").trim().lines()
            require(lines.size in 2..501 && lines.first() == "流水号,日期,收益") {
                "首行须为 流水号,日期,收益，每次导入 1 至 500 行"
            }
            val seen = mutableSetOf<String>()
            return lines.drop(1).mapIndexed { index, line ->
                val columns = line.split(',').map { it.trim() }
                val error = "收益文件第 ${index + 2} 行格式有误或流水号重复"
                require(columns.size == 3 && seen.add(columns[0]) &&
                    columns[2].matches(Regex("""[0-9]{1,15}(\.[0-9]{1,4})?"""))) { error }
                val date = runCatching { LocalDate.parse(columns[1]) }.getOrNull()
                WalletIncome(columns[0], requireNotNull(date) { error }, requireNotNull(Money.parse(columns[2])) { error })
            }
        }
    }
}
