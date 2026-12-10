package com.qmgrjx.ledger.core.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.qmgrjx.ledger.core.ui.theme.LocalNeuPalette

/**
 * Hardware-accelerated dual soft shadow (top-left light + bottom-right dark) for Light Neumorphism.
 * MinSdk is 31, so Android's Skia setShadowLayer runs natively on the GPU.
 */
fun Modifier.neuRaisedShadow(
    cornerRadius: Dp,
    surfaceColor: Color,
    lightShadowColor: Color,
    darkShadowColor: Color,
    elevation: Dp = 4.dp,
    blurRadius: Dp = 10.dp,
): Modifier = drawBehind {
    val cornerPx = cornerRadius.toPx()
    val offsetPx = elevation.toPx()
    val blurPx = blurRadius.toPx()
    val fillArgb = surfaceColor.toArgb()

    drawIntoCanvas { canvas ->
        val native = canvas.nativeCanvas
        if (darkShadowColor.alpha > 0.005f) {
            val darkPaint = android.graphics.Paint().apply {
                isAntiAlias = true
                color = fillArgb
                setShadowLayer(blurPx, offsetPx, offsetPx, darkShadowColor.toArgb())
            }
            native.drawRoundRect(0f, 0f, size.width, size.height, cornerPx, cornerPx, darkPaint)
        }
        if (lightShadowColor.alpha > 0.005f) {
            val lightPaint = android.graphics.Paint().apply {
                isAntiAlias = true
                color = fillArgb
                setShadowLayer(blurPx, -offsetPx, -offsetPx, lightShadowColor.toArgb())
            }
            native.drawRoundRect(0f, 0f, size.width, size.height, cornerPx, cornerPx, lightPaint)
        }
    }
}

/**
 * Ambient colored drop shadow beneath vibrant Hero cards and primary tactile buttons.
 */
fun Modifier.neuAmbientGlow(
    cornerRadius: Dp,
    fillColor: Color,
    shadowColor: Color,
    offsetY: Dp = 6.dp,
    blurRadius: Dp = 16.dp,
): Modifier = drawBehind {
    if (shadowColor.alpha <= 0.005f) return@drawBehind
    val cornerPx = cornerRadius.toPx()
    val dy = offsetY.toPx()
    val blurPx = blurRadius.toPx()
    drawIntoCanvas { canvas ->
        val paint = android.graphics.Paint().apply {
            isAntiAlias = true
            color = fillColor.toArgb()
            setShadowLayer(blurPx, 0f, dy, shadowColor.toArgb())
        }
        canvas.nativeCanvas.drawRoundRect(0f, 0f, size.width, size.height, cornerPx, cornerPx, paint)
    }
}

/**
 * Tactile raised Soft-UI card: dual outer shadows + crisp 1dp diagonal porcelain bevel.
 */
@Composable
fun NeuCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 18.dp,
    elevation: Dp = 4.dp,
    blurRadius: Dp = 10.dp,
    surfaceColor: Color = LocalNeuPalette.current.cardSurface,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val neu = LocalNeuPalette.current
    val shape = RoundedCornerShape(cornerRadius)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (onClick != null && pressed) 0.985f else 1f,
        animationSpec = tween(110),
        label = "neu_card_scale",
    )

    val clickableModifier = if (onClick != null) {
        Modifier.clickable(
            interactionSource = interactionSource,
            indication = ripple(bounded = true),
            onClick = onClick,
        )
    } else {
        Modifier
    }

    Column(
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
                elevation = if (pressed && onClick != null) elevation * 0.5f else elevation,
                blurRadius = if (pressed && onClick != null) blurRadius * 0.6f else blurRadius,
            )
            .clip(shape)
            .background(surfaceColor)
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    colors = listOf(neu.bevelTopLeft, neu.bevelBottomRight),
                ),
                shape = shape,
            )
            .then(clickableModifier),
        content = content,
    )
}

/**
 * Vibrant Soft-3D Hero Card for primary financial summaries (月度收支 / 净资产 / 账户余额 / 持仓总览).
 *
 * Uses a luminous jewel-toned base derived from the active theme primary (or primaryContainer in
 * dark mode) with an ambient colored drop shadow, subtle specular glow, and crisp top-left rim so
 * the screen has an unmistakable focal anchor while preserving >= 5:1 text contrast.
 */
