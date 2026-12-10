package com.qmgrjx.ledger.feature.assets

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.qmgrjx.ledger.core.datastore.UserPreferencesRepository
import com.qmgrjx.ledger.core.domain.BalanceDeltaCalculator
import com.qmgrjx.ledger.core.domain.LedgerEngine
import com.qmgrjx.ledger.core.domain.FxConverter
import com.qmgrjx.ledger.core.domain.Phase2FinanceEngine
import com.qmgrjx.ledger.core.domain.TransactionClassifier
import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.AccountType
import com.qmgrjx.ledger.core.model.CreditCardBillSummary
import com.qmgrjx.ledger.core.model.DEFAULT_BILLING_DAY
import com.qmgrjx.ledger.core.model.FxRate
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.Transaction
import com.qmgrjx.ledger.core.model.TransactionDetail
import com.qmgrjx.ledger.core.model.TransactionType
import com.qmgrjx.ledger.core.model.hasRevolvingLimit
import com.qmgrjx.ledger.core.model.hasStatementCycle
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

/** Where one card statement cycle stands with respect to the money still owed on it. */
enum class BillCycleStatus(val label: String) {
    /** Closed, and part of the statement is still unpaid. */
    PENDING("待还"),

    /** Closed, and everything billed in this cycle has been paid off. */
    PAID("已还清"),

    /** The cycle has not closed yet, so these purchases are not on a statement. */
    UNBILLED("未出账"),
}

