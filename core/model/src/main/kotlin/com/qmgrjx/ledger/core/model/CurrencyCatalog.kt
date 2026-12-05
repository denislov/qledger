package com.qmgrjx.ledger.core.model

import java.math.BigDecimal

data class CurrencyInfo(
    val code: String,
    val symbol: String,
    val nameZh: String,
    val displayDecimals: Int = 2,
    val defaultRateToCny: String = "1.0000",
)

object CurrencyCatalog {
    val supported: List<CurrencyInfo> = listOf(
        CurrencyInfo("CNY", "¥", "人民币", 2, "1.0000"),
        CurrencyInfo("USD", "$", "美元", 2, "7.2400"),
        CurrencyInfo("HKD", "HK$", "港币", 2, "0.9300"),
        CurrencyInfo("EUR", "€", "欧元", 2, "7.8500"),
        CurrencyInfo("JPY", "¥", "日元", 0, "0.0480"),
        CurrencyInfo("GBP", "£", "英镑", 2, "9.1800"),
        CurrencyInfo("SGD", "S$", "新加坡元", 2, "5.3800"),
        CurrencyInfo("AUD", "A$", "澳元", 2, "4.7200"),
        CurrencyInfo("CAD", "C$", "加元", 2, "5.1200"),
        CurrencyInfo("TWD", "NT$", "新台币", 0, "0.2220"),
        CurrencyInfo("KRW", "₩", "韩元", 0, "0.0052"),
        CurrencyInfo("USDT", "₮", "泰达币", 2, "7.2400"),
    )

    private val byCode = supported.associateBy { it.code }

    fun find(code: String): CurrencyInfo =
        byCode[code.uppercase()] ?: CurrencyInfo(code.uppercase(), "$code ", code.uppercase(), 2, "1.0000")

    fun symbolOf(code: String): String = find(code).symbol

    fun defaultRate(from: String, to: String): BigDecimal {
        if (from.equals(to, ignoreCase = true)) return BigDecimal.ONE
        val fromToCny = BigDecimal(find(from).defaultRateToCny)
        val toToCny = BigDecimal(find(to).defaultRateToCny)
        return fromToCny.divide(toToCny, 6, java.math.RoundingMode.HALF_UP)
    }
}