@Composable
fun NeuHeroCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 22.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val neu = LocalNeuPalette.current
    val shape = RoundedCornerShape(cornerRadius)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .neuAmbientGlow(
                cornerRadius = cornerRadius,
                fillColor = neu.heroStart,
                shadowColor = neu.heroShadow,
                offsetY = 7.dp,
                blurRadius = 18.dp,
            )
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(neu.heroStart, neu.heroEnd),
                ),
            )
            .drawWithContent {
                // Soft top-right specular halo for lively depth without muddying text on the left.
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(neu.heroGlow, Color.Transparent),
                        center = Offset(size.width * 0.92f, size.height * 0.08f),
                        radius = size.maxDimension * 0.65f,
                    ),
                    radius = size.maxDimension * 0.65f,
                    center = Offset(size.width * 0.92f, size.height * 0.08f),
                )
                drawContent()
            }
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = if (neu.isDark) 0.22f else 0.34f),
                        Color.Black.copy(alpha = if (neu.isDark) 0.28f else 0.14f),
                    ),
                ),
                shape = shape,
            ),
    ) {
        CompositionLocalProvider(LocalContentColor provides neu.onHero) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 18.dp),
                content = content,
            )
        }
    }
}

/**
 * Recessed translucent metric capsule designed to sit inside [NeuHeroCard].
 * Pair high-contrast onHero figures with a luminous semantic accent dot (income / expense).
 */
@Composable
fun NeuHeroMetricPill(
    label: String,
    value: String,
    accentDot: Color? = null,
    modifier: Modifier = Modifier,
) {
    val neu = LocalNeuPalette.current
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(neu.heroPillBg)
            .border(
                width = 0.75.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.Black.copy(alpha = 0.14f),
                        Color.White.copy(alpha = 0.14f),
                    ),
                ),
                shape = shape,
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (accentDot != null) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(accentDot),
                )
                Spacer(Modifier.width(7.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = neu.onHeroMuted,
                maxLines = 1,
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = neu.onHero,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Recessed Soft-UI well: carved gently into the canvas with inner top-left shadow and
 * bottom-right highlight rim. Ideal for segmented control tracks, search wells, and grooves.
 */
@Composable
fun NeuInsetBox(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 14.dp,
    surfaceColor: Color = LocalNeuPalette.current.insetSurface,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit,
) {
    val neu = LocalNeuPalette.current
    val shape = RoundedCornerShape(cornerRadius)

    Box(
        modifier = modifier
            .clip(shape)
            .background(surfaceColor)
            .drawWithContent {
                drawContent()
                val shadowDepth = 4.dp.toPx()
                // Inner top edge shadow
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(neu.insetShadowTopLeft, Color.Transparent),
                        startY = 0f,
                        endY = shadowDepth,
                    ),
                    size = Size(size.width, shadowDepth),
                )
                // Inner left edge shadow
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(neu.insetShadowTopLeft, Color.Transparent),
                        startX = 0f,
                        endX = shadowDepth,
                    ),
                    size = Size(shadowDepth, size.height),
                )
            }
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    colors = listOf(neu.insetShadowTopLeft, neu.insetHighlightBottomRight),
                ),
                shape = shape,
            ),
        contentAlignment = contentAlignment,
        content = content,
    )
}

/**
 * Soft-3D icon badge: gentle raised cushion tinted with the semantic accent + specular rim.
 */
@Composable
fun NeuIconBadge(
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    cornerRadius: Dp = 13.dp,
    iconSize: Dp = 20.dp,
    contentDescription: String? = null,
) {
    val neu = LocalNeuPalette.current
    val shape = RoundedCornerShape(cornerRadius)
    val badgeBg = if (neu.isDark) {
        lerp(neu.cardSurface, tint, 0.22f)
    } else {
        lerp(Color.White, tint, 0.14f)
    }
    Box(
        modifier = modifier
            .size(size)
            .neuRaisedShadow(
                cornerRadius = cornerRadius,
                surfaceColor = badgeBg,
                lightShadowColor = neu.lightShadow,
                darkShadowColor = tint.copy(alpha = if (neu.isDark) 0.26f else 0.18f),
                elevation = 2.dp,
                blurRadius = 6.dp,
            )
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        lerp(badgeBg, Color.White, if (neu.isDark) 0.08f else 0.35f),
                        badgeBg,
                    ),
                ),
            )
            .border(
                width = 0.8.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = if (neu.isDark) 0.16f else 0.85f),
                        tint.copy(alpha = 0.18f),
                    ),
                ),
                shape = shape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(iconSize),
        )
    }
}

