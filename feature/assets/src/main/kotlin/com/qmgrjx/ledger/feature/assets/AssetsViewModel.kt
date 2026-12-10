package com.qmgrjx.ledger.feature.assets

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.qmgrjx.ledger.core.datastore.UserPreferencesRepository
import com.qmgrjx.ledger.core.domain.AnalyticsCalculator
import com.qmgrjx.ledger.core.domain.FxConverter
import com.qmgrjx.ledger.core.domain.LedgerEngine
import com.qmgrjx.ledger.core.domain.Phase2FinanceEngine
import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.AccountType
import com.qmgrjx.ledger.core.model.AssetOverview
import com.qmgrjx.ledger.core.model.CreditCardBillSummary
import com.qmgrjx.ledger.core.model.DebtDirection
import com.qmgrjx.ledger.core.model.DebtRecord
import com.qmgrjx.ledger.core.model.FxRate
import com.qmgrjx.ledger.core.model.InstallmentPlan
import com.qmgrjx.ledger.core.model.Ledger
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.PortfolioOverview
import com.qmgrjx.ledger.core.model.TransactionDetail
import com.qmgrjx.ledger.core.model.hasStatementCycle
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

data class AssetsUiState(
    val overview: AssetOverview = AssetOverview("CNY", Money.ZERO, Money.ZERO, Money.ZERO, emptyMap()),
    val portfolioOverview: PortfolioOverview = PortfolioOverview("CNY", Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO, 0f, emptyList()),
    val creditCardBills: Map<Long, CreditCardBillSummary> = emptyMap(),
    val pendingReimbursements: List<TransactionDetail> = emptyList(),
    val debts: List<DebtRecord> = emptyList(),
    val installmentPlans: List<InstallmentPlan> = emptyList(),
    val isolatedLedgers: List<Ledger> = emptyList(),
    val selectedIsolatedLedgerId: Long? = null,
    val cashAccounts: List<Account> = emptyList(),
    val creditAccounts: List<Account> = emptyList(),
    /** Accounts the user has put away. Kept separate so they never inflate any total. */
    val archivedAccounts: List<Account> = emptyList(),
    val fxRates: List<FxRate> = emptyList(),
    val hideAmounts: Boolean = false,
    val activeLedgerId: Long = 1L,
) {
    fun convertToBase(account: Account): Money =
        FxConverter.convert(account.balance, account.currencyCode, overview.baseCurrency, fxRates)

    /** True when the user has no accounts at all, so the screen owes them a way in. */
    val hasNoAccounts: Boolean get() = overview.groupedAccounts.isEmpty()

    /**
     * Whether an account's money is part of 净资产. Mirrors AnalyticsCalculator: inside a
     * standalone ledger every account counts, otherwise only the ones the user kept in.
     */
    fun countsTowardNetWorth(account: Account): Boolean =
        selectedIsolatedLedgerId != null || account.includeInNetWorth
}

internal suspend fun reportAccountWriteError(error: MutableStateFlow<String?>, write: suspend () -> Unit) {
    try {
        write()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        error.value = failure.message ?: "账户操作失败"
    }
}

