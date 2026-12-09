package com.qmgrjx.ledger.feature.analytics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.qmgrjx.ledger.core.datastore.UserPreferencesRepository
import com.qmgrjx.ledger.core.domain.AnalyticsCalculator
import com.qmgrjx.ledger.core.domain.BudgetCalculator
import com.qmgrjx.ledger.core.domain.FxConverter
import com.qmgrjx.ledger.core.domain.LedgerEngine
import com.qmgrjx.ledger.core.domain.Phase2FinanceEngine
import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.Budget
import com.qmgrjx.ledger.core.model.BudgetPeriod
import com.qmgrjx.ledger.core.model.BudgetProgress
import com.qmgrjx.ledger.core.model.Category
import com.qmgrjx.ledger.core.model.CategoryStat
import com.qmgrjx.ledger.core.model.FlowType
import com.qmgrjx.ledger.core.model.FxRate
import com.qmgrjx.ledger.core.model.Holding
import com.qmgrjx.ledger.core.model.Ledger
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.NetWorthSnapshot
import com.qmgrjx.ledger.core.model.PeriodSummary
import com.qmgrjx.ledger.core.model.TransactionDetail
import com.qmgrjx.ledger.core.model.TransactionType
import com.qmgrjx.ledger.core.ui.charts.TrendBarBucket
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import javax.inject.Inject

enum class AnalyticsRangeMode(val label: String) {
    DAILY("按日"),
    MONTH("按月"),
    YEAR("按年"),
    CUSTOM("自定义"),
}

enum class DonutCardMode(val label: String) {
    ASSET("资产汇总"),
    CATEGORY("分类占比"),
}

enum class AssetSliceFilter(val label: String) {
    TOTAL_ASSETS("总资产"),
    TOTAL_LIABILITIES("负资产"),
}

data class AssetAllocationItem(
    val id: Long,
    val name: String,
    val groupName: String,
    val amount: Money,
    val ratio: Float,
    val colorArgb: Long,
)

