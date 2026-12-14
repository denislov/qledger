package com.qmgrjx.ledger.feature.ledger

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.qmgrjx.ledger.core.datastore.UserPreferencesRepository
import com.qmgrjx.ledger.core.domain.FxConverter
import com.qmgrjx.ledger.core.domain.LedgerEngine
import com.qmgrjx.ledger.core.domain.Phase2FinanceEngine
import com.qmgrjx.ledger.core.domain.isAccountReconciliation
import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.Category
import com.qmgrjx.ledger.core.model.FlowType
import com.qmgrjx.ledger.core.model.FxRate
import com.qmgrjx.ledger.core.model.Ledger
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.ReimbursementStatus
import com.qmgrjx.ledger.core.model.Tag
import com.qmgrjx.ledger.core.model.Transaction
import com.qmgrjx.ledger.core.model.TransactionType
import com.qmgrjx.ledger.core.ui.calculator.CalculatorEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import javax.inject.Inject

data class TransactionEditorState(
    val editingId: Long = 0L,
    val ledgerId: Long = 1L,
    val ledgers: List<Ledger> = emptyList(),
    val type: TransactionType = TransactionType.EXPENSE,
    val expression: String = "",
    val originalCurrency: String = "CNY",
    val exchangeRateInput: String = "1.0000",
    val selectedCategoryId: Long? = null,
    val selectedRootCategoryId: Long? = null,
    val selectedAccountId: Long? = null,
    val selectedTargetAccountId: Long? = null,
    val feeExpression: String = "",
    val occurredAtEpochMs: Long = System.currentTimeMillis(),
    val merchant: String = "",
    val member: String = "",
    val project: String = "",
    val note: String = "",
    val receiptUri: String? = null,
    val isReimbursable: Boolean = false,
    val selectedTags: Set<String> = emptySet(),
    val allCategories: List<Category> = emptyList(),
    val availableAccounts: List<Account> = emptyList(),
    val allTags: List<Tag> = emptyList(),
    val fxRates: List<FxRate> = emptyList(),
    val hideAmounts: Boolean = false,
    val errorMessage: String? = null,
    val savedSuccessfully: Boolean = false,
    val reconciliation: Transaction? = null,
    val original: Transaction? = null,
    val recordedCategory: Category? = null,
) {
    val activeAccount: Account?
        get() = availableAccounts.firstOrNull { it.id == selectedAccountId }

    val targetAccount: Account?
        get() = availableAccounts.firstOrNull { it.id == selectedTargetAccountId }

    val isCrossCurrency: Boolean
        get() {
            val accCur = activeAccount?.currencyCode ?: return false
            return !originalCurrency.equals(accCur, ignoreCase = true)
        }

    val evaluatedOriginalAmount: Money?
        get() = CalculatorEngine.evaluate(expression)

    val computedAccountAmount: Money?
        get() {
            val orig = evaluatedOriginalAmount ?: return null
            if (!isCrossCurrency) return orig
            val rate = exchangeRateInput.toBigDecimalOrNull() ?: BigDecimal.ONE
            return orig.convert(rate)
        }
}