@HiltViewModel
class AssetsViewModel @Inject constructor(
    private val engine: LedgerEngine,
    private val phase2Engine: Phase2FinanceEngine,
    private val prefsRepo: UserPreferencesRepository,
) : ViewModel() {

    private val selectedIsolatedLedgerId = MutableStateFlow<Long?>(null)
    private val writeError = MutableStateFlow<String?>(null)
    val accountWriteError: StateFlow<String?> = writeError

    private val phase2Flow = combine(
        phase2Engine.observeHoldings(),
        phase2Engine.observeCreditCardBills(),
        phase2Engine.observePendingReimbursements(),
        phase2Engine.observeDebts(),
        phase2Engine.observeInstallmentPlans(),
    ) { holdings, bills, reimbursements, debts, plans ->
        Phase2Bundle(holdings, bills, reimbursements, debts, plans)
    }

    val uiState: StateFlow<AssetsUiState> = combine(
        engine.observeAccounts(),
        engine.observeLedgers(),
        engine.observeFxRates(),
        prefsRepo.preferences,
        combine(selectedIsolatedLedgerId, phase2Flow, engine.observeArchivedAccounts()) { iso, p2, archived ->
            ScopeBundle(iso, p2, archived)
        },
    ) { accounts, ledgers, fxRates, prefs, scope ->
        val isolatedId = scope.isolatedId
        val p2 = scope.phase2
        val archived = scope.archived
        val isolatedLedgers = ledgers.filter { it.isIsolatedAssets }
        val validIsolatedId = isolatedId?.takeIf { id -> isolatedLedgers.any { it.id == id } }
        val overview = AnalyticsCalculator.computeAssetOverview(
            accounts = accounts,
            baseCurrency = prefs.baseCurrency,
            fxRates = fxRates,
            includeIsolatedLedgerId = validIsolatedId,
            holdings = p2.holdings,
        )
        val portfolio = AnalyticsCalculator.computePortfolioOverview(
            holdings = p2.holdings,
            baseCurrency = prefs.baseCurrency,
            fxRates = fxRates,
        )
        AssetsUiState(
            overview = overview,
            portfolioOverview = portfolio,
            creditCardBills = p2.bills.associateBy { it.account.id },
            pendingReimbursements = p2.reimbursements,
            debts = p2.debts,
            installmentPlans = p2.plans,
            isolatedLedgers = isolatedLedgers,
            selectedIsolatedLedgerId = validIsolatedId,
            cashAccounts = accounts.filter {
                !it.isArchived && it.scopeLedgerId == null &&
                    it.type in CASH_ACCOUNT_TYPES
            },
            creditAccounts = accounts.filter {
                !it.isArchived && it.scopeLedgerId == null &&
                    it.type.hasStatementCycle
            },
            archivedAccounts = archived.filter {
                if (validIsolatedId == null) it.scopeLedgerId == null else it.scopeLedgerId == validIsolatedId
            },
            fxRates = fxRates,
            hideAmounts = prefs.hideAmounts,
            activeLedgerId = prefs.activeLedgerId,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AssetsUiState(),
    )

    fun selectScope(isolatedLedgerId: Long?) {
        selectedIsolatedLedgerId.value = isolatedLedgerId
    }

    fun toggleHideAmounts() {
        viewModelScope.launch { prefsRepo.toggleHideAmounts() }
    }

    fun saveAccount(
        id: Long,
        name: String,
        type: AccountType,
        currencyCode: String,
        initialBalance: Money,
        creditLimit: Money,
        billingDay: Int?,
        repaymentDay: Int?,
        scopeLedgerId: Long?,
        includeInNetWorth: Boolean,
        /** What the user picked. null / blank means "not chosen", and the type decides. */
        icon: String? = null,
        colorArgb: Long? = null,
        /** Puts the account above the others in its group. */
        isPinned: Boolean = false,
    ) {
        val resolvedIcon = icon?.takeIf { it.isNotBlank() } ?: defaultIconFor(type)
        val resolvedColor = colorArgb?.takeIf { it != 0L } ?: defaultColorFor(type)
        val resolvedSortOrder = resolveSortOrder(id, isPinned)
        launchAccountWrite {
            engine.saveAccount(
                Account(
                    id = id,
                    name = name.trim(),
                    type = type,
                    currencyCode = currencyCode.uppercase(),
                    balance = initialBalance,
                    creditLimit = creditLimit,
                    billingDay = billingDay,
                    repaymentDay = repaymentDay,
                    scopeLedgerId = scopeLedgerId,
                    includeInNetWorth = includeInNetWorth,
                    icon = resolvedIcon,
                    colorArgb = resolvedColor,
                    sortOrder = resolvedSortOrder,
                ),
            )
            phase2Engine.captureTodayNetWorthSnapshot()
        }
    }

    /**
     * Pinned accounts sort to the very top (-1). Everything else keeps the slot it already had,
     * or lands at the end of the list when it is new, so the user's order never gets reshuffled
     * behind their back.
     */
    private fun resolveSortOrder(id: Long, isPinned: Boolean): Int {
        val all = uiState.value.overview.groupedAccounts.values.flatten()
        if (isPinned) return PINNED_SORT_ORDER
        val existing = all.firstOrNull { it.id == id }
        if (existing != null && existing.sortOrder >= 0) return existing.sortOrder
        val maxOrder = all.maxOfOrNull { it.sortOrder } ?: 0
        return if (maxOrder < 0) 0 else maxOrder + 1
    }


    fun calibrateBalance(accountId: Long, targetBalance: Money) {
        val ledgerId = uiState.value.selectedIsolatedLedgerId ?: uiState.value.activeLedgerId
        launchAccountWrite {
            engine.calibrateAccountBalance(accountId, ledgerId, targetBalance)
            phase2Engine.captureTodayNetWorthSnapshot()
        }
    }

    fun archiveAccount(accountId: Long) {
        launchAccountWrite {
            engine.archiveAccount(accountId)
            phase2Engine.captureTodayNetWorthSnapshot()
        }
    }

    /** Brings an archived account back into the list, with its history intact. */
    fun restoreAccount(accountId: Long) {
        launchAccountWrite {
            engine.restoreAccount(accountId)
            phase2Engine.captureTodayNetWorthSnapshot()
        }
    }

    fun repayCreditCard(fromAccountId: Long, cardAccountId: Long, amount: Money) {
        launchAccountWrite {
            phase2Engine.repayCreditCard(
                fromAccountId = fromAccountId,
                creditCardAccountId = cardAccountId,
                amount = amount,
                ledgerId = uiState.value.activeLedgerId,
            )
        }
    }

    fun settleReimbursement(expenseId: Long, receiveAccountId: Long, amount: Money) {
        launchAccountWrite {
            phase2Engine.settleReimbursements(
                expenseIds = listOf(expenseId),
                receiveAccountId = receiveAccountId,
                receivedAmount = amount,
                ledgerId = uiState.value.activeLedgerId,
            )
        }
    }

    fun dismissWriteError() {
        writeError.value = null
    }

    private fun launchAccountWrite(write: suspend () -> Unit) {
        viewModelScope.launch { reportAccountWriteError(writeError, write) }
    }

    fun createDebt(direction: DebtDirection, counterparty: String, accountId: Long, principal: Money, note: String) {
        viewModelScope.launch {
            phase2Engine.createDebt(
                direction = direction,
                counterparty = counterparty,
                accountId = accountId,
                ledgerId = uiState.value.activeLedgerId,
                principal = principal,
                dueEpochDay = null,
                note = note,
            )
        }
    }

    fun recordDebtRepayment(debtId: Long, amount: Money, accountId: Long) {
        viewModelScope.launch {
            phase2Engine.recordDebtRepayment(debtId, amount, accountId)
        }
    }

    fun createInstallmentPlan(
        title: String,
        accountId: Long,
        totalPrincipal: Money,
        feePerPeriod: Money,
        totalPeriods: Int,
    ) {
        val today = LocalDate.now()
        viewModelScope.launch {
            phase2Engine.createInstallmentPlan(
                InstallmentPlan(
                    ledgerId = uiState.value.activeLedgerId,
                    accountId = accountId,
                    title = title.trim(),
                    currencyCode = "CNY",
                    totalPrincipal = totalPrincipal,
                    feePerPeriod = feePerPeriod,
                    totalPeriods = totalPeriods.coerceIn(1, 60),
                    completedPeriods = 0,
                    startEpochDay = today.toEpochDay(),
                    nextDueEpochDay = today.toEpochDay(),
                ),
            )
        }
    }

    fun postNextInstallment(planId: Long) {
        viewModelScope.launch { phase2Engine.postNextInstallmentPeriod(planId) }
    }

    private data class ScopeBundle(
        val isolatedId: Long?,
        val phase2: Phase2Bundle,
        val archived: List<Account>,
    )

    private data class Phase2Bundle(
        val holdings: List<com.qmgrjx.ledger.core.model.Holding>,
        val bills: List<CreditCardBillSummary>,
        val reimbursements: List<TransactionDetail>,
        val debts: List<DebtRecord>,
        val plans: List<InstallmentPlan>,
    )

    companion object {
        /**
         * Accounts money can be paid *from*: 报销到账、还款、买入理财都从这里扣。
         *
         * This list stays here rather than moving next to [hasStatementCycle]: it answers a different
         * question (can I pay out of it?) and the two sets are not mirror images — 应收债权 belongs to
         * neither, and 储值卡 can pay without having a bill.
         */
        val CASH_ACCOUNT_TYPES: Set<AccountType> = setOf(
            AccountType.CASH,
            AccountType.BANK,
            AccountType.E_WALLET,
            AccountType.PREPAID,
        )

        /** Pinned accounts sort above every unpinned one. */
        const val PINNED_SORT_ORDER: Int = -1

        fun defaultIconFor(type: AccountType): String = when (type) {
            AccountType.CASH -> "cash"
            AccountType.BANK -> "bank"
            AccountType.E_WALLET -> "pay_wallet"
            AccountType.PREPAID -> "prepaid"
            AccountType.CREDIT_CARD -> "credit_card"
            AccountType.CREDIT_PAY -> "credit_pay"
            AccountType.LOAN -> "loan"
            AccountType.MORTGAGE -> "mortgage"
            AccountType.INVESTMENT -> "trending_up"
            AccountType.RECEIVABLE -> "savings"
            AccountType.PAYABLE -> "payments"
            AccountType.FIXED_ASSET -> "home"
            AccountType.VALUABLE -> "valuable"
        }

        fun defaultColorFor(type: AccountType): Long = when (type) {
            AccountType.CASH -> 0xFF0E7C66L
            AccountType.BANK -> 0xFF1565C0L
            AccountType.E_WALLET -> 0xFF07C160L
            AccountType.PREPAID -> 0xFF00897BL
            AccountType.CREDIT_CARD -> 0xFF6B4EFFL
            AccountType.CREDIT_PAY -> 0xFF8E24AAL
            AccountType.LOAN -> 0xFFD81B60L
            AccountType.MORTGAGE -> 0xFF5D4037L
            AccountType.INVESTMENT -> 0xFFEF6C00L
            AccountType.RECEIVABLE -> 0xFF00838FL
            AccountType.PAYABLE -> 0xFFC62828L
            AccountType.FIXED_ASSET -> 0xFF546E7AL
            AccountType.VALUABLE -> 0xFF9E7C2AL
        }
    }
}