/**
 * One card statement cycle (e.g. 2026.11.01-2026.11.30) with its own total and status.
 *
 * The cycle boundaries come from the card's own `billingDay`, and the amount is derived
 * with the same [TransactionClassifier] rules that [com.qmgrjx.ledger.core.domain.CreditCardBillCalculator]
 * uses, so a cycle header can never disagree with the bill card above it.
 */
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
    /** Non-null only for card accounts, which are grouped by statement cycle instead of by month. */
    val billingCycles: List<AccountCycleGroup>? = null,
    /** Gross spend booked inside the statement window that is currently being repaid. */
    val currentCycleSpend: Money = Money.ZERO,
    /** Accounts the repay / transfer dialogs can pick from (archived ones excluded). */
    val pickerAccounts: List<Account> = emptyList(),
    val fxRates: List<FxRate> = emptyList(),
    val hideAmounts: Boolean = false,
    val activeLedgerId: Long = 1L,
) {
    val currencyCode: String get() = account?.currencyCode ?: "CNY"
    val isCreditCard: Boolean get() = account?.type?.hasStatementCycle == true
    val canStepForward: Boolean get() = yearMonth < YearMonth.now()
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
                (acc.creditLimit.isPositive || acc.balance.isNegative)
        } == true
    /** For credit cards a negative balance means outstanding debt. */
    val outstandingDebt: Money
        get() = account?.balance?.takeIf { it.isNegative }?.abs() ?: Money.ZERO

    /**
     * Whether 可用额度 can be stated at all: a limit you spend down and top back up
     * (信用卡 / 花呗 / 白条 / 分付), and one that was actually filled in.
     *
     * A 网贷 and a 房贷 store an amount in the same [Account.creditLimit] field, but it is the
     * borrowed total, not a limit to spend against — saying "可用 ¥50,000" next to "欠款 ¥0.00"
     * claims money the owner does not have. [hasRevolvingLimit] is the discriminator; the asset
     * list already reads it, and this keeps both pages on the same answer.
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
    private val writeError = MutableStateFlow<String?>(null)
    val accountWriteError: StateFlow<String?> = writeError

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

    /** The four inputs that are not themselves flows: month, chip, bill and FX table. */
    private data class DetailContext(
        val yearMonth: YearMonth,
        val filter: FlowFilter,
        val bill: CreditCardBillSummary?,
        val fxRates: List<FxRate>,
    )

    val uiState: StateFlow<AccountDetailUiState> = combine(
        engine.observeAccounts(),
        recordsFlow,
        prefsRepo.preferences,
        combine(yearMonth, flowFilter, billFlow, engine.observeFxRates()) { ym, filter, bill, fx ->
            DetailContext(ym, filter, bill, fx)
        },
    ) { accounts, records, prefs, ctx ->
        buildState(
            accounts = accounts,
            records = records,
            hideAmounts = prefs.hideAmounts,
            activeLedgerId = prefs.activeLedgerId,
            yearMonth = ctx.yearMonth,
            filter = ctx.filter,
            bill = ctx.bill,
            fxRates = ctx.fxRates,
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
        fxRates: List<FxRate>,
    ): AccountDetailUiState {
        val account = accounts.firstOrNull { it.id == accountId }
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)

        // Everything this account ever touched; the month picker is applied further down.
        val allResolved = records.mapNotNull { detail ->
            val date = Instant.ofEpochMilli(detail.transaction.occurredAtEpochMs).atZone(zone).toLocalDate()
            resolveRecord(detail, accountId, date)
        }

        val resolved = allResolved.filter { YearMonth.from(it.date) == yearMonth }

        val inflow = resolved.map { it.delta }.filter { it.isPositive }.fold(Money.ZERO) { a, b -> a + b }
        val outflow = resolved.map { it.delta }.filter { it.isNegative }
            .fold(Money.ZERO) { a, b -> a + b.abs() }

        // A card statement cycle can straddle two months (11.21-12.20), so grouping a card
        // by month would split one bill into two halves and hide its real total. Cards are
        // grouped by cycle over the whole history instead; everything else stays by month.
        // A card with no 账单日 configured counts as day 1, exactly like the bill card above.
        val card = account?.takeIf { it.type.hasStatementCycle }

        val visible = when (filter) {
            FlowFilter.ALL -> if (card != null) allResolved else resolved
            FlowFilter.EXPENSE -> (if (card != null) allResolved else resolved).filter { it.delta.isNegative }
            FlowFilter.INCOME -> (if (card != null) allResolved else resolved).filter { it.delta.isPositive }
        }

        val cycles = if (card != null) {
            buildCycles(
                account = card,
                today = today,
                visible = visible,
                allRecords = allResolved,
                bill = bill,
            )
        } else {
            null
        }

        // Day cards are only used by the month-grouped (non-card) path; the card path builds
        // its own day list per cycle. Computed anyway so `dayGroups` is never a lie.
        val groups = visible
            .groupBy { it.date }
            .entries
            .sortedByDescending { it.key }
            .map { (date, items) -> dayGroupOf(date, items) }

        val statementSpend = if (account != null && bill != null) {
            allResolved.filter { it.date in bill.cycleStartDate..bill.cycleEndDate }
                .fold(Money.ZERO) { sum, record -> sum + cardSpendOf(account.id, record) }
        } else {
            Money.ZERO
        }

        // Only accounts in the same ledger scope are offered. A repayment or transfer is one
        // record with one ledgerId, so picking a counter-account that lives in another
        // (isolated) ledger would debit an account that book never sees. The card itself is
        // usually scope-null, which matches how AssetsScreen has always picked 扣款账户.
        val scopeId = account?.scopeLedgerId

        return AccountDetailUiState(
            accountId = accountId,
            account = account,
            creditBill = bill,
            yearMonth = yearMonth,
            flowFilter = filter,
            monthInflow = inflow,
            monthOutflow = outflow,
            monthNet = inflow - outflow,
            // For a card the list spans the whole history, so "is there anything at all"
            // has to be answered over that same span - otherwise a card whose records all
            // sit in an earlier month reports zero and the empty state lies.
            totalRecordCount = if (card != null) allResolved.size else resolved.size,
            dayGroups = groups,
            billingCycles = cycles,
            currentCycleSpend = statementSpend,
            // Archived accounts are excluded so a put-away account cannot be picked by
            // accident; cross-scope accounts are excluded for the reason above.
            pickerAccounts = accounts.filter { !it.isArchived && it.scopeLedgerId == scopeId },
            fxRates = fxRates,
            hideAmounts = hideAmounts,
            activeLedgerId = activeLedgerId,
        )
    }

    private fun dayGroupOf(date: LocalDate, items: List<AccountRecord>) = AccountDayGroup(
        date = date,
        inflow = items.map { it.delta }.filter { it.isPositive }.fold(Money.ZERO) { a, b -> a + b },
        outflow = items.map { it.delta }.filter { it.isNegative }
            .fold(Money.ZERO) { a, b -> a + b.abs() },
        records = items.sortedByDescending { it.detail.transaction.occurredAtEpochMs },
    )

    /**
     * Latest statement cycles first, capped so a long-lived card cannot build an endless list.
     *
     * Money is assigned the way a card issuer does it: the oldest unpaid statement is
     * settled first, and a repayment lands on the earliest bill still open rather than on
     * the month it physically happened. Without that, paying a bill in the following month
     * would leave the old cycle flagged 待还 forever while the new cycle looked overpaid.
     *
     * The live statement always reads its remaining figure straight from
     * CreditCardBillCalculator, so this header and the bill card can never disagree.
     */
    private fun buildCycles(
        account: Account,
        today: LocalDate,
        visible: List<AccountRecord>,
        allRecords: List<AccountRecord>,
        bill: CreditCardBillSummary?,
    ): List<AccountCycleGroup> {
        val billDay = (account.billingDay ?: DEFAULT_BILLING_DAY).coerceIn(1, 28)
        val allByCycle = allRecords.groupBy { cycleEndFor(it.date, billDay) }
        val visibleByCycle = visible.groupBy { cycleEndFor(it.date, billDay) }
        val liveEnd = bill?.cycleEndDate

        // Oldest first, so each repayment can be walked onto the oldest open bill. Every
        // credit counts, not just the ones dated before the live cut: a payment made on
        // 10-25 settles the bill that closed on 10-20 even though it is booked into the
        // next cycle. Whatever is left over is ignored here because the live statement
        // takes its remaining figure from the calculator, which already counts payments
        // from the start of that cycle onwards.
        val ordered = allByCycle.keys.sorted()
        val dueByCycle = mutableMapOf<LocalDate, Money>()
        var credit = allRecords.fold(Money.ZERO) { sum, record -> sum + cardCreditOf(account.id, record) }

        for (end in ordered) {
            if (liveEnd != null && end >= liveEnd) break
            val gross = allByCycle[end].orEmpty()
                .fold(Money.ZERO) { sum, record -> sum + cardSpendOf(account.id, record) }
            val applied = if (credit < gross) credit else gross
            val due = gross - applied
            credit -= applied
            dueByCycle[end] = due
        }

        return ordered
            .asReversed()
            .take(MAX_CYCLES)
            .mapNotNull { end ->
                // A cycle with nothing matching the current chip is dropped, but its header
                // figures still come from the full history above.
                val dayItems = visibleByCycle[end].orEmpty()
                if (dayItems.isEmpty()) return@mapNotNull null

                val start = cycleStartFor(end, billDay)
                val gross = allByCycle[end].orEmpty()
                    .fold(Money.ZERO) { sum, record -> sum + cardSpendOf(account.id, record) }
                val isLiveStatement = liveEnd == end
                val due = when {
                    isLiveStatement -> bill?.billedDueAmount ?: Money.ZERO
                    end.isAfter(today) -> gross
                    else -> dueByCycle[end] ?: gross
                }
                val status = when {
                    end.isAfter(today) -> BillCycleStatus.UNBILLED
                    !due.isPositive -> BillCycleStatus.PAID
                    else -> BillCycleStatus.PENDING
                }
                AccountCycleGroup(
                    label = "${end.year}年${end.monthValue}月账单",
                    dateRange = "${start.year}.${pad(start.monthValue)}.${pad(start.dayOfMonth)}" +
                        "-${end.year}.${pad(end.monthValue)}.${pad(end.dayOfMonth)}",
                    billAmount = gross,
                    dueAmount = due,
                    status = status,
                    isCurrentStatement = isLiveStatement,
                    dayGroups = dayItems
                        .groupBy { it.date }
                        .entries
                        .sortedByDescending { it.key }
                        .map { (date, items) -> dayGroupOf(date, items) },
                )
            }
    }

    /** Statement day of the cycle a single record falls into (spend after the cut belongs to the next bill). */
    private fun cycleEndFor(date: LocalDate, billDay: Int): LocalDate =
        if (date.dayOfMonth <= billDay) {
            date.withDayOfMonth(billDay)
        } else {
            YearMonth.from(date).plusMonths(1).atDay(billDay)
        }

    private fun cycleStartFor(cycleEnd: LocalDate, billDay: Int): LocalDate =
        YearMonth.from(cycleEnd).minusMonths(1).atDay(billDay).plusDays(1)

    /** Purchases minus money paid back, exactly as the bill calculator splits them. */
    private fun cardSpendOf(cardId: Long, record: AccountRecord): Money {
        val tx = record.detail.transaction
        return if (tx.accountId == cardId && TransactionClassifier.countsInCardSpend(tx.type)) {
            tx.accountAmount + tx.feeAmount
        } else {
            Money.ZERO
        }
    }

    private fun cardCreditOf(cardId: Long, record: AccountRecord): Money {
        val tx = record.detail.transaction
        val isCredit = TransactionClassifier.countsInCardCredit(tx.type) &&
            (tx.targetAccountId == cardId || (tx.accountId == cardId && tx.type != TransactionType.TRANSFER))
        if (!isCredit) return Money.ZERO
        return if (tx.targetAccountId == cardId) tx.targetAmount ?: tx.accountAmount else tx.accountAmount
    }

    private fun pad(value: Int): String = value.toString().padStart(2, '0')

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

    /**
     * Repays the card this page is showing from another account. The accounting itself lives
     * in [Phase2FinanceEngine.repayCreditCard]; this only resolves the ledger and keeps the
     * net-worth snapshot in step.
     */
    fun repay(fromAccountId: Long, amount: Money) {
        val card = uiState.value.account ?: return
        if (!amount.isPositive || fromAccountId == card.id) return
        val ledgerId = card.scopeLedgerId ?: uiState.value.activeLedgerId
        launchAccountWrite {
            phase2Engine.repayCreditCard(
                fromAccountId = fromAccountId,
                creditCardAccountId = card.id,
                amount = amount,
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

        val rates = state.fxRates
        val crossCurrency = !from.currencyCode.equals(target.currencyCode, ignoreCase = true)
        val targetAmount = if (crossCurrency) {
            FxConverter.convert(amount, from.currencyCode, target.currencyCode, rates)
        } else {
            amount
        }
        val rate = if (crossCurrency) {
            FxConverter.resolveRate(from.currencyCode, target.currencyCode, rates)
                .stripTrailingZeros().toPlainString()
        } else {
            "1.0000"
        }

        launchAccountWrite {
            engine.saveTransaction(
                Transaction(
                    ledgerId = engine.postingLedgerId(from.id, state.activeLedgerId),
                    type = TransactionType.TRANSFER,
                    accountId = from.id,
                    targetAccountId = target.id,
                    originalAmount = amount,
                    originalCurrency = from.currencyCode,
                    exchangeRate = rate,
                    accountAmount = amount,
                    targetAmount = targetAmount,
                    feeAmount = safeFee,
                    occurredAtEpochMs = System.currentTimeMillis(),
                    note = note.trim(),
                ),
            )
            phase2Engine.captureTodayNetWorthSnapshot()
        }
    }

    fun calibrateBalance(target: Money) {
        val account = uiState.value.account ?: return
        val ledgerId = account.scopeLedgerId ?: uiState.value.activeLedgerId
        launchAccountWrite {
            engine.calibrateAccountBalance(account.id, ledgerId, target)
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
        /** Enough history to page through a year of statements without an unbounded list. */
        const val MAX_CYCLES = 12
    }
}
