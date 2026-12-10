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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import javax.inject.Inject

data class SettingsUiState(
    val preferences: UserPreferences = UserPreferences(),
    val securitySettings: SecuritySettings = SecuritySettings(),
    val webDavConfig: WebDavConfig = WebDavConfig(),
    val ledgers: List<Ledger> = emptyList(),
    /**
     * Ledgers archived from this screen during the current session.
     *
     * The engine only publishes ledgers that are still in use, so an archived ledger would
     * otherwise vanish with no way back. Keeping the ones archived here lets 账本管理 offer an
     * undo without adding a hidden setting.
     */
    val recentlyArchivedLedgers: List<Ledger> = emptyList(),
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
    private val recentlyArchived = MutableStateFlow<List<Ledger>>(emptyList())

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
        engine.observeLifetimeStats(),
    ) { categories, fxRates, rules, stats ->
        DetailData(categories, fxRates, rules, stats.transactionCount, stats.activeDays.coerceAtLeast(1))
    }

    val uiState: StateFlow<SettingsUiState> = combine(
        baseDataFlow,
        detailDataFlow,
        isRefreshingFx,
        statusMessage,
        recentlyArchived,
    ) { base, detail, refreshing, msg, archived ->
        SettingsUiState(
            preferences = base.prefs,
            securitySettings = base.security,
            webDavConfig = base.webDav,
            ledgers = base.ledgers,
            recentlyArchivedLedgers = archived,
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

    // ------------------------------------------------------------------ appearance

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            prefsRepo.setThemeMode(mode)
            statusMessage.value = "外观已切换为${mode.displayNameZh}"
        }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setDynamicColor(enabled)
            statusMessage.value = if (enabled) {
                "颜色将跟随手机壁纸变化"
            } else {
                "已改为使用下方选中的配色"
            }
        }
    }

    fun setThemePalette(palette: ThemePalette) {
        viewModelScope.launch {
            prefsRepo.setThemePalette(palette)
            statusMessage.value = "配色已切换为「${palette.displayNameZh}」"
        }
    }

    /**
     * Choosing a palette is meaningless while wallpaper colours are in charge, so selecting one
     * also turns 动态取色 off rather than silently doing nothing visible.
     */
    fun applyPalette(palette: ThemePalette) {
        viewModelScope.launch {
            prefsRepo.setThemePalette(palette)
            prefsRepo.setDynamicColor(false)
            statusMessage.value = "已使用「${palette.displayNameZh}」配色（动态取色已关闭）"
        }
    }

    // ------------------------------------------------------------------ privacy

    fun setHideAmounts(hidden: Boolean) {
        viewModelScope.launch {
            prefsRepo.setHideAmounts(hidden)
            statusMessage.value = if (hidden) "金额已改为隐藏显示" else "金额已恢复显示"
        }
    }

    fun setAppLockEnabled(enabled: Boolean) {
        if (enabled && !uiState.value.securitySettings.hasPin) {
            statusMessage.value = "请先设置 4 位以上备用 PIN 码，再开启应用锁"
            return
        }
        viewModelScope.launch {
            prefsRepo.setAppLockEnabled(enabled)
            statusMessage.value = if (enabled) "已开启应用锁，下次打开需要验证" else "已关闭应用锁"
        }
    }

    fun setBiometricEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setBiometricEnabled(enabled)
            statusMessage.value = if (enabled) "已开启指纹 / 面容解锁" else "已改为只用 PIN 码解锁"
        }
    }

    fun setPin(pin: String) {
        if (pin.length < 4) return
        viewModelScope.launch {
            val (hash, salt) = CryptoBox.hashPin(pin)
            prefsRepo.setPinHash(hash, salt)
            prefsRepo.setAppLockEnabled(true)
            statusMessage.value = "备用 PIN 码已保存，请记在安全的地方"
        }
    }

    /**
     * Checks a PIN that is typed while the app is already open (before clearing it), so knowing
     * the old PIN still stands between a stranger and the lock being removed.
     *
     * The hash is intentionally slow, so it never runs on the UI thread.
     */
    fun verifyPin(pin: String, onResult: (Boolean) -> Unit) {
        val security = uiState.value.securitySettings
        if (!security.hasPin) {
            onResult(false)
            return
        }
        viewModelScope.launch {
            val ok = withContext(Dispatchers.Default) {
                CryptoBox.verifyPin(pin, security.pinHash, security.pinSalt)
            }
            onResult(ok)
        }
    }

    /**
     * Removes the PIN and turns the lock off in one write.
     *
     * Clearing only the PIN would leave the lock switched on with no way past it, which is the
     * dead end the warning card exists to prevent; the two therefore always move together.
     * Nothing in the ledger data is touched — no account, ledger or transaction is deleted.
     */
    fun clearPin() {
        viewModelScope.launch {
            prefsRepo.setPinHash("", "")
            prefsRepo.setAppLockEnabled(false)
            statusMessage.value = "PIN 码已清除，打开钱管家不再需要验证。账单一条都没动。"
        }
    }

    // ------------------------------------------------------------------ currency

    fun setBaseCurrency(code: String) {
        viewModelScope.launch {
            prefsRepo.setBaseCurrency(code)
            statusMessage.value = "主币种已改为 $code，所有统计会按它显示"
        }
    }

    fun updateFxRate(baseCurrency: String, quoteCurrency: String, rate: String) {
        val parsed = rate.toBigDecimalOrNull() ?: return
        if (parsed <= java.math.BigDecimal.ZERO) return
        viewModelScope.launch {
            engine.upsertFxRate(baseCurrency, quoteCurrency, parsed.stripTrailingZeros().toPlainString())
            statusMessage.value = "已保存 1 $baseCurrency = ${parsed.stripTrailingZeros().toPlainString()} $quoteCurrency"
        }
    }

    fun refreshFxRatesOnline() {
        if (isRefreshingFx.value) return
        viewModelScope.launch {
            isRefreshingFx.value = true
            val res = phase2Engine.refreshFxRates()
            isRefreshingFx.value = false
            statusMessage.value = res.fold(
                onSuccess = { count -> "已更新 $count 种货币的汇率" },
                onFailure = { "汇率暂时取不到，请检查网络后再试" },
            )
        }
    }

    // ------------------------------------------------------------------ ledgers

    fun selectActiveLedger(ledgerId: Long) {
        val ledger = uiState.value.ledgers.firstOrNull { it.id == ledgerId } ?: return
        viewModelScope.launch {
            prefsRepo.setActiveLedgerId(ledgerId)
            statusMessage.value = "已切换到「${ledger.name}」，之后记的账都记在这里"
        }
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

    fun renameLedger(ledger: Ledger, newName: String) {
        val cleaned = newName.trim()
        if (cleaned.isEmpty() || cleaned == ledger.name) return
        viewModelScope.launch {
            engine.saveLedger(ledger.copy(name = cleaned))
            statusMessage.value = "账本已改名为「$cleaned」"
        }
    }

    /**
     * Hides a ledger from the switcher without touching its records. The ledger currently in use
     * cannot be archived unless another one takes over, otherwise the app would be left pointing
     * at something the user can no longer see.
     */
    fun archiveLedger(ledger: Ledger) {
        val state = uiState.value
        val others = state.ledgers.filter { it.id != ledger.id }
        if (others.isEmpty()) {
            statusMessage.value = "至少要保留一个账本，无法归档「${ledger.name}」"
            return
        }
        viewModelScope.launch {
            val wasActive = state.preferences.activeLedgerId == ledger.id
            engine.saveLedger(ledger.copy(isArchived = true))
            val archived = ledger.copy(isArchived = true)
            recentlyArchived.value = recentlyArchived.value.filter { it.id != ledger.id } + archived
            val next = others.first()
            if (wasActive) prefsRepo.setActiveLedgerId(next.id)
            statusMessage.value = if (wasActive) {
                "「${ledger.name}」已归档，当前账本改为「${next.name}」"
            } else {
                "「${ledger.name}」已归档，里面的账单都还在"
            }
        }
    }

    fun restoreLedger(ledger: Ledger) {
        viewModelScope.launch {
            engine.saveLedger(ledger.copy(isArchived = false))
            recentlyArchived.value = recentlyArchived.value.filter { it.id != ledger.id }
            statusMessage.value = "「${ledger.name}」已恢复，可以继续使用"
        }
    }

    // ------------------------------------------------------------------ recurring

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
        viewModelScope.launch {
            phase2Engine.toggleRecurringRule(id, enabled)
            statusMessage.value = if (enabled) "已恢复自动入账" else "已暂停，不会再自动记账"
        }
    }

    fun runRecurringRuleNow(id: Long) {
        viewModelScope.launch {
            phase2Engine.runRecurringRuleNow(id)
            statusMessage.value = "已按这条周期账单记了一笔"
        }
    }

    fun deleteRecurringRule(id: Long) {
        viewModelScope.launch {
            phase2Engine.deleteRecurringRule(id)
            statusMessage.value = "已删除这条周期账单，之前记的账不受影响"
        }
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
