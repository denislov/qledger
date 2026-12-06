package com.qmgrjx.ledger.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.qmgrjx.ledger.core.datastore.UserPreferencesRepository
import com.qmgrjx.ledger.core.domain.LedgerEngine
import com.qmgrjx.ledger.core.domain.Phase2FinanceEngine
import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.Category
import com.qmgrjx.ledger.core.model.FxRate
import com.qmgrjx.ledger.core.model.Ledger
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.RecurrenceFrequency
import com.qmgrjx.ledger.core.model.RecurringRule
import com.qmgrjx.ledger.core.model.SecuritySettings
import com.qmgrjx.ledger.core.model.ThemeMode
import com.qmgrjx.ledger.core.model.ThemePalette
import com.qmgrjx.ledger.core.model.TransactionType
import com.qmgrjx.ledger.core.model.UserPreferences
import com.qmgrjx.ledger.core.model.WebDavConfig
import com.qmgrjx.ledger.core.security.CryptoBox
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

data class SettingsUiState(
    val preferences: UserPreferences = UserPreferences(),
    val securitySettings: SecuritySettings = SecuritySettings(),
    val webDavConfig: WebDavConfig = WebDavConfig(),
    val ledgers: List<Ledger> = emptyList(),
    val accounts: List<Account> = emptyList(),
    val categories: List<Category> = emptyList(),
    val fxRates: List<FxRate> = emptyList(),
    val recurringRules: List<RecurringRule> = emptyList(),
    val totalTransactionCount: Int = 0,
    val bookkeepingDays: Int = 1,
    val isRefreshingFx: Boolean = false,
    val statusMessage: String? = null,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val engine: LedgerEngine,
    private val phase2Engine: Phase2FinanceEngine,
    private val prefsRepo: UserPreferencesRepository,
) : ViewModel() {

    private val isRefreshingFx = MutableStateFlow(false)
    private val statusMessage = MutableStateFlow<String?>(null)

    private val baseDataFlow = combine(
        prefsRepo.preferences,
        prefsRepo.securitySettings,
        prefsRepo.webDavConfig,
        engine.observeLedgers(),
        engine.observeAccounts(),
    ) { prefs, sec, dav, ledgers, accounts ->
        BaseData(prefs, sec, dav, ledgers, accounts)
    }

    private val detailDataFlow = combine(
        engine.observeCategories(),
        engine.observeFxRates(),
        phase2Engine.observeRecurringRules(),
        phase2Engine.observeAllTransactionsWithDetails(),
    ) { categories, fxRates, rules, allTx ->
        val distinctDays = allTx.map { detail ->
            Instant.ofEpochMilli(detail.transaction.occurredAtEpochMs)
                .atZone(ZoneId.systemDefault())
                .toLocalDate()
        }.distinct().size.coerceAtLeast(1)
        DetailData(categories, fxRates, rules, allTx.size, distinctDays)
    }

    val uiState: StateFlow<SettingsUiState> = combine(
        baseDataFlow,
        detailDataFlow,
        isRefreshingFx,
        statusMessage,
    ) { base, detail, refreshing, msg ->
        SettingsUiState(
            preferences = base.prefs,
            securitySettings = base.security,
            webDavConfig = base.webDav,
            ledgers = base.ledgers,
            accounts = base.accounts,
            categories = detail.categories,
            fxRates = detail.fxRates,
            recurringRules = detail.rules,
            totalTransactionCount = detail.txCount,
            bookkeepingDays = detail.bookkeepingDays,
            isRefreshingFx = refreshing,
            statusMessage = msg,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState(),
    )

    fun clearMessage() {
        statusMessage.value = null
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { prefsRepo.setThemeMode(mode) }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setDynamicColor(enabled) }
    }

    fun setThemePalette(palette: ThemePalette) {
        viewModelScope.launch { prefsRepo.setThemePalette(palette) }
    }

    fun setHideAmounts(hidden: Boolean) {
        viewModelScope.launch { prefsRepo.setHideAmounts(hidden) }
    }

    fun setAppLockEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setAppLockEnabled(enabled)
            statusMessage.value = if (enabled) "已开启应用锁（重新打开时验证）" else "已关闭应用锁"
        }
    }

    fun setBiometricEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setBiometricEnabled(enabled) }
    }

    fun setPin(pin: String) {
        if (pin.length < 4) return
        viewModelScope.launch {
            val (hash, salt) = CryptoBox.hashPin(pin)
            prefsRepo.setPinHash(hash, salt)
            prefsRepo.setAppLockEnabled(true)
            statusMessage.value = "已设置应用锁 PIN 码"
        }
    }

    fun setBaseCurrency(code: String) {
        viewModelScope.launch { prefsRepo.setBaseCurrency(code) }
    }

    fun selectActiveLedger(ledgerId: Long) {
        viewModelScope.launch { prefsRepo.setActiveLedgerId(ledgerId) }
    }

    fun createLedger(name: String, currency: String, isIsolated: Boolean) {
        viewModelScope.launch {
            val id = engine.saveLedger(
                Ledger(
                    name = name.trim(),
                    icon = if (isIsolated) "work" else "book",
                    defaultCurrency = currency.uppercase(),
                    isIsolatedAssets = isIsolated,
                ),
            )
            prefsRepo.setActiveLedgerId(id)
            statusMessage.value = "已创建并切换到「${name.trim()}」"
        }
    }

    fun updateFxRate(baseCurrency: String, quoteCurrency: String, rate: String) {
        val parsed = rate.toBigDecimalOrNull() ?: return
        if (parsed <= java.math.BigDecimal.ZERO) return
        viewModelScope.launch {
            engine.upsertFxRate(baseCurrency, quoteCurrency, parsed.stripTrailingZeros().toPlainString())
            statusMessage.value = "已更新 1 $baseCurrency → $quoteCurrency 汇率"
        }
    }

    fun refreshFxRatesOnline() {
        if (isRefreshingFx.value) return
        viewModelScope.launch {
            isRefreshingFx.value = true
            val res = phase2Engine.refreshFxRates()
            isRefreshingFx.value = false
            statusMessage.value = res.fold(
                onSuccess = { count -> "已联网更新 $count 组实时汇率" },
                onFailure = { err -> "汇率更新失败：${err.message ?: "请检查网络"}" },
            )
        }
    }

    fun createRecurringRule(
        name: String,
        type: TransactionType,
        accountId: Long,
        categoryId: Long?,
        amount: Money,
        frequency: RecurrenceFrequency,
    ) {
        val prefs = uiState.value.preferences
        viewModelScope.launch {
            phase2Engine.saveRecurringRule(
                RecurringRule(
                    name = name.trim(),
                    ledgerId = prefs.activeLedgerId,
                    type = type,
                    accountId = accountId,
                    categoryId = categoryId,
                    amount = amount,
                    currencyCode = prefs.baseCurrency,
                    frequency = frequency,
                    nextRunEpochDay = LocalDate.now().toEpochDay(),
                    autoPost = true,
                    isEnabled = true,
                ),
            )
            statusMessage.value = "已创建周期账单：$name"
        }
    }

    fun toggleRecurringRule(id: Long, enabled: Boolean) {
        viewModelScope.launch { phase2Engine.toggleRecurringRule(id, enabled) }
    }

    fun runRecurringRuleNow(id: Long) {
        viewModelScope.launch {
            phase2Engine.runRecurringRuleNow(id)
            statusMessage.value = "已执行周期入账"
        }
    }

    fun deleteRecurringRule(id: Long) {
        viewModelScope.launch { phase2Engine.deleteRecurringRule(id) }
    }

    private data class BaseData(
        val prefs: UserPreferences,
        val security: SecuritySettings,
        val webDav: WebDavConfig,
        val ledgers: List<Ledger>,
        val accounts: List<Account>,
    )

    private data class DetailData(
        val categories: List<Category>,
        val fxRates: List<FxRate>,
        val rules: List<RecurringRule>,
        val txCount: Int,
        val bookkeepingDays: Int,
    )
}
