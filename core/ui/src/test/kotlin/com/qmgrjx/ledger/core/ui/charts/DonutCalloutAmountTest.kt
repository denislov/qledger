package com.qmgrjx.ledger.core.ui.charts

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The donut callout may shorten an amount, but it may never change what the amount claims.
 * These pin the two rungs of that ladder, because the failure mode is silent: a wrong number
 * looks exactly like a right one.
 */
class DonutCalloutAmountTest {

    @Test
    fun `zero cents are dropped`() {
        assertEquals("15,000", "15,000.00".dropTrailingZeroCents())
        assertEquals("1,149", "1,149.00".dropTrailingZeroCents())
    }

    @Test
    fun `real cents are kept`() {
        assertEquals("12,345.60", "12,345.60".dropTrailingZeroCents())
        assertEquals("0.05", "0.05".dropTrailingZeroCents())
    }

    @Test
    fun `non amounts are untouched by the cents rule`() {
        assertEquals("45.2%", "45.2%".dropTrailingZeroCents())
        assertEquals("****", "****".dropTrailingZeroCents())
        assertEquals("12,345", "12,345".dropTrailingZeroCents())
    }

    @Test
    fun `large amounts abbreviate without changing scale`() {
        assertEquals("1.5万", "15,000.00".toCompactAmount())
        assertEquals("1.5万", "15,000".toCompactAmount())
        assertEquals("123.5万", "1,234,567".toCompactAmount())
        assertEquals("1.5亿", "150,000,000".toCompactAmount())
    }

    @Test
    fun `amounts that were already shortened keep their value`() {
        // The bounded bug this test exists for: compacting the raw string would have read
        // "15,000.00" as 1.5 million and printed 150.0万 — a hundred-fold overstatement.
        assertEquals("1.5万", "15,000.00".dropTrailingZeroCents().toCompactAmount())
        assertEquals("500", "500".toCompactAmount())
    }

    @Test
    fun `non amounts are never abbreviated`() {
        assertEquals("45.2%", "45.2%".toCompactAmount())
        assertEquals("****", "****".toCompactAmount())
        assertEquals("12 笔", "12 笔".toCompactAmount())
        assertEquals("", "".toCompactAmount())
    }
}