data class AnalyticsUiState(
    val activeLedger: Ledger? = null,
    val ledgers: List<Ledger> = emptyList(),
    val rangeMode: AnalyticsRangeMode = AnalyticsRangeMode.DAILY,
    val dailyWindowDays: Int = 7,
    val yearMonth: YearMonth = YearMonth.now(),
    val customStartDate: LocalDate = LocalDate.now().minusDays(29),
    val customEndDate: LocalDate = LocalDate.now(),
    val flowType: FlowType = FlowType.EXPENSE,
    val donutCardMode: DonutCardMode = DonutCardMode.ASSET,
    val assetSliceFilter: AssetSliceFilter = AssetSliceFilter.TOTAL_ASSETS,
    val summary: PeriodSummary = PeriodSummary("CNY", Money.ZERO, Money.ZERO),
    val avgExpense: Money = Money.ZERO,
    val avgIncome: Money = Money.ZERO,
    val avgLabelPrefix: String = "日均",
    val trendBuckets: List<TrendBarBucket> = emptyList(),
    val categoryStats: List<CategoryStat> = emptyList(),
    val assetAllocations: List<AssetAllocationItem> = emptyList(),
    val liabilityAllocations: List<AssetAllocationItem> = emptyList(),
    val totalAssets: Money = Money.ZERO,
    val totalLiabilities: Money = Money.ZERO,
    val baseCurrency: String = "CNY",
    val budgetProgressList: List<BudgetProgress> = emptyList(),
    val expenseRootCategories: List<Category> = emptyList(),
    val netWorthSnapshots: List<NetWorthSnapshot> = emptyList(),
    /** First day the numbers on screen actually describe (inclusive). */
    val periodStartDate: LocalDate = LocalDate.now(),
    /** Last day the numbers on screen actually describe (inclusive) — never in the future. */
    val periodEndDate: LocalDate = LocalDate.now(),
    /** Records on or before [periodEndDate], so a sheet can say what it is built from. */
    val periodTransactionCount: Int = 0,
    /** Month the budget card is measured against. */
    val budgetRangeStart: LocalDate = LocalDate.now(),
    val budgetRangeEnd: LocalDate = LocalDate.now(),
    val hideAmounts: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AnalyticsViewModel @Inject constructor(
    private val engine: LedgerEngine,
    private val phase2Engine: Phase2FinanceEngine,
    private val prefsRepo: UserPreferencesRepository,
) : ViewModel() {

    private val rangeMode = MutableStateFlow(AnalyticsRangeMode.DAILY)
    private val dailyWindowDays = MutableStateFlow(7)
    private val yearMonth = MutableStateFlow(YearMonth.now())
    private val customRange = MutableStateFlow(LocalDate.now().minusDays(29) to LocalDate.now())
    private val flowType = MutableStateFlow(FlowType.EXPENSE)
    private val donutCardMode = MutableStateFlow(DonutCardMode.ASSET)
    private val assetSliceFilter = MutableStateFlow(AssetSliceFilter.TOTAL_ASSETS)

    private val controlsFlow = combine(
        rangeMode,
        dailyWindowDays,
        yearMonth,
        customRange,
        combine(flowType, donutCardMode, assetSliceFilter) { f, d, a -> Triple(f, d, a) },
    ) { mode, days, ym, custom, (flow, donutMode, assetFilter) ->
        AnalyticsControls(
            rangeMode = mode,
            dailyWindowDays = days,
            yearMonth = ym,
            customStart = custom.first,
            customEnd = custom.second,
            flowType = flow,
            donutCardMode = donutMode,
            assetSliceFilter = assetFilter,
        )
    }

    private val activeLedgerFlow = combine(
        engine.observeLedgers(),
        prefsRepo.preferences,
    ) { ledgers, prefs ->
        val active = ledgers.firstOrNull { it.id == prefs.activeLedgerId } ?: ledgers.firstOrNull()
        Triple(active, ledgers, prefs)
    }

    private val txFlow = combine(activeLedgerFlow, controlsFlow) { (ledger, _, _), ctrl ->
        (ledger?.id ?: 1L) to ctrl
    }.flatMapLatest { (ledgerId, ctrl) ->
        val zone = ZoneId.systemDefault()
        val (startDate, endExclusiveDate) = resolveDateRange(ctrl)
        val startMs = startDate.atStartOfDay(zone).toInstant().toEpochMilli()
        val endMs = endExclusiveDate.atStartOfDay(zone).toInstant().toEpochMilli()
        engine.observeTransactions(ledgerId, startMs, endMs)
    }

    private val budgetsFlow = activeLedgerFlow.flatMapLatest { (ledger, _, _) ->
        phase2Engine.observeBudgets(ledger?.id ?: 1L)
    }

    private val auxContextFlow = combine(
        budgetsFlow,
        phase2Engine.observeAllTransactionsWithDetails(),
        engine.observeCategories(),
        phase2Engine.observeNetWorthSnapshots(),
        combine(engine.observeAccounts(), phase2Engine.observeHoldings()) { accs, holds -> accs to holds },
    ) { budgets, allTx, cats, snapshots, (accounts, holdings) ->
        AuxContext(
            budgets = budgets,
            allTransactions = allTx,
            categories = cats,
            snapshots = snapshots,
            accounts = accounts,
            holdings = holdings,
        )
    }

    val uiState: StateFlow<AnalyticsUiState> = combine(
        activeLedgerFlow,
        controlsFlow,
        txFlow,
        engine.observeFxRates(),
        auxContextFlow,
    ) { (activeLedger, ledgers, prefs), ctrl, transactions, fxRates, ctx ->
        val zone = ZoneId.systemDefault()
        val currency = activeLedger?.defaultCurrency ?: prefs.baseCurrency
        val baseCurrency = prefs.baseCurrency
        val summary = AnalyticsCalculator.computePeriodSummary(transactions, currency, fxRates)
        val breakdown = AnalyticsCalculator.computeCategoryBreakdown(
            transactions = transactions,
            flowType = ctrl.flowType,
            targetCurrency = currency,
            fxRates = fxRates,
            groupByParent = true,
        )

        val (startDate, endExclusiveDate) = resolveDateRange(ctrl)
        val totalDays = ChronoUnit.DAYS.between(startDate, endExclusiveDate).coerceAtLeast(1L)
        // What the numbers actually describe: never claim days that have not happened yet.
        val periodEnd = endExclusiveDate.minusDays(1).let { if (it.isAfter(LocalDate.now())) LocalDate.now() else it }
        val avgDivisor = when (ctrl.rangeMode) {
            AnalyticsRangeMode.YEAR -> 12L
            AnalyticsRangeMode.MONTH -> {
                val nowYm = YearMonth.now()
                if (ctrl.yearMonth == nowYm) LocalDate.now().dayOfMonth.toLong().coerceAtLeast(1L)
                else totalDays
            }
            else -> totalDays
        }
        val avgLabelPrefix = if (ctrl.rangeMode == AnalyticsRangeMode.YEAR) "月均" else "日均"
        val avgExpense = Money(summary.totalExpense.scaled / avgDivisor)
        val avgIncome = Money(summary.totalIncome.scaled / avgDivisor)

        val trendBuckets = buildTrendBuckets(
            ctrl = ctrl,
            startDate = startDate,
            endExclusiveDate = endExclusiveDate,
            transactions = transactions,
            targetCurrency = currency,
            fxRates = fxRates,
            zone = zone,
        )

        val (assetAllocations, liabilityAllocations, totalAssets, totalLiabilities) = buildAssetAllocations(
            accounts = ctx.accounts,
            holdings = ctx.holdings,
            baseCurrency = baseCurrency,
            fxRates = fxRates,
        )

        val budgetYm = when (ctrl.rangeMode) {
            AnalyticsRangeMode.MONTH, AnalyticsRangeMode.YEAR -> ctrl.yearMonth
            AnalyticsRangeMode.DAILY, AnalyticsRangeMode.CUSTOM -> YearMonth.now()
        }
        val budgetProgress = BudgetCalculator.calculate(
            budgets = ctx.budgets,
            allLedgerTransactions = ctx.allTransactions,
            categories = ctx.categories,
            yearMonth = budgetYm,
            currencyCode = currency,
            fxRates = fxRates,
        )

        AnalyticsUiState(
            activeLedger = activeLedger,
            ledgers = ledgers,
            rangeMode = ctrl.rangeMode,
            dailyWindowDays = ctrl.dailyWindowDays,
            yearMonth = ctrl.yearMonth,
            customStartDate = ctrl.customStart,
            customEndDate = ctrl.customEnd,
            flowType = ctrl.flowType,
            donutCardMode = ctrl.donutCardMode,
            assetSliceFilter = ctrl.assetSliceFilter,
            summary = summary,
            avgExpense = avgExpense,
            avgIncome = avgIncome,
            avgLabelPrefix = avgLabelPrefix,
            trendBuckets = trendBuckets,
            categoryStats = breakdown,
            assetAllocations = assetAllocations,
            liabilityAllocations = liabilityAllocations,
            totalAssets = totalAssets,
            totalLiabilities = totalLiabilities,
            baseCurrency = baseCurrency,
            budgetProgressList = budgetProgress,
            expenseRootCategories = ctx.categories.filter { it.flowType == FlowType.EXPENSE && it.parentId == null },
            netWorthSnapshots = ctx.snapshots,
            periodStartDate = startDate,
            periodEndDate = periodEnd,
            periodTransactionCount = transactions.count { detail ->
                !Instant.ofEpochMilli(detail.transaction.occurredAtEpochMs)
                    .atZone(zone).toLocalDate().isAfter(periodEnd)
            },
            budgetRangeStart = budgetYm.atDay(1),
            budgetRangeEnd = budgetYm.atEndOfMonth(),
            hideAmounts = prefs.hideAmounts,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AnalyticsUiState(),
    )

    fun setRangeMode(mode: AnalyticsRangeMode) {
        rangeMode.value = mode
        donutCardMode.value = if (mode == AnalyticsRangeMode.DAILY) {
            DonutCardMode.ASSET
        } else {
            DonutCardMode.CATEGORY
        }
    }

    fun toggleDailyWindow() {
        dailyWindowDays.value = if (dailyWindowDays.value == 7) 30 else 7
    }

    fun setFlowType(type: FlowType) {
        flowType.value = type
    }

    fun setDonutCardMode(mode: DonutCardMode) {
        donutCardMode.value = mode
    }

    fun setAssetSliceFilter(filter: AssetSliceFilter) {
        assetSliceFilter.value = filter
    }

    fun setCustomRange(start: LocalDate, end: LocalDate) {
        val safeStart = if (start.isAfter(end)) end else start
        val safeEnd = if (end.isBefore(start)) start else end
        customRange.value = safeStart to safeEnd
    }

    fun stepPeriod(delta: Long) {
        yearMonth.value = when (rangeMode.value) {
            AnalyticsRangeMode.MONTH -> yearMonth.value.plusMonths(delta)
            AnalyticsRangeMode.YEAR -> yearMonth.value.plusYears(delta)
            else -> yearMonth.value
        }
    }

    fun selectLedger(ledgerId: Long) {
        viewModelScope.launch { prefsRepo.setActiveLedgerId(ledgerId) }
    }

    fun toggleHideAmounts() {
        viewModelScope.launch { prefsRepo.setHideAmounts(!uiState.value.hideAmounts) }
    }

    fun saveBudget(categoryId: Long?, period: BudgetPeriod, limit: Money, rollover: Boolean) {
        val ledgerId = uiState.value.activeLedger?.id ?: 1L
        viewModelScope.launch {
            phase2Engine.saveBudget(
                Budget(
                    ledgerId = ledgerId,
                    categoryId = categoryId,
                    period = period,
                    limitAmount = limit,
                    currencyCode = uiState.value.summary.currencyCode,
                    rolloverEnabled = rollover,
                    // Anchor the rollover chain to the month the budget starts in, so carry
                    // accumulates from here instead of only looking one month back.
                    startYearMonth = BudgetCalculator.encodeYearMonth(YearMonth.now()),
                ),
            )
        }
    }

    fun deleteBudget(id: Long) {
        viewModelScope.launch { phase2Engine.deleteBudget(id) }
    }

    private fun resolveDateRange(ctrl: AnalyticsControls): Pair<LocalDate, LocalDate> {
        val today = LocalDate.now()
        return when (ctrl.rangeMode) {
            AnalyticsRangeMode.DAILY -> {
                today.minusDays((ctrl.dailyWindowDays - 1).toLong()) to today.plusDays(1)
            }
            AnalyticsRangeMode.MONTH -> {
                ctrl.yearMonth.atDay(1) to ctrl.yearMonth.plusMonths(1).atDay(1)
            }
            AnalyticsRangeMode.YEAR -> {
                LocalDate.of(ctrl.yearMonth.year, 1, 1) to LocalDate.of(ctrl.yearMonth.year + 1, 1, 1)
            }
            AnalyticsRangeMode.CUSTOM -> {
                ctrl.customStart to ctrl.customEnd.plusDays(1)
            }
        }
    }

    private fun buildTrendBuckets(
        ctrl: AnalyticsControls,
        startDate: LocalDate,
        endExclusiveDate: LocalDate,
        transactions: List<TransactionDetail>,
        targetCurrency: String,
        fxRates: List<FxRate>,
        zone: ZoneId,
    ): List<TrendBarBucket> {
        val today = LocalDate.now()
        val matchingType = if (ctrl.flowType == FlowType.EXPENSE) TransactionType.EXPENSE else TransactionType.INCOME

        if (ctrl.rangeMode == AnalyticsRangeMode.YEAR) {
            val monthTotals = LongArray(13)
            for (detail in transactions) {
                if (detail.transaction.type != matchingType) continue
                val m = Instant.ofEpochMilli(detail.transaction.occurredAtEpochMs).atZone(zone).monthValue
                val accCur = detail.account?.currencyCode ?: detail.transaction.originalCurrency
                monthTotals[m] += FxConverter.convert(detail.transaction.accountAmount, accCur, targetCurrency, fxRates).scaled
            }
            val currentMonth = if (ctrl.yearMonth.year == today.year) today.monthValue else -1
            return (1..12).map { m ->
                TrendBarBucket(
                    label = "${m}月",
                    value = monthTotals[m],
                    highlight = m == currentMonth,
                )
            }
        }

        val totalDays = ChronoUnit.DAYS.between(startDate, endExclusiveDate).toInt().coerceAtLeast(1)
        if (ctrl.rangeMode == AnalyticsRangeMode.CUSTOM && totalDays > 45) {
            val monthMap = linkedMapOf<YearMonth, Long>()
            var cursor = YearMonth.from(startDate)
            val endYm = YearMonth.from(endExclusiveDate.minusDays(1))
            while (!cursor.isAfter(endYm)) {
                monthMap[cursor] = 0L
                cursor = cursor.plusMonths(1)
            }
            for (detail in transactions) {
                if (detail.transaction.type != matchingType) continue
                val ym = YearMonth.from(Instant.ofEpochMilli(detail.transaction.occurredAtEpochMs).atZone(zone).toLocalDate())
                val accCur = detail.account?.currencyCode ?: detail.transaction.originalCurrency
                val converted = FxConverter.convert(detail.transaction.accountAmount, accCur, targetCurrency, fxRates).scaled
                if (monthMap.containsKey(ym)) {
                    monthMap[ym] = (monthMap[ym] ?: 0L) + converted
                }
            }
            val fmt = DateTimeFormatter.ofPattern("yy/MM")
            return monthMap.entries.map { (ym, total) ->
                TrendBarBucket(
                    label = ym.format(fmt),
                    value = total,
                    highlight = ym == YearMonth.now(),
                )
            }
        }

        val dayTotals = LongArray(totalDays)
        for (detail in transactions) {
            if (detail.transaction.type != matchingType) continue
            val d = Instant.ofEpochMilli(detail.transaction.occurredAtEpochMs).atZone(zone).toLocalDate()
            val idx = ChronoUnit.DAYS.between(startDate, d).toInt()
            if (idx !in 0 until totalDays) continue
            val accCur = detail.account?.currencyCode ?: detail.transaction.originalCurrency
            dayTotals[idx] += FxConverter.convert(detail.transaction.accountAmount, accCur, targetCurrency, fxRates).scaled
        }

        val shortFmt = DateTimeFormatter.ofPattern("MM/dd")
        return (0 until totalDays).map { idx ->
            val date = startDate.plusDays(idx.toLong())
            val label = when {
                ctrl.rangeMode == AnalyticsRangeMode.DAILY && ctrl.dailyWindowDays == 7 -> {
                    if (date == today) "今天" else date.dayOfWeek.toZhShort()
                }
                ctrl.rangeMode == AnalyticsRangeMode.MONTH -> "${date.dayOfMonth}日"
                else -> date.format(shortFmt)
            }
            TrendBarBucket(
                label = label,
                value = dayTotals[idx],
                highlight = date == today,
            )
        }
    }

    private fun buildAssetAllocations(
        accounts: List<Account>,
        holdings: List<Holding>,
        baseCurrency: String,
        fxRates: List<FxRate>,
    ): AssetAllocationBundle {
        val visible = accounts.filter { !it.isArchived && it.scopeLedgerId == null && it.includeInNetWorth }
        val holdingsByAccount = holdings.groupBy { it.accountId }

        val palette = listOf(
            0xFF8B5CF6L, // Vivid Violet (Yimu primary donut tone)
            0xFF6366F1L, // Indigo
            0xFF3B82F6L, // Sky Blue
            0xFF14B8A6L, // Teal
            0xFF10B981L, // Emerald
            0xFFF59E0BL, // Amber
            0xFFEC4899L, // Pink
            0xFF06B6D4L, // Cyan
        )

        val positiveRaw = mutableListOf<Triple<Account, Money, String>>()
        val negativeRaw = mutableListOf<Triple<Account, Money, String>>()
        var totalAssets = Money.ZERO
        var totalLiabilities = Money.ZERO

        visible.forEach { acc ->
            var converted = FxConverter.convert(acc.balance, acc.currencyCode, baseCurrency, fxRates)
            val accHoldings = holdingsByAccount[acc.id].orEmpty()
            accHoldings.forEach { h ->
                val mv = FxConverter.convert(h.marketValue, h.currencyCode, baseCurrency, fxRates)
                if (mv.isPositive) converted += mv
            }
            if (converted.scaled > 0L) {
                totalAssets += converted
                positiveRaw += Triple(acc, converted, acc.type.groupNameZh)
            } else if (converted.scaled < 0L) {
                val absDebt = converted.abs()
                totalLiabilities += absDebt
                negativeRaw += Triple(acc, absDebt, acc.type.groupNameZh)
            }
        }

        val assetItems = positiveRaw
            .sortedByDescending { it.second.scaled }
            .mapIndexed { idx, (acc, amount, group) ->
                val ratio = if (totalAssets.scaled > 0L) {
                    (amount.scaled.toDouble() / totalAssets.scaled.toDouble()).toFloat()
                } else 0f
                AssetAllocationItem(
                    id = acc.id,
                    name = acc.name,
                    groupName = group,
                    amount = amount,
                    ratio = ratio,
                    colorArgb = palette[idx % palette.size],
                )
            }

        val liabilityItems = negativeRaw
            .sortedByDescending { it.second.scaled }
            .mapIndexed { idx, (acc, amount, group) ->
                val ratio = if (totalLiabilities.scaled > 0L) {
                    (amount.scaled.toDouble() / totalLiabilities.scaled.toDouble()).toFloat()
                } else 0f
                AssetAllocationItem(
                    id = acc.id,
                    name = acc.name,
                    groupName = group,
                    amount = amount,
                    ratio = ratio,
                    colorArgb = palette[(idx + 4) % palette.size],
                )
            }

        return AssetAllocationBundle(
            assets = assetItems,
            liabilities = liabilityItems,
            totalAssets = totalAssets,
            totalLiabilities = totalLiabilities,
        )
    }

    private fun DayOfWeek.toZhShort(): String = when (this) {
        DayOfWeek.MONDAY -> "周一"
        DayOfWeek.TUESDAY -> "周二"
        DayOfWeek.WEDNESDAY -> "周三"
        DayOfWeek.THURSDAY -> "周四"
        DayOfWeek.FRIDAY -> "周五"
        DayOfWeek.SATURDAY -> "周六"
        DayOfWeek.SUNDAY -> "周日"
    }

    private data class AnalyticsControls(
        val rangeMode: AnalyticsRangeMode,
        val dailyWindowDays: Int,
        val yearMonth: YearMonth,
        val customStart: LocalDate,
        val customEnd: LocalDate,
        val flowType: FlowType,
        val donutCardMode: DonutCardMode,
        val assetSliceFilter: AssetSliceFilter,
    )

    private data class AuxContext(
        val budgets: List<Budget>,
        val allTransactions: List<TransactionDetail>,
        val categories: List<Category>,
        val snapshots: List<NetWorthSnapshot>,
        val accounts: List<Account>,
        val holdings: List<Holding>,
    )

    private data class AssetAllocationBundle(
        val assets: List<AssetAllocationItem>,
        val liabilities: List<AssetAllocationItem>,
        val totalAssets: Money,
        val totalLiabilities: Money,
    )
}
