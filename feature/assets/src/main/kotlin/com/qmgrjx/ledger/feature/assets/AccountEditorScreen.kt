package com.qmgrjx.ledger.feature.assets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.qmgrjx.ledger.core.domain.Phase2FinanceEngine
import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.AccountIdentityImpact
import com.qmgrjx.ledger.core.model.Ledger
import com.qmgrjx.ledger.core.model.Money
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

internal data class AccountEditorState(val account: Account? = null, val ledgers: List<Ledger> = emptyList(), val loaded: Boolean = false)

internal data class AccountIdentityPreview(val previous: Account, val draft: AccountDraft, val impact: AccountIdentityImpact)

@HiltViewModel
class AccountEditorViewModel @Inject constructor(
    state: SavedStateHandle,
    private val engine: LedgerEngine,
    private val finance: Phase2FinanceEngine,
    private val prefs: UserPreferencesRepository,
) : ViewModel() {
    val accountId: Long = state.get<Long>("accountId") ?: 0L
    val initialScopeLedgerId: Long? = state.get<Long>("scopeId")?.takeIf { it > 0L }
    private val writeError = MutableStateFlow<String?>(null)
    private val busy = MutableStateFlow(false)
    private val finished = MutableStateFlow(false)
    private val identityPreview = MutableStateFlow<AccountIdentityPreview?>(null)

    internal val error: StateFlow<String?> = writeError
    internal val isBusy: StateFlow<Boolean> = busy
    internal val done: StateFlow<Boolean> = finished
    internal val preview: StateFlow<AccountIdentityPreview?> = identityPreview

    internal val uiState = combine(
        if (accountId == 0L) flowOf(null) else engine.observeAccount(accountId),
        engine.observeLedgers(),
    ) { account, ledgers ->
        AccountEditorState(account, ledgers.filter { it.isIsolatedAssets }, loaded = true)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AccountEditorState())

    internal fun submit(draft: AccountDraft) = write {
        val current = uiState.value.account
        val next = draft.account
        if (current != null && (current.type != next.type || current.currencyCode != next.currencyCode ||
                current.scopeLedgerId != next.scopeLedgerId)
        ) {
            identityPreview.value = AccountIdentityPreview(current, draft, engine.inspectAccountIdentity(current.id))
        } else {
            save(draft)
        }
    }

    internal fun approveIdentityChange() {
        val approved = identityPreview.value?.takeIf { it.impact.canChange } ?: return
        identityPreview.value = null
        write { save(approved.draft) }
    }

    fun dismissPreview() {
        identityPreview.value = null
    }

    fun dismissError() {
        writeError.value = null
    }

    fun calibrateBalance(amount: Money) = write {
        engine.calibrateAccountBalance(accountId, prefs.preferences.first().activeLedgerId, amount)
        finance.captureTodayNetWorthSnapshot()
    }

    fun archive() = write {
        engine.archiveAccount(accountId)
        finance.captureTodayNetWorthSnapshot()
        finished.value = true
    }

    private suspend fun save(draft: AccountDraft) {
        val account = draft.account
        val siblings = engine.observeAccounts().first().filter { it.scopeLedgerId == account.scopeLedgerId }
        val currentOrder = siblings.firstOrNull { it.id == account.id }?.sortOrder
        val nextOrder = when {
            draft.isPinned -> AssetsViewModel.PINNED_SORT_ORDER
            currentOrder != null && currentOrder >= 0 -> currentOrder
            else -> ((siblings.maxOfOrNull { it.sortOrder } ?: -1).coerceIn(-1, Int.MAX_VALUE - 1)) + 1
        }
        engine.saveAccount(account.copy(sortOrder = nextOrder))
        finance.captureTodayNetWorthSnapshot()
        finished.value = true
    }

    private fun write(action: suspend () -> Unit) {
        if (busy.value) return
        busy.value = true
        viewModelScope.launch {
            try {
                reportAccountWriteError(writeError, action)
            } finally {
                busy.value = false
            }
        }
    }
}

@Composable
fun AccountEditorScreen(onBack: () -> Unit, viewModel: AccountEditorViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val busy by viewModel.isBusy.collectAsStateWithLifecycle()
    val saved by viewModel.done.collectAsStateWithLifecycle()
    val preview by viewModel.preview.collectAsStateWithLifecycle()
    var showCalibration by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(saved) { if (saved) onBack() }
    val account = state.account
    when {
        !state.loaded -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        viewModel.accountId > 0L && (account == null || account.isArchived) -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column {
                    Text("请从资产页选择可编辑的账户")
                    TextButton(onClick = onBack) { Text("返回") }
                }
            }
        }
        else -> AccountEditorForm(
            initial = account,
            defaultScopeLedgerId = viewModel.initialScopeLedgerId,
            ledgers = state.ledgers,
            busy = busy,
            onDismiss = onBack,
            onArchive = account?.let { viewModel::archive },
            onCalibrate = account?.let { { showCalibration = true } },
            onSave = viewModel::submit,
        )
    }

    AccountWriteErrorDialog(error, viewModel::dismissError)
    preview?.let { check ->
        val next = check.draft.account
        val previous = check.previous
        val impact = check.impact
        fun ledgerLabel(id: Long?) = id?.let { key -> state.ledgers.firstOrNull { it.id == key }?.name ?: "独立账本" } ?: "共用账户"
        AlertDialog(
            onDismissRequest = viewModel::dismissPreview,
            title = { Text("账户变更影响") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (previous.type != next.type) Text("类型 ${previous.type.displayNameZh} → ${next.type.displayNameZh}")
                    if (previous.currencyCode != next.currencyCode) {
                        Text("币种 ${previous.currencyCode} → ${next.currencyCode}")
                        if (impact.canChange && (!next.principalOrLimit.isZero || next.profile.acquisitionCost != null)) {
                            Text("请核对以新币种保存的额度、本金或购置成本。")
                        }
                    }
                    if (previous.scopeLedgerId != next.scopeLedgerId) {
                        Text("归属 ${ledgerLabel(previous.scopeLedgerId)} → ${ledgerLabel(next.scopeLedgerId)}")
                    }
                    Text("关联流水 ${impact.transactions} 笔 · 其他关联 ${impact.otherReferences} 项")
                    if (impact.hasBalance) Text("账户当前有余额")
                    if (!impact.canChange) Text("已有余额或关联记录的账户可保留原归属继续使用。需要单独记账时，可新增账户。")
                }
            },
            confirmButton = {
                if (impact.canChange) TextButton(onClick = viewModel::approveIdentityChange) { Text("确认变更") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissPreview) { Text(if (impact.canChange) "返回编辑" else "继续编辑") }
            },
        )
    }
    if (showCalibration && account != null) {
        CalibrateBalanceDialog(account, onDismiss = { showCalibration = false }) {
            showCalibration = false
            viewModel.calibrateBalance(it)
        }
    }
}
