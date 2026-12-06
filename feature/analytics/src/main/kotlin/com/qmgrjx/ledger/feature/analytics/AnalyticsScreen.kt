package com.qmgrjx.ledger.feature.analytics

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.qmgrjx.ledger.core.model.BudgetPeriod
import com.qmgrjx.ledger.core.model.BudgetProgress
import com.qmgrjx.ledger.core.model.Category
import com.qmgrjx.ledger.core.model.CategoryStat
import com.qmgrjx.ledger.core.model.FlowType
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.ui.charts.BudgetRingChart
import com.qmgrjx.ledger.core.ui.charts.DonutSlice
import com.qmgrjx.ledger.core.ui.charts.LabeledTrendBarChart
import com.qmgrjx.ledger.core.ui.charts.LeaderLineDonutChart
import com.qmgrjx.ledger.core.ui.charts.NetWorthLineChart
import com.qmgrjx.ledger.core.ui.components.IconRegistry
import com.qmgrjx.ledger.core.ui.theme.LocalFinanceColors
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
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

    var filterSmallSlices by remember { mutableStateOf(true) }
    var donutShowPercent by remember { mutableStateOf(false) }
    var selectedBudgetIndex by remember { mutableIntStateOf(0) }

    var showOverflowMenu by remember { mutableStateOf(false) }
    var showDonutModeMenu by remember { mutableStateOf(false) }
    var showAssetFilterMenu by remember { mutableStateOf(false) }
    var showBudgetSelectorMenu by remember { mutableStateOf(false) }

    var showDistributionSheet by remember { mutableStateOf(false) }
    var showBudgetSheet by remember { mutableStateOf(false) }
    var showBudgetDialog by remember { mutableStateOf(false) }
    var showCustomRangeDialog by remember { mutableStateOf(false) }

    val activeBudget: BudgetProgress? = state.budgetProgressList.getOrNull(
        selectedBudgetIndex.coerceIn(0, (state.budgetProgressList.size - 1).coerceAtLeast(0)),
    )
    val listState = rememberLazyListState()
    LaunchedEffect(state.rangeMode) {
        listState.scrollToItem(0)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding(),
    ) {
        // Yimu-style clean single-line Top Tab Strip (zero horizontal scrolling)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AnalyticsRangeMode.entries.forEach { mode ->
                    val selected = state.rangeMode == mode
                    Surface(
                        onClick = { viewModel.setRangeMode(mode) },
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            Color.Transparent
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            Box {
                IconButton(
                    onClick = { showOverflowMenu = true },
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "更多选项",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                DropdownMenu(
                    expanded = showOverflowMenu,
                    onDismissRequest = { showOverflowMenu = false },
                ) {
                    if (state.ledgers.size > 1) {
                        state.ledgers.forEach { ledger ->
                            DropdownMenuItem(
                                text = { Text("账本：${ledger.name}") },
                                trailingIcon = if (ledger.id == state.activeLedger?.id) {
                                    { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                } else null,
                                onClick = {
                                    viewModel.selectLedger(ledger.id)
                                    showOverflowMenu = false
                                },
                            )
                        }
                        HorizontalDivider()
                    }
                    DropdownMenuItem(
                        text = { Text(if (state.hideAmounts) "显示金额" else "隐藏金额") },
                        onClick = {
                            viewModel.toggleHideAmounts()
                            showOverflowMenu = false
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("预算管理") },
                        onClick = {
                            showOverflowMenu = false
                            showBudgetSheet = true
                        },
                    )
                }
            }
        }

        // Compact Period Selector Strip (shown for Month / Year / Custom modes)
        if (state.rangeMode != AnalyticsRangeMode.DAILY) {
            val dateFmt = remember { DateTimeFormatter.ofPattern("yyyy/MM/dd") }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                when (state.rangeMode) {
                    AnalyticsRangeMode.MONTH, AnalyticsRangeMode.YEAR -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { viewModel.stepPeriod(-1) },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "上一周期")
                            }
                            Text(
                                text = if (state.rangeMode == AnalyticsRangeMode.MONTH) {
                                    "${state.yearMonth.year}年${state.yearMonth.monthValue}月"
                                } else {
                                    "${state.yearMonth.year}年"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            IconButton(
                                onClick = { viewModel.stepPeriod(1) },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "下一周期")
                            }
                        }
                    }
                    AnalyticsRangeMode.CUSTOM -> {
                        Surface(
                            onClick = { showCustomRangeDialog = true },
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CalendarMonth,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = "${state.customStartDate.format(dateFmt)} - ${state.customEndDate.format(dateFmt)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                    }
                    AnalyticsRangeMode.DAILY -> Unit
                }

                state.activeLedger?.let { ledger ->
                    Text(
                        text = ledger.name,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Card 1: Trend Bar Chart + 2x2 Summary Metrics (Yimu top card)
            item(key = "trend_card") {
                val trendTitle = when (state.rangeMode) {
                    AnalyticsRangeMode.DAILY -> "近${state.dailyWindowDays}日统计"
                    AnalyticsRangeMode.MONTH -> "本月每日统计"
                    AnalyticsRangeMode.YEAR -> "本年月度统计"
                    AnalyticsRangeMode.CUSTOM -> "区间收支统计"
                }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .then(
                                        if (state.rangeMode == AnalyticsRangeMode.DAILY) {
                                            Modifier.clickable { viewModel.toggleDailyWindow() }
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = trendTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                if (state.rangeMode == AnalyticsRangeMode.DAILY) {
                                    Icon(
                                        imageVector = Icons.Rounded.SwapHoriz,
                                        contentDescription = "切换近7日/近30日",
                                        modifier = Modifier.size(18.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }

                            CompactFlowToggle(
                                flowType = state.flowType,
                                onSelect = viewModel::setFlowType,
                            )
                        }

                        LabeledTrendBarChart(
                            buckets = state.trendBuckets,
                            barColor = activeColor,
                            chartHeight = 124.dp,
                        )

                        // Yimu-style 2x2 Totals & Daily/Monthly Averages Grid
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(modifier = Modifier.fillMaxWidth()) {
                                MetricInlineItem(
                                    label = "总支出",
                                    value = state.summary.totalExpense.format(
                                        state.summary.currencyCode,
                                        hideAmount = state.hideAmounts,
                                    ),
                                    modifier = Modifier.weight(1f),
                                )
                                MetricInlineItem(
                                    label = "${state.avgLabelPrefix}支出",
                                    value = state.avgExpense.format(
                                        state.summary.currencyCode,
                                        hideAmount = state.hideAmounts,
                                    ),
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Row(modifier = Modifier.fillMaxWidth()) {
                                MetricInlineItem(
                                    label = "总收入",
                                    value = state.summary.totalIncome.format(
                                        state.summary.currencyCode,
                                        hideAmount = state.hideAmounts,
                                    ),
                                    modifier = Modifier.weight(1f),
                                )
                                MetricInlineItem(
                                    label = "${state.avgLabelPrefix}收入",
                                    value = state.avgIncome.format(
                                        state.summary.currencyCode,
                                        hideAmount = state.hideAmounts,
                                    ),
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }

            // Card 2: Asset Summary / Category Breakdown Donut with Leader-Line Callouts
            item(key = "donut_card") {
                val isAssetMode = state.donutCardMode == DonutCardMode.ASSET
                val rawAssetItems = if (state.assetSliceFilter == AssetSliceFilter.TOTAL_ASSETS) {
                    state.assetAllocations
                } else {
                    state.liabilityAllocations
                }

                val donutSlices: List<DonutSlice> = if (isAssetMode) {
                    val filtered = if (filterSmallSlices) {
                        rawAssetItems.filter { it.ratio >= 0.01f }
                    } else {
                        rawAssetItems
                    }
                    filtered.map { item ->
                        val valText = if (donutShowPercent) {
                            String.format(Locale.US, "%.1f%%", item.ratio * 100f)
                        } else {
                            item.amount.format(
                                currencyCode = state.baseCurrency,
                                showSymbol = false,
                                hideAmount = state.hideAmounts,
                            )
                        }
                        DonutSlice(
                            id = "acc_${item.id}",
                            label = item.name,
                            valueText = valText,
                            ratio = item.ratio,
                            color = Color(item.colorArgb),
                        )
                    }
                } else {
                    val filtered = if (filterSmallSlices) {
                        state.categoryStats.filter { it.ratio >= 0.01f }
                    } else {
                        state.categoryStats
                    }
                    filtered.map { stat ->
                        val valText = if (donutShowPercent) {
                            String.format(Locale.US, "%.1f%%", stat.ratio * 100f)
                        } else {
                            stat.amount.format(
                                currencyCode = state.summary.currencyCode,
                                showSymbol = false,
                                hideAmount = state.hideAmounts,
                            )
                        }
                        DonutSlice(
                            id = "cat_${stat.categoryId}",
                            label = stat.categoryName,
                            valueText = valText,
                            ratio = stat.ratio,
                            color = Color(stat.colorArgb),
                        )
                    }
                }

                val centerLabel = when {
                    isAssetMode && donutShowPercent -> "资产占比"
                    isAssetMode -> "资产金额"
                    donutShowPercent -> "${state.flowType.displayNameZh}占比"
                    else -> "${state.flowType.displayNameZh}金额"
                }
                val centerTotalText = if (isAssetMode) {
                    val total = if (state.assetSliceFilter == AssetSliceFilter.TOTAL_ASSETS) {
                        state.totalAssets
                    } else {
                        state.totalLiabilities
                    }
                    total.format(state.baseCurrency, hideAmount = state.hideAmounts)
                } else {
                    val total = if (state.flowType == FlowType.EXPENSE) {
                        state.summary.totalExpense
                    } else {
                        state.summary.totalIncome
                    }
                    total.format(state.summary.currencyCode, hideAmount = state.hideAmounts)
                }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        // Card Header: left dropdown (资产汇总/分类占比), right dropdown (总资产/负资产 or 支出/收入)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Box {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { showDonutModeMenu = true }
                                        .padding(vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = state.donutCardMode.label,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = "切换视图",
                                        modifier = Modifier.size(18.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                DropdownMenu(
                                    expanded = showDonutModeMenu,
                                    onDismissRequest = { showDonutModeMenu = false },
                                ) {
                                    DonutCardMode.entries.forEach { mode ->
                                        DropdownMenuItem(
                                            text = { Text(mode.label) },
                                            onClick = {
                                                viewModel.setDonutCardMode(mode)
                                                showDonutModeMenu = false
                                            },
                                        )
                                    }
                                }
                            }

                            if (isAssetMode) {
                                Box {
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { showAssetFilterMenu = true }
                                            .padding(horizontal = 4.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = state.assetSliceFilter.label,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Icon(
                                            imageVector = Icons.Rounded.KeyboardArrowDown,
                                            contentDescription = "切换资产/负债",
                                            modifier = Modifier.size(16.dp),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = showAssetFilterMenu,
                                        onDismissRequest = { showAssetFilterMenu = false },
                                    ) {
                                        AssetSliceFilter.entries.forEach { filter ->
                                            DropdownMenuItem(
                                                text = { Text(filter.label) },
                                                onClick = {
                                                    viewModel.setAssetSliceFilter(filter)
                                                    showAssetFilterMenu = false
                                                },
                                            )
                                        }
                                    }
                                }
                            } else {
                                Text(
                                    text = "${state.flowType.displayNameZh}分类",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            viewModel.setFlowType(
                                                if (state.flowType == FlowType.EXPENSE) FlowType.INCOME else FlowType.EXPENSE,
                                            )
                                        }
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }

                        LeaderLineDonutChart(
                            slices = donutSlices,
                            centerLabel = centerLabel,
                            centerSubLabel = if (donutSlices.isEmpty()) "暂无数据" else centerTotalText,
                            onCenterClick = { donutShowPercent = !donutShowPercent },
                            chartHeight = 232.dp,
                            donutDiameter = 128.dp,
                            strokeWidth = 24.dp,
                        )

                        // Bottom controls: filter <1% checkbox + L2 detail link (exact Yimu footer)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.End,
                        ) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { filterSmallSlices = !filterSmallSlices }
                                    .padding(end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = filterSmallSlices,
                                    onCheckedChange = { filterSmallSlices = it },
                                    modifier = Modifier.size(32.dp),
                                )
                                Text(
                                    text = if (isAssetMode) "过滤占比小于1%的资产" else "过滤占比小于1%的分类",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            Text(
                                text = if (isAssetMode) "查看资产分布" else "查看分类排行",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.primary,
                                textDecoration = TextDecoration.Underline,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { showDistributionSheet = true }
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            }

            // Card 3: Budget Ratio Ring Card (Yimu third card, long budget table moved to L2 sheet)
            item(key = "budget_ring_card") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Box {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable(enabled = state.budgetProgressList.size > 1) {
                                            showBudgetSelectorMenu = true
                                        }
                                        .padding(vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = activeBudget?.let { "预算占比 · ${it.categoryName}" } ?: "预算占比",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (state.budgetProgressList.size > 1) {
                                        Icon(
                                            imageVector = Icons.Rounded.KeyboardArrowDown,
                                            contentDescription = "切换预算项",
                                            modifier = Modifier.size(18.dp),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                DropdownMenu(
                                    expanded = showBudgetSelectorMenu,
                                    onDismissRequest = { showBudgetSelectorMenu = false },
                                ) {
                                    state.budgetProgressList.forEachIndexed { idx, bp ->
                                        DropdownMenuItem(
                                            text = { Text("${bp.categoryName} (${bp.budget.period.displayNameZh})") },
                                            onClick = {
                                                selectedBudgetIndex = idx
                                                showBudgetSelectorMenu = false
                                            },
                                        )
                                    }
                                }
                            }

                            Text(
                                text = "查看详情 >",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { showBudgetSheet = true }
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                            )
                        }

                        if (activeBudget == null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                BudgetRingChart(
                                    progressRatio = 0f,
                                    ringColor = MaterialTheme.colorScheme.primary,
                                    centerPrimary = "未设置",
                                    centerSecondary = "月度预算",
                                    chartSize = 112.dp,
                                    strokeWidth = 14.dp,
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = "设置月度总预算或分类预算，自动追踪消费进度与结余滚存",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    FilledTonalButton(
                                        onClick = { showBudgetDialog = true },
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                    ) {
                                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("添加预算", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        } else {
                            val ringColor = when {
                                activeBudget.isOverBudget -> financeColors.expense
                                activeBudget.progressRatio > 0.8f -> Color(0xFFEF6C00)
                                else -> MaterialTheme.colorScheme.primary
                            }
                            val pct = (activeBudget.progressRatio * 100f).roundToInt()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(18.dp),
                            ) {
                                BudgetRingChart(
                                    progressRatio = activeBudget.progressRatio,
                                    ringColor = ringColor,
                                    centerPrimary = "$pct%",
                                    centerSecondary = if (activeBudget.isOverBudget) "已超支" else "已用预算",
                                    chartSize = 118.dp,
                                    strokeWidth = 15.dp,
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    BudgetStatRow(
                                        label = "预算总额",
                                        value = activeBudget.effectiveLimit.format(
                                            activeBudget.currencyCode,
                                            hideAmount = state.hideAmounts,
                                        ),
                                    )
                                    BudgetStatRow(
                                        label = "已支出",
                                        value = activeBudget.spent.format(
                                            activeBudget.currencyCode,
                                            hideAmount = state.hideAmounts,
                                        ),
                                    )
                                    BudgetStatRow(
                                        label = if (activeBudget.isOverBudget) "已超支" else "剩余可用",
                                        value = activeBudget.remaining.abs().format(
                                            activeBudget.currencyCode,
                                            hideAmount = state.hideAmounts,
                                        ),
                                        valueColor = if (activeBudget.isOverBudget) {
                                            financeColors.expense
                                        } else {
                                            financeColors.income
                                        },
                                    )
                                    if (activeBudget.rolloverCarry.isPositive) {
                                        Text(
                                            text = "含上月结余滚存 ${activeBudget.rolloverCarry.format(activeBudget.currencyCode, hideAmount = state.hideAmounts)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Card 4: Compact Top Categories Preview (in Month / Year / Custom when categories exist)
            if (state.rangeMode != AnalyticsRangeMode.DAILY && state.categoryStats.isNotEmpty()) {
                item(key = "top_categories_preview") {
                    val topItems = state.categoryStats.take(4)
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "${state.flowType.displayNameZh}分类排行",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "全部(${state.categoryStats.size}) >",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable {
                                            viewModel.setDonutCardMode(DonutCardMode.CATEGORY)
                                            showDistributionSheet = true
                                        }
                                        .padding(horizontal = 4.dp, vertical = 2.dp),
                                )
                            }

                            topItems.forEach { stat ->
                                CategoryRankRow(
                                    stat = stat,
                                    currencyCode = state.summary.currencyCode,
                                    hideAmounts = state.hideAmounts,
                                )
                            }
                        }
                    }
                }
            }

            // Card 5: Net Worth Historical Curve (if snapshots exist)
            if (state.netWorthSnapshots.isNotEmpty()) {
                item(key = "net_worth_curve") {
                    val latest = state.netWorthSnapshots.last()
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "净资产历史曲线",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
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
        }
    }

    // Level-2 Sheet 1: Full Asset Distribution or Category Ranking
    if (showDistributionSheet) {
        val isAsset = state.donutCardMode == DonutCardMode.ASSET
        ModalBottomSheet(
            onDismissRequest = { showDistributionSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (isAsset) "${state.assetSliceFilter.label}分布明细" else "${state.flowType.displayNameZh}分类完整排行",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = if (isAsset) {
                            val total = if (state.assetSliceFilter == AssetSliceFilter.TOTAL_ASSETS) {
                                state.totalAssets
                            } else {
                                state.totalLiabilities
                            }
                            total.format(state.baseCurrency, hideAmount = state.hideAmounts)
                        } else {
                            val total = if (state.flowType == FlowType.EXPENSE) {
                                state.summary.totalExpense
                            } else {
                                state.summary.totalIncome
                            }
                            total.format(state.summary.currencyCode, hideAmount = state.hideAmounts)
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                if (isAsset) {
                    val items = if (state.assetSliceFilter == AssetSliceFilter.TOTAL_ASSETS) {
                        state.assetAllocations
                    } else {
                        state.liabilityAllocations
                    }
                    if (items.isEmpty()) {
                        Text(
                            text = "暂无${state.assetSliceFilter.label}记录",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 24.dp),
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(bottom = 28.dp),
                        ) {
                            items(items, key = { it.id }) { item ->
                                AssetAllocationRow(
                                    item = item,
                                    currencyCode = state.baseCurrency,
                                    hideAmounts = state.hideAmounts,
                                )
                            }
                        }
                    }
                } else {
                    if (state.categoryStats.isEmpty()) {
                        Text(
                            text = "该周期暂无${state.flowType.displayNameZh}记录",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 24.dp),
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(bottom = 28.dp),
                        ) {
                            items(state.categoryStats, key = { it.categoryId }) { stat ->
                                CategoryRankRow(
                                    stat = stat,
                                    currencyCode = state.summary.currencyCode,
                                    hideAmounts = state.hideAmounts,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Level-2 Sheet 2: Hierarchical Budget Management
    if (showBudgetSheet) {
        ModalBottomSheet(
            onDismissRequest = { showBudgetSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "分级预算与超支预警",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    FilledTonalButton(
                        onClick = { showBudgetDialog = true },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("新增预算", style = MaterialTheme.typography.labelMedium)
                    }
                }

                if (state.budgetProgressList.isEmpty()) {
                    Text(
                        text = "暂未设置任何预算。点击右上角「新增预算」添加月度/年度总预算或分类预算（支持结余滚存）。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 20.dp),
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(bottom = 28.dp),
                    ) {
                        items(state.budgetProgressList, key = { it.budget.id }) { bp ->
                            val barColor = when {
                                bp.isOverBudget -> financeColors.expense
                                bp.progressRatio > 0.8f -> Color(0xFFEF6C00)
                                else -> MaterialTheme.colorScheme.primary
                            }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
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
                                            modifier = Modifier.size(28.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.DeleteOutline,
                                                contentDescription = "删除预算",
                                                modifier = Modifier.size(18.dp),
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

    if (showCustomRangeDialog) {
        CustomDateRangeDialog(
            initialStart = state.customStartDate,
            initialEnd = state.customEndDate,
            onDismiss = { showCustomRangeDialog = false },
            onApply = { start, end ->
                viewModel.setCustomRange(start, end)
                showCustomRangeDialog = false
            },
        )
    }
}

@Composable
private fun CompactFlowToggle(
    flowType: FlowType,
    onSelect: (FlowType) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
        Row(modifier = Modifier.padding(2.dp)) {
            FlowType.entries.forEach { flow ->
                val selected = flow == flowType
                Surface(
                    onClick = { onSelect(flow) },
                    shape = RoundedCornerShape(6.dp),
                    color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                ) {
                    Text(
                        text = flow.displayNameZh,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricInlineItem(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "$label：",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun BudgetStatRow(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = valueColor,
        )
    }
}

@Composable
private fun AssetAllocationRow(
    item: AssetAllocationItem,
    currencyCode: String,
    hideAmounts: Boolean,
) {
    val color = Color(item.colorArgb)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .clip(CircleShape)
                .background(color),
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${item.name} · ${item.groupName}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = item.amount.format(currencyCode, hideAmount = hideAmounts),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LinearProgressIndicator(
                    progress = { item.ratio.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .weight(1f)
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = color,
                )
                Text(
                    text = String.format(Locale.US, "%.1f%%", item.ratio * 100f),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun CategoryRankRow(
    stat: CategoryStat,
    currencyCode: String,
    hideAmounts: Boolean,
) {
    val color = Color(stat.colorArgb)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(color.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = IconRegistry.resolve(stat.categoryIcon),
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "${stat.categoryName} · ${stat.count}笔",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = stat.amount.format(currencyCode, hideAmount = hideAmounts),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LinearProgressIndicator(
                    progress = { stat.ratio.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .weight(1f)
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp)),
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomDateRangeDialog(
    initialStart: LocalDate,
    initialEnd: LocalDate,
    onDismiss: () -> Unit,
    onApply: (LocalDate, LocalDate) -> Unit,
) {
    val today = remember { LocalDate.now() }
    val fmt = remember { DateTimeFormatter.ofPattern("yyyy-MM-dd") }
    var start by remember { mutableStateOf(initialStart) }
    var end by remember { mutableStateOf(initialEnd) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("自定义统计区间") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("快捷区间", style = MaterialTheme.typography.labelMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val presets = listOf(
                        "近7天" to (today.minusDays(6) to today),
                        "近30天" to (today.minusDays(29) to today),
                        "近90天" to (today.minusDays(89) to today),
                        "本季度" to (LocalDate.of(today.year, ((today.monthValue - 1) / 3) * 3 + 1, 1) to today),
                        "今年以来" to (LocalDate.of(today.year, 1, 1) to today),
                    )
                    presets.forEach { (label, range) ->
                        FilterChip(
                            selected = start == range.first && end == range.second,
                            onClick = {
                                start = range.first
                                end = range.second
                            },
                            label = { Text(label) },
                        )
                    }
                }

                HorizontalDivider()

                DateStepperRow(
                    label = "开始日期",
                    dateText = start.format(fmt),
                    onStepDay = { delta -> start = start.plusDays(delta) },
                    onStepMonth = { delta -> start = start.plusMonths(delta) },
                )
                DateStepperRow(
                    label = "结束日期",
                    dateText = end.format(fmt),
                    onStepDay = { delta -> end = end.plusDays(delta) },
                    onStepMonth = { delta -> end = end.plusMonths(delta) },
                )
            }
        },
        confirmButton = {
            Button(onClick = { onApply(start, end) }) {
                Text("应用")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
private fun DateStepperRow(
    label: String,
    dateText: String,
    onStepDay: (Long) -> Unit,
    onStepMonth: (Long) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(dateText, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            TextButton(onClick = { onStepMonth(-1) }) { Text("-1月") }
            TextButton(onClick = { onStepDay(-1) }) { Text("-1天") }
            TextButton(onClick = { onStepDay(1) }) { Text("+1天") }
            TextButton(onClick = { onStepMonth(1) }) { Text("+1月") }
        }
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