/**
 * Tactile Soft-UI segmented control: a recessed well ([NeuInsetBox]) with a raised, glowing
 * active pill so switching ranges or tabs feels crisp and physical.
 */
@Composable
fun <T> NeuSegmentedControl(
    items: List<T>,
    selectedItem: T,
    onSelect: (T) -> Unit,
    labelFor: (T) -> String,
    modifier: Modifier = Modifier,
) {
    val neu = LocalNeuPalette.current
    val activeBg = if (neu.isDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color.White

    NeuInsetBox(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 14.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEach { item ->
                val selected = item == selectedItem
                val pillShape = RoundedCornerShape(10.dp)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .then(
                            if (selected) {
                                Modifier
                                    .neuRaisedShadow(
                                        cornerRadius = 10.dp,
                                        surfaceColor = activeBg,
                                        lightShadowColor = neu.lightShadow,
                                        darkShadowColor = neu.darkShadow,
                                        elevation = 2.dp,
                                        blurRadius = 6.dp,
                                    )
                                    .clip(pillShape)
                                    .background(activeBg)
                                    .border(
                                        width = 0.8.dp,
                                        brush = Brush.linearGradient(
                                            colors = listOf(neu.bevelTopLeft, neu.bevelBottomRight),
                                        ),
                                        shape = pillShape,
                                    )
                            } else {
                                Modifier.clip(pillShape)
                            },
                        )
                        .clickable { onSelect(item) }
                        .padding(horizontal = 4.dp, vertical = 9.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = labelFor(item),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

/**
 * Tactile recessed progress bar groove with a luminous rounded indicator pill.
 */
@Composable
fun NeuProgressBar(
    progress: Float,
    indicatorColor: Color,
    modifier: Modifier = Modifier,
    height: Dp = 8.dp,
) {
    val clamped = progress.coerceIn(0f, 1f)
    val radius = height / 2
    NeuInsetBox(
        modifier = modifier
            .fillMaxWidth()
            .height(height),
        cornerRadius = radius,
    ) {
        if (clamped > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(clamped)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(radius))
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                lerp(indicatorColor, Color.White, 0.16f),
                                indicatorColor,
                            ),
                        ),
                    ),
            )
        }
    }
}

/**
 * Vibrant Soft-3D Floating Action Button with colored ambient glow, luminous bevel, and
 * tactile press feedback.
 */
@Composable
fun NeuFab(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String = "记一笔",
    icon: ImageVector = Icons.Rounded.Add,
) {
    val neu = LocalNeuPalette.current
    val shape = RoundedCornerShape(18.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.93f else 1f,
        animationSpec = tween(100),
        label = "neu_fab_scale",
    )

    Box(
        modifier = modifier
            .size(58.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .neuAmbientGlow(
                cornerRadius = 18.dp,
                fillColor = neu.heroStart,
                shadowColor = neu.heroShadow.copy(alpha = if (pressed) 0.18f else 0.42f),
                offsetY = if (pressed) 3.dp else 6.dp,
                blurRadius = if (pressed) 8.dp else 16.dp,
            )
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        lerp(neu.heroStart, Color.White, if (neu.isDark) 0.10f else 0.12f),
                        neu.heroEnd,
                    ),
                ),
            )
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = if (neu.isDark) 0.28f else 0.45f),
                        Color.Black.copy(alpha = 0.18f),
                    ),
                ),
                shape = shape,
            )
            .semantics { this.contentDescription = contentDescription }
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true, color = neu.onHero),
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = neu.onHero,
            modifier = Modifier.size(26.dp),
        )
    }
}
