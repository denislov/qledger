package com.qmgrjx.ledger.core.domain

import com.qmgrjx.ledger.core.model.Money
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class WalletIncomeTest {
    private val header = "\uFEFF流水号,日期,收益\r\n"

    @Test
    fun acceptsBomAndFourDecimalAmounts() {
        assertEquals(Money(12345), WalletIncome.parse(header + "a-1,2026-02-28,1.2345\r\n").single().amount)
    }

    @Test
    fun rejectsAmbiguousImports() {
        val row = "a1,2026-02-28,1"
        for (input in listOf(row, header, header + row + "\n" + row, header + row + ".00001",
            header + "a,2026-02-29,1", header + "a,2026-02-28,-1", header + "a,2026-02-28,1,200")) {
            assertThrows(IllegalArgumentException::class.java) { WalletIncome.parse(input) }
        }
    }
}
