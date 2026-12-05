package com.qmgrjx.ledger.feature.ledger

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.qmgrjx.ledger.core.datastore.UserPreferencesRepository
import com.qmgrjx.ledger.core.domain.AnalyticsCalculator
import com.qmgrjx.ledger.core.domain.LedgerEngine
import com.qmgrjx.ledger.core.model.Ledger
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.PeriodSummary
import com.qmgrjx.ledger.core.model.TransactionDetail
import com.qmgrjx.ledger.core.model.TransactionType
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject

data class DayTransactionGroup(
    val date: LocalDate,
    val expenseTotal: Money,
    val incomeTotal: Money,
    val items: List<TransactionDetail>,
)

data class LedgerUiState(
    val activeLedger: Ledger? = null,
    val allLedgers: List<Ledger> = emptyList(),
    val yearMonth: YearMonth = YearMonth.now(),
    val summary: PeriodSummary = PeriodSummary("CNY", Money.ZERO, Money.ZERO),
    val dayGroups: List<DayTransactionGroup> = emptyList(),
    val hideAmounts: Boolean = false,
    val searchQuery: String = "",
    val isCalendarView: Boolean = false,
    val selectedCalendarDay: Int? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LedgerViewModel @Inject constructor(
    private val engine: LedgerEngine,
    private val prefsRepo: UserPreferencesRepository,
) : ViewModel() {

    private val selectedMonth = MutableStateFlow(YearMonth.now())
    private val searchQuery = MutableStateFlow("")
    private val isCalendarView = MutableStateFlow(false)
    private val selectedCalendarDay = MutableStateFlow<Int?>(null)

    private val activeLedgerFlow = combine(
        engine.observeLedgers(),
        prefsRepo.preferences,
    ) { ledgers, prefs ->
        val active = ledgers.firstOrNull { it.id == prefs.activeLedgerId } ?: ledgers.firstOrNull()
        Triple(active, ledgers, prefs)
    }

    private val transactionsFlow = combine(
        activeLedgerFlow,
        selectedMonth,
        searchQuery,
    ) { (active, _, _), month, query ->
        Triple(active?.id ?: 1L, month, query.trim())
    }.flatMapLatest { (ledgerId, month, query) ->
        if (query.isNotEmpty()) {
            // Cross-month full-ledger FTS4 search when user types a search query
            engine.searchTransactionsFts(ledgerId, query)
        } else {
            val zone = ZoneId.systemDefault()
            val startMs = month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val endMs = month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
            engine.observeTransactions(ledgerId, startMs, endMs)
        }
    }

    val uiState: StateFlow<LedgerUiState> = combine(
        activeLedgerFlow,
        selectedMonth,
        transactionsFlow,
        engine.observeFxRates(),
        combine(searchQuery, isCalendarView, selectedCalendarDay) { q, cal, day -> Triple(q, cal, day) },
    ) { (activeLedger, allLedgers, prefs), month, transactions, fxRates, filterState ->
        val (query, calendarMode, selectedDay) = filterState
        val currency = activeLedger?.defaultCurrency ?: prefs.baseCurrency
        val zone = ZoneId.systemDefault()

        val filtered = transactions.filter { detail ->
            val matchesQuery = query.isBlank() || listOf(
                detail.category?.name.orEmpty(),
                detail.parentCategory?.name.orEmpty(),
                detail.account?.name.orEmpty(),
                detail.targetAccount?.name.orEmpty(),
                detail.transaction.merchant,
                detail.transaction.note,
                detail.transaction.member,
                detail.transaction.project,
                detail.tags.joinToString(" ") { it.name },
            ).any { it.contains(query, ignoreCase = true) }

            val matchesDay = !calendarMode || selectedDay == null ||
                Instant.ofEpochMilli(detail.transaction.occurredAtEpochMs).atZone(zone).dayOfMonth == selectedDay

            matchesQuery && matchesDay
        }

        val summary = AnalyticsCalculator.computePeriodSummary(transactions, currency, fxRates)

        val groups = filtered
            .groupBy { detail ->
                Instant.ofEpochMilli(detail.transaction.occurredAtEpochMs).atZone(zone).toLocalDate()
            }
            .entries
            .sortedByDescending { it.key }
            .map { (date, items) ->
                var dayExpense = Money.ZERO
                var dayIncome = Money.ZERO
                items.forEach { d ->
                    when (d.transaction.type) {
                        TransactionType.EXPENSE -> dayExpense += d.transaction.accountAmount
                        TransactionType.INCOME -> dayIncome += d.transaction.accountAmount
                        else -> Unit
                    }
                }
                DayTransactionGroup(
                    date = date,
                    expenseTotal = dayExpense,
                    incomeTotal = dayIncome,
                    items = items,
                )
            }

        LedgerUiState(
            activeLedger = activeLedger,
            allLedgers = allLedgers,
            yearMonth = month,
            summary = summary,
            dayGroups = groups,
            hideAmounts = prefs.hideAmounts,
            searchQuery = query,
            isCalendarView = calendarMode,
            selectedCalendarDay = selectedDay,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = LedgerUiState(),
    )

    fun selectLedger(ledgerId: Long) {
        viewModelScope.launch {
            prefsRepo.setActiveLedgerId(ledgerId)
        }
    }

    fun previousMonth() {
        selectedMonth.value = selectedMonth.value.minusMonths(1)
        selectedCalendarDay.value = null
    }

    fun nextMonth() {
        selectedMonth.value = selectedMonth.value.plusMonths(1)
        selectedCalendarDay.value = null
    }

    fun toggleHideAmounts() {
        viewModelScope.launch { prefsRepo.toggleHideAmounts() }
    }

    fun updateSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun toggleCalendarView() {
        isCalendarView.value = !isCalendarView.value
        if (!isCalendarView.value) selectedCalendarDay.value = null
    }

    fun selectCalendarDay(day: Int?) {
        selectedCalendarDay.value = if (selectedCalendarDay.value == day) null else day
    }

    fun deleteTransaction(id: Long) {
        viewModelScope.launch { engine.deleteTransaction(id) }
    }
}
