package com.qmgrjx.ledger.core.ui.charts

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qmgrjx.ledger.core.model.NetWorthSnapshot
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

data class DonutSlice(
    val id: String,
    val label: String,
    val valueText: String,
    val ratio: Float,
    val color: Color,
)

data class TrendBarBucket(
    val label: String,
    val value: Long,
    val highlight: Boolean = false,
)

/**
 * Drops a cents part that is exactly "00", so 「15,000.00」 can fall back to 「15,000」 when the
 * callout gutter is genuinely too narrow for the longer form. It leaves everything else alone:
 * non-zero cents (「12,345.60」), percentages (「45.2%」) and masked amounts (「****」) come back
 * untouched. This is the last resort on the donut's degradation ladder — it shortens the number
 * but never hides it.
 */
internal fun String.dropTrailingZeroCents(): String {
    if (length < 4) return this
    val dot = lastIndexOf('.')
    if (dot < 1 || dot != length - 3) return this
    if (substring(dot + 1) != "00") return this
    return substring(0, dot)
}

/**
 * Last rung of the donut's ladder: 「15,000」 → 「1.5万」, 「1,234,567」 → 「123.5万」. Used only when
even the cent-less number cannot fit on its own line, so a very long balance still shows, scaled,
rather than disappearing behind an ellipsis. Anything that is not a plain number — a percentage
(「45.2%」) or a masked amount (「****」) — comes back untouched, because abbreviating those would
change their meaning.
 */
internal fun String.toCompactAmount(): String {
    // Only a plain amount is safe to abbreviate. Strip the grouping commas and any currency
    // mark first, then require that what is left is digits with at most one decimal point.
    // A percentage (「45.2%」), a masked amount (「****」) or a count (「12 笔」) all fail this
    // and come back untouched, because halving one of those would change what it claims.
    val cleaned = replace(",", "")
        .replace("¥", "")
        .replace("$", "")
        .replace("€", "")
        .replace("£", "")
        .trim()
    if (cleaned.isEmpty()) return this
    val dotCount = cleaned.count { it == '.' }
    if (dotCount > 1) return this
    if (!cleaned.all { it.isDigit() || it == '.' }) return this
    val value = cleaned.toDoubleOrNull() ?: return this
    if (value < 10_000.0) return this
    return if (value >= 100_000_000.0) {
        String.format(Locale.US, "%.1f亿", value / 100_000_000.0)
    } else {
        String.format(Locale.US, "%.1f万", value / 10_000.0)
    }
}

/**
 * Yimu-inspired donut chart with radial leader-line callouts and anti-collision vertical layout.
 * Tapping the center toggles display mode (e.g. amount vs percentage).
 */
