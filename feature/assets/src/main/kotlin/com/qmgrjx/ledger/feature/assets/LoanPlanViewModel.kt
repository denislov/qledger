package com.qmgrjx.ledger.feature.assets

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.qmgrjx.ledger.core.datastore.UserPreferencesRepository
import com.qmgrjx.ledger.core.domain.LedgerEngine
import com.qmgrjx.ledger.core.domain.LoanPlanEngine
import com.qmgrjx.ledger.core.domain.Phase2FinanceEngine
import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.FxRate
import com.qmgrjx.ledger.core.model.LoanContractDraft
import com.qmgrjx.ledger.core.model.LoanPlanOverview
import com.qmgrjx.ledger.core.model.LoanPlanSnapshot
import com.qmgrjx.ledger.core.model.LoanPrepayment
import com.qmgrjx.ledger.core.model.RepaymentAmounts
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

internal data class LoanPlanPageState(
    val overview: LoanPlanOverview? = null,
    val fundingAccounts: List<Account> = emptyList(),
    val fxRates: List<FxRate> = emptyList(),
    val ledgerId: Long = 1L,
    val hideAmounts: Boolean = false,
    val loading: Boolean = true,
)

@HiltViewModel
class LoanPlanViewModel @Inject constructor(
    handle: SavedStateHandle,
    private val plans: LoanPlanEngine,
    private val finance: Phase2FinanceEngine,
    ledger: LedgerEngine,
    preferences: UserPreferencesRepository,
) : ViewModel() {
    private val accountId = checkNotNull(handle.get<Long>("accountId"))
    private val mutableError = MutableStateFlow<String?>(null)
    internal val busy = MutableStateFlow(false)
    internal val completedWrites = MutableStateFlow(0)
    val error: kotlinx.coroutines.flow.StateFlow<String?> = mutableError

    internal val state = combine(plans.observe(accountId), ledger.observeAccounts(), ledger.observeFxRates(), preferences.preferences) { overview, accounts, rates, prefs ->
        LoanPlanPageState(overview, accounts.filter { !it.type.isLiability && it.scopeLedgerId == overview?.account?.scopeLedgerId },
            rates, prefs.activeLedgerId, prefs.hideAmounts, loading = false)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LoanPlanPageState())

    fun save(draft: LoanContractDraft, expected: LoanPlanSnapshot) = write {
        plans.saveContract(accountId, expected, draft)
    }

    fun prepay(fromId: Long, amounts: RepaymentAmounts, request: LoanPrepayment, requestId: String) = write {
        finance.repayCreditCard(fromId, accountId, amounts, state.value.ledgerId, requestId, request)
    }

    fun dismissError() { mutableError.value = null }

    private fun write(block: suspend () -> Unit) {
        if (busy.value) return
        busy.value = true
        viewModelScope.launch {
            try {
                reportAccountWriteError(mutableError) {
                    block()
                    completedWrites.value += 1
                }
            } finally {
                busy.value = false
            }
        }
    }
}
