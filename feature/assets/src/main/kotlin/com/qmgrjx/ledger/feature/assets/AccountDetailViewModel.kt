package com.qmgrjx.ledger.feature.assets

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.qmgrjx.ledger.core.datastore.UserPreferencesRepository
import com.qmgrjx.ledger.core.domain.BalanceDeltaCalculator
import com.qmgrjx.ledger.core.domain.LedgerEngine
import com.qmgrjx.ledger.core.domain.Phase2FinanceEngine
import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.AccountType
import com.qmgrjx.ledger.core.model.CreditCardBillSummary
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.TransactionDetail
import com.qmgrjx.ledger.core.model.TransactionType
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject

/** Direction of a single record relative to this account's own balance. */
enum class RecordDirection { IN, OUT, NEUTRAL }

/** One row of an account ledger, already resolved to this account's own perspective. */
data class AccountRecord(
    val detail: TransactionDetail,
    val date: LocalDate,
    /** Signed change to this account's balance (positive = money in). */
    val delta: Money,
    val direction: RecordDirection,
    val title: String,
    val subtitle: String,
)

data class AccountDayGroup(
    val date: LocalDate,
    val inflow: Money,
    val outflow: Money,
    val records: List<AccountRecord>,
)

enum class FlowFilter(val label: String) {
    ALL("全部"),
    EXPENSE("支出"),
    INCOME("收入"),
}

data class AccountDetailUiState(
    val accountId: Long = 0L,
    val account: Account? = null,
    val creditBill: CreditCardBillSummary? = null,
    val yearMonth: YearMonth = YearMonth.now(),
    val flowFilter: FlowFilter = FlowFilter.ALL,
    val monthInflow: Money = Money.ZERO,
    val monthOutflow: Money = Money.ZERO,
    val monthNet: Money = Money.ZERO,
    val totalRecordCount: Int = 0,
    val dayGroups: List<AccountDayGroup> = emptyList(),
    val hideAmounts: Boolean = false,
    val activeLedgerId: Long = 1L,
) {
    val currencyCode: String get() = account?.currencyCode ?: "CNY"
    val isCreditCard: Boolean get() = account?.type == AccountType.CREDIT_CARD
    val canStepForward: Boolean get() = yearMonth < YearMonth.now()
    /** For credit cards a negative balance means outstanding debt. */
    val outstandingDebt: Money
        get() = account?.balance?.takeIf { it.isNegative }?.abs() ?: Money.ZERO
}

