package com.qmgrjx.ledger.feature.ledger

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.TransactionDetail
import com.qmgrjx.ledger.core.model.TransactionType
import com.qmgrjx.ledger.core.ui.components.IconRegistry
import com.qmgrjx.ledger.core.ui.theme.LocalFinanceColors
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LedgerScreen(
    onEditTransaction: (Long) -> Unit,
    onAddTransaction: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: LedgerViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showLedgerMenu by remember { mutableStateOf(false) }
    var showSearchBar by remember { mutableStateOf(false) }

    val hasAnything = state.dayGroups.isNotEmpty()

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Box {
                    Surface(
                        onClick = { showLedgerMenu = true },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = state.activeLedger?.name ?: "日常账本",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (state.activeLedger?.isIsolatedAssets == true) {
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "独立",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(MaterialTheme.colorScheme.primaryContainer)
                                        .padding(horizontal = 5.dp, vertical = 1.dp),
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.ExpandMore,
                                contentDescription = "切换账本",
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = showLedgerMenu,
                        onDismissRequest = { showLedgerMenu = false },
                    ) {
                        state.allLedgers.forEach { ledger ->
                            DropdownMenuItem(
                                text = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(ledger.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (ledger.isIsolatedAssets) {
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                text = "独立核算",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                    }
                                },
                                onClick = {
                                    viewModel.selectLedger(ledger.id)
                                    showLedgerMenu = false
                                },
                            )
                        }
                    }
                }
            },
            actions = {
                IconButton(onClick = {
                    showSearchBar = !showSearchBar
                    if (!showSearchBar) viewModel.clearSearch()
                }) {
                    Icon(
                        imageVector = if (showSearchBar) Icons.Rounded.Close else Icons.Rounded.Search,
                        contentDescription = if (showSearchBar) "关闭搜索" else "搜索",
                    )
                }
                IconButton(onClick = viewModel::toggleCalendarView) {
                    Icon(
                        imageVector = if (state.isCalendarView) Icons.AutoMirrored.Rounded.FormatListBulleted else Icons.Rounded.CalendarMonth,
                        contentDescription = if (state.isCalendarView) "切成列表" else "日历视图",
                    )
                }
                IconButton(onClick = viewModel::toggleHideAmounts) {
                    Icon(
                        imageVector = if (state.hideAmounts) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = if (state.hideAmounts) "显示金额" else "隐藏金额",
                    )
                }
            },
        )

        if (showSearchBar) {
            SearchBarRow(
                value = state.searchQuery,
                onValueChange = viewModel::updateSearchQuery,
                onClear = viewModel::clearSearch,
                onClose = {
                    viewModel.clearSearch()
                    showSearchBar = false
                },
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.isSearching) {
                item(key = "search_summary") {
                    SearchSummaryCard(
                        query = state.searchQuery,
                        matchCount = state.recordCount,
                        summary = state.summary,
                        hideAmounts = state.hideAmounts,
                        onClear = viewModel::clearSearch,
                    )
                }
            } else {
                item(key = "hero_summary") {
                    MonthSummaryCard(
                        yearMonth = state.yearMonth,
                        summary = state.summary,
                        recordCount = state.monthRecordCount,
                        hideAmounts = state.hideAmounts,
                        onPreviousMonth = viewModel::previousMonth,
                        onNextMonth = viewModel::nextMonth,
                    )
                }

                item(key = "quick_add_bar") {
                    Button(
                        onClick = onAddTransaction,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("记一笔", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    }
                }

                if (state.isCalendarView) {
                    item(key = "calendar_grid") {
                        MonthCalendarCard(
                            yearMonth = state.yearMonth,
                            dayGroups = state.calendarDayGroups,
                            selectedDay = state.selectedCalendarDay,
                            hideAmounts = state.hideAmounts,
                            onSelectDay = viewModel::selectCalendarDay,
                        )
                    }
                    state.selectedDayGroup?.let { group ->
                        item(key = "selected_day_${group.date.dayOfMonth}") {
                            SelectedDayBar(
                                path = "${group.date.monthValue}月${group.date.dayOfMonth}日",
                                count = group.items.size,
                                onShowWholeMonth = viewModel::clearCalendarDay,
                            )
                        }
                    }
                }
            }

            if (!hasAnything) {
                item(key = "empty") {
                    if (state.isSearching) {
                        SearchEmptyState(
                            query = state.searchQuery,
                            onClearSearch = viewModel::clearSearch,
                            onAddTransaction = onAddTransaction,
                        )
                    } else {
                        MonthEmptyState(
                            yearMonth = state.yearMonth,
                            isCalendarView = state.isCalendarView && state.selectedCalendarDay != null,
                            onAddTransaction = onAddTransaction,
                            onShowWholeMonth = viewModel::clearCalendarDay,
                        )
                    }
                }
            } else {
                items(
                    items = state.dayGroups,
                    key = { it.date.toEpochDay() },
                ) { group ->
                    DayTransactionCard(
                        group = group,
                        currencyCode = state.summary.currencyCode,
                        hideAmounts = state.hideAmounts,
                        onClickItem = onEditTransaction,
                    )
                }

                // A month with one or two records leaves a lot of blank space that reads as a
                // rendering fault. Fill it with something worth saying instead. Never during a
                // search, where a low count means "few matches", not "few records".
                if (!state.isSearching && state.recordCount in 1..4) {
                    item(key = "thin_month_hint") {
                        ThinMonthHint(
                            count = state.recordCount,
                            onAddTransaction = onAddTransaction,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchBarRow(
    value: String,
    onValueChange: (String) -> Unit,
    onClear: () -> Unit,
    onClose: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = { Text("搜分类、商家、备注或标签", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            leadingIcon = {
                Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
            },
            trailingIcon = {
                if (value.isNotEmpty()) {
                    IconButton(onClick = onClear) {
                        Icon(Icons.Rounded.Close, contentDescription = "清空关键词", modifier = Modifier.size(18.dp))
                    }
                }
            },
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onClose) {
            Text("取消")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchSummaryCard(
    query: String,
    matchCount: Int,
    summary: com.qmgrjx.ledger.core.model.PeriodSummary,
    hideAmounts: Boolean,
    onClear: () -> Unit,
) {
    val financeColors = LocalFinanceColors.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = if (matchCount > 0) "「$query」找到 $matchCount 笔" else "「$query」没有找到",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (matchCount > 0) "结果包含所有月份的记录，点任意一条可以修改。" else "换一个词试试，比如商店名或分类名。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (matchCount > 0) {
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "收入合计 ${summary.totalIncome.format(summary.currencyCode, hideAmount = hideAmounts)}",
                        style = MaterialTheme.typography.labelLarge,
                        color = financeColors.income,
                    )
                    Text(
                        text = "支出合计 ${summary.totalExpense.format(summary.currencyCode, hideAmount = hideAmounts)}",
                        style = MaterialTheme.typography.labelLarge,
                        color = financeColors.expense,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            FilledTonalButton(
                onClick = onClear,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (matchCount > 0) "退出搜索，看本月明细" else "清除关键词")
            }
        }
    }
}

@Composable
private fun MonthSummaryCard(
    yearMonth: YearMonth,
    summary: com.qmgrjx.ledger.core.model.PeriodSummary,
    recordCount: Int,
    hideAmounts: Boolean,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
) {
    val financeColors = LocalFinanceColors.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                    ),
                ),
            )
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        Column {
            // Month stepper gets its own line so nothing is squeezed at larger text sizes.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onPreviousMonth, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "上月", modifier = Modifier.size(20.dp))
                    }
                    Text(
                        text = "${yearMonth.year}年${yearMonth.monthValue}月",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                    IconButton(onClick = onNextMonth, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "下月", modifier = Modifier.size(20.dp))
                    }
                }
                Text(
                    text = if (recordCount > 0) "共 $recordCount 笔" else "还没有记录",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }

            Spacer(Modifier.height(8.dp))
            Text(
                text = "本月支出",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = summary.totalExpense.format(summary.currencyCode, hideAmount = hideAmounts),
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            Spacer(Modifier.height(12.dp))
            // Stacked rather than side-by-side: two long numbers in two columns cannot both
            // fit at font_scale 1.3 without one of them being clipped.
            StatLine(
                label = "本月收入",
                value = summary.totalIncome.format(summary.currencyCode, hideAmount = hideAmounts),
                valueColor = financeColors.income,
            )
            Spacer(Modifier.height(6.dp))
            StatLine(
                label = "本月结余",
                value = summary.netFlow.format(summary.currencyCode, showSign = true, hideAmount = hideAmounts),
                valueColor = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun Dot(color: Color) {
    Box(
        modifier = Modifier
            .size(4.dp)
            .clip(CircleShape)
            .background(color),
    )
}

@Composable
private fun StatLine(
    label: String,
    value: String,
    valueColor: Color,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun MonthCalendarCard(
    yearMonth: YearMonth,
    dayGroups: List<DayTransactionGroup>,
    selectedDay: Int?,
    hideAmounts: Boolean,
    onSelectDay: (Int) -> Unit,
) {
    val byDay = remember(dayGroups) { dayGroups.associateBy { it.date.dayOfMonth } }
    val firstDayOfWeek = yearMonth.atDay(1).dayOfWeek.value % 7 // Sun = 0
    val daysInMonth = yearMonth.lengthOfMonth()
    val financeColors = LocalFinanceColors.current
    val today = remember(yearMonth) {
        val now = java.time.LocalDate.now()
        if (YearMonth.from(now) == yearMonth) now.dayOfMonth else null
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = if (selectedDay == null) "点一天，只看那一天的账" else "正在看 $selectedDay 日 · 再点一下取消",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
            )
            Row(modifier = Modifier.fillMaxWidth()) {
                listOf("日", "一", "二", "三", "四", "五", "六").forEach { d ->
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        Text(
                            text = d,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))

            val totalCells = firstDayOfWeek + daysInMonth
            val rows = (totalCells + 6) / 7
            for (r in 0 until rows) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    for (c in 0 until 7) {
                        val cellIndex = r * 7 + c
                        val day = cellIndex - firstDayOfWeek + 1
                        if (day in 1..daysInMonth) {
                            val group = byDay[day]
                            val isSelected = selectedDay == day
                            val hasRecords = group != null
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(0.95f)
                                    .padding(2.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        when {
                                            isSelected -> MaterialTheme.colorScheme.primaryContainer
                                            hasRecords -> MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f)
                                            else -> Color.Transparent
                                        },
                                    )
                                    .border(
                                        width = if (isSelected) 1.5.dp else if (day == today) 1.dp else 0.dp,
                                        color = when {
                                            isSelected -> MaterialTheme.colorScheme.primary
                                            day == today -> MaterialTheme.colorScheme.outline
                                            else -> Color.Transparent
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                    )
                                    .clickable { onSelectDay(day) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                ) {
                                    Text(
                                        text = day.toString(),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = if (hasRecords || isSelected) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 1,
                                        color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                                        else MaterialTheme.colorScheme.onSurface,
                                    )
                                    // Dots instead of tiny amounts: a number inside a cell this
                                    // small is unreadable, and at larger text sizes it clips.
                                    if (group != null) {
                                        Spacer(Modifier.height(3.dp))
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            if (group.expenseTotal.isPositive) {
                                                Dot(if (hideAmounts) MaterialTheme.colorScheme.outline else financeColors.expense)
                                            }
                                            if (group.incomeTotal.isPositive) {
                                                Dot(if (hideAmounts) MaterialTheme.colorScheme.outline else financeColors.income)
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectedDayBar(
    path: String,
    count: Int,
    onShowWholeMonth: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.CalendarMonth,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (count > 0) "只看 $path · $count 笔" else "只看 $path",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            TextButton(onClick = onShowWholeMonth) {
                Text("看整月")
            }
        }
    }
}

@Composable
private fun MonthEmptyState(
    yearMonth: YearMonth,
    isCalendarView: Boolean,
    onAddTransaction: () -> Unit,
    onShowWholeMonth: () -> Unit,
) {
    EmptyStateContainer(
        icon = Icons.AutoMirrored.Rounded.ReceiptLong,
        title = if (isCalendarView) "这一天还没有账" else "${yearMonth.monthValue}月还没有账",
        body = if (isCalendarView) {
            "换一天看看，或者把这一天的花销记下来。"
        } else {
            "第一次记账只要三步：填金额、选分类、点保存。"
        },
        primaryLabel = "记一笔",
        onPrimary = onAddTransaction,
        secondaryLabel = if (isCalendarView) "看整月" else null,
        onSecondary = onShowWholeMonth,
    )
}

@Composable
private fun SearchEmptyState(
    query: String,
    onClearSearch: () -> Unit,
    onAddTransaction: () -> Unit,
) {
    EmptyStateContainer(
        icon = Icons.Rounded.SearchOff,
        title = "没有找到「$query」",
        body = "可能拼写不一样，或者在别的账本里。试试少输几个字，比如只输商店名。",
        primaryLabel = "清除关键词，看本月明细",
        onPrimary = onClearSearch,
        secondaryLabel = "记一笔新的",
        onSecondary = onAddTransaction,
    )
}

@Composable
private fun EmptyStateContainer(
    icon: ImageVector,
    title: String,
    body: String,
    primaryLabel: String,
    onPrimary: () -> Unit,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(26.dp),
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = onPrimary,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp),
            ) {
                Text(primaryLabel, fontWeight = FontWeight.SemiBold)
            }
            if (secondaryLabel != null && onSecondary != null) {
                Spacer(Modifier.height(4.dp))
                TextButton(onClick = onSecondary, modifier = Modifier.fillMaxWidth()) {
                    Text(secondaryLabel)
                }
            }
        }
    }
}

@Composable
private fun ThinMonthHint(
    count: Int,
    onAddTransaction: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        ),
    ) {
        Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 20.dp)) {
            Text(
                text = if (count == 1) "这个月只记了 1 笔" else "这个月只记了 $count 笔",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "不是每个月都花得多，漏记也正常。补上一两笔，这个月的数字就更准了。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            FilledTonalButton(
                onClick = onAddTransaction,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("补记一笔")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DayTransactionCard(
    group: DayTransactionGroup,
    currencyCode: String,
    hideAmounts: Boolean,
    onClickItem: (Long) -> Unit,
) {
    val weekLabel = group.date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.CHINA)
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(modifier = Modifier.padding(vertical = 8.dp)) {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "${group.date.monthValue}月${group.date.dayOfMonth}日 $weekLabel",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (group.expenseTotal.isPositive) {
                    Text(
                        text = "支 ${group.expenseTotal.format(currencyCode, hideAmount = hideAmounts)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (group.incomeTotal.isPositive) {
                    Text(
                        text = "收 ${group.incomeTotal.format(currencyCode, hideAmount = hideAmounts)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
            )

            group.items.forEachIndexed { index, detail ->
                TransactionRow(
                    detail = detail,
                    hideAmounts = hideAmounts,
                    onClick = { onClickItem(detail.transaction.id) },
                )
                if (index < group.items.lastIndex) {
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 66.dp, end = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
                    )
                }
            }
        }
    }
}

@Composable
private fun TransactionRow(
    detail: TransactionDetail,
    hideAmounts: Boolean,
    onClick: () -> Unit,
) {
    val tx = detail.transaction
    val financeColors = LocalFinanceColors.current
    val timeText = remember(tx.occurredAtEpochMs) {
        Instant.ofEpochMilli(tx.occurredAtEpochMs)
            .atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("HH:mm"))
    }

    val iconColor = when (tx.type) {
        TransactionType.TRANSFER, TransactionType.REPAYMENT -> financeColors.transfer
        TransactionType.BALANCE_ADJUSTMENT -> MaterialTheme.colorScheme.secondary
        else -> detail.category?.let { Color(it.colorArgb) } ?: MaterialTheme.colorScheme.primary
    }
    val iconKey = when (tx.type) {
        TransactionType.TRANSFER, TransactionType.REPAYMENT -> "transfer"
        else -> detail.category?.icon
    }
    val title = when (tx.type) {
        TransactionType.TRANSFER -> "${detail.account?.name ?: "账户"} → ${detail.targetAccount?.name ?: "账户"}"
        TransactionType.BALANCE_ADJUSTMENT -> "余额校准 · ${detail.account?.name.orEmpty()}"
        else -> {
            val parent = detail.parentCategory?.name
            val cat = detail.category?.name ?: tx.type.displayNameZh
            if (parent != null) "$parent · $cat" else cat
        }
    }

    val subtitleParts = buildList {
        add(timeText)
        if (tx.type != TransactionType.TRANSFER) {
            detail.account?.name?.let(::add)
        }
        if (tx.merchant.isNotBlank()) add(tx.merchant)
        if (tx.note.isNotBlank()) add(tx.note)
        if (tx.member.isNotBlank()) add("@${tx.member}")
        if (detail.tags.isNotEmpty()) add(detail.tags.joinToString(" ") { "#${it.name}" })
    }

    val amountColor = when (tx.type) {
        TransactionType.EXPENSE -> financeColors.expense
        TransactionType.INCOME -> financeColors.income
        TransactionType.TRANSFER, TransactionType.REPAYMENT -> financeColors.transfer
        else -> MaterialTheme.colorScheme.onSurface
    }
    val accountCurrency = detail.account?.currencyCode ?: tx.originalCurrency
    val signedAmount = when (tx.type) {
        TransactionType.EXPENSE -> -tx.accountAmount
        TransactionType.INCOME -> tx.accountAmount
        else -> tx.accountAmount
    }
    val amountText = signedAmount.format(
        currencyCode = accountCurrency,
        showSign = tx.type == TransactionType.INCOME || tx.type == TransactionType.BALANCE_ADJUSTMENT,
        hideAmount = hideAmounts,
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(iconColor.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = IconRegistry.resolve(iconKey),
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(21.dp),
            )
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitleParts.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitleParts.joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(Modifier.width(10.dp))

        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = amountText,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = amountColor,
            )
            if (!tx.originalCurrency.equals(accountCurrency, ignoreCase = true)) {
                Text(
                    text = "原币 ${tx.originalAmount.format(tx.originalCurrency, hideAmount = hideAmounts)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
