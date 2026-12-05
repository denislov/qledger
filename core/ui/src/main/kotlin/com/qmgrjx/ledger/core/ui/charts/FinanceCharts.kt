package com.qmgrjx.ledger.core.ui.charts

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.qmgrjx.ledger.core.model.CategoryStat
import com.qmgrjx.ledger.core.model.DailyStat
import com.qmgrjx.ledger.core.model.FlowType
import com.qmgrjx.ledger.core.model.NetWorthSnapshot
import java.time.LocalDate
import java.time.format.DateTimeFormatter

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
