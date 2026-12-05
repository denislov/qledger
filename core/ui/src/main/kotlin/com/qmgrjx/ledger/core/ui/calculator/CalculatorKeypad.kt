package com.qmgrjx.ledger.core.ui.calculator

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun CalculatorKeypad(
    expression: String,
    onExpressionChange: (String) -> Unit,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    confirmLabel: String = "保存",
) {
    val haptic = LocalHapticFeedback.current
    val hasOp = CalculatorEngine.hasPendingOperator(expression)
    val keyHeight = 52.dp
    val spacing = 8.dp
    val shape = RoundedCornerShape(14.dp)

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height((keyHeight * 4) + (spacing * 5)),
            verticalArrangement = Arrangement.spacedBy(spacing),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing),
            ) {
                DigitKey("7", Modifier.weight(1f).height(keyHeight), shape) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onExpressionChange(CalculatorEngine.appendDigit(expression, '7'))
                }
                DigitKey("8", Modifier.weight(1f).height(keyHeight), shape) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onExpressionChange(CalculatorEngine.appendDigit(expression, '8'))
                }
                DigitKey("9", Modifier.weight(1f).height(keyHeight), shape) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onExpressionChange(CalculatorEngine.appendDigit(expression, '9'))
                }
                OperatorKey(
                    label = "÷",
                    modifier = Modifier.weight(1f).height(keyHeight),
                    shape = shape,
                    onClick = { onExpressionChange(CalculatorEngine.appendOperator(expression, '÷')) },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing),
            ) {
                DigitKey("4", Modifier.weight(1f).height(keyHeight), shape) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onExpressionChange(CalculatorEngine.appendDigit(expression, '4'))
                }
                DigitKey("5", Modifier.weight(1f).height(keyHeight), shape) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onExpressionChange(CalculatorEngine.appendDigit(expression, '5'))
                }
                DigitKey("6", Modifier.weight(1f).height(keyHeight), shape) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onExpressionChange(CalculatorEngine.appendDigit(expression, '6'))
                }
                OperatorKey(
                    label = "×",
                    modifier = Modifier.weight(1f).height(keyHeight),
                    shape = shape,
                    onClick = { onExpressionChange(CalculatorEngine.appendOperator(expression, '×')) },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing),
            ) {
                DigitKey("1", Modifier.weight(1f).height(keyHeight), shape) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onExpressionChange(CalculatorEngine.appendDigit(expression, '1'))
                }
                DigitKey("2", Modifier.weight(1f).height(keyHeight), shape) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onExpressionChange(CalculatorEngine.appendDigit(expression, '2'))
                }
                DigitKey("3", Modifier.weight(1f).height(keyHeight), shape) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onExpressionChange(CalculatorEngine.appendDigit(expression, '3'))
                }
                OperatorKey(
                    label = "-",
                    modifier = Modifier.weight(1f).height(keyHeight),
                    shape = shape,
                    onClick = { onExpressionChange(CalculatorEngine.appendOperator(expression, '-')) },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing),
            ) {
                DigitKey(".", Modifier.weight(0.85f).height(keyHeight), shape) {
                    onExpressionChange(CalculatorEngine.appendDecimal(expression))
                }
                DigitKey("0", Modifier.weight(0.85f).height(keyHeight), shape) {
                    onExpressionChange(CalculatorEngine.appendDigit(expression, '0'))
                }
                FilledTonalButton(
                    onClick = { onExpressionChange(CalculatorEngine.backspace(expression)) },
                    modifier = Modifier.weight(0.85f).height(keyHeight),
                    shape = shape,
                    contentPadding = PaddingValues(0.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Backspace,
                        contentDescription = "退格",
                    )
                }
                OperatorKey(
                    label = "+",
                    modifier = Modifier.weight(0.75f).height(keyHeight),
                    shape = shape,
                    onClick = { onExpressionChange(CalculatorEngine.appendOperator(expression, '+')) },
                )
                Button(
                    onClick = {
                        if (hasOp) {
                            val evaluated = CalculatorEngine.evaluate(expression)
                            if (evaluated != null && evaluated.isPositive) {
                                onExpressionChange(CalculatorEngine.formatEvaluated(evaluated))
                            }
                        } else {
                            onConfirm()
                        }
                    },
                    modifier = Modifier.weight(1.2f).height(keyHeight),
                    shape = shape,
                    contentPadding = PaddingValues(0.dp),
                ) {
                    Text(
                        text = if (hasOp) "=" else confirmLabel,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
private fun DigitKey(
    label: String,
    modifier: Modifier,
    shape: RoundedCornerShape,
    onClick: () -> Unit,
) {
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier,
        shape = shape,
        contentPadding = PaddingValues(0.dp),
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Text(
            text = label,
            fontSize = 20.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun OperatorKey(
    label: String,
    modifier: Modifier,
    shape: RoundedCornerShape,
    onClick: () -> Unit,
) {
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier,
        shape = shape,
        contentPadding = PaddingValues(0.dp),
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
    ) {
        Text(
            text = label,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