@Composable
fun LeaderLineDonutChart(
    slices: List<DonutSlice>,
    centerLabel: String,
    centerSubLabel: String? = null,
    onCenterClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    chartHeight: Dp = 236.dp,
    donutDiameter: Dp = 132.dp,
    strokeWidth: Dp = 24.dp,
) {
    val animProgress by animateFloatAsState(
        targetValue = if (slices.isEmpty()) 0f else 1f,
        animationSpec = tween(durationMillis = 520),
        label = "leader_donut_progress",
    )
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val lineColor = MaterialTheme.colorScheme.outlineVariant
    val amountColor = MaterialTheme.colorScheme.onSurface
    val textMeasurer = rememberTextMeasurer()
    val calloutTextStyle = TextStyle(
        color = labelColor,
        fontSize = 10.5.sp,
        fontWeight = FontWeight.Medium,
    )
    // The amount is what the user came for, so it carries the stronger weight and the higher
    // contrast colour; the account name stays quiet next to it.
    val calloutAmountStyle = calloutTextStyle.copy(
        color = amountColor,
        fontWeight = FontWeight.SemiBold,
    )
    val stepDownAmountStyle = calloutAmountStyle.copy(fontSize = 9.sp)

    // Shared by the sizing above the canvas and the drawing inside it, so the gutter reserved for
    // a label is exactly the gutter the label is drawn into.
    val edgePadding = 12.dp
    val textGap = 5.dp
    val radialExtend = 7.dp
    val horizontalTick = 8.dp

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(chartHeight),
        contentAlignment = Alignment.Center,
    ) {
        // The ring keeps the size it was designed at; the label gutter is what adapts.
        //
        // The old code fixed both and then expected the label to obey, which is why
        // 「招商储蓄卡 15,000.00」 came out as 「招商储蓄卡 15,00…」: the number was cut to fit a
        // gutter nobody had measured. Two things fix that, in this order of preference:
        //
        //  1. a two-line label, which gives the amount the full gutter width for itself;
        //  2. the degradation ladder in measureCallout, which shortens the number without ever
        //     hiding it (cents dropped, then a size step, then 万/亿).
        //
        // Shrinking the ring is the last resort, only when the gutter would otherwise fall below
        // 40dp — roughly one 「15,000」. Sacrificing the whole chart to keep three characters of
        // cents would be the wrong trade, and it is not one this makes.
        val specOuterRadius = ((donutDiameter + strokeWidth) / 2f)
            .coerceAtMost(maxHeight - 14.dp)
        // Everything a label needs beyond its own text: canvas gutter, the dot-to-text gap on
        // both sides of the tick, and the tick itself.
        val labelFurniture = edgePadding + textGap * 2 + horizontalTick
        val minGutter = 40.dp
        val roomForRing = maxWidth / 2 - labelFurniture - minGutter
        val floorOuterRadius = specOuterRadius * 0.60f
        val outerRadius = minOf(specOuterRadius, roomForRing)
            .coerceAtLeast(minOf(floorOuterRadius, specOuterRadius))
        val arcRadius = (outerRadius - strokeWidth / 2f).coerceAtLeast(strokeWidth)

        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val strokePx = strokeWidth.toPx()
            val edgePaddingPx = edgePadding.toPx()
            val textGapPx = textGap.toPx()
            val radialExtendPx = radialExtend.toPx()
            val horizontalTickPx = horizontalTick.toPx()
            val twoLineGap = 1.dp.toPx()
            val outerRadiusPx = outerRadius.toPx()
            val arcRadiusPx = arcRadius.toPx()
            val topLeft = Offset(center.x - arcRadiusPx, center.y - arcRadiusPx)
            val arcSize = Size(arcRadiusPx * 2f, arcRadiusPx * 2f)
            val spaceWidth = textMeasurer.measure(
                text = "\u00A0",
                style = calloutTextStyle,
                maxLines = 1,
                softWrap = false,
            ).size.width

            if (slices.isEmpty()) {
                drawArc(
                    color = trackColor,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx),
                )
                return@Canvas
            }

            data class CalloutCandidate(
                val slice: DonutSlice,
                val midAngleRad: Double,
                val isRight: Boolean,
                val startPt: Offset,
                var y: Float,
            )

            var startAngle = -90f
            val gapDegrees = if (slices.size > 1) 1.8f else 0f
            val candidates = mutableListOf<CalloutCandidate>()

            slices.forEach { slice ->
                val rawSweep = (slice.ratio * 360f * animProgress).coerceAtLeast(0f)
                val sweep = (rawSweep - gapDegrees).coerceAtLeast(1.2f)
                drawArc(
                    color = slice.color,
                    startAngle = startAngle,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Butt),
                )
                val midDeg = startAngle + rawSweep / 2f
                val midRad = midDeg * PI / 180.0
                val cosA = cos(midRad).toFloat()
                val sinA = sin(midRad).toFloat()
                val edgePt = Offset(
                    x = center.x + cosA * outerRadiusPx,
                    y = center.y + sinA * outerRadiusPx,
                )
                val elbowY = center.y + sinA * (outerRadiusPx + 14.dp.toPx())
                candidates += CalloutCandidate(
                    slice = slice,
                    midAngleRad = midRad,
                    isRight = cosA >= 0f,
                    startPt = edgePt,
                    y = elbowY,
                )
                startAngle += rawSweep
            }

            if (animProgress < 0.7f) return@Canvas

            // One measured callout. The amount is never allowed to be ellipsised — it is the whole
            // reason the label exists — so when the name and the amount cannot share a line the
            // label drops to two lines (name above, amount below) instead. Only the name may be
            // clipped.
            data class CalloutText(
                val name: TextLayoutResult,
                val amount: TextLayoutResult,
                val stacked: Boolean,
                val height: Float,
                val width: Float,
            )

            fun measureCallout(label: String, amountText: String, budget: Int): CalloutText {
                val safeBudget = budget.coerceAtLeast(1)
                val amountFull = textMeasurer.measure(
                    text = amountText,
                    style = calloutAmountStyle,
                    maxLines = 1,
                    softWrap = false,
                )
                val nameFull = textMeasurer.measure(
                    text = label,
                    style = calloutTextStyle,
                    maxLines = 1,
                    softWrap = false,
                )
                val oneLineWidth = nameFull.size.width + spaceWidth + amountFull.size.width
                if (oneLineWidth <= safeBudget) {
                    return CalloutText(
                        name = nameFull,
                        amount = amountFull,
                        stacked = false,
                        height = maxOf(nameFull.size.height, amountFull.size.height).toFloat(),
                        width = oneLineWidth.toFloat(),
                    )
                }
                // The amount's degradation ladder, cheapest rung first, stopping at the first one
                // that fits on a line of its own:
                //   1. the full amount, cents and all (「15,000.00」);
                //   2. zero cents dropped (「15,000」);
                //   3. one size step down, same text;
                //   4. abbreviated (「1.5万」) — the only rung that changes what the number says,
                //      which is why it comes last.
                // A shortened number still answers the user's question. An ellipsis answers
                // nothing, which is what the 1.3 screenshot showed for all four slices.
                val amountFit = if (amountFull.size.width <= safeBudget) {
                    amountFull
                } else {
                    fun fits(text: String, style: TextStyle): TextLayoutResult? = textMeasurer
                        .measure(text = text, style = style, maxLines = 1, softWrap = false)
                        .takeIf { it.size.width <= safeBudget }
                    val noCents = amountText.dropTrailingZeroCents()
                    fits(noCents, calloutAmountStyle)
                        ?: fits(noCents, stepDownAmountStyle)
                        ?: fits(amountText.toCompactAmount(), calloutAmountStyle)
                        ?: textMeasurer.measure(
                            text = amountText.toCompactAmount(),
                            style = stepDownAmountStyle,
                            maxLines = 1,
                            softWrap = false,
                        )
                }
                val nameFit = textMeasurer.measure(
                    text = label,
                    style = calloutTextStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    constraints = Constraints(maxWidth = safeBudget),
                )
                return CalloutText(
                    name = nameFit,
                    amount = amountFit,
                    stacked = true,
                    height = (nameFit.size.height + amountFit.size.height + twoLineGap).toFloat(),
                    width = maxOf(nameFit.size.width, amountFit.size.width).toFloat(),
                )
            }

            data class PlacedCallout(
                val item: CalloutCandidate,
                val kneeX: Float,
                val endX: Float,
                val text: CalloutText,
                var y: Float,
            )

            // Resolve leader geometry and text for every callout before laying any of them out,
            // so the vertical rhythm can use each label's real measured height. At font_scale 1.3
            // a stacked label is roughly twice as tall as a single line, and a fixed 22dp gap
            // would have let two of them overlap.
            val placed = candidates.map { item ->
                val cosA = cos(item.midAngleRad).toFloat()
                val radialX = center.x + cosA * (outerRadiusPx + radialExtendPx)
                // The elbow sits on the leader line, at whatever horizontal reach the slice's own
                // angle gives it. A slice near the top or bottom reaches almost nowhere sideways,
                // so its tick would land on top of the ring and the label would be drawn back
                // across the arc. Clamp the tick to the ring's bounding box instead; the leader
                // line just gets a little longer.
                val kneeX = if (item.isRight) {
                    maxOf(radialX, center.x + outerRadiusPx + textGapPx)
                } else {
                    minOf(radialX, center.x - outerRadiusPx - textGapPx)
                }
                val endX = if (item.isRight) {
                    kneeX + horizontalTickPx
                } else {
                    kneeX - horizontalTickPx
                }
                val textLeft = if (item.isRight) endX + textGapPx else edgePaddingPx
                val textRight = if (item.isRight) size.width - edgePaddingPx else endX - textGapPx
                PlacedCallout(
                    item = item,
                    kneeX = kneeX,
                    endX = endX,
                    text = measureCallout(
                        label = item.slice.label,
                        amountText = item.slice.valueText,
                        budget = (textRight - textLeft).roundToInt(),
                    ),
                    y = item.y,
                )
            }

            fun layoutSide(side: List<PlacedCallout>): List<PlacedCallout> {
                // Keep up to 4 clearest items per side so labels never crowd
                val limited = side
                    .sortedByDescending { it.item.slice.ratio }
                    .take(4)
                    .sortedBy { it.y }
                if (limited.isEmpty()) return emptyList()

                val clearance = 4.dp.toPx()
                fun neededGap(a: PlacedCallout, b: PlacedCallout): Float =
                    a.text.height / 2f + b.text.height / 2f + clearance

                // Forward pass: push overlapping labels down, using each label's real height.
                val topLimit = limited.first().text.height / 2f + 2.dp.toPx()
                val bottomLimit = (size.height - limited.last().text.height / 2f - 2.dp.toPx())
                    .coerceAtLeast(topLimit)
                limited[0].y = limited[0].y.coerceIn(topLimit, bottomLimit)
                for (i in 1 until limited.size) {
                    val need = neededGap(limited[i - 1], limited[i])
                    if (limited[i].y - limited[i - 1].y < need) {
                        limited[i].y = limited[i - 1].y + need
                    }
                }
                // Backward pass: pull the stack back up inside the canvas.
                if (limited.last().y > bottomLimit) {
                    limited.last().y = bottomLimit
                    for (i in limited.lastIndex - 1 downTo 0) {
                        val need = neededGap(limited[i], limited[i + 1])
                        if (limited[i + 1].y - limited[i].y < need) {
                            limited[i].y = limited[i + 1].y - need
                        }
                    }
                }
                if (limited.first().y < topLimit) {
                    // The labels are together taller than the canvas (four stacked labels at
                    // font_scale 1.3). Spacing them evenly keeps every one of them inside the
                    // bounds instead of letting the top label hang off the edge.
                    if (limited.size > 1) {
                        val firstHalf = limited.first().text.height / 2f
                        val lastHalf = limited.last().text.height / 2f
                        val step = ((size.height - firstHalf - lastHalf) / (limited.size - 1))
                            .coerceAtLeast(0f)
                        limited.forEachIndexed { index, placedItem ->
                            placedItem.y = firstHalf + step * index
                        }
                    } else {
                        limited[0].y = size.height / 2f
                    }
                }
                return limited
            }

            val ordered = layoutSide(placed.filter { !it.item.isRight }) +
                layoutSide(placed.filter { it.item.isRight })

            ordered.forEach { placedItem ->
                val item = placedItem.item
                // Leader polyline: slice edge -> knee -> horizontal tick
                drawLine(
                    color = lineColor,
                    start = item.startPt,
                    end = Offset(placedItem.kneeX, placedItem.y),
                    strokeWidth = 1.1.dp.toPx(),
                )
                drawLine(
                    color = lineColor,
                    start = Offset(placedItem.kneeX, placedItem.y),
                    end = Offset(placedItem.endX, placedItem.y),
                    strokeWidth = 1.1.dp.toPx(),
                )
                drawCircle(
                    color = item.slice.color,
                    radius = 2.2.dp.toPx(),
                    center = Offset(placedItem.endX, placedItem.y),
                )

                val text = placedItem.text
                val textLeft = if (item.isRight) placedItem.endX + textGapPx else edgePaddingPx
                val textRight = if (item.isRight) size.width - edgePaddingPx else placedItem.endX - textGapPx
                val blockTop = (placedItem.y - text.height / 2f)
                    .coerceIn(
                        2.dp.toPx(),
                        (size.height - text.height - 2.dp.toPx()).coerceAtLeast(2.dp.toPx()),
                    )
                if (text.stacked) {
                    // Right side: start at textLeft, but if a long amount would run past the
                    // gutter, slide it left over the hairline leader instead of off the canvas.
                    // Left side mirrors it. Either way the number stays whole.
                    val nameX = if (item.isRight) {
                        minOf(textLeft, textRight - text.name.size.width)
                    } else {
                        maxOf(textRight - text.name.size.width, textLeft)
                    }
                    val amountX = if (item.isRight) {
                        minOf(textLeft, textRight - text.amount.size.width)
                    } else {
                        maxOf(textRight - text.amount.size.width, textLeft)
                    }
                    drawText(
                        textLayoutResult = text.name,
                        topLeft = Offset(nameX, blockTop),
                    )
                    drawText(
                        textLayoutResult = text.amount,
                        topLeft = Offset(
                            x = amountX,
                            y = blockTop + text.name.size.height + twoLineGap,
                        ),
                    )
                } else {
                    val startX = if (item.isRight) textLeft else textRight - text.width
                    drawText(
                        textLayoutResult = text.name,
                        topLeft = Offset(startX, blockTop),
                    )
                    drawText(
                        textLayoutResult = text.amount,
                        topLeft = Offset(startX + text.name.size.width + spaceWidth, blockTop),
                    )
                }
            }
        }

        // Interactive center pill, sized from the ring we actually drew so it can never poke out
        // of the hole when the ring shrinks to make room for its labels.
        val innerSize = (arcRadius * 2f - strokeWidth - 8.dp).coerceAtLeast(44.dp)
        Column(
            modifier = Modifier
                .size(innerSize)
                .clip(CircleShape)
                .then(
                    if (onCenterClick != null) {
                        Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onCenterClick,
                        )
                    } else {
                        Modifier
                    },
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            if (onCenterClick != null) {
                Icon(
                    imageVector = Icons.Rounded.SwapVert,
                    contentDescription = "切换金额或占比",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.height(2.dp))
            }
            Text(
                text = centerLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
            if (!centerSubLabel.isNullOrBlank()) {
                Text(
                    text = centerSubLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Clean labeled bar chart for 7-day, 30-day, monthly, yearly, or custom range trends.
 */
@Composable
fun LabeledTrendBarChart(
    buckets: List<TrendBarBucket>,
    barColor: Color,
    modifier: Modifier = Modifier,
    chartHeight: Dp = 132.dp,
) {
    val maxVal = (buckets.maxOfOrNull { it.value } ?: 0L).coerceAtLeast(1L)
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(chartHeight),
        ) {
            val count = buckets.size.coerceAtLeast(1)
            val slotWidth = size.width / count
            val barWidth = (slotWidth * 0.48f).coerceIn(4.dp.toPx(), 18.dp.toPx())
            val topPad = 10.dp.toPx()
            val baselineY = size.height - 4.dp.toPx()
            val usableHeight = (baselineY - topPad).coerceAtLeast(1f)

            val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
            // Subtle mid reference line
            drawLine(
                color = gridColor,
                start = Offset(0f, topPad + usableHeight / 2f),
                end = Offset(size.width, topPad + usableHeight / 2f),
                strokeWidth = 0.8.dp.toPx(),
                pathEffect = dash,
            )
            // Baseline
            drawLine(
                color = trackColor,
                start = Offset(0f, baselineY),
                end = Offset(size.width, baselineY),
                strokeWidth = 1.dp.toPx(),
            )

            buckets.forEachIndexed { index, bucket ->
                val ratio = (bucket.value.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f)
                val barHeight = if (bucket.value > 0L) {
                    (ratio * usableHeight).coerceAtLeast(4.dp.toPx())
                } else {
                    0f
                }
                val left = index * slotWidth + (slotWidth - barWidth) / 2f
                if (barHeight > 0f) {
                    val color = if (bucket.highlight) barColor else barColor.copy(alpha = 0.78f)
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(left, baselineY - barHeight),
                        size = Size(barWidth, barHeight),
                        cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
                    )
                } else {
                    // Tiny dot/stub on baseline for visual anchor when empty
                    drawRoundRect(
                        color = trackColor,
                        topLeft = Offset(left, baselineY - 2.dp.toPx()),
                        size = Size(barWidth, 2.dp.toPx()),
                        cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx()),
                    )
                }
            }
        }

        if (buckets.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            if (buckets.size <= 12) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    buckets.forEach { b ->
                        Text(
                            text = b.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (b.highlight) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            fontWeight = if (b.highlight) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                        )
                    }
                }
            } else {
                val midIdx = buckets.size / 2
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = buckets.first().label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = buckets[midIdx].label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = buckets.last().label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/**
 * Compact donut ring for Budget utilization ("预算占比").
 */
@Composable
fun BudgetRingChart(
    progressRatio: Float,
    ringColor: Color,
    centerPrimary: String,
    centerSecondary: String,
    modifier: Modifier = Modifier,
    chartSize: Dp = 128.dp,
    strokeWidth: Dp = 16.dp,
) {
    val animated by animateFloatAsState(
        targetValue = progressRatio.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 500),
        label = "budget_ring",
    )
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest

    Box(
        modifier = modifier.size(chartSize),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = strokeWidth.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(size.width - strokePx, size.height - strokePx)
            val topLeft = Offset(inset, inset)

            drawArc(
                color = trackColor,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx),
            )

            if (animated > 0f) {
                drawArc(
                    color = ringColor,
                    startAngle = -90f,
                    sweepAngle = animated * 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = centerPrimary,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
            Text(
                text = centerSecondary,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun NetWorthLineChart(
    snapshots: List<NetWorthSnapshot>,
    lineColor: Color,
    modifier: Modifier = Modifier,
) = BalanceLineChart(snapshots.map { BalanceChartPoint(LocalDate.ofEpochDay(it.dateEpochDay), it.netWorth.scaled) }, lineColor, modifier)

data class BalanceChartPoint(val date: LocalDate, val amountScaled: Long)

@Composable
fun BalanceLineChart(
    points: List<BalanceChartPoint>,
    lineColor: Color,
    modifier: Modifier = Modifier,
) {
    if (points.isEmpty()) return
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val fmt = DateTimeFormatter.ofPattern("MM/dd")

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(148.dp),
        ) {
            val values = points.map { it.amountScaled.toDouble() }
            val minVal = values.minOrNull() ?: 0.0
            val maxVal = values.maxOrNull() ?: 0.0
            // Don't blow a rounding-level wobble into a full-height cliff: charge a minimum
            // span of 1% of the balance (and at least ¥1) around the midpoint.
            val rawSpan = maxVal - minVal
            val minSpan = (kotlin.math.abs(maxVal) * 0.01).coerceAtLeast(1.0)
            val mid = (maxVal + minVal) / 2.0
            val hasMeaningfulRange = rawSpan >= minSpan
            val plotMin = if (hasMeaningfulRange) minVal else mid - minSpan / 2.0
            val plotMax = if (hasMeaningfulRange) maxVal else mid + minSpan / 2.0
            val span = (plotMax - plotMin).takeIf { it > 0.0 } ?: 1.0
            val padTop = 14.dp.toPx()
            val padBottom = 14.dp.toPx()
            val drawHeight = (size.height - padTop - padBottom).coerceAtLeast(1f)

            drawLine(
                color = trackColor,
                start = Offset(0f, size.height - padBottom),
                end = Offset(size.width, size.height - padBottom),
                strokeWidth = 1.dp.toPx(),
            )

            val coordinates = values.mapIndexed { idx, v ->
                val x = if (values.size == 1) size.width / 2f else idx.toFloat() / (values.size - 1) * size.width
                val norm = ((v - plotMin) / span).toFloat().coerceIn(0f, 1f)
                val y = padTop + (1f - norm) * drawHeight
                Offset(x, y)
            }

            if (coordinates.size >= 2) {
                val linePath = Path().apply {
                    moveTo(coordinates.first().x, coordinates.first().y)
                    for (i in 1 until coordinates.size) {
                        lineTo(coordinates[i].x, coordinates[i].y)
                    }
                }
                val fillPath = Path().apply {
                    addPath(linePath)
                    lineTo(coordinates.last().x, size.height - padBottom)
                    lineTo(coordinates.first().x, size.height - padBottom)
                    close()
                }
                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(lineColor.copy(alpha = 0.28f), lineColor.copy(alpha = 0.02f)),
                    ),
                )
                drawPath(
                    path = linePath,
                    color = lineColor,
                    style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }

            coordinates.forEach { pt ->
                drawCircle(color = lineColor, radius = 4.dp.toPx(), center = pt)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = points.first().date.format(fmt),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = points.last().date.format(fmt),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
