package com.qmgrjx.ledger.feature.assets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.qmgrjx.ledger.core.datastore.UserPreferencesRepository
import com.qmgrjx.ledger.core.domain.LedgerEngine
import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.ui.charts.BalanceChartPoint
import com.qmgrjx.ledger.core.ui.charts.BalanceLineChart
import com.qmgrjx.ledger.core.ui.charts.LabeledTrendBarChart
import com.qmgrjx.ledger.core.ui.charts.TrendBarBucket
import com.qmgrjx.ledger.core.ui.components.NeuCard
import com.qmgrjx.ledger.core.ui.theme.LocalFinanceColors
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

internal data class AccountStatisticsState(
    val account: Account? = null,
    val selection: AccountActivitySelection = AccountActivitySelection(),
    val totals: AccountActivityTotals? = null,
    val recordCount: Int = 0,
    val loaded: Boolean = false,
    val error: Boolean = false,
    val ledgerLabel: String = "全部账本",
    val hideAmounts: Boolean = false,
    val balancePoints: List<BalanceChartPoint> = emptyList(),
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AccountStatisticsViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    private val engine: LedgerEngine,
    private val clock: Clock,
    prefs: UserPreferencesRepository,
) : ViewModel() {
    private val accountId = savedState.get<Long>("accountId") ?: 0L
    private val entrySelection = savedState.accountActivitySelection()
    fun today(): LocalDate = LocalDate.now(clock)
    private val initialDates = entrySelection.dates ?: AccountDateRange.forMonth(YearMonth.now(clock))
    private val dates = savedState.getStateFlow(DATES, longArrayOf(initialDates.start.toEpochDay(), initialDates.end.toEpochDay()))
    private val reload = MutableStateFlow(0)
    private val account = engine.observeAccount(accountId)

    private data class QueryAccount(val currency: String, val ledgerId: Long?)

    private val queryAccount = account.map {
        it?.let { current -> QueryAccount(current.currencyCode, current.scopeLedgerId ?: entrySelection.ledgerId) }
    }.distinctUntilChanged()

    private val report = combine(queryAccount, dates, reload) { current, days, _ ->
        current to (accountDateRange(days[0], days[1]) ?: initialDates)
    }.flatMapLatest { (current, range) ->
        if (current == null) return@flatMapLatest flowOf(AccountStatisticsState(loaded = true))
        val zone = clock.zone
        val (start, end) = range.epochBounds(zone)
        val selection = AccountActivitySelection(current.ledgerId, range)
        val today = today()
        val cutoffs = balanceSampleDates(range, today).filter { it < today }.map { day ->
            day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1L
        }
        engine.observeAccountReport(accountId, current.ledgerId, start, end, cutoffs, includeCurrent = today in range.start..range.end).map { report ->
            AccountStatisticsState(
                selection = selection,
                totals = summarizeAccountActivity(report.transactions, accountId, current.currency, zone),
                recordCount = report.transactions.size,
                balancePoints = report.balances.map { (timestamp, balance) ->
                    BalanceChartPoint(Instant.ofEpochMilli(timestamp).atZone(zone).toLocalDate(), balance.scaled)
                },
                loaded = true,
            )
        }.catch { emit(AccountStatisticsState(selection = selection, loaded = true, error = true)) }
    }

    internal val uiState = combine(account, report, engine.observeLedgers(), prefs.preferences) { current, state, ledgers, settings ->
        state.copy(
            account = current,
            ledgerLabel = state.selection.ledgerId?.let { id -> ledgers.firstOrNull { it.id == id }?.name ?: "指定账本" }
                ?: "全部账本",
            hideAmounts = settings.hideAmounts,
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AccountStatisticsState())

    fun setDates(range: AccountDateRange) {
        savedState[DATES] = longArrayOf(range.start.toEpochDay(), range.end.toEpochDay())
    }

    fun retry() {
        reload.value++
    }

    private companion object {
        const val DATES = "statisticsDates"
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AccountStatisticsScreen(
    onBack: () -> Unit,
    onOpenLedger: (Long, AccountActivitySelection) -> Unit,
    viewModel: AccountStatisticsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val finance = LocalFinanceColors.current
    var showRange by rememberSaveable { mutableStateOf(false) }
    var showIncome by rememberSaveable { mutableStateOf(false) }
    val account = state.account
    val range = state.selection.dates
    val current = AccountDateRange.forMonth(YearMonth.from(viewModel.today()))
    val previous = AccountDateRange.forMonth(YearMonth.from(viewModel.today()).minusMonths(1))

    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        TopAppBar(
            title = { Text("账户统计") },
            navigationIcon = {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回") }
            },
        )
        if (!state.loaded || account == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (state.loaded) Text("找不到此账户") else CircularProgressIndicator()
            }
            return@Column
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(account.name, style = MaterialTheme.typography.titleLarge)
                    Text(state.ledgerLabel, style = MaterialTheme.typography.bodyMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(range == current, { viewModel.setDates(current) }, { Text("本月") })
                        FilterChip(range == previous, { viewModel.setDates(previous) }, { Text("上月") })
                        FilterChip(range != null && range != current && range != previous, { showRange = true }, { Text("自定义") })
                    }
                    if (range != null) Text(range.label(), style = MaterialTheme.typography.labelLarge)
                }
            }

            val totals = state.totals
            if (totals == null || range == null) {
                if (state.error) item {
                    Text("暂时无法读取账户统计")
                    TextButton(onClick = viewModel::retry) { Text("重试") }
                }
            } else {
                item {
                    AccountStatisticsCard("收支") {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Statistic("收入", totals.summary.totalIncome, account.currencyCode, state.hideAmounts)
                            Statistic("支出", totals.summary.totalExpense, account.currencyCode, state.hideAmounts)
                            Statistic("结余", totals.summary.netFlow, account.currencyCode, state.hideAmounts)
                        }
                    }
                }
                item {
                    AccountStatisticsCard("收支趋势") {
                        when {
                            state.hideAmounts -> Text("金额已隐藏", style = MaterialTheme.typography.bodySmall)
                            state.recordCount == 0 -> Text("所选区间没有账单", style = MaterialTheme.typography.bodySmall)
                            else -> {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(!showIncome, { showIncome = false }, { Text("支出") })
                                    FilterChip(showIncome, { showIncome = true }, { Text("收入") })
                                }
                                val daysPerBar = trendBucketDays(range)
                                if (daysPerBar > 1) Text("每 $daysPerBar 天汇总", style = MaterialTheme.typography.labelSmall)
                                LabeledTrendBarChart(
                                    buckets = trendBuckets(range, totals.daily, daysPerBar, showIncome),
                                    barColor = if (showIncome) finance.income else finance.expense,
                                )
                            }
                        }
                    }
                }
                item {
                    AccountStatisticsCard("转账") {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Statistic("转入", totals.transferIn, account.currencyCode, state.hideAmounts)
                            Statistic("转出", totals.transferOut, account.currencyCode, state.hideAmounts)
                        }
                    }
                }
                item {
                    AccountStatisticsCard("余额走势") {
                        val points = state.balancePoints
                        when {
                            state.hideAmounts -> Text("金额已隐藏", style = MaterialTheme.typography.bodySmall)
                            points.isEmpty() -> Text("所选区间缺少可核对的历史余额。", style = MaterialTheme.typography.bodySmall)
                            else -> {
                                val first = points.first()
                                val last = points.last()
                                val lastLabel = if (last.date == viewModel.today()) "今日截至当前" else last.date.toString()
                                Text("按此账户全部已入账流水倒推", style = MaterialTheme.typography.bodySmall)
                                if (first.date > range.start) {
                                    Text("区间较早部分缺少历史数据", style = MaterialTheme.typography.labelSmall)
                                }
                                if (points.size > 1) BalanceLineChart(points, finance.transfer)
                                Statistic(lastLabel, Money(last.amountScaled), account.currencyCode, hidden = false)
                            }
                        }
                    }
                }
                item {
                    FilledTonalButton(
                        onClick = { onOpenLedger(account.id, state.selection) }, modifier = Modifier.fillMaxWidth(),
                    ) { Text("查看所选区间的流水") }
                }
            }
        }
    }

    if (showRange) {
        AccountDateRangeDialog(range ?: current, { showRange = false }) {
            viewModel.setDates(it)
            showRange = false
        }
    }
}

