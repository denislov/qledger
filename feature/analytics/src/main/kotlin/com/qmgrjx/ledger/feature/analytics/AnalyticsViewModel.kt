package com.qmgrjx.ledger.feature.analytics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.qmgrjx.ledger.core.datastore.UserPreferencesRepository
import com.qmgrjx.ledger.core.domain.AnalyticsCalculator
import com.qmgrjx.ledger.core.domain.BudgetCalculator
import com.qmgrjx.ledger.core.domain.LedgerEngine
import com.qmgrjx.ledger.core.domain.Phase2FinanceEngine
import com.qmgrjx.ledger.core.model.Budget
import com.qmgrjx.ledger.core.model.BudgetPeriod
import com.qmgrjx.ledger.core.model.BudgetProgress
import com.qmgrjx.ledger.core.model.Category
import com.qmgrjx.ledger.core.model.CategoryStat
import com.qmgrjx.ledger.core.model.DailyStat
import com.qmgrjx.ledger.core.model.FlowType
import com.qmgrjx.ledger.core.model.Ledger
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.NetWorthSnapshot
import com.qmgrjx.ledger.core.model.PeriodSummary
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject

enum class AnalyticsRangeMode(val label: String) {
    MONTH("按月"),
    YEAR("按年"),
}

data class AnalyticsUiState(
    val activeLedger: Ledger? = null,
    val rangeMode: AnalyticsRangeMode = AnalyticsRangeMode.MONTH,
    val yearMonth: YearMonth = YearMonth.now(),
    val flowType: FlowType = FlowType.EXPENSE,
    val summary: PeriodSummary = PeriodSummary("CNY", Money.ZERO, Money.ZERO),
    val categoryStats: List<CategoryStat> = emptyList(),
    val dailyStats: List<DailyStat> = emptyList(),
    val budgetProgressList: List<BudgetProgress> = emptyList(),
    val expenseRootCategories: List<Category> = emptyList(),
    val netWorthSnapshots: List<NetWorthSnapshot> = emptyList(),
    val hideAmounts: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AnalyticsViewModel @Inject constructor(
    private val engine: LedgerEngine,
    private val phase2Engine: Phase2FinanceEngine,
    private val prefsRepo: UserPreferencesRepository,
) : ViewModel() {

    private val rangeMode = MutableStateFlow(AnalyticsRangeMode.MONTH)
    private val yearMonth = MutableStateFlow(YearMonth.now())
    private val flowType = MutableStateFlow(FlowType.EXPENSE)

    private val activeLedgerFlow = combine(
        engine.observeLedgers(),
        prefsRepo.preferences,
    ) { ledgers, prefs ->
        val active = ledgers.firstOrNull { it.id == prefs.activeLedgerId } ?: ledgers.firstOrNull()
        active to prefs
    }

    private val txFlow = combine(activeLedgerFlow, rangeMode, yearMonth) { (ledger, _), mode, ym ->
        Triple(ledger?.id ?: 1L, mode, ym)
    }.flatMapLatest { (ledgerId, mode, ym) ->
        val zone = ZoneId.systemDefault()
        val (startMs, endMs) = when (mode) {
            AnalyticsRangeMode.MONTH -> {
                ym.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli() to
                    ym.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
            }
            AnalyticsRangeMode.YEAR -> {
                YearMonth.of(ym.year, 1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli() to
                    YearMonth.of(ym.year + 1, 1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
            }
        }
        engine.observeTransactions(ledgerId, startMs, endMs)
    }

    private val budgetsFlow = activeLedgerFlow.flatMapLatest { (ledger, _) ->
        phase2Engine.observeBudgets(ledger?.id ?: 1L)
    }

    private val budgetContextFlow = combine(
        budgetsFlow,
        phase2Engine.observeAllTransactionsWithDetails(),
        engine.observeCategories(),
        phase2Engine.observeNetWorthSnapshots(),
    ) { budgets, allTx, cats, snapshots ->
        BudgetContext(budgets, allTx, cats, snapshots)
    }

    val uiState: StateFlow<AnalyticsUiState> = combine(
        activeLedgerFlow,
        combine(rangeMode, yearMonth, flowType) { m, ym, f -> Triple(m, ym, f) },
        txFlow,
        engine.observeFxRates(),
        budgetContextFlow,
    ) { (activeLedger, prefs), (mode, ym, flow), transactions, fxRates, ctx ->
        val currency = activeLedger?.defaultCurrency ?: prefs.baseCurrency
        val summary = AnalyticsCalculator.computePeriodSummary(transactions, currency, fxRates)
        val breakdown = AnalyticsCalculator.computeCategoryBreakdown(
            transactions = transactions,
            flowType = flow,
            targetCurrency = currency,
            fxRates = fxRates,
            groupByParent = true,
        )
        val daily = if (mode == AnalyticsRangeMode.MONTH) {
            AnalyticsCalculator.computeDailyStats(
                transactions = transactions,
                daysInMonth = ym.lengthOfMonth(),
                targetCurrency = currency,
                fxRates = fxRates,
            )
        } else {
            emptyList()
        }

        val budgetProgress = BudgetCalculator.calculate(
            budgets = ctx.budgets,
            allLedgerTransactions = ctx.allTransactions,
            categories = ctx.categories,
            yearMonth = ym,
            currencyCode = currency,
            fxRates = fxRates,
        )

        AnalyticsUiState(
            activeLedger = activeLedger,
            rangeMode = mode,
            yearMonth = ym,
            flowType = flow,
            summary = summary,
            categoryStats = breakdown,
            dailyStats = daily,
            budgetProgressList = budgetProgress,
            expenseRootCategories = ctx.categories.filter { it.flowType == FlowType.EXPENSE && it.parentId == null },
            netWorthSnapshots = ctx.snapshots,
            hideAmounts = prefs.hideAmounts,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AnalyticsUiState(),
    )

    fun setRangeMode(mode: AnalyticsRangeMode) { rangeMode.value = mode }
    fun setFlowType(type: FlowType) { flowType.value = type }

    fun stepPeriod(delta: Long) {
        yearMonth.value = when (rangeMode.value) {
            AnalyticsRangeMode.MONTH -> yearMonth.value.plusMonths(delta)
            AnalyticsRangeMode.YEAR -> yearMonth.value.plusYears(delta)
        }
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
                    rolloverEnabled = rollover,
                ),
            )
        }
    }

    fun deleteBudget(id: Long) {
        viewModelScope.launch { phase2Engine.deleteBudget(id) }
    }

    private data class BudgetContext(
        val budgets: List<Budget>,
        val allTransactions: List<com.qmgrjx.ledger.core.model.TransactionDetail>,
        val categories: List<Category>,
        val snapshots: List<NetWorthSnapshot>,
    )
}
