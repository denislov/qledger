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
import androidx.compose.ui.text.style.TextAlign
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
import com.qmgrjx.ledger.core.model.Ledger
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
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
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
    var showLedgerDialog by remember { mutableStateOf(false) }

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
                // 16dp, the same left edge as the period line and every card below. At 12dp
                // the selected pill poked out past the content grid.
                .padding(horizontal = 16.dp, vertical = 10.dp),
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
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 2.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                textAlign = TextAlign.Center,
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
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text("切换账本")
                                Text(
                                    text = state.activeLedger?.name ?: "默认账本",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        },
                        onClick = {
                            showOverflowMenu = false
                            showLedgerDialog = true
                        },
                    )
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(if (state.hideAmounts) "显示金额" else "隐藏金额")
                                Text(
                                    text = if (state.hideAmounts) "现在是 ****，点一下恢复正常" else "出门在外用，把金额都变成 ****",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                        onClick = {
                            viewModel.toggleHideAmounts()
                            showOverflowMenu = false
                        },
                    )
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text("预算管理")
                                Text(
                                    text = if (state.budgetProgressList.isEmpty()) "添加每月预算，花超了会提醒" else "查看 ${state.budgetProgressList.size} 项预算",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                        onClick = {
                            showOverflowMenu = false
                            showBudgetSheet = true
                        },
                    )
                }
            }
        }

        // Period stepper: month and year are the only modes that step a period.
        if (state.rangeMode == AnalyticsRangeMode.MONTH || state.rangeMode == AnalyticsRangeMode.YEAR) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = { viewModel.stepPeriod(-1) },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "上一个")
                }
                Text(
                    text = if (state.rangeMode == AnalyticsRangeMode.MONTH) {
                        "${state.yearMonth.year}年${state.yearMonth.monthValue}月"
                    } else {
                        "${state.yearMonth.year}年"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                IconButton(
                    onClick = { viewModel.stepPeriod(1) },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "下一个")
                }
            }
        }

        // Answers "which days do these numbers describe?", in every mode.
        PeriodEchoBar(
            startDate = state.periodStartDate,
            endDate = state.periodEndDate,
            transactionCount = state.periodTransactionCount,
            ledgerName = state.activeLedger?.name,
            onOpenCustomRange = { showCustomRangeDialog = true },
            showCustomHint = state.rangeMode == AnalyticsRangeMode.CUSTOM,
        )

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Card 1: Trend Bar Chart + 2x2 Summary Metrics (Yimu top card)
            item(key = "trend_card") {
                val trendTitle = when (state.rangeMode) {
                    AnalyticsRangeMode.DAILY -> "近${state.dailyWindowDays}日走势"
                    AnalyticsRangeMode.MONTH -> if (state.yearMonth == java.time.YearMonth.now()) {
                        "本月每日走势"
                    } else {
                        "${state.yearMonth.monthValue}月每日走势"
                    }
                    AnalyticsRangeMode.YEAR -> if (state.yearMonth.year == LocalDate.now().year) {
                        "本年月度走势"
                    } else {
                        "${state.yearMonth.year}年月度走势"
                    }
                    AnalyticsRangeMode.CUSTOM -> "区间走势"
                }
                val peakScaled = state.trendBuckets.maxOfOrNull { it.value } ?: 0L
                val hasTrendData = peakScaled > 0L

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
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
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
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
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

                        if (hasTrendData) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top,
                            ) {
                                ChartScaleRail(
                                    height = 124.dp,
                                    topText = scaleLabel(peakScaled, state.hideAmounts),
                                    midText = scaleLabel(peakScaled / 2L, state.hideAmounts),
                                    bottomText = "0",
                                )
                                Spacer(Modifier.width(8.dp))
                                LabeledTrendBarChart(
                                    buckets = state.trendBuckets,
                                    barColor = activeColor,
                                    chartHeight = 124.dp,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        } else {
                            CardEmptyHint(
                                headline = "这段时间还没有${state.flowType.displayNameZh}记录",
                                detail = if (state.rangeMode == AnalyticsRangeMode.DAILY) {
                                    "在「账目」里记一笔，走势图就会按天长出来。也可以点上面的标题，换成近 30 天看看。"
                                } else {
                                    "在「账目」里记一笔，走势图就会按天长出来。"
                                },
                            )
                        }

                        // Yimu-style 2x2 Totals & Daily/Monthly Averages Grid
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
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
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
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

                        if (donutSlices.isEmpty()) {
                            CardEmptyHint(
                                headline = if (isAssetMode) {
                                    if (state.assetSliceFilter == AssetSliceFilter.TOTAL_ASSETS) "还没有可以统计的资产" else "没有欠款，很好"
                                } else {
                                    "这段时间没有${state.flowType.displayNameZh}记录"
                                },
                                detail = if (isAssetMode) {
                                    if (state.assetSliceFilter == AssetSliceFilter.TOTAL_ASSETS) {
                                        "在「资产」里添加一张银行卡或钱包，金额会自动汇总到这里。"
                                    } else {
                                        "当信用卡或贷款有欠款时，会按比例列在这里。"
                                    }
                                } else {
                                    "在「账目」里记一笔带分类的${state.flowType.displayNameZh}，这里就会按分类拆分。"
                                },
                            )
                        } else {
                            LeaderLineDonutChart(
                                slices = donutSlices,
                                centerLabel = centerLabel,
                                centerSubLabel = centerTotalText,
                                onCenterClick = { donutShowPercent = !donutShowPercent },
                                // Modest inset so the outermost leader label never lands on the card
                                // edge. The chart's own clamp (edgePadding) does the real work; this adds
                                // a little and needs to stay small so the two do not over-indent the labels.
                                modifier = Modifier.padding(horizontal = 4.dp),
                                chartHeight = 232.dp,
                                donutDiameter = 128.dp,
                                strokeWidth = 24.dp,
                            )
                        }

                        // Bottom controls: filter <1% checkbox + L2 detail link (exact Yimu footer)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(enabled = donutSlices.isNotEmpty()) { filterSmallSlices = !filterSmallSlices }
                                    .padding(end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = filterSmallSlices,
                                    onCheckedChange = { filterSmallSlices = it },
                                    enabled = donutSlices.isNotEmpty(),
                                    modifier = Modifier.size(32.dp),
                                )
                                Text(
                                    text = if (isAssetMode) "隐藏占比不足 1% 的资产" else "隐藏占比不足 1% 的分类",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                            }

                            Text(
                                text = if (isAssetMode) "查看资产分布" else "查看分类排行",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.primary,
                                textDecoration = TextDecoration.Underline,
                                maxLines = 1,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable {
                                        showDistributionSheet = true
                                    }
                                    .padding(horizontal = 4.dp, vertical = 6.dp),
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
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                Column {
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
                                            text = "预算",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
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
                                    if (activeBudget != null) {
                                        Text(
                                            text = "${activeBudget.categoryName} · ${activeBudget.budget.period.displayNameZh}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                DropdownMenu(
                                    expanded = showBudgetSelectorMenu,
                                    onDismissRequest = { showBudgetSelectorMenu = false },
                                ) {
                                    state.budgetProgressList.forEachIndexed { idx, bp ->
                                        DropdownMenuItem(
                                            text = { Text("${bp.categoryName} · ${bp.budget.period.displayNameZh}") },
                                            trailingIcon = if (idx == selectedBudgetIndex) {
                                                { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                            } else null,
                                            onClick = {
                                                selectedBudgetIndex = idx
                                                showBudgetSelectorMenu = false
                                            },
                                        )
                                    }
                                }
                            }

                            Text(
                                text = "查看详情 →",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { showBudgetSheet = true }
                                    .padding(horizontal = 4.dp, vertical = 6.dp),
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
                                    centerSecondary = "预算",
                                    chartSize = 112.dp,
                                    strokeWidth = 14.dp,
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = "还没设置预算。设个月度上限，花超了会提醒你。",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    FilledTonalButton(
                                        onClick = { showBudgetDialog = true },
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                    ) {
                                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("设置预算", style = MaterialTheme.typography.labelMedium)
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

            // Card 4: Compact Top Categories Preview (in Month / Year / Custom)
            if (state.rangeMode != AnalyticsRangeMode.DAILY) {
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
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (state.categoryStats.isNotEmpty()) {
                                    Text(
                                        text = "全部 ${state.categoryStats.size} 项 →",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable {
                                                viewModel.setDonutCardMode(DonutCardMode.CATEGORY)
                                                showDistributionSheet = true
                                            }
                                            .padding(horizontal = 4.dp, vertical = 6.dp),
                                    )
                                }
                            }

                            if (topItems.isEmpty()) {
                                CardEmptyHint(
                                    headline = "这段时间没有分类数据",
                                    detail = "记一笔并选好分类后，这里会按金额排出前几名，一眼看出钱主要花在哪。",
                                )
                            } else {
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
            }

            // Card 5: Net Worth Historical Curve
            item(key = "net_worth_curve") {
                val snapshots = state.netWorthSnapshots
                val latest = snapshots.lastOrNull()
                val distinctDays = snapshots.map { it.dateEpochDay }.distinct().size
                val enoughHistory = distinctDays >= 4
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
                                text = "净资产历史",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                            )
                            latest?.let {
                                Text(
                                    text = it.netWorth.format(it.currencyCode, hideAmount = state.hideAmounts),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = financeColors.income,
                                    maxLines = 1,
                                )
                            }
                        }

                        when {
                            snapshots.isEmpty() -> CardEmptyHint(
                                headline = "还没有净资产记录",
                                detail = "净资产是「所有资产 减去 所有欠款」。在「资产」里录入账户后，从明天起每天会自动留一个点。",
                            )
                            !enoughHistory -> {
                                CardEmptyHint(
                                    headline = "目前只有 $distinctDays 天的记录",
                                    detail = "至少要有几天的数据才看得出涨跌。每天打开一次清账就会自动记一个点，过几天再来看这条曲线。",
                                )
                            }
                            else -> {
                                val maxScaled = snapshots.maxOf { it.netWorth.scaled }
                                val minScaled = snapshots.minOf { it.netWorth.scaled }
                                val currency = latest?.currencyCode ?: state.baseCurrency
                                val first = snapshots.first()
                                val change = (latest?.netWorth ?: Money.ZERO) - first.netWorth
                                // A swing worth under 1% of the balance cannot be seen at phone
                                // size: drawing it means drawing a straight rule, which reads as a
                                // broken chart rather than as "nothing moved". Say it in words
                                // instead of faking a curve.
                                val swingScaled = maxScaled - minScaled
                                val onePercent = kotlin.math.abs(maxScaled)
                                    .coerceAtLeast(kotlin.math.abs(minScaled)) / 100L
                                val flatCeiling = onePercent.coerceAtLeast(Money.FACTOR)
                                if (swingScaled <= flatCeiling) {
                                    CardEmptyHint(
                                        headline = "这段时间净资产基本没变",
                                        detail = if (state.hideAmounts) {
                                            "最高和最低只差一点点，画成曲线也是一条直线，所以这里不画了。共 $distinctDays 天。"
                                        } else {
                                            buildString {
                                                append("最高 ")
                                                append(Money(maxScaled).format(currency))
                                                append("，最低 ")
                                                append(Money(minScaled).format(currency))
                                                append("，两头的差距小到在手机上画不出来，画成曲线也是一条直线，所以这里不画。")
                                                append("等哪天变化明显了，曲线会自己回来。共 $distinctDays 天。")
                                            }
                                        },
                                    )
                                } else {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.Top,
                                    ) {
                                        ChartScaleRail(
                                            height = 148.dp,
                                            topText = scaleLabel(maxScaled, state.hideAmounts),
                                            midText = scaleLabel((maxScaled + minScaled) / 2L, state.hideAmounts),
                                            bottomText = scaleLabel(minScaled, state.hideAmounts),
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Box(modifier = Modifier.weight(1f)) {
                                            NetWorthLineChart(
                                                snapshots = snapshots,
                                                lineColor = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                    }
                                    Text(
                                        text = buildString {
                                            append("这段时间")
                                            append(if (change.isNegative) "减少" else "增加")
                                            append(change.abs().format(currency, hideAmount = state.hideAmounts))
                                            append("，共 $distinctDays 天")
                                        },
                                        style = MaterialTheme.typography.labelMedium,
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

    // Level-2 Sheet 1: Full Asset Distribution or Category Ranking
    if (showDistributionSheet) {
        val isAsset = state.donutCardMode == DonutCardMode.ASSET
        ModalBottomSheet(
            onDismissRequest = { showDistributionSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            // One scrolling list: header, summary and rows travel together, so the sheet
            // never strands a header above a clipped list.
            val assetItems = if (isAsset) {
                if (state.assetSliceFilter == AssetSliceFilter.TOTAL_ASSETS) state.assetAllocations else state.liabilityAllocations
            } else {
                emptyList()
            }
            val statItems = if (isAsset) emptyList() else state.categoryStats
            val totalText = if (isAsset) {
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
            val rowCount = if (isAsset) assetItems.size else statItems.size

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp),
            ) {
                item(key = "sheet_header") {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = if (isAsset) "${state.assetSliceFilter.label}明细" else "${state.flowType.displayNameZh}分类排行",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "合计 $totalText",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }

                if (rowCount == 0) {
                    item(key = "sheet_empty") {
                        if (isAsset) {
                            SheetEmptyHint(
                                headline = if (state.assetSliceFilter == AssetSliceFilter.TOTAL_ASSETS) {
                                    "还没有可以统计的资产"
                                } else {
                                    "没有欠款，很好"
                                },
                                detail = if (state.assetSliceFilter == AssetSliceFilter.TOTAL_ASSETS) {
                                    "在「资产」里添加银行卡、钱包或投资账户，这里会按金额从大到小排好。"
                                } else {
                                    "信用卡或贷款有欠款时，会按欠款金额列在这里。"
                                },
                            )
                        } else {
                            SheetEmptyHint(
                                headline = "这段时间没有${state.flowType.displayNameZh}记录",
                                detail = "在「账目」里记一笔并选好分类，这里会按金额排出完整名次。",
                            )
                        }
                    }
                } else {
                    item(key = "sheet_summary") {
                        if (isAsset) {
                            val largest = assetItems.maxByOrNull { it.amount.scaled }
                            SheetSummaryBlock(
                                facts = listOf(
                                    "共几项" to "${assetItems.size} 项",
                                    "最多的一项" to (
                                        largest?.let { "${it.name} ${it.amount.format(state.baseCurrency, hideAmount = state.hideAmounts)}" }
                                            ?: "—"
                                        ),
                                    "统计范围" to "截至今天（${LocalDate.now().format(sheetDateFmt)}）的余额",
                                ),
                            )
                        } else {
                            val largest = statItems.firstOrNull()
                            val coveredCount = statItems.sumOf { it.count }
                            SheetSummaryBlock(
                                facts = listOf(
                                    "共几项" to "${statItems.size} 项（${coveredCount} 笔）",
                                    "最多的一项" to (
                                        largest?.let { "${it.categoryName} ${it.amount.format(state.summary.currencyCode, hideAmount = state.hideAmounts)}" }
                                            ?: "—"
                                        ),
                                    "统计范围" to periodText(
                                        state.periodStartDate,
                                        state.periodEndDate,
                                        sheetDateFmt,
                                    ),
                                ),
                            )
                        }
                    }

                    if (isAsset) {
                        items(assetItems, key = { it.id }) { item ->
                            AssetAllocationRow(
                                item = item,
                                currencyCode = state.baseCurrency,
                                hideAmounts = state.hideAmounts,
                            )
                        }
                    } else {
                        items(statItems, key = { it.categoryId }) { stat ->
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

    // Level-2 Sheet 2: Hierarchical Budget Management
    if (showBudgetSheet) {
        ModalBottomSheet(
            onDismissRequest = { showBudgetSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp),
            ) {
                item(key = "budget_header") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "预算管理",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "每月花多少、还剩多少，都在这里",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        FilledTonalButton(
                            onClick = { showBudgetDialog = true },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("新增", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                if (state.budgetProgressList.isEmpty()) {
                    item(key = "budget_empty") {
                        SheetEmptyHint(
                            headline = "还没有设置预算",
                            detail = "给每月花费定一个上限（可以只管某个分类，也可以管整个账本），花超了这里会变成红色提醒。",
                        )
                    }
                } else {
                    item(key = "budget_summary") {
                        val overCount = state.budgetProgressList.count { it.isOverBudget }
                        val topUsed = state.budgetProgressList.maxByOrNull { it.progressRatio }
                        SheetSummaryBlock(
                            facts = listOf(
                                "共几项" to "${state.budgetProgressList.size} 项预算",
                                "最多的一项" to (
                                    topUsed?.let {
                                        "${it.categoryName} 已用 ${(it.progressRatio * 100f).roundToInt()}%" +
                                            if (it.isOverBudget) "（已超支）" else ""
                                    } ?: "—"
                                    ),
                                "统计范围" to periodText(
                                    state.budgetRangeStart,
                                    state.budgetRangeEnd,
                                    sheetDateFmt,
                                ),
                            ),
                            footnote = if (overCount > 0) "有 $overCount 项已经花超了。" else null,
                        )
                    }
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
                                    ) {
                                        Text(
                                            text = bp.categoryName,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        IconButton(
                                            onClick = { viewModel.deleteBudget(bp.budget.id) },
                                            modifier = Modifier.size(28.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.DeleteOutline,
                                                contentDescription = "删除这项预算",
                                                modifier = Modifier.size(18.dp),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    // Badges wrap instead of pushing the name off the row.
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = bp.budget.period.displayNameZh,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        if (bp.rolloverCarry.isPositive) {
                                            Text(
                                                text = "含上月剩余 ${bp.rolloverCarry.format(bp.currencyCode, hideAmount = state.hideAmounts)}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                        if (bp.isOverBudget) {
                                            Text(
                                                text = "已超支",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = financeColors.expense,
                                                fontWeight = FontWeight.Bold,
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
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "已用 ${bp.spent.format(bp.currencyCode, hideAmount = state.hideAmounts)} / ${bp.effectiveLimit.format(bp.currencyCode, hideAmount = state.hideAmounts)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Text(
                                            text = if (bp.isOverBudget) {
                                                "超支 ${bp.remaining.abs().format(bp.currencyCode, hideAmount = state.hideAmounts)}"
                                            } else {
                                                "剩余 ${bp.remaining.format(bp.currencyCode, hideAmount = state.hideAmounts)}"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (bp.isOverBudget) financeColors.expense else MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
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

    if (showLedgerDialog) {
        LedgerPickerDialog(
            ledgers = state.ledgers,
            activeLedgerId = state.activeLedger?.id,
            onDismiss = { showLedgerDialog = false },
            onSelect = { id ->
                viewModel.selectLedger(id)
                showLedgerDialog = false
            },
        )
    }
}

private val sheetDateFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy/MM/dd")

/** "2024/05/01 至 2024/05/31（共 31 天）" — the one phrasing used wherever a range is named. */
private fun periodText(start: LocalDate, end: LocalDate, fmt: DateTimeFormatter): String {
    val fullMonth = start.dayOfMonth == 1 && start.year == end.year && start.month == end.month &&
        end == start.withDayOfMonth(start.lengthOfMonth())
    val fullYear = start.monthValue == 1 && start.dayOfMonth == 1 &&
        end.monthValue == 12 && end.dayOfMonth == 31 && start.year == end.year
    val days = ChronoUnit.DAYS.between(start, end) + 1
    return when {
        fullYear -> "${start.year}年全年"
        fullMonth -> "${start.year}年${start.monthValue}月"
        days <= 1L -> "${start.format(fmt)}（当天）"
        else -> "${start.format(fmt)} 至 ${end.format(fmt)}（共 $days 天）"
    }
}

/**
 * Short scale label for a chart rail. "1.2万" fits on a phone where "12,345.00" would be cut off.
 */
private fun scaleLabel(scaled: Long, hideAmounts: Boolean): String {
    if (hideAmounts) return "****"
    val major = kotlin.math.abs(scaled).toDouble() / Money.FACTOR.toDouble()
    val sign = if (scaled < 0) "-" else ""
    return when {
        major < 10_000.0 -> String.format(Locale.US, "%s%,.0f", sign, major)
        major < 100_000_000.0 -> String.format(Locale.US, "%s%.1f万", sign, major / 10_000.0)
        else -> String.format(Locale.US, "%s%.2f亿", sign, major / 100_000_000.0)
    }
}

/**
 * One quiet line above the cards stating which days the numbers below describe.
 * Without it a user who picked a range cannot tell what they are looking at.
 */
@Composable
private fun PeriodEchoBar(
    startDate: LocalDate,
    endDate: LocalDate,
    transactionCount: Int,
    ledgerName: String?,
    onOpenCustomRange: () -> Unit,
    showCustomHint: Boolean,
) {
    val fmt = remember { DateTimeFormatter.ofPattern("yyyy/MM/dd") }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.CalendarMonth,
            contentDescription = null,
            modifier = Modifier.size(14.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = buildString {
                ledgerName?.takeIf { it.isNotBlank() }?.let { append("$it · ") }
                append(periodText(startDate, endDate, fmt))
                if (transactionCount > 0) append(" · $transactionCount 笔") else append(" · 没有记录")
            },
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            modifier = Modifier.weight(1f),
        )
        if (showCustomHint) {
            Text(
                text = "改区间",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onOpenCustomRange)
                    .padding(horizontal = 4.dp, vertical = 4.dp),
            )
        }
    }
}

/**
 * Left rail of value labels for a chart that draws its own canvas but no scale.
 * A bar height or a slope means nothing to a user without one.
 */
@Composable
private fun ChartScaleRail(
    height: androidx.compose.ui.unit.Dp,
    topText: String,
    midText: String?,
    bottomText: String,
) {
    Column(
        modifier = Modifier
            .height(height)
            .width(52.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.End,
    ) {
        Text(
            text = topText,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (midText != null) {
            Text(
                text = midText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = bottomText,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A sentence plus the next step, in place of a blank card body. */
@Composable
private fun CardEmptyHint(
    headline: String,
    detail: String,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = headline,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** At-a-glance block above a long sheet list: how many, which is biggest, over what dates. */
@Composable
private fun SheetSummaryBlock(
    facts: List<Pair<String, String>>,
    footnote: String? = null,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            facts.forEach { (label, value) ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = value,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            footnote?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun SheetEmptyHint(headline: String, detail: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = headline,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
        )
        Text(
            text = detail,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Which ledger the numbers come from — a plain list, not a nested menu. */
@Composable
private fun LedgerPickerDialog(
    ledgers: List<Ledger>,
    activeLedgerId: Long?,
    onDismiss: () -> Unit,
    onSelect: (Long) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("切换账本") },
        text = {
            if (ledgers.isEmpty()) {
                Text("还没有账本。在「我的 → 账本管理」里新建一个，就能分开记两本账。")
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "下面的统计只统计选中的账本。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    ledgers.forEach { ledger ->
                        val selected = ledger.id == activeLedgerId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onSelect(ledger.id) }
                                .padding(vertical = 10.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = ledger.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier.weight(1f),
                            )
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "当前账本",
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        },
    )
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
    // Label above the number, not beside it: at a large system font a side-by-side pair
    // squeezes the amount until the last digits are cut off.
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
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
            maxLines = 1,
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
                    maxLines = 1,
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
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${stat.categoryName} · ${stat.count}笔",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = stat.amount.format(currencyCode, hideAmount = hideAmounts),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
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
        title = { Text("选择统计区间") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "快捷区间",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val presets = listOf(
                        "近 7 天" to (today.minusDays(6) to today),
                        "近 30 天" to (today.minusDays(29) to today),
                        "近 90 天" to (today.minusDays(89) to today),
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
                            label = { Text(label, maxLines = 1) },
                        )
                    }
                }

                HorizontalDivider()

                Text(
                    text = "也可以手动调。开始不能晚于结束，也不能选到今天以后。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                DateStepperRow(
                    label = "开始日期",
                    dateText = start.format(fmt),
                    onStepDay = { delta -> start = start.plusDays(delta).coerceAtMost(end) },
                    onStepMonth = { delta -> start = start.plusMonths(delta).coerceAtMost(end) },
                )
                DateStepperRow(
                    label = "结束日期",
                    dateText = end.format(fmt),
                    onStepDay = { delta -> end = end.plusDays(delta).coerceIn(start, today) },
                    onStepMonth = { delta -> end = end.plusMonths(delta).coerceIn(start, today) },
                )

                // Echo before applying, so the user never has to guess what they picked.
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "将统计",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "${start.format(fmt)} 至 ${end.format(fmt)}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "共 ${ChronoUnit.DAYS.between(start, end) + 1} 天",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onApply(start, end) }) {
                Text("按这个区间统计")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DateStepperRow(
    label: String,
    dateText: String,
    onStepDay: (Long) -> Unit,
    onStepMonth: (Long) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(dateText, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        }
        // Wrap, not a single squeezed row: four text buttons side by side clip their last
        // label at a large system font.
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            TextButton(onClick = { onStepMonth(-1) }) { Text("−1 月") }
            TextButton(onClick = { onStepDay(-1) }) { Text("−1 天") }
            TextButton(onClick = { onStepDay(1) }) { Text("+1 天") }
            TextButton(onClick = { onStepMonth(1) }) { Text("+1 月") }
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
                    label = { Text("每月上限（$currencyCode）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (period == BudgetPeriod.MONTHLY) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("用不完的钱留到下个月", style = MaterialTheme.typography.bodyMedium)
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