@Composable
private fun AccountStatisticsCard(title: String, content: @Composable () -> Unit) {
    NeuCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun Statistic(label: String, amount: Money, currency: String, hidden: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Text(amount.format(currency, hideAmount = hidden), style = MaterialTheme.typography.titleMedium)
    }
}

private fun trendBucketDays(range: AccountDateRange): Long =
    (ChronoUnit.DAYS.between(range.start, range.end) / 31) + 1

internal fun balanceSampleDates(range: AccountDateRange, today: LocalDate): List<LocalDate> {
    val end = minOf(range.end, today)
    if (end < range.start) return emptyList()
    val step = ChronoUnit.DAYS.between(range.start, end) / 30 + 1
    return generateSequence(range.start) { day -> day.plusDays(step).takeIf { it < end } }
        .takeWhile { it < end }.toList() + end
}

private fun trendBuckets(
    range: AccountDateRange, daily: Map<LocalDate, AccountDailyTotal>, daysPerBar: Long, showIncome: Boolean,
): List<TrendBarBucket> {
    val sums = mutableMapOf<Long, Money>()
    for ((date, total) in daily) {
        val index = ChronoUnit.DAYS.between(range.start, date) / daysPerBar
        sums[index] = (sums[index] ?: Money.ZERO) + if (showIncome) total.income else total.expense
    }
    return generateSequence(range.start) { it.plusDays(daysPerBar) }.takeWhile { it <= range.end }
        .mapIndexed { index, day ->
            TrendBarBucket("${day.monthValue}/${day.dayOfMonth}", (sums[index.toLong()] ?: Money.ZERO).scaled.coerceAtLeast(0L))
        }.toList()
}

internal fun AccountDateRange.label(): String = if (start == end) "$start" else "$start 至 $end"

@Composable
internal fun AccountDateRangeDialog(initial: AccountDateRange, onDismiss: () -> Unit, onApply: (AccountDateRange) -> Unit) {
    var startText by rememberSaveable { mutableStateOf(initial.start.toString()) }
    var endText by rememberSaveable { mutableStateOf(initial.end.toString()) }
    val range = runCatching {
        AccountDateRange(LocalDate.parse(startText.trim()), LocalDate.parse(endText.trim())).also {
            it.epochBounds(ZoneOffset.UTC)
        }
    }.getOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择日期区间") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(startText, { startText = it }, label = { Text("开始日期") }, singleLine = true)
                OutlinedTextField(endText, { endText = it }, label = { Text("结束日期") }, singleLine = true)
                if (range == null) Text("请输入 YYYY-MM-DD 格式的日期，结束日期应在开始日期当天或之后。")
            }
        },
        confirmButton = { TextButton(enabled = range != null, onClick = { range?.let(onApply) }) { Text("应用") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
