package com.qmgrjx.ledger.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

class MoneyTest {

    @Test
    fun parseAndArithmeticExact() {
        val a = Money.parse("12.34")!!
        val b = Money.parse("0.66")!!
        assertEquals(Money.fromMajor(13), a + b)
        assertEquals(123_400L, a.scaled)
        assertNull(Money.parse("not-a-number"))
    }

    @Test
    fun fxConversionUsesHalfUp() {
        val usd = Money.parse("100.00")!!
        val cny = usd.convert(BigDecimal("7.2456"))
        assertEquals(Money.parse("724.56")!!, cny)
    }

    @Test
    fun formatRespectsCurrencyAndPrivacyMask() {
        val amount = Money.parse("12345.67")!!
        assertEquals("¥12,345.67", amount.format("CNY"))
        assertEquals("+¥12,345.67", amount.format("CNY", showSign = true))
        assertEquals("¥****", amount.format("CNY", hideAmount = true))

        val jpy = Money.parse("1580")!!
        assertEquals("¥1,580", jpy.format("JPY"))
    }
}
