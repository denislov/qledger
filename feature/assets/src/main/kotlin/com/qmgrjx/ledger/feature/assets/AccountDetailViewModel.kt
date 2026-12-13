package com.qmgrjx.ledger.feature.assets

import android.os.Bundle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.qmgrjx.ledger.core.datastore.UserPreferencesRepository
import com.qmgrjx.ledger.core.domain.AccountReconciliation
import com.qmgrjx.ledger.core.domain.AccountTransactionWindow
import com.qmgrjx.ledger.core.domain.AssetOperations
import com.qmgrjx.ledger.core.domain.BalanceDeltaCalculator
import com.qmgrjx.ledger.core.domain.CreditStatementHistory
import com.qmgrjx.ledger.core.domain.LedgerEngine
import com.qmgrjx.ledger.core.domain.Phase2FinanceEngine
import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.AccountType
import com.qmgrjx.ledger.core.model.BillCycleStatus
import com.qmgrjx.ledger.core.model.CreditCardBillSummary
import com.qmgrjx.ledger.core.model.FxRate
import com.qmgrjx.ledger.core.model.Ledger
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.RepaymentAmounts
import com.qmgrjx.ledger.core.model.SharedCredit
import com.qmgrjx.ledger.core.model.Transaction
import com.qmgrjx.ledger.core.model.TransactionDetail
import com.qmgrjx.ledger.core.model.TransactionType
import com.qmgrjx.ledger.core.model.editingFields
import com.qmgrjx.ledger.core.model.hasRevolvingLimit
import com.qmgrjx.ledger.core.model.hasStatementCycle
import com.qmgrjx.ledger.core.model.sharedCreditByAccount
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.OutputStream
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Direction of a single record relative to this account's own balance. */
enum class RecordDirection { IN, OUT, NEUTRAL }

/** One row of an account ledger, already resolved to this account's own perspective. */
data class AccountRecord(
    val detail: TransactionDetail,
    val date: LocalDate,
    val time: LocalTime,
    /** Signed change to this account's balance (positive = money in). */
    val delta: Money,
    val direction: RecordDirection,
    val title: String,
    val subtitle: String,
    val balanceAfter: Money? = null,
)

data class AccountDayGroup(
    val date: LocalDate,
    val inflow: Money,
    val outflow: Money,
    val records: List<AccountRecord>,
)

data class AccountCycleGroup(
    val label: String,
    val dateRange: String,
    /** Gross purchases booked into this cycle, i.e. the size of the statement. */
    val billAmount: Money,
    /** What is still unpaid on it after repayments and refunds. */
    val dueAmount: Money,
    val status: BillCycleStatus,
    val isCurrentStatement: Boolean,
    val dayGroups: List<AccountDayGroup>,
)

enum class FlowFilter(val label: String) {
    ALL("全部"),
    OUTFLOW("流出"),
    INFLOW("流入");

    fun accepts(direction: RecordDirection): Boolean = when (this) {
        ALL -> true
        OUTFLOW -> direction == RecordDirection.OUT
        INFLOW -> direction == RecordDirection.IN
    }
}

