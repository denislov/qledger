package com.qmgrjx.ledger.feature.analytics

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.qmgrjx.ledger.core.model.BudgetPeriod
import com.qmgrjx.ledger.core.model.Category
import com.qmgrjx.ledger.core.model.FlowType
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.ui.charts.CategoryDonutChart
import com.qmgrjx.ledger.core.ui.charts.DailyTrendBarChart
import com.qmgrjx.ledger.core.ui.charts.NetWorthLineChart
import com.qmgrjx.ledger.core.ui.components.IconRegistry
import com.qmgrjx.ledger.core.ui.theme.LocalFinanceColors
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnalyticsScreen(
    modifier: Modifier = Modifier,
    viewModel: AnalyticsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val financeColors = LocalFinanceColors.current
    val activeColor = if (state.flowType == FlowType.EXPENSE) financeColors.expense else financeColors.income
    val totalAmount = if (state.flowType == FlowType.EXPENSE) state.summary.totalExpense else state.summary.totalIncome

    var showBudgetDialog by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Column {
                    Text("收支与预算统计", fontWeight = FontWeight.SemiBold)
                    state.activeLedger?.let {
                        Text(
                            text = it.name,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            actions = {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.padding(end = 12.dp)) {
                    AnalyticsRangeMode.entries.forEachIndexed { idx, mode ->
                        SegmentedButton(
                            selected = state.rangeMode == mode,
                            onClick = { viewModel.setRangeMode(mode) },
                            shape = SegmentedButtonDefaults.itemShape(idx, AnalyticsRangeMode.entries.size),
                        ) {
                            Text(mode.label)
                        }
                    }
                }
            },
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "controls") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { viewModel.stepPeriod(-1) }) {
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "上一周期")
                        }
                        Text(
                            text = when (state.rangeMode) {
                                AnalyticsRangeMode.MONTH -> "${state.yearMonth.year}年${state.yearMonth.monthValue}月"
                                AnalyticsRangeMode.YEAR -> "${state.yearMonth.year}年"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        IconButton(onClick = { viewModel.stepPeriod(1) }) {
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "下一周期")
                        }
                    }

                    SingleChoiceSegmentedButtonRow {
                        FlowType.entries.forEachIndexed { idx, flow ->
                            SegmentedButton(
                                selected = state.flowType == flow,
                                onClick = { viewModel.setFlowType(flow) },
                                shape = SegmentedButtonDefaults.itemShape(idx, FlowType.entries.size),
                            ) {
                                Text(flow.displayNameZh)
                            }
                        }
                    }
                }
            }

            // Hierarchical Budgets Card
            item(key = "budgets_card") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("分级预算与超支预警", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            IconButton(onClick = { showBudgetDialog = true }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Rounded.Add, contentDescription = "新增预算")
                            }
                        }

                        if (state.budgetProgressList.isEmpty()) {
                            Text(
                                text = "暂未设置预算，点击右上角 + 添加账本总预算或分类预算（支持结余滚存）",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            state.budgetProgressList.forEach { bp ->
                                val barColor = when {
                                    bp.isOverBudget -> financeColors.expense
                                    bp.progressRatio > 0.8f -> Color(0xFFEF6C00)
                                    else -> MaterialTheme.colorScheme.primary
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = "${bp.categoryName} (${bp.budget.period.displayNameZh})",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                            if (bp.rolloverCarry.isPositive) {
                                                Spacer(Modifier.width(6.dp))
                                                Text(
                                                    text = "+滚存${bp.rolloverCarry.format(bp.currencyCode, hideAmount = state.hideAmounts)}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary,
                                                )
                                            }
                                            if (bp.isOverBudget) {
                                                Spacer(Modifier.width(6.dp))
                                                Text(
                                                    text = "已超支",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = financeColors.expense,
                                                    fontWeight = FontWeight.Bold,
                                                )
                                            }
                                        }
                                        IconButton(
                                            onClick = { viewModel.deleteBudget(bp.budget.id) },
                                            modifier = Modifier.size(26.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.DeleteOutline,
                                                contentDescription = "删除预算",
                                                modifier = Modifier.size(16.dp),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    LinearProgressIndicator(
                                        progress = { bp.progressRatio.coerceIn(0f, 1f) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(7.dp)
                                            .clip(RoundedCornerShape(4.dp)),
                                        color = barColor,
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = "已用 ${bp.spent.format(bp.currencyCode, hideAmount = state.hideAmounts)} / ${bp.effectiveLimit.format(bp.currencyCode, hideAmount = state.hideAmounts)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Text(
                                            text = if (bp.isOverBudget) {
                                                "超支 ${bp.remaining.abs().format(bp.currencyCode, hideAmount = state.hideAmounts)}"
                                            } else {
                                                "剩余 ${bp.remaining.format(bp.currencyCode, hideAmount = state.hideAmounts)}"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (bp.isOverBudget) financeColors.expense else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Net Worth Historical Curve
            if (state.netWorthSnapshots.isNotEmpty()) {
                item(key = "net_worth_curve") {
                    val latest = state.netWorthSnapshots.last()
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("净资产历史曲线", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = latest.netWorth.format(latest.currencyCode, hideAmount = state.hideAmounts),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = financeColors.income,
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            NetWorthLineChart(
                                snapshots = state.netWorthSnapshots,
                                lineColor = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }

            item(key = "donut_card") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        CategoryDonutChart(
                            stats = state.categoryStats,
                            centerLabel = "总${state.flowType.displayNameZh}",
                            centerValue = totalAmount.format(
                                currencyCode = state.summary.currencyCode,
                                hideAmount = state.hideAmounts,
                            ),
                        )
                    }
                }
            }

            if (state.rangeMode == AnalyticsRangeMode.MONTH && state.dailyStats.isNotEmpty()) {
                item(key = "daily_trend") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = "每日${state.flowType.displayNameZh}趋势",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(12.dp))
                            DailyTrendBarChart(
                                dailyStats = state.dailyStats,
                                flowType = state.flowType,
                                barColor = activeColor,
                            )
                        }
                    }
                }
            }

            item(key = "rank_header") {
                Text(
                    text = "分类排行",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            if (state.categoryStats.isEmpty()) {
                item(key = "empty_stats") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "该周期暂无${state.flowType.displayNameZh}记录",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                items(
                    items = state.categoryStats,
                    key = { it.categoryId },
                ) { stat ->
                    val color = Color(stat.colorArgb)
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(color.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = IconRegistry.resolve(stat.categoryIcon),
                                    contentDescription = null,
                                    tint = color,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "${stat.categoryName} · ${stat.count}笔",
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    Text(
                                        text = stat.amount.format(state.summary.currencyCode, hideAmount = state.hideAmounts),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    LinearProgressIndicator(
                                        progress = { stat.ratio },
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(6.dp)
                                            .clip(RoundedCornerShape(4.dp)),
                                        color = color,
                                    )
                                    Text(
                                        text = "${(stat.ratio * 100f).roundToInt()}%",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showBudgetDialog) {
        AddBudgetDialog(
            categories = state.expenseRootCategories,
            currencyCode = state.summary.currencyCode,
            onDismiss = { showBudgetDialog = false },
            onSave = { catId, period, limit, rollover ->
                viewModel.saveBudget(catId, period, limit, rollover)
                showBudgetDialog = false
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddBudgetDialog(
    categories: List<Category>,
    currencyCode: String,
    onDismiss: () -> Unit,
    onSave: (Long?, BudgetPeriod, Money, Boolean) -> Unit,
) {
    var selectedCategoryId by remember { mutableStateOf<Long?>(null) }
    var period by remember { mutableStateOf(BudgetPeriod.MONTHLY) }
    var limitInput by remember { mutableStateOf("3000") }
    var rollover by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("新增预算") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("预算范围", style = MaterialTheme.typography.labelMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    FilterChip(
                        selected = selectedCategoryId == null,
                        onClick = { selectedCategoryId = null },
                        label = { Text("账本总预算") },
                    )
                    categories.forEach { cat ->
                        FilterChip(
                            selected = selectedCategoryId == cat.id,
                            onClick = { selectedCategoryId = cat.id },
                            label = { Text(cat.name) },
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BudgetPeriod.entries.forEach { p ->
                        FilterChip(
                            selected = period == p,
                            onClick = { period = p },
                            label = { Text(p.displayNameZh) },
                        )
                    }
                }
                OutlinedTextField(
                    value = limitInput,
                    onValueChange = { limitInput = it },
                    label = { Text("预算限额 ($currencyCode)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (period == BudgetPeriod.MONTHLY) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("启用结余滚存到下月", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = rollover, onCheckedChange = { rollover = it })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val amt = Money.parse(limitInput)
                if (amt != null && amt.isPositive) {
                    onSave(selectedCategoryId, period, amt, rollover)
                }
            }) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}
