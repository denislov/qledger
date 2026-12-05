package com.qmgrjx.ledger.core.ui.calculator

import com.qmgrjx.ledger.core.model.Money
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Pure arithmetic expression engine for the bookkeeping calculator keypad.
 * Supports +, -, ×, ÷ with standard precedence and exact BigDecimal arithmetic.
 */
object CalculatorEngine {

    private val operators = setOf('+', '-', '×', '÷')

    fun hasPendingOperator(expression: String): Boolean {
        if (expression.isEmpty()) return false
        return expression.drop(1).any { it in operators }
    }

    fun appendDigit(expression: String, digit: Char): String {
        if (expression == "0") return digit.toString()
        val lastNumber = expression.split('+', '-', '×', '÷').lastOrNull().orEmpty()
        val dotIndex = lastNumber.indexOf('.')
        if (dotIndex >= 0 && lastNumber.length - dotIndex - 1 >= 4) {
            return expression
        }
        return expression + digit
    }

    fun appendDecimal(expression: String): String {
        if (expression.isEmpty() || expression.last() in operators) return "${expression}0."
        val lastNumber = expression.split('+', '-', '×', '÷').lastOrNull().orEmpty()
        if (lastNumber.contains('.')) return expression
        return "$expression."
    }

    fun appendOperator(expression: String, op: Char): String {
        if (expression.isEmpty()) return ""
        if (expression.last() in operators) {
            return expression.dropLast(1) + op
        }
        if (expression.last() == '.') {
            return expression.dropLast(1) + op
        }
        return expression + op
    }

    fun backspace(expression: String): String =
        if (expression.isNotEmpty()) expression.dropLast(1) else ""

    /**
     * Evaluates arithmetic expression into [Money]. Returns null if invalid or division by zero.
     */
    fun evaluate(expression: String): Money? {
        val cleaned = expression.trim().trimEnd('+', '-', '×', '÷', '.')
        if (cleaned.isEmpty()) return null

        val tokens = tokenize(cleaned) ?: return null
        if (tokens.isEmpty()) return null

        // First pass: resolve × and ÷
        val reducedNumbers = mutableListOf<BigDecimal>()
        val reducedOps = mutableListOf<Char>()

        var i = 0
        val first = tokens[i++].toBigDecimalOrNull() ?: return null
        reducedNumbers.add(first)

        while (i < tokens.size) {
            val op = tokens[i++].singleOrNull() ?: return null
            if (i >= tokens.size) break
            val next = tokens[i++].toBigDecimalOrNull() ?: return null

            when (op) {
                '×' -> {
                    val prev = reducedNumbers.removeAt(reducedNumbers.lastIndex)
                    reducedNumbers.add(prev.multiply(next))
                }
                '÷' -> {
                    if (next.compareTo(BigDecimal.ZERO) == 0) return null
                    val prev = reducedNumbers.removeAt(reducedNumbers.lastIndex)
                    reducedNumbers.add(prev.divide(next, 6, RoundingMode.HALF_UP))
                }
                '+', '-' -> {
                    reducedOps.add(op)
                    reducedNumbers.add(next)
                }
                else -> return null
            }
        }

        // Second pass: resolve + and -
        var acc = reducedNumbers[0]
        for (idx in reducedOps.indices) {
            acc = when (reducedOps[idx]) {
                '+' -> acc.add(reducedNumbers[idx + 1])
                '-' -> acc.subtract(reducedNumbers[idx + 1])
                else -> acc
            }
        }

        return runCatching { Money.fromBigDecimal(acc) }.getOrNull()
    }

    fun formatEvaluated(money: Money): String {
        val bd = money.toBigDecimal().stripTrailingZeros()
        return bd.toPlainString()
    }

    private fun tokenize(expression: String): List<String>? {
        val result = mutableListOf<String>()
        val current = StringBuilder()

        for ((index, ch) in expression.withIndex()) {
            val isUnaryMinus = ch == '-' && (index == 0 || expression[index - 1] in operators)
            if (ch.isDigit() || ch == '.' || isUnaryMinus) {
                current.append(ch)
            } else if (ch in operators) {
                if (current.isEmpty()) return null
                result.add(current.toString())
                current.clear()
                result.add(ch.toString())
            } else {
                return null
            }
        }
        if (current.isNotEmpty()) {
            result.add(current.toString())
        }
        return result
    }
}