data class AccountDetailUiState(
    val accountId: Long = 0L,
    val account: Account? = null,
    val sharedCredit: SharedCredit? = null,
    val creditBill: CreditCardBillSummary? = null,
    val dates: AccountDateRange? = null,
    val ledgerId: Long? = null,
    val ledgers: List<Ledger> = emptyList(),
    val showCycles: Boolean = false,
    val flowFilter: FlowFilter = FlowFilter.ALL,
    val totalRecordCount: Int = 0,
    val dayGroups: List<AccountDayGroup> = emptyList(),
    val billingCycles: List<AccountCycleGroup>? = null,
    val hasMore: Boolean = false,
    val nextRecordDate: LocalDate? = null,
    val loaded: Boolean = false,
    val loadError: String? = null,
    val currentCycleSpend: Money = Money.ZERO,
    /** Accounts the repay / transfer dialogs can pick from (archived ones excluded). */
    val pickerAccounts: List<Account> = emptyList(),
    val fxRates: List<FxRate> = emptyList(),
    val hideAmounts: Boolean = false,
    val activeLedgerId: Long = 1L,
) {
    val currencyCode: String get() = account?.currencyCode ?: "CNY"
    val effectiveLimit: Money get() = sharedCredit?.usage?.total ?: account?.creditLimit ?: Money.ZERO
    val availableCredit: Money
        get() = sharedCredit?.usage?.leftToSpend ?: creditBill?.availableCredit
            ?: (effectiveLimit - outstandingDebt).coerceAtLeast(Money.ZERO)
    val availableLabel: String get() = if (sharedCredit == null) "可用额度" else "共享可用额度"
    val isCreditCard: Boolean get() = account?.type?.hasStatementCycle == true
    /**
     * 还款 only makes sense on a borrowing account (信用卡 / 网贷 / 信用支付), i.e. a liability
     * that has a limit or real debt behind it. Keyed on the liability flag plus an exclusion
     * for 应付债务 (a hand-kept IOU, settled elsewhere), so a new borrowing type lights the
     * action up without editing this file; an unfilled 额度 must not hide a real debt.
     */
    val canRepay: Boolean
        get() = account?.let { acc ->
            acc.type.isLiability &&
                acc.type != AccountType.PAYABLE &&
                (acc.type.editingFields.loan || acc.principalOrLimit.isPositive || acc.balance.isNegative)
        } == true
    /** For credit cards a negative balance means outstanding debt. */
    val outstandingDebt: Money
        get() = account?.balance?.takeIf { it.isNegative }?.abs() ?: Money.ZERO

    /**
     * Whether 可用额度 can be stated at all: a limit you spend down and top back up
     * (信用卡 / 花呗 / 白条 / 分付), and one that was actually filled in.
     *
     * Loan accounts track a separate principal. Only a revolving-credit account can show an
     * available balance to spend.
     */
    val showsRevolvingLimit: Boolean
        get() = account?.let { it.type.hasRevolvingLimit && it.creditLimit.isPositive } == true

    /**
     * 额度 is absent because it was never filled in — and only on a type that would have one.
     *
     * Without the type guard a 网贷 with a ¥50,000 borrowed total would be told it "hasn't
     * filled in its limit yet" directly under the amount it did fill in.
     */
    val showsMissingLimitHint: Boolean
        get() = account?.let { it.type.hasRevolvingLimit && !it.creditLimit.isPositive } == true
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AccountDetailViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val engine: LedgerEngine,
    private val operations: AssetOperations,
    private val clock: Clock,
    private val phase2Engine: Phase2FinanceEngine,
    private val prefsRepo: UserPreferencesRepository,
) : ViewModel() {

    private val accountId: Long = savedStateHandle.get<Long>("accountId") ?: 0L

    private val initialSelection = savedStateHandle.accountActivitySelection()
    private val defaultFilters = Bundle().apply {
        putLong("ledger", initialSelection.ledgerId ?: 0L)
        putLong("start", initialSelection.dates?.start?.toEpochDay() ?: NO_ACCOUNT_DATE)
        putLong("end", initialSelection.dates?.end?.toEpochDay() ?: NO_ACCOUNT_DATE)
    }
    private val filters = savedStateHandle.getStateFlow(HISTORY_FILTERS, defaultFilters)
    private val writeError = MutableStateFlow<String?>(null)
    val accountWriteError: StateFlow<String?> = writeError
    private val reloads = MutableStateFlow(0)
    private val account = engine.observeAccount(accountId)

    private data class HistoryQuery(
        val dates: AccountDateRange?,
        val ledgerId: Long?,
        val cycles: Boolean,
        val direction: FlowFilter,
        val pageCount: Int,
    )

    private data class HistoryResult(
        val query: HistoryQuery,
        val window: AccountTransactionWindow = AccountTransactionWindow(emptyList()),
        val error: String? = null,
    )

    private val history = combine(
        filters,
        account.map { it?.scopeLedgerId to (it?.type?.hasStatementCycle == true) }.distinctUntilChanged(),
        reloads,
    ) { filter, (scope, canUseCycles), _ ->
        val cycles = canUseCycles && filter.getBoolean("cycles")
        HistoryQuery(
            dates = accountDateRange(filter.getLong("start"), filter.getLong("end")).takeUnless { cycles },
            ledgerId = scope ?: filter.getLong("ledger").takeIf { it > 0L }.takeUnless { cycles },
            cycles = cycles,
            direction = FlowFilter.valueOf(filter.getString("direction", FlowFilter.ALL.name)),
            pageCount = filter.getInt("pages", 1),
        )
    }.flatMapLatest { query ->
        val (startMs, endMs) = query.dates?.epochBounds(clock.zone) ?: (Long.MIN_VALUE to Long.MAX_VALUE)
        engine.observeAccountTransactions(
            accountId = accountId,
            ledgerId = query.ledgerId,
            startMs = startMs,
            endMs = endMs,
            pageCount = query.pageCount.takeUnless { query.cycles },
        ).map { HistoryResult(query, it) }
            .catch { emit(HistoryResult(query, error = it.message ?: "暂时无法读取账户流水")) }
    }

    private data class AccountContext(
        val account: Account?,
        val sharedCredit: SharedCredit?,
        val pickerAccounts: List<Account>,
        val ledgers: List<Ledger>,
        val activeLedgerId: Long,
        val hideAmounts: Boolean,
    )

    private val context = combine(
        engine.observeAllAccounts(), engine.observeLedgers(), prefsRepo.preferences,
    ) { all, ledgers, prefs ->
        val current = all.find { it.id == accountId }
        val scoped = all.filter { it.scopeLedgerId == current?.scopeLedgerId }
        AccountContext(
            current, sharedCreditByAccount(scoped)[accountId], scoped.filterNot { it.isArchived },
            ledgers.filterNot { it.isIsolatedAssets }, prefs.activeLedgerId, prefs.hideAmounts,
        )
    }

    val uiState: StateFlow<AccountDetailUiState> = combine(
        context, history, phase2Engine.observeAccountStatement(accountId), engine.observeFxRates(),
    ) { ctx, result, statement, fxRates ->
        val query = result.query
        val zone = clock.zone
        val allRecords = result.window.records.map {
            accountRecord(it, accountId, zone, result.window.balancesAfter[it.transaction.id])
        }
        val visible = allRecords.filter { query.direction.accepts(it.direction) }
        val bill = statement?.summary
        val cycles = statement?.takeIf { query.cycles }?.let { buildCycles(visible, it) }
        AccountDetailUiState(
            accountId = accountId,
            account = result.window.account ?: ctx.account,
            sharedCredit = ctx.sharedCredit,
            creditBill = bill,
            dates = query.dates,
            ledgerId = query.ledgerId,
            ledgers = ctx.ledgers,
            showCycles = query.cycles,
            flowFilter = query.direction,
            totalRecordCount = allRecords.size,
            dayGroups = if (cycles == null) groupAccountDays(visible) else emptyList(),
            billingCycles = cycles,
            hasMore = result.window.hasMore,
            nextRecordDate = result.window.nextRecordTime?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() },
            loaded = true,
            loadError = result.error,
            currentCycleSpend = bill?.billedSpend ?: Money.ZERO,
            pickerAccounts = ctx.pickerAccounts,
            fxRates = fxRates,
            hideAmounts = ctx.hideAmounts,
            activeLedgerId = ctx.activeLedgerId,
        )
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AccountDetailUiState(accountId = accountId),
    )

    private fun buildCycles(records: List<AccountRecord>, statement: CreditStatementHistory): List<AccountCycleGroup> =
        records.groupBy { statement.schedule.windowFor(it.date).end }.toSortedMap(reverseOrder()).mapNotNull { (end, items) ->
            val period = statement.periods[end] ?: return@mapNotNull null
            AccountCycleGroup(
                label = "${end.year}年${end.monthValue}月账单",
                dateRange = "${period.start} 至 ${period.end}",
                billAmount = period.purchases,
                dueAmount = period.remaining,
                status = period.status,
                isCurrentStatement = statement.summary.cycleEndDate == end,
                dayGroups = groupAccountDays(items),
            )
        }

    fun setDates(dates: AccountDateRange?) = changeFilters {
        putLong("start", dates?.start?.toEpochDay() ?: NO_ACCOUNT_DATE)
        putLong("end", dates?.end?.toEpochDay() ?: NO_ACCOUNT_DATE)
    }

    fun setLedger(ledgerId: Long?) = changeFilters { putLong("ledger", ledgerId ?: 0L) }

    fun showCycles(enabled: Boolean) = changeFilters { putBoolean("cycles", enabled) }

    fun setFlowFilter(filter: FlowFilter) = changeFilters { putString("direction", filter.name) }

    fun prepareCsvExport(): String? {
        val state = uiState.value
        if (state.account == null || !state.loaded || state.loadError != null) return null
        savedStateHandle[CSV_EXPORT_FILTERS] = Bundle().apply {
            putLong("ledger", state.ledgerId ?: 0L)
            putLong("start", state.dates?.start?.toEpochDay() ?: NO_ACCOUNT_DATE)
            putLong("end", state.dates?.end?.toEpochDay() ?: NO_ACCOUNT_DATE)
            putString("direction", state.flowFilter.name)
            putString("zone", clock.zone.id)
        }
        return "钱管家-账户流水-${today()}.csv"
    }

    fun cancelCsvExport() {
        savedStateHandle.remove<Bundle>(CSV_EXPORT_FILTERS)
    }

    suspend fun exportSelectedCsv(open: () -> OutputStream): Int {
        val selection = checkNotNull(savedStateHandle.remove<Bundle>(CSV_EXPORT_FILTERS)) { "请重新选择要导出的流水" }
        return withContext(Dispatchers.IO) {
            val zone = ZoneId.of(checkNotNull(selection.getString("zone")))
            val dates = accountDateRange(selection.getLong("start"), selection.getLong("end"))
            val (start, end) = dates?.epochBounds(zone) ?: (Long.MIN_VALUE to Long.MAX_VALUE)
            val ledgerId = selection.getLong("ledger").takeIf { it > 0L }
            val filter = FlowFilter.valueOf(selection.getString("direction", FlowFilter.ALL.name))
            val rows = engine.readAccountTransactions(accountId, ledgerId, start, end)
            open().bufferedWriter(Charsets.UTF_8).use { writeAccountCsv(it, rows, zone, filter) }
        }
    }

    suspend fun previewReconciliation(bankBalance: Money, cutoffMs: Long?, zone: ZoneId): AccountReconciliation =
        engine.previewAccountReconciliation(accountId, bankBalance, cutoffMs, zone)

    suspend fun confirmReconciliation(preview: AccountReconciliation, requestId: String): Long? {
        val id = engine.confirmAccountReconciliation(preview, uiState.value.activeLedgerId, requestId)
        if (id != null) phase2Engine.captureTodayNetWorthSnapshot()
        return id
    }

    fun loadMore() {
        if (!uiState.value.hasMore) return
        val current = filters.value
        savedStateHandle[HISTORY_FILTERS] = Bundle(current).apply { putInt("pages", current.getInt("pages", 1) + 1) }
    }

    fun retryHistory() {
        reloads.value++
    }

    private fun changeFilters(update: Bundle.() -> Unit) {
        savedStateHandle[HISTORY_FILTERS] = Bundle(filters.value).apply {
            update()
            putInt("pages", 1)
        }
    }

    fun toggleHideAmounts() {
        viewModelScope.launch { prefsRepo.toggleHideAmounts() }
    }

    /**
     * Repays the card this page is showing from another account. The accounting itself lives
     * in [Phase2FinanceEngine.repayCreditCard]; this only resolves the ledger and keeps the
     * net-worth snapshot in step.
     */
    fun repay(fromAccountId: Long, amounts: RepaymentAmounts, requestId: String) {
        val card = uiState.value.account ?: return
        if (fromAccountId == card.id) return
        val ledgerId = card.scopeLedgerId ?: uiState.value.activeLedgerId
        launchAccountWrite {
            phase2Engine.repayCreditCard(
                fromAccountId = fromAccountId,
                creditCardAccountId = card.id,
                amounts = amounts,
                requestId = requestId,
                ledgerId = ledgerId,
            )
        }
    }

    /**
     * Moves money between two accounts. Mirrors the editor's TRANSFER branch: the amount is
     * kept in the outgoing account's currency and the incoming side gets the converted amount.
     *
     * A fee, when given, comes out of the sending account only -- the receiving side always gets
     * the full converted amount, which is what an actual remittance does and what
     * [BalanceDeltaCalculator] already assumes (`source -= amount + fee`, `target += amount`).
     */
    fun transferTo(targetAccountId: Long, amount: Money, note: String, fee: Money = Money.ZERO) {
        val state = uiState.value
        val from = state.account ?: return
        val target = state.pickerAccounts.firstOrNull { it.id == targetAccountId } ?: return
        if (!amount.isPositive || target.id == from.id) return
        val safeFee = if (fee.isPositive) fee else Money.ZERO

        launchAccountWrite {
            val quote = requireNotNull(state.quote(from, target, amount)) { "请检查金额和汇率" }
            require(quote.received.isPositive) { "折算后的到账金额须大于 0" }
            engine.saveTransaction(
                Transaction(
                    ledgerId = engine.postingLedgerId(from.id, state.activeLedgerId),
                    type = TransactionType.TRANSFER,
                    accountId = from.id,
                    targetAccountId = target.id,
                    originalAmount = amount,
                    originalCurrency = from.currencyCode,
                    exchangeRate = quote.rate,
                    accountAmount = amount,
                    targetAmount = quote.received,
                    feeAmount = safeFee,
                    occurredAtEpochMs = clock.millis(),
                    note = note.trim(),
                ),
            )
            phase2Engine.captureTodayNetWorthSnapshot()
        }
    }

    fun today(): LocalDate = LocalDate.now(clock)

    internal fun applyAssetAction(expected: Account, action: AssetAction, onDone: (String) -> Unit) {
        val state = uiState.value
        val ledgerId = expected.scopeLedgerId ?: state.ledgerId ?: state.activeLedgerId
        launchAccountWrite {
            val message = when (action) {
                is AssetAction.Register -> {
                    operations.setDeposit(expected, action.terms)
                    if (action.terms == null) "已取消定期登记" else "已登记定期存款"
                }
                AssetAction.Settle -> {
                    operations.settleDeposit(expected, ledgerId)
                    "利息已入账"
                }
                is AssetAction.Dispose -> {
                    operations.dispose(expected, ledgerId, action.amount, action.targetId)
                    "已处置并归档"
                }
                is AssetAction.Sync -> {
                    val added = operations.syncIncome(expected, ledgerId, action.rows)
                    "新增 $added 笔收益，跳过 ${action.rows.size - added} 笔重复记录"
                }
            }
            onDone(message)
            phase2Engine.captureTodayNetWorthSnapshot()
        }
    }

    fun calibrateBalance(target: Money) {
        val account = uiState.value.account ?: return
        val ledgerId = account.scopeLedgerId ?: uiState.value.activeLedgerId
        launchAccountWrite {
            engine.calibrateAccountBalance(
                account.id, ledgerId, target,
                note = if (account.type.isPhysicalAsset) "资产估值调整" else "余额校准",
            )
            phase2Engine.captureTodayNetWorthSnapshot()
        }
    }

    fun archiveAccount() {
        val account = uiState.value.account ?: return
        launchAccountWrite {
            engine.archiveAccount(account.id)
            phase2Engine.captureTodayNetWorthSnapshot()
        }
    }

    fun dismissWriteError() {
        writeError.value = null
    }

    private fun launchAccountWrite(write: suspend () -> Unit) {
        viewModelScope.launch { reportAccountWriteError(writeError, write) }
    }

    private companion object {
        const val HISTORY_FILTERS = "accountHistoryFilters"
        const val CSV_EXPORT_FILTERS = "accountCsvExportFilters"
    }
}