@HiltViewModel
class AccountDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val engine: LedgerEngine,
    private val phase2Engine: Phase2FinanceEngine,
    private val prefsRepo: UserPreferencesRepository,
) : ViewModel() {

    private val accountId: Long = savedStateHandle.get<Long>("accountId") ?: 0L

    private val yearMonth = MutableStateFlow(YearMonth.now())
    private val flowFilter = MutableStateFlow(FlowFilter.ALL)

    private val recordsFlow = if (accountId <= 0L) {
        flowOf(emptyList())
    } else {
        engine.observeAccountTransactions(accountId)
    }

    private val billFlow = if (accountId <= 0L) {
        flowOf(null)
    } else {
        phase2Engine.observeCreditCardBills()
            .map { bills -> bills.firstOrNull { it.account.id == accountId } }
    }

    val uiState: StateFlow<AccountDetailUiState> = combine(
        engine.observeAccounts(),
        recordsFlow,
        prefsRepo.preferences,
        combine(yearMonth, flowFilter) { ym, filter -> ym to filter },
        billFlow,
    ) { accounts, records, prefs, (ym, filter), bill ->
        buildState(
            accounts = accounts,
            records = records,
            hideAmounts = prefs.hideAmounts,
            activeLedgerId = prefs.activeLedgerId,
            yearMonth = ym,
            filter = filter,
            bill = bill,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AccountDetailUiState(accountId = accountId),
    )

    private fun buildState(
        accounts: List<Account>,
        records: List<TransactionDetail>,
        hideAmounts: Boolean,
        activeLedgerId: Long,
        yearMonth: YearMonth,
        filter: FlowFilter,
        bill: CreditCardBillSummary?,
    ): AccountDetailUiState {
        val account = accounts.firstOrNull { it.id == accountId }
        val zone = ZoneId.systemDefault()

        val resolved = records.mapNotNull { detail ->
            val date = Instant.ofEpochMilli(detail.transaction.occurredAtEpochMs).atZone(zone).toLocalDate()
            if (YearMonth.from(date) != yearMonth) return@mapNotNull null
            resolveRecord(detail, accountId, date)
        }

        val inflow = resolved.map { it.delta }.filter { it.isPositive }.fold(Money.ZERO) { a, b -> a + b }
        val outflow = resolved.map { it.delta }.filter { it.isNegative }
            .fold(Money.ZERO) { a, b -> a + b.abs() }

        val visible = when (filter) {
            FlowFilter.ALL -> resolved
            FlowFilter.EXPENSE -> resolved.filter { it.delta.isNegative }
            FlowFilter.INCOME -> resolved.filter { it.delta.isPositive }
        }

        val groups = visible
            .groupBy { it.date }
            .entries
            .sortedByDescending { it.key }
            .map { (date, items) ->
                AccountDayGroup(
                    date = date,
                    inflow = items.map { it.delta }.filter { it.isPositive }.fold(Money.ZERO) { a, b -> a + b },
                    outflow = items.map { it.delta }.filter { it.isNegative }
                        .fold(Money.ZERO) { a, b -> a + b.abs() },
                    records = items.sortedByDescending { it.detail.transaction.occurredAtEpochMs },
                )
            }

        return AccountDetailUiState(
            accountId = accountId,
            account = account,
            creditBill = bill,
            yearMonth = yearMonth,
            flowFilter = filter,
            monthInflow = inflow,
            monthOutflow = outflow,
            monthNet = inflow - outflow,
            totalRecordCount = resolved.size,
            dayGroups = groups,
            hideAmounts = hideAmounts,
            activeLedgerId = activeLedgerId,
        )
    }

    /**
     * Converts a transaction into this account's perspective: exact signed balance delta
     * plus a readable title/subtitle (counterparty-aware for transfers and repayments).
     */
    private fun resolveRecord(
        detail: TransactionDetail,
        accountId: Long,
        date: LocalDate,
    ): AccountRecord? {
        val tx = detail.transaction
        val delta = BalanceDeltaCalculator.computeDeltas(tx)
            .filter { it.accountId == accountId }
            .fold(Money.ZERO) { a, b -> a + b.delta }
        val ownSideName = detail.account?.name ?: ""
        val otherSideName = detail.targetAccount?.name ?: ""

        val title = when (tx.type) {
            TransactionType.TRANSFER -> if (tx.accountId == accountId) {
                "转出至 $otherSideName"
            } else {
                "来自 $ownSideName 的转入"
            }
            TransactionType.REPAYMENT -> if (tx.accountId == accountId) {
                "信用卡还款 → $otherSideName"
            } else {
                "收到还款 ← $ownSideName"
            }
            TransactionType.BALANCE_ADJUSTMENT -> "余额校准"
            TransactionType.REIMBURSE_EXPENSE -> "垫付报销"
            TransactionType.REIMBURSE_SETTLE -> "报销到账"
            TransactionType.INSTALLMENT_BUY -> "分期消费"
            TransactionType.INSTALLMENT_PAY -> "分期还款"
            TransactionType.LOAN_OUT, TransactionType.LOAN_IN -> tx.type.displayNameZh
            TransactionType.INVESTMENT_BUY -> "投资买入"
            TransactionType.INVESTMENT_SELL -> "投资卖出"
            TransactionType.INVESTMENT_DIVIDEND -> "投资分红"
            TransactionType.REFUND -> "退款"
            else -> {
                val parent = detail.parentCategory?.name
                val cat = detail.category?.name ?: tx.type.displayNameZh
                if (parent != null && parent != cat) "$parent · $cat" else cat
            }
        }

        val subtitleParts = buildList {
            if (tx.merchant.isNotBlank()) add(tx.merchant)
            if (tx.note.isNotBlank()) add(tx.note)
            if (detail.tags.isNotEmpty()) add(detail.tags.joinToString(" ") { "#${it.name}" })
        }

        val direction = when {
            delta.isPositive -> RecordDirection.IN
            delta.isNegative -> RecordDirection.OUT
            else -> RecordDirection.NEUTRAL
        }

        return AccountRecord(
            detail = detail,
            date = date,
            delta = delta,
            direction = direction,
            title = title,
            subtitle = subtitleParts.joinToString(" · "),
        )
    }

    fun previousMonth() {
        yearMonth.value = yearMonth.value.minusMonths(1)
    }

    fun nextMonth() {
        val next = yearMonth.value.plusMonths(1)
        if (next <= YearMonth.now()) yearMonth.value = next
    }

    fun setFlowFilter(filter: FlowFilter) {
        flowFilter.value = filter
    }

    fun toggleHideAmounts() {
        viewModelScope.launch { prefsRepo.toggleHideAmounts() }
    }

    fun calibrateBalance(target: Money) {
        val account = uiState.value.account ?: return
        val ledgerId = account.scopeLedgerId ?: uiState.value.activeLedgerId
        viewModelScope.launch {
            engine.calibrateAccountBalance(account.id, ledgerId, target)
            phase2Engine.captureTodayNetWorthSnapshot()
        }
    }

    fun archiveAccount() {
        val account = uiState.value.account ?: return
        viewModelScope.launch {
            engine.archiveAccount(account.id)
            phase2Engine.captureTodayNetWorthSnapshot()
        }
    }
}