@HiltViewModel
class TransactionEditorViewModel @Inject constructor(
    private val engine: LedgerEngine,
    private val phase2Engine: Phase2FinanceEngine,
    private val prefsRepo: UserPreferencesRepository,
) : ViewModel() {

    private val draft = MutableStateFlow(TransactionEditorState())
    private var loadedTransactionId: Long? = null

    val uiState: StateFlow<TransactionEditorState> = combine(
        draft,
        engine.observeLedgers(),
        engine.observeAllAccounts(),
        engine.observeCategories(),
        combine(
            engine.observeTags(),
            engine.observeFxRates(),
            prefsRepo.preferences,
        ) { tags, rates, prefs -> Triple(tags, rates, prefs) },
    ) { state, ledgers, accounts, categories, (tags, fxRates, prefs) ->
        val activeLedger = ledgers.find { it.id == state.ledgerId }
            ?: ledgers.firstOrNull()?.takeIf { state.original == null }
        val scope = activeLedger?.takeIf { it.isIsolatedAssets }?.id
        val scopedAccounts = accounts.filter { account ->
            val recorded = account.id == state.original?.accountId || account.id == state.original?.targetAccountId
            recorded || (!account.isArchived && account.scopeLedgerId == scope)
        }

        // Defaults are for new entries. Never silently substitute another payer on a saved bill.
        val resolvedAccountId = if (state.original != null) {
            state.selectedAccountId
        } else {
            scopedAccounts.find { it.id == state.selectedAccountId }?.id ?: scopedAccounts.firstOrNull()?.id
        }
        val resolvedTargetId = if (state.original?.targetAccountId != null) {
            state.selectedTargetAccountId
        } else {
            state.selectedTargetAccountId
                ?.takeIf { id -> id != resolvedAccountId && scopedAccounts.any { it.id == id } }
                ?: scopedAccounts.firstOrNull { it.id != resolvedAccountId }?.id
        }

        val flow = if (state.type == TransactionType.INCOME) FlowType.INCOME else FlowType.EXPENSE
        val matchingCategories = categories.filter { it.flowType == flow }
        val resolvedCategoryId = if (state.type == TransactionType.TRANSFER) {
            null
        } else if (state.original != null && state.selectedCategoryId == state.original.categoryId) {
            state.selectedCategoryId
        } else {
            state.selectedCategoryId
                ?.takeIf { id -> matchingCategories.any { it.id == id } }
                ?: matchingCategories.firstOrNull { it.parentId == null }?.id
        }

        val resolvedRootId = resolvedCategoryId?.let { id ->
            val cat = matchingCategories.firstOrNull { it.id == id }
            cat?.parentId ?: cat?.id
        }

        state.copy(
            ledgerId = activeLedger?.id ?: state.ledgerId,
            ledgers = ledgers,
            availableAccounts = scopedAccounts,
            selectedAccountId = resolvedAccountId,
            selectedTargetAccountId = resolvedTargetId,
            allCategories = categories,
            selectedCategoryId = resolvedCategoryId,
            selectedRootCategoryId = resolvedRootId,
            allTags = tags,
            fxRates = fxRates,
            hideAmounts = prefs.hideAmounts,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = TransactionEditorState(),
    )

    fun load(transactionId: Long?, initialAccountId: Long? = null) {
        if (loadedTransactionId == transactionId && transactionId != null) return
        loadedTransactionId = transactionId
        viewModelScope.launch {
            val prefs = prefsRepo.preferences.first()
            if (transactionId == null || transactionId <= 0L) {
                val postingLedger = if (initialAccountId != null) {
                    try {
                        engine.postingLedgerId(initialAccountId, prefs.activeLedgerId)
                    } catch (error: IllegalStateException) {
                        draft.update { it.copy(errorMessage = error.message) }
                        return@launch
                    } catch (error: IllegalArgumentException) {
                        draft.update { it.copy(errorMessage = error.message) }
                        return@launch
                    }
                } else {
                    prefs.activeLedgerId
                }
                draft.value = TransactionEditorState(
                    ledgerId = postingLedger,
                    originalCurrency = prefs.baseCurrency,
                    occurredAtEpochMs = System.currentTimeMillis(),
                    // Pre-selects the account the editor was opened from (记账 on an account's
                    // page). Null for every other entry point, which keeps the old behaviour of
                    // falling back to the first account in scope.
                    selectedAccountId = initialAccountId,
                )
            } else {
                val existing = engine.getTransactionWithTags(transactionId) ?: run {
                    draft.update { it.copy(errorMessage = "这笔账单已不存在") }
                    return@launch
                }
                val (tx, tags) = existing
                draft.value = TransactionEditorState(
                    editingId = tx.id,
                    original = tx,
                    recordedCategory = tx.categoryId?.let { engine.getRecordedCategory(it) },
                    ledgerId = tx.ledgerId,
                    type = when (tx.type) {
                        TransactionType.INCOME -> TransactionType.INCOME
                        TransactionType.TRANSFER, TransactionType.REPAYMENT -> TransactionType.TRANSFER
                        else -> TransactionType.EXPENSE
                    },
                    expression = CalculatorEngine.formatEvaluated(tx.originalAmount.abs()),
                    originalCurrency = tx.originalCurrency,
                    exchangeRateInput = tx.exchangeRate,
                    selectedCategoryId = tx.categoryId,
                    selectedAccountId = tx.accountId,
                    selectedTargetAccountId = tx.targetAccountId,
                    feeExpression = if (tx.feeAmount.isPositive) CalculatorEngine.formatEvaluated(tx.feeAmount) else "",
                    occurredAtEpochMs = tx.occurredAtEpochMs,
                    merchant = tx.merchant,
                    member = tx.member,
                    project = tx.project,
                    note = tx.note,
                    receiptUri = tx.receiptUri,
                    isReimbursable = tx.type == TransactionType.REIMBURSE_EXPENSE,
                    selectedTags = tags.map { it.name }.toSet(),
                    reconciliation = tx.takeIf { it.isAccountReconciliation },
                )
            }
        }
    }

    fun selectType(type: TransactionType) {
        draft.update { it.copy(type = type, selectedCategoryId = null, errorMessage = null) }
    }

    fun updateExpression(expr: String) {
        draft.update { it.copy(expression = expr, errorMessage = null) }
    }

    fun selectCategory(categoryId: Long) {
        draft.update { it.copy(selectedCategoryId = categoryId, errorMessage = null) }
    }

    fun selectAccount(accountId: Long) {
        val current = uiState.value
        val account = current.availableAccounts.firstOrNull { it.id == accountId } ?: return
        val newRate = FxConverter.resolveRate(
            fromCurrency = current.originalCurrency,
            toCurrency = account.currencyCode,
            rates = current.fxRates,
        ).stripTrailingZeros().toPlainString()

        draft.update {
            it.copy(
                selectedAccountId = accountId,
                exchangeRateInput = newRate,
                errorMessage = null,
            )
        }
    }

    fun selectTargetAccount(accountId: Long) {
        draft.update { it.copy(selectedTargetAccountId = accountId, errorMessage = null) }
    }

    fun selectCurrency(currencyCode: String) {
        val current = uiState.value
        val accCur = current.activeAccount?.currencyCode ?: currencyCode
        val newRate = FxConverter.resolveRate(
            fromCurrency = currencyCode,
            toCurrency = accCur,
            rates = current.fxRates,
        ).stripTrailingZeros().toPlainString()
        draft.update {
            it.copy(
                originalCurrency = currencyCode.uppercase(),
                exchangeRateInput = newRate,
            )
        }
    }

    fun updateExchangeRate(rate: String) {
        draft.update { it.copy(exchangeRateInput = rate) }
    }

    fun updateFeeExpression(fee: String) {
        draft.update { it.copy(feeExpression = fee) }
    }

    fun updateOccurredAt(epochMs: Long) {
        draft.update { it.copy(occurredAtEpochMs = epochMs) }
    }

    fun updateMerchant(v: String) = draft.update { it.copy(merchant = v) }
    fun updateMember(v: String) = draft.update { it.copy(member = v) }
    fun updateProject(v: String) = draft.update { it.copy(project = v) }
    fun updateNote(v: String) = draft.update { it.copy(note = v) }
    fun updateReceiptUri(uri: String?) = draft.update { it.copy(receiptUri = uri) }
    fun toggleReimbursable() = draft.update { it.copy(isReimbursable = !it.isReimbursable) }

    fun postRefund(refundAmount: Money, note: String) {
        val origId = draft.value.editingId
        if (origId <= 0L) return
        viewModelScope.launch {
            val res = phase2Engine.postRefund(origId, refundAmount, note)
            res.fold(
                onSuccess = { draft.update { it.copy(savedSuccessfully = true, errorMessage = null) } },
                onFailure = { err -> draft.update { it.copy(errorMessage = err.message ?: "退款失败") } },
            )
        }
    }

    fun toggleTag(name: String) {
        val cleaned = name.trim()
        if (cleaned.isEmpty()) return
        draft.update { state ->
            val next = if (cleaned in state.selectedTags) {
                state.selectedTags - cleaned
            } else {
                state.selectedTags + cleaned
            }
            state.copy(selectedTags = next)
        }
    }

    fun save() {
        val state = uiState.value
        val originalAmount = state.evaluatedOriginalAmount
        if (originalAmount == null || !originalAmount.isPositive) {
            draft.update { it.copy(errorMessage = "请输入大于 0 的有效金额") }
            return
        }
        val account = state.activeAccount
        if (account == null) {
            draft.update { it.copy(errorMessage = "请先选择一个资金账户") }
            return
        }
        if (state.type == TransactionType.TRANSFER &&
            (state.targetAccount == null || state.targetAccount!!.id == account.id)
        ) {
            draft.update { it.copy(errorMessage = "转账需选择不同的转入账户") }
            return
        }

        val rateDecimal = if (state.isCrossCurrency) {
            state.exchangeRateInput.toBigDecimalOrNull()?.takeIf { it > BigDecimal.ZERO }
                ?: run {
                    draft.update { it.copy(errorMessage = "汇率必须为正数") }
                    return
                }
        } else {
            BigDecimal.ONE
        }

        val accountAmount = if (state.isCrossCurrency) {
            originalAmount.convert(rateDecimal)
        } else {
            originalAmount
        }

        val targetAmount = if (state.type == TransactionType.TRANSFER) {
            val targetAcc = state.targetAccount!!
            if (targetAcc.currencyCode.equals(account.currencyCode, ignoreCase = true)) {
                accountAmount
            } else {
                FxConverter.convert(accountAmount, account.currencyCode, targetAcc.currencyCode, state.fxRates)
            }
        } else {
            null
        }

        val feeAmount = Money.parse(state.feeExpression)?.takeIf { it.isPositive } ?: Money.ZERO

        val effectiveType = if (state.type == TransactionType.EXPENSE && state.isReimbursable) {
            TransactionType.REIMBURSE_EXPENSE
        } else {
            state.type
        }
        val reimbStatus = if (effectiveType == TransactionType.REIMBURSE_EXPENSE) {
            ReimbursementStatus.PENDING
        } else {
            ReimbursementStatus.NONE
        }

        val tx = Transaction(
            id = state.editingId,
            ledgerId = state.ledgerId,
            type = effectiveType,
            accountId = account.id,
            targetAccountId = if (state.type == TransactionType.TRANSFER) state.selectedTargetAccountId else null,
            categoryId = if (state.type == TransactionType.TRANSFER) null else state.selectedCategoryId,
            originalAmount = originalAmount,
            originalCurrency = state.originalCurrency,
            exchangeRate = rateDecimal.stripTrailingZeros().toPlainString(),
            accountAmount = accountAmount,
            targetAmount = targetAmount,
            feeAmount = feeAmount,
            occurredAtEpochMs = state.occurredAtEpochMs,
            reimbursementStatus = reimbStatus,
            merchant = state.merchant.trim(),
            member = state.member.trim(),
            project = state.project.trim(),
            note = state.note.trim(),
            receiptUri = state.receiptUri,
        )

        writeTransaction("账单保存失败") {
            val previous = tx.id.takeIf { it > 0L }?.let { engine.getTransactionWithTags(it)?.first }
            val updated = if (previous == null) tx else tx.copy(
                linkedTransactionId = previous.linkedTransactionId,
                source = previous.source,
                dedupHash = previous.dedupHash,
            )
            engine.saveTransaction(updated, state.selectedTags.toList())
            phase2Engine.captureTodayNetWorthSnapshot()
        }
    }

    fun delete() {
        val id = draft.value.editingId
        if (id <= 0L) return
        writeTransaction("账单删除失败") {
            engine.deleteTransaction(id)
        }
    }

    private fun writeTransaction(fallback: String, write: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                write()
                draft.update { it.copy(savedSuccessfully = true, errorMessage = null) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                draft.update { it.copy(errorMessage = error.message ?: fallback) }
            }
        }
    }
}
