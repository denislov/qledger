package com.qmgrjx.ledger.core.ui.charts

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import com.qmgrjx.ledger.core.model.CategoryStat
import com.qmgrjx.ledger.core.model.DailyStat
import com.qmgrjx.ledger.core.model.FlowType
import com.qmgrjx.ledger.core.model.NetWorthSnapshot
import java.time.LocalDate
import java.time.format.DateTimeFormatter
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
    val textMeasurer = rememberTextMeasurer()
    val calloutTextStyle = TextStyle(
        color = labelColor,
        fontSize = 10.5.sp,
        fontWeight = FontWeight.Medium,
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(chartHeight),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val strokePx = strokeWidth.toPx()
            val diameterPx = donutDiameter.toPx().coerceAtMost(size.height - 28.dp.toPx())
            val radius = diameterPx / 2f
            val outerRadius = radius + strokePx / 2f
            val arcRadius = radius
            val topLeft = Offset(center.x - arcRadius, center.y - arcRadius)
            val arcSize = Size(arcRadius * 2f, arcRadius * 2f)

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
                    x = center.x + cosA * outerRadius,
                    y = center.y + sinA * outerRadius,
                )
                val elbowY = center.y + sinA * (outerRadius + 14.dp.toPx())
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

            val topMargin = 14.dp.toPx()
            val bottomMargin = size.height - 14.dp.toPx()
            val minGap = 22.dp.toPx()

            fun layoutSide(sideItems: List<CalloutCandidate>): List<CalloutCandidate> {
                // Keep up to 4 clearest items per side so labels never crowd
                val limited = sideItems
                    .sortedByDescending { it.slice.ratio }
                    .take(4)
                    .sortedBy { it.y }
                if (limited.isEmpty()) return emptyList()

                // Forward pass: push overlapping labels down
                limited[0].y = limited[0].y.coerceIn(topMargin, bottomMargin)
                for (i in 1 until limited.size) {
                    if (limited[i].y - limited[i - 1].y < minGap) {
                        limited[i].y = limited[i - 1].y + minGap
                    }
                }
                // Backward pass: keep within bottom margin
                if (limited.last().y > bottomMargin) {
                    limited.last().y = bottomMargin
                    for (i in limited.lastIndex - 1 downTo 0) {
                        if (limited[i + 1].y - limited[i].y < minGap) {
                            limited[i].y = (limited[i + 1].y - minGap).coerceAtLeast(topMargin)
                        }
                    }
                }
                return limited
            }

            val leftItems = layoutSide(candidates.filter { !it.isRight })
            val rightItems = layoutSide(candidates.filter { it.isRight })
            val radialExtend = 7.dp.toPx()
            val horizontalTick = 8.dp.toPx()
            val edgePadding = 2.dp.toPx()
            val minTextBudget = 96.dp.toPx()

            (leftItems + rightItems).forEach { item ->
                val cosA = cos(item.midAngleRad).toFloat()
                val kneeX = (center.x + cosA * (outerRadius + radialExtend))
                    .let { raw ->
                        if (item.isRight) raw.coerceAtLeast(center.x + outerRadius * 0.62f)
                        else raw.coerceAtMost(center.x - outerRadius * 0.62f)
                    }
                val endX = if (item.isRight) {
                    (kneeX + horizontalTick).coerceAtMost(size.width - minTextBudget)
                } else {
                    (kneeX - horizontalTick).coerceAtLeast(minTextBudget)
                }

                // Leader polyline: slice edge -> knee -> horizontal tick
                drawLine(
                    color = lineColor,
                    start = item.startPt,
                    end = Offset(kneeX, item.y),
                    strokeWidth = 1.1.dp.toPx(),
                )
                drawLine(
                    color = lineColor,
                    start = Offset(kneeX, item.y),
                    end = Offset(endX, item.y),
                    strokeWidth = 1.1.dp.toPx(),
                )
                drawCircle(
                    color = item.slice.color,
                    radius = 2.2.dp.toPx(),
                    center = Offset(endX, item.y),
                )

                val availableWidthPx = if (item.isRight) {
                    (size.width - endX - 6.dp.toPx() - edgePadding).roundToInt().coerceAtLeast(36)
                } else {
                    (endX - 6.dp.toPx() - edgePadding).roundToInt().coerceAtLeast(36)
                }

                val compactName = if (item.slice.label.length > 6) {
                    item.slice.label.take(5) + "…"
                } else {
                    item.slice.label
                }
                val callout = "$compactName ${item.slice.valueText}"
                val layoutResult = textMeasurer.measure(
                    text = callout,
                    style = calloutTextStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    constraints = Constraints(maxWidth = availableWidthPx),
                )
                val textY = (item.y - layoutResult.size.height / 2f).coerceIn(2f, size.height - layoutResult.size.height - 2f)
                val textX = if (item.isRight) {
                    endX + 5.dp.toPx()
                } else {
                    (endX - 5.dp.toPx() - layoutResult.size.width).coerceAtLeast(edgePadding)
                }
                drawText(
                    textLayoutResult = layoutResult,
                    topLeft = Offset(textX, textY),
                )
            }
        }

        // Interactive center pill
        val innerSize = (donutDiameter - strokeWidth - 8.dp).coerceAtLeast(64.dp)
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
                    maxLines = 1,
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
fun CategoryDonutChart(
    stats: List<CategoryStat>,
    centerLabel: String,
    centerValue: String,
    modifier: Modifier = Modifier,
    chartSize: Dp = 196.dp,
    strokeWidth: Dp = 26.dp,
) {
    val animProgress by animateFloatAsState(
        targetValue = if (stats.isEmpty()) 0f else 1f,
        animationSpec = tween(durationMillis = 550),
        label = "donut_progress",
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

            if (stats.isEmpty()) {
                drawArc(
                    color = trackColor,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx),
                )
            } else {
                var startAngle = -90f
                val gapDegrees = if (stats.size > 1) 2.2f else 0f
                stats.forEach { stat ->
                    val rawSweep = (stat.ratio * 360f * animProgress).coerceAtLeast(0f)
                    val sweep = (rawSweep - gapDegrees).coerceAtLeast(1.5f)
                    drawArc(
                        color = Color(stat.colorArgb),
                        startAngle = startAngle,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Butt),
                    )
                    startAngle += rawSweep
                }
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = centerLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = centerValue,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
fun DailyTrendBarChart(
    dailyStats: List<DailyStat>,
    flowType: FlowType,
    barColor: Color,
    modifier: Modifier = Modifier,
) {
    val values = dailyStats.map {
        if (flowType == FlowType.EXPENSE) it.expense.scaled else it.income.scaled
    }
    val maxVal = (values.maxOrNull() ?: 0L).coerceAtLeast(1L)
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(132.dp),
        ) {
            val count = values.size.coerceAtLeast(1)
            val slotWidth = size.width / count
            val barWidth = (slotWidth * 0.62f).coerceIn(3.dp.toPx(), 14.dp.toPx())
            val baselineY = size.height - 4.dp.toPx()

            // Subtle baseline
            drawLine(
                color = trackColor,
                start = Offset(0f, baselineY),
                end = Offset(size.width, baselineY),
                strokeWidth = 1.dp.toPx(),
            )

            values.forEachIndexed { index, scaled ->
                val ratio = (scaled.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f)
                val barHeight = if (scaled > 0L) {
                    (ratio * (baselineY - 8.dp.toPx())).coerceAtLeast(4.dp.toPx())
                } else {
                    0f
                }
                if (barHeight > 0f) {
                    val left = index * slotWidth + (slotWidth - barWidth) / 2f
                    drawRoundRect(
                        color = barColor,
                        topLeft = Offset(left, baselineY - barHeight),
                        size = Size(barWidth, barHeight),
                        cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
                    )
                }
            }
        }

        if (dailyStats.isNotEmpty()) {
            val midDay = dailyStats.size / 2
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "1日",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "${midDay}日",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "${dailyStats.size}日",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun NetWorthLineChart(
    snapshots: List<NetWorthSnapshot>,
    lineColor: Color,
    modifier: Modifier = Modifier,
) {
    if (snapshots.isEmpty()) return
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val fmt = DateTimeFormatter.ofPattern("MM/dd")

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(148.dp),
        ) {
            val values = snapshots.map { it.netWorth.scaled.toDouble() }
            val minVal = values.minOrNull() ?: 0.0
            val maxVal = values.maxOrNull() ?: 0.0
            val span = (maxVal - minVal).takeIf { it > 0.0 } ?: 1.0
            val padTop = 14.dp.toPx()
            val padBottom = 14.dp.toPx()
            val drawHeight = (size.height - padTop - padBottom).coerceAtLeast(1f)

            drawLine(
                color = trackColor,
                start = Offset(0f, size.height - padBottom),
                end = Offset(size.width, size.height - padBottom),
                strokeWidth = 1.dp.toPx(),
            )

            val points = values.mapIndexed { idx, v ->
                val x = if (values.size == 1) size.width / 2f else idx.toFloat() / (values.size - 1) * size.width
                val norm = ((v - minVal) / span).toFloat().coerceIn(0f, 1f)
                val y = if (maxVal == minVal) size.height / 2f else padTop + (1f - norm) * drawHeight
                Offset(x, y)
            }

            if (points.size >= 2) {
                val linePath = Path().apply {
                    moveTo(points.first().x, points.first().y)
                    for (i in 1 until points.size) {
                        lineTo(points[i].x, points[i].y)
                    }
                }
                val fillPath = Path().apply {
                    addPath(linePath)
                    lineTo(points.last().x, size.height - padBottom)
                    lineTo(points.first().x, size.height - padBottom)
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

            points.forEach { pt ->
                drawCircle(color = lineColor, radius = 4.dp.toPx(), center = pt)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = LocalDate.ofEpochDay(snapshots.first().dateEpochDay).format(fmt),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = LocalDate.ofEpochDay(snapshots.last().dateEpochDay).format(fmt),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
