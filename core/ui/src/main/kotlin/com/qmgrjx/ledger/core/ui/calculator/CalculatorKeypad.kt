package com.qmgrjx.ledger.core.ui.calculator

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qmgrjx.ledger.core.ui.components.neuAmbientGlow
import com.qmgrjx.ledger.core.ui.components.neuRaisedShadow
import com.qmgrjx.ledger.core.ui.theme.LocalNeuPalette

@Composable
fun CalculatorKeypad(
    expression: String,
    onExpressionChange: (String) -> Unit,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    confirmLabel: String = "保存",
) {
    val haptic = LocalHapticFeedback.current
    val neu = LocalNeuPalette.current
    val hasOp = CalculatorEngine.hasPendingOperator(expression)
    val keyHeight = 52.dp
    val spacing = 8.dp
    val cornerRadius = 14.dp

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp)
                .height((keyHeight * 4) + (spacing * 5)),
            verticalArrangement = Arrangement.spacedBy(spacing),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing),
            ) {
                DigitKey("7", Modifier.weight(1f).height(keyHeight), cornerRadius) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onExpressionChange(CalculatorEngine.appendDigit(expression, '7'))
                }
                DigitKey("8", Modifier.weight(1f).height(keyHeight), cornerRadius) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onExpressionChange(CalculatorEngine.appendDigit(expression, '8'))
                }
                DigitKey("9", Modifier.weight(1f).height(keyHeight), cornerRadius) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onExpressionChange(CalculatorEngine.appendDigit(expression, '9'))
                }
                OperatorKey(
                    label = "÷",
                    modifier = Modifier.weight(1f).height(keyHeight),
                    cornerRadius = cornerRadius,
                    onClick = { onExpressionChange(CalculatorEngine.appendOperator(expression, '÷')) },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing),
            ) {
                DigitKey("4", Modifier.weight(1f).height(keyHeight), cornerRadius) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onExpressionChange(CalculatorEngine.appendDigit(expression, '4'))
                }
                DigitKey("5", Modifier.weight(1f).height(keyHeight), cornerRadius) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onExpressionChange(CalculatorEngine.appendDigit(expression, '5'))
                }
                DigitKey("6", Modifier.weight(1f).height(keyHeight), cornerRadius) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onExpressionChange(CalculatorEngine.appendDigit(expression, '6'))
                }
                OperatorKey(
                    label = "×",
                    modifier = Modifier.weight(1f).height(keyHeight),
                    cornerRadius = cornerRadius,
                    onClick = { onExpressionChange(CalculatorEngine.appendOperator(expression, '×')) },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing),
            ) {
                DigitKey("1", Modifier.weight(1f).height(keyHeight), cornerRadius) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onExpressionChange(CalculatorEngine.appendDigit(expression, '1'))
                }
                DigitKey("2", Modifier.weight(1f).height(keyHeight), cornerRadius) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onExpressionChange(CalculatorEngine.appendDigit(expression, '2'))
                }
                DigitKey("3", Modifier.weight(1f).height(keyHeight), cornerRadius) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onExpressionChange(CalculatorEngine.appendDigit(expression, '3'))
                }
                OperatorKey(
                    label = "-",
                    modifier = Modifier.weight(1f).height(keyHeight),
                    cornerRadius = cornerRadius,
                    onClick = { onExpressionChange(CalculatorEngine.appendOperator(expression, '-')) },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing),
            ) {
                DigitKey(".", Modifier.weight(0.85f).height(keyHeight), cornerRadius) {
                    onExpressionChange(CalculatorEngine.appendDecimal(expression))
                }
                DigitKey("0", Modifier.weight(0.85f).height(keyHeight), cornerRadius) {
                    onExpressionChange(CalculatorEngine.appendDigit(expression, '0'))
                }
                TactileKeySurface(
                    modifier = Modifier.weight(0.85f).height(keyHeight),
                    cornerRadius = cornerRadius,
                    surfaceColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    onClick = { onExpressionChange(CalculatorEngine.backspace(expression)) },
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Backspace,
                        contentDescription = "退格",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OperatorKey(
                    label = "+",
                    modifier = Modifier.weight(0.75f).height(keyHeight),
                    cornerRadius = cornerRadius,
                    onClick = { onExpressionChange(CalculatorEngine.appendOperator(expression, '+')) },
                )
                ConfirmKey(
                    label = if (hasOp) "=" else confirmLabel,
                    modifier = Modifier.weight(1.2f).height(keyHeight),
                    cornerRadius = cornerRadius,
                    accentStart = neu.heroStart,
                    accentEnd = neu.heroEnd,
                    shadowColor = neu.heroShadow,
                    contentColor = neu.onHero,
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
                )
            }
        }
    }
}

@Composable
private fun DigitKey(
    label: String,
    modifier: Modifier,
    cornerRadius: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
) {
    val neu = LocalNeuPalette.current
    TactileKeySurface(
        modifier = modifier,
        cornerRadius = cornerRadius,
        surfaceColor = neu.cardSurface,
        onClick = onClick,
    ) {
        Text(
            text = label,
            fontSize = 20.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun OperatorKey(
    label: String,
    modifier: Modifier,
    cornerRadius: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
) {
    TactileKeySurface(
        modifier = modifier,
        cornerRadius = cornerRadius,
        surfaceColor = MaterialTheme.colorScheme.secondaryContainer,
        onClick = onClick,
    ) {
        Text(
            text = label,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
        )
    }
}

@Composable
private fun TactileKeySurface(
    modifier: Modifier,
    cornerRadius: androidx.compose.ui.unit.Dp,
    surfaceColor: Color,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val neu = LocalNeuPalette.current
    val shape = RoundedCornerShape(cornerRadius)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.95f else 1f,
        animationSpec = tween(80),
        label = "calc_key_scale",
    )

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .neuRaisedShadow(
                cornerRadius = cornerRadius,
                surfaceColor = surfaceColor,
                lightShadowColor = neu.lightShadow,
                darkShadowColor = neu.darkShadow,
                elevation = if (pressed) 1.dp else 2.5.dp,
                blurRadius = if (pressed) 3.dp else 6.dp,
            )
            .clip(shape)
            .background(surfaceColor)
            .border(
                width = 0.8.dp,
                brush = Brush.linearGradient(
                    colors = listOf(neu.bevelTopLeft, neu.bevelBottomRight),
                ),
                shape = shape,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun ConfirmKey(
    label: String,
    modifier: Modifier,
    cornerRadius: androidx.compose.ui.unit.Dp,
    accentStart: Color,
    accentEnd: Color,
    shadowColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(cornerRadius)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.95f else 1f,
        animationSpec = tween(80),
        label = "calc_confirm_scale",
    )

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .neuAmbientGlow(
                cornerRadius = cornerRadius,
                fillColor = accentStart,
                shadowColor = shadowColor.copy(alpha = if (pressed) 0.16f else 0.34f),
                offsetY = if (pressed) 1.dp else 3.dp,
                blurRadius = if (pressed) 4.dp else 10.dp,
            )
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(lerp(accentStart, Color.White, 0.08f), accentEnd),
                ),
            )
            .border(
                width = 0.8.dp,
                brush = Brush.linearGradient(
                    colors = listOf(Color.White.copy(alpha = 0.35f), Color.Black.copy(alpha = 0.16f)),
                ),
                shape = shape,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true, color = contentColor),
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            color = contentColor,
        )
    }
}
