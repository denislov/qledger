package com.qmgrjx.ledger.core.ui.calculator

import com.qmgrjx.ledger.core.model.Money
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CalculatorEngineTest {

    @Test
    fun evaluatesPrecedenceCorrectly() {
        assertEquals(Money.parse("24.50")!!, CalculatorEngine.evaluate("18.5+2×3"))
        assertEquals(Money.parse("15.00")!!, CalculatorEngine.evaluate("100÷4-10"))
    }

    @Test
    fun handlesTrailingOperatorsAndDivisionByZero() {
        assertEquals(Money.parse("42.00")!!, CalculatorEngine.evaluate("42+"))
        assertNull(CalculatorEngine.evaluate("10÷0"))
    }

    @Test
    fun appendsDecimalsSafely() {
        assertEquals("12.34", CalculatorEngine.appendDecimal("12.34"))
        assertEquals("10+0.", CalculatorEngine.appendDecimal("10+"))
    }
}
