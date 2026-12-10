package com.qmgrjx.ledger.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.qmgrjx.ledger.core.model.CurrencyCatalog
import com.qmgrjx.ledger.core.model.FlowType
import com.qmgrjx.ledger.core.model.FxRate
import com.qmgrjx.ledger.core.model.Ledger
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.RecurrenceFrequency
import com.qmgrjx.ledger.core.model.ThemeMode
import com.qmgrjx.ledger.core.model.ThemePalette
import com.qmgrjx.ledger.core.model.TransactionType
import com.qmgrjx.ledger.core.security.BiometricAuthHelper
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Level-2 settings pages.
 *
 * Ground rules followed throughout this file:
 *  - every label is what the user is doing, never the mechanism behind it;
 *  - every switch states its consequence in the same breath as its name;
 *  - every list has a written empty state with a next step;
 *  - option groups wrap (FlowRow) — nothing scrolls sideways, nothing clips at the right edge.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsSubPageScreen(
    page: SettingsSubPage,
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var showNewLedgerDialog by remember { mutableStateOf(false) }
    var renamingLedger by remember { mutableStateOf<Ledger?>(null) }
    var archivingLedger by remember { mutableStateOf<Ledger?>(null) }
    var showNewRecurringDialog by remember { mutableStateOf(false) }
    var showSetPinDialog by remember { mutableStateOf(false) }
    var pinGuardPurpose by remember { mutableStateOf<PinGuardPurpose?>(null) }
    var showClearPinConfirm by remember { mutableStateOf(false) }
    var editingFxRate by remember { mutableStateOf<FxRate?>(null) }

    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessage()
        }
    }

    val title = when (page) {
        SettingsSubPage.LEDGERS -> "账本"
        SettingsSubPage.RECURRING -> "周期记账"
        SettingsSubPage.CURRENCY_FX -> "币种与汇率"
        SettingsSubPage.APPEARANCE -> "主题与外观"
        SettingsSubPage.SECURITY -> "安全与隐私"
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                    }
                },
                title = { Text(title, fontWeight = FontWeight.SemiBold) },
                actions = {
                    when (page) {
                        SettingsSubPage.LEDGERS -> IconButton(onClick = { showNewLedgerDialog = true }) {
                            Icon(Icons.Rounded.Add, contentDescription = "新建账本")
                        }
                        SettingsSubPage.RECURRING -> IconButton(onClick = { showNewRecurringDialog = true }) {
                            Icon(Icons.Rounded.Add, contentDescription = "新建周期账单")
                        }
                        SettingsSubPage.CURRENCY_FX -> IconButton(
                            onClick = viewModel::refreshFxRatesOnline,
                            enabled = !state.isRefreshingFx,
                        ) {
                            if (state.isRefreshingFx) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Rounded.Refresh, contentDescription = "更新全部汇率")
                            }
                        }
                        else -> Unit
                    }
                },
            )
        },
    ) { innerPadding ->
        when (page) {
            SettingsSubPage.LEDGERS -> LedgerPage(
                state = state,
                contentPadding = innerPadding,
                onAdd = { showNewLedgerDialog = true },
                onSwitch = viewModel::selectActiveLedger,
                onRename = { renamingLedger = it },
                onArchive = { archivingLedger = it },
                onRestore = viewModel::restoreLedger,
            )

            SettingsSubPage.RECURRING -> RecurringPage(
                state = state,
                contentPadding = innerPadding,
                onAdd = { showNewRecurringDialog = true },
                onRunNow = viewModel::runRecurringRuleNow,
                onToggle = viewModel::toggleRecurringRule,
                onDelete = viewModel::deleteRecurringRule,
            )

            SettingsSubPage.CURRENCY_FX -> CurrencyPage(
                state = state,
                contentPadding = innerPadding,
                onSetBaseCurrency = viewModel::setBaseCurrency,
                onRefresh = viewModel::refreshFxRatesOnline,
                onEditRate = { editingFxRate = it },
            )

            SettingsSubPage.APPEARANCE -> AppearancePage(
                state = state,
                contentPadding = innerPadding,
                onSetThemeMode = viewModel::setThemeMode,
                onSetDynamicColor = viewModel::setDynamicColor,
                onApplyPalette = viewModel::applyPalette,
            )

            SettingsSubPage.SECURITY -> SecurityPage(
                state = state,
                contentPadding = innerPadding,
                onHideAmounts = viewModel::setHideAmounts,
                onAppLock = { enabled ->
                    // Turning the lock on without a PIN would leave the user no way back in if
                    // biometrics fail, so ask for the PIN first instead of silently refusing.
                    if (enabled && !state.securitySettings.hasPin) {
                        showSetPinDialog = true
                    } else {
                        viewModel.setAppLockEnabled(enabled)
                    }
                },
                onBiometric = viewModel::setBiometricEnabled,
                onEditPin = {
                    // While the lock is on, changing the PIN is the same door as removing it:
                    // without the same check, whoever holds the unlocked phone could just
                    // replace it. With the lock already off there is nothing left to protect,
                    // and asking for a forgotten PIN would only trap the user again.
                    if (state.securitySettings.hasPin && state.securitySettings.appLockEnabled) {
                        pinGuardPurpose = PinGuardPurpose.MODIFY
                    } else {
                        showSetPinDialog = true
                    }
                },
                onClearPin = {
                    if (state.securitySettings.appLockEnabled) {
                        pinGuardPurpose = PinGuardPurpose.CLEAR
                    } else {
                        showClearPinConfirm = true
                    }
                },
            )
        }
    }

    // ------------------------------------------------------------------ dialogs

    if (showNewLedgerDialog) {
        NewLedgerDialog(
            baseCurrency = state.preferences.baseCurrency,
            onDismiss = { showNewLedgerDialog = false },
            onCreate = { name, currency, isolated ->
                viewModel.createLedger(name, currency, isolated)
                showNewLedgerDialog = false
            },
        )
    }

    renamingLedger?.let { ledger ->
        var nameInput by remember(ledger.id) { mutableStateOf(ledger.name) }
        AlertDialog(
            onDismissRequest = { renamingLedger = null },
            title = { Text("给账本改名") },
            text = {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it.take(20) },
                    label = { Text("账本名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = nameInput.isNotBlank(),
                    onClick = {
                        viewModel.renameLedger(ledger, nameInput)
                        renamingLedger = null
                    },
                ) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { renamingLedger = null }) { Text("取消") } },
        )
    }

    archivingLedger?.let { ledger ->
        AlertDialog(
            onDismissRequest = { archivingLedger = null },
            title = { Text("归档「${ledger.name}」？") },
            text = {
                Text(
                    "账单会全部保留，之后可以恢复。",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.archiveLedger(ledger)
                    archivingLedger = null
                }) { Text("归档") }
            },
            dismissButton = { TextButton(onClick = { archivingLedger = null }) { Text("取消") } },
        )
    }

    if (showNewRecurringDialog) {
        NewRecurringDialog(
            state = state,
            onDismiss = { showNewRecurringDialog = false },
            onCreate = { name, type, amount, frequency, accountId, categoryId ->
                viewModel.createRecurringRule(name, type, accountId, categoryId, amount, frequency)
                showNewRecurringDialog = false
            },
        )
    }

    editingFxRate?.let { fx ->
        FxRateDialog(
            rate = fx,
            onDismiss = { editingFxRate = null },
            onSave = { value ->
                viewModel.updateFxRate(fx.baseCurrency, fx.quoteCurrency, value)
                editingFxRate = null
            },
        )
    }

    if (showSetPinDialog) {
        var pinInput by remember { mutableStateOf("") }
        val replacingExistingPin = state.securitySettings.hasPin
        AlertDialog(
            onDismissRequest = { showSetPinDialog = false },
            title = {
                Text(if (replacingExistingPin) "设置新的 PIN 码" else "设置备用 PIN 码")
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "4~8 位数字，指纹认不出时用它进入。",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { pinInput = it.filter(Char::isDigit).take(8) },
                        label = { Text("4~8 位数字") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        if (replacingExistingPin) {
                            "保存后旧 PIN 码失效。"
                        } else {
                            "保存后应用锁立即开启。"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = pinInput.length >= 4,
                    onClick = {
                        viewModel.setPin(pinInput)
                        showSetPinDialog = false
                    },
                ) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { showSetPinDialog = false }) { Text("取消") } },
        )
    }

    val guardPurpose = pinGuardPurpose
    if (guardPurpose != null) {
        PinGuardDialog(
            purpose = guardPurpose,
            biometricEnabled = state.securitySettings.biometricEnabled,
            onVerifyPin = viewModel::verifyPin,
            onVerified = {
                pinGuardPurpose = null
                if (guardPurpose == PinGuardPurpose.CLEAR) {
                    showClearPinConfirm = true
                } else {
                    showSetPinDialog = true
                }
            },
            onDismiss = { pinGuardPurpose = null },
        )
    }

    if (showClearPinConfirm) {
        ClearPinConfirmDialog(
            onClear = {
                viewModel.clearPin()
                showClearPinConfirm = false
            },
            onDismiss = { showClearPinConfirm = false },
        )
    }
}

/**
 * Why the user is being asked to prove who they are before the lock is touched.
 */
private enum class PinGuardPurpose { MODIFY, CLEAR }

/**
 * Asks for the current PIN, or a fingerprint when that is already switched on.
 *
 * Both changing and removing the PIN pass through here: if only removal were guarded, changing
 * the PIN would be the same door left open, and the check would be decoration.
 */
@Composable
private fun PinGuardDialog(
    purpose: PinGuardPurpose,
    biometricEnabled: Boolean,
    onVerifyPin: (String, (Boolean) -> Unit) -> Unit,
    onVerified: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val canUseBiometrics = remember(biometricEnabled, activity) {
        biometricEnabled &&
            activity != null &&
            BiometricAuthHelper.canUseBiometrics(context)
    }

    var pinInput by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("先确认是你本人") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (purpose == PinGuardPurpose.CLEAR) {
                        "清除 PIN 码前，先确认是你本人。"
                    } else {
                        "修改 PIN 码前，先确认是你本人。"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedTextField(
                    value = pinInput,
                    onValueChange = {
                        pinInput = it.filter(Char::isDigit).take(8)
                        errorText = null
                    },
                    label = { Text("当前的 PIN 码") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                errorText?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (canUseBiometrics && activity != null) {
                    TextButton(
                        onClick = {
                            errorText = null
                            BiometricAuthHelper.authenticate(
                                activity = activity,
                                title = if (purpose == PinGuardPurpose.CLEAR) "清除 PIN 码" else "修改 PIN 码",
                                subtitle = "先确认是你本人",
                                onSuccess = onVerified,
                                onError = {
                                    // The system's own wording can arrive in any language and
                                    // carries error codes, so it is not repeated to the user.
                                    errorText = "验证没成功，可以重试或输入 PIN 码。"
                                },
                            )
                        },
                    ) { Text("改用指纹 / 面容验证") }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = pinInput.length >= 4,
                onClick = {
                    errorText = null
                    onVerifyPin(pinInput) { ok ->
                        pinInput = ""
                        if (ok) {
                            onVerified()
                        } else {
                            errorText = if (canUseBiometrics) {
                                "PIN 码不对，可以再试一次，或改用指纹。"
                            } else {
                                "PIN 码不对，再试一次。"
                            }
                        }
                    }
                },
            ) { Text("确认") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun ClearPinConfirmDialog(
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("清除 PIN 码？") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "应用锁和指纹一起停用，账单不会动。",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onClear) {
                Text("清除", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

// ====================================================================== 账本

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LedgerPage(
    state: SettingsUiState,
    contentPadding: PaddingValues,
    onAdd: () -> Unit,
    onSwitch: (Long) -> Unit,
    onRename: (Ledger) -> Unit,
    onArchive: (Ledger) -> Unit,
    onRestore: (Ledger) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(contentPadding),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (state.ledgers.isEmpty()) {
            item(key = "ledgers_empty") {
                EmptyStateCard(
                    icon = Icons.Rounded.Info,
                    title = "还没有账本",
                    actionLabel = "新建账本",
                    onAction = onAdd,
                )
            }
        } else {
            itemsIndexed(state.ledgers, key = { _, ledger -> ledger.id }) { _, ledger ->
                val active = ledger.id == state.preferences.activeLedgerId
                LedgerCard(
                    ledger = ledger,
                    active = active,
                    canArchive = state.ledgers.size > 1,
                    onSwitch = { onSwitch(ledger.id) },
                    onRename = { onRename(ledger) },
                    onArchive = { onArchive(ledger) },
                )
            }

            item(key = "ledgers_add") {
                TextButton(
                    onClick = onAdd,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("再建一个账本")
                }
            }
        }

        if (state.recentlyArchivedLedgers.isNotEmpty()) {
            item(key = "archived_header") {
                Text(
                    text = "刚归档的账本",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp, start = 4.dp),
                )
            }
            itemsIndexed(state.recentlyArchivedLedgers, key = { _, l -> "archived_${l.id}" }) { _, ledger ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    // The active ledger cards are 18dp; the archived list is the same list's
                    // continuation, so it must not change radius halfway down the page.
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(ledger.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            Text(
                                "已归档",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = { onRestore(ledger) }) { Text("恢复") }
                    }
                }
            }
        }
    }
}

@Composable
private fun LedgerCard(
    ledger: Ledger,
    active: Boolean,
    canArchive: Boolean,
    onSwitch: () -> Unit,
    onRename: () -> Unit,
    onArchive: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val currency = CurrencyCatalog.find(ledger.defaultCurrency)

    Card(
        // Tapping the card itself switches to it; the active one is already current, so the
        // tap does nothing there. The overflow menu holds the destructive half.
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(enabled = !active, onClick = onSwitch),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (active) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
        ),
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 14.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = ledger.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (active) {
                        Spacer(Modifier.width(8.dp))
                        ActiveBadge()
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MetaTag("${currency.code} ${currency.symbol}".trim())
                    MetaTag(if (ledger.isIsolatedAssets) "独立核算" else "共用账户")
                }
            }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "账本操作")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("设为当前账本") },
                        enabled = !active,
                        onClick = {
                            menuOpen = false
                            onSwitch()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("改名") },
                        onClick = {
                            menuOpen = false
                            onRename()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("归档") },
                        enabled = canArchive,
                        onClick = {
                            menuOpen = false
                            onArchive()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ActiveBadge() {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.primary)
            .padding(horizontal = 8.dp, vertical = 2.dp),
    ) {
        Text(
            text = "当前",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimary,
            fontWeight = FontWeight.Medium,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NewLedgerDialog(
    baseCurrency: String,
    onDismiss: () -> Unit,
    onCreate: (name: String, currency: String, isolated: Boolean) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf(baseCurrency) }
    var isolated by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("新建账本") },
        text = {
            LazyColumn(
                modifier = Modifier.heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it.take(20) },
                        label = { Text("给它起个名字") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                item {
                    Text("这个账本主要花哪种钱", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        CurrencyCatalog.supported.forEach { info ->
                            FilterChip(
                                selected = currency == info.code,
                                onClick = { currency = info.code },
                                label = { Text("${info.symbol} ${info.nameZh}") },
                            )
                        }
                    }
                }
                item {
                    SettingToggleRow(
                        title = "独立核算",
                        checked = isolated,
                        onCheckedChange = { isolated = it },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = { onCreate(name, currency, isolated) },
            ) { Text("创建并开始使用") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

// ====================================================================== 周期记账

@Composable
private fun RecurringPage(
    state: SettingsUiState,
    contentPadding: PaddingValues,
    onAdd: () -> Unit,
    onRunNow: (Long) -> Unit,
    onToggle: (Long, Boolean) -> Unit,
    onDelete: (Long) -> Unit,
) {
    val hide = state.preferences.hideAmounts
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(contentPadding),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (state.recurringRules.isEmpty()) {
            item(key = "recurring_empty") {
                EmptyStateCard(
                    icon = Icons.Rounded.Info,
                    title = "还没有周期账单",
                    actionLabel = "设一个周期账单",
                    onAction = onAdd,
                )
            }
        } else {
            itemsIndexed(state.recurringRules, key = { _, r -> r.id }) { _, rule ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Column(modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = rule.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = rule.amount.format(rule.currencyCode, hideAmount = hide),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Switch(checked = rule.isEnabled, onCheckedChange = { onToggle(rule.id, it) })
                        }
                        Text(
                            text = if (rule.isEnabled) {
                                "${rule.frequency.displayNameZh} · 下次 ${rule.nextRunEpochDay.toDateText()}"
                            } else {
                                "已暂停"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            TextButton(onClick = { onRunNow(rule.id) }) { Text("记一笔") }
                            IconButton(onClick = { onDelete(rule.id) }) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = "删除",
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NewRecurringDialog(
    state: SettingsUiState,
    onDismiss: () -> Unit,
    onCreate: (
        name: String,
        type: TransactionType,
        amount: Money,
        frequency: RecurrenceFrequency,
        accountId: Long,
        categoryId: Long?,
    ) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(TransactionType.EXPENSE) }
    var amountStr by remember { mutableStateOf("") }
    var frequency by remember { mutableStateOf(RecurrenceFrequency.MONTHLY) }
    val usableAccounts = state.accounts.filter { it.scopeLedgerId == null }
    var accountId by remember { mutableStateOf(usableAccounts.firstOrNull()?.id) }
    val matchingCats = state.categories.filter {
        it.parentId == null && it.flowType == if (type == TransactionType.INCOME) FlowType.INCOME else FlowType.EXPENSE
    }
    var categoryId by remember(type) { mutableStateOf(matchingCats.firstOrNull()?.id) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("设一个周期账单") },
        text = {
            LazyColumn(
                modifier = Modifier.heightIn(max = 440.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it.take(20) },
                        label = { Text("叫什么，比如「房租」") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                item {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FilterChip(
                            selected = type == TransactionType.EXPENSE,
                            onClick = { type = TransactionType.EXPENSE },
                            label = { Text("支出") },
                        )
                        FilterChip(
                            selected = type == TransactionType.INCOME,
                            onClick = { type = TransactionType.INCOME },
                            label = { Text("收入") },
                        )
                    }
                }
                item {
                    OutlinedTextField(
                        value = amountStr,
                        onValueChange = { amountStr = it },
                        label = { Text("每次多少钱（${state.preferences.baseCurrency}）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                item {
                    Text("多久一次", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        RecurrenceFrequency.entries.forEach { freq ->
                            FilterChip(
                                selected = frequency == freq,
                                onClick = { frequency = freq },
                                label = { Text(freq.displayNameZh) },
                            )
                        }
                    }
                }
                item {
                    Text("从哪个账户进出", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(6.dp))
                    if (usableAccounts.isEmpty()) {
                        Text(
                            "还没有可以用的账户，先去「资产」页建一张银行卡。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            usableAccounts.forEach { acc ->
                                FilterChip(
                                    selected = accountId == acc.id,
                                    onClick = { accountId = acc.id },
                                    label = { Text(acc.name) },
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val amt = Money.parse(amountStr)
                val acc = accountId
                if (name.isNotBlank() && amt != null && amt.isPositive && acc != null) {
                    onCreate(name, type, amt, frequency, acc, categoryId)
                }
            }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

// ====================================================================== 币种与汇率

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CurrencyPage(
    state: SettingsUiState,
    contentPadding: PaddingValues,
    onSetBaseCurrency: (String) -> Unit,
    onRefresh: () -> Unit,
    onEditRate: (FxRate) -> Unit,
) {
    val baseCode = state.preferences.baseCurrency
    val baseInfo = CurrencyCatalog.find(baseCode)
    val rates = state.fxRates
        .filter { it.baseCurrency != it.quoteCurrency }
        .sortedWith(compareBy({ currencyOrder(it.baseCurrency) }, { currencyOrder(it.quoteCurrency) }))
    val coveredCodes = rates.map { it.baseCurrency.uppercase() }.toSet()
    val missing = CurrencyCatalog.supported.filter { it.code !in coveredCodes && it.code != baseCode }
    val newest = rates.maxOfOrNull { it.updatedAtMs } ?: 0L

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(contentPadding),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // ---- 主币种
        item(key = "base_currency") {
            SectionCard(title = "主币种") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CurrencyCatalog.supported.forEach { info ->
                        FilterChip(
                            selected = baseCode == info.code,
                            onClick = { onSetBaseCurrency(info.code) },
                            label = { Text("${info.symbol} ${info.nameZh} ${info.code}") },
                            leadingIcon = if (baseCode == info.code) {
                                {
                                    Icon(
                                        Icons.Rounded.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            } else {
                                null
                            },
                        )
                    }
                }
            }
        }

        // ---- 汇率表
        item(key = "fx_table") {
            SectionCard(title = "汇率") {
                FilledTonalButton(
                    onClick = onRefresh,
                    enabled = !state.isRefreshingFx,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (state.isRefreshingFx) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("正在获取…")
                    } else {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("更新汇率")
                    }
                }
                if (state.isRefreshingFx) {
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                } else {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (newest > 0L) "上次更新：${newest.toUpdatedText()}" else "安装时自带的参考值",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (rates.isEmpty()) {
            item(key = "fx_empty") {
                EmptyStateCard(
                    icon = Icons.Rounded.Info,
                    title = "还没有汇率",
                    actionLabel = "现在更新",
                    onAction = onRefresh,
                )
            }
        } else {
            item(key = "fx_list") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Column(modifier = Modifier.padding(vertical = 6.dp)) {
                        rates.forEachIndexed { idx, fx ->
                            FxRateRow(rate = fx, onClick = { onEditRate(fx) })
                            if (idx < rates.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FxRateRow(rate: FxRate, onClick: () -> Unit) {
    val from = CurrencyCatalog.find(rate.baseCurrency)
    val to = CurrencyCatalog.find(rate.quoteCurrency)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CurrencySymbolBadge(from.symbol)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = from.nameZh,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = "1 ${from.code} = ${rate.rateDecimal} ${to.code}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CurrencySymbolBadge(symbol: String) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.11f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = symbol.trim().ifBlank { "?" },
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
        )
    }
}

@Composable
private fun FxRateDialog(
    rate: FxRate,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var input by remember(rate) { mutableStateOf(rate.rateDecimal) }
    val from = CurrencyCatalog.find(rate.baseCurrency)
    val to = CurrencyCatalog.find(rate.quoteCurrency)
    val parsed = input.toBigDecimalOrNull()?.takeIf { it > BigDecimal.ZERO }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("校正汇率") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "1 ${from.code} 等于多少 ${to.code}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    label = { Text("汇率数字") },
                    singleLine = true,
                    isError = parsed == null,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (parsed != null) {
                    Text(
                        text = "100 ${from.code} ≈ ${BigDecimal(100).multiply(parsed).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()} ${to.code}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(enabled = parsed != null, onClick = { onSave(input.trim()) }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

// ====================================================================== 主题与外观

private data class PreviewColors(
    val background: Color,
    val surface: Color,
    val primary: Color,
)

private fun previewColors(palette: ThemePalette, dark: Boolean): PreviewColors = when (palette) {
    ThemePalette.EMERALD -> if (dark) {
        PreviewColors(Color(0xFF101413), Color(0xFF171D1B), Color(0xFF66DBBE))
    } else {
        PreviewColors(Color(0xFFF6FAF8), Color(0xFFF0F5F2), Color(0xFF0E7C66))
    }

    ThemePalette.SAPPHIRE -> if (dark) {
        PreviewColors(Color(0xFF111318), Color(0xFF181B22), Color(0xFFAEC7FF))
    } else {
        PreviewColors(Color(0xFFF8F9FD), Color(0xFFF1F4FA), Color(0xFF1B5BBF))
    }

    ThemePalette.AMBER -> if (dark) {
        PreviewColors(Color(0xFF15120F), Color(0xFF1D1915), Color(0xFFFFBA68))
    } else {
        PreviewColors(Color(0xFFFFFBF7), Color(0xFFFAF3EC), Color(0xFF9A5B00))
    }

    ThemePalette.ROSE -> if (dark) {
        PreviewColors(Color(0xFF171113), Color(0xFF1F181A), Color(0xFFFFB2BF))
    } else {
        PreviewColors(Color(0xFFFFFBFA), Color(0xFFFAF1F2), Color(0xFFB52B4F))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppearancePage(
    state: SettingsUiState,
    contentPadding: PaddingValues,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetDynamicColor: (Boolean) -> Unit,
    onApplyPalette: (ThemePalette) -> Unit,
) {
    val prefs = state.preferences
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(contentPadding),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // ---- 深浅
        item(key = "theme_mode") {
            SectionCard(title = "深浅色") {
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val tileWidth = (maxWidth - 8.dp) / 2
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ThemeMode.entries.forEach { mode ->
                            ModeTile(
                                mode = mode,
                                palette = prefs.themePalette,
                                selected = prefs.themeMode == mode,
                                width = tileWidth,
                                onClick = { onSetThemeMode(mode) },
                            )
                        }
                    }
                }
            }
        }

        // ---- 配色
        item(key = "theme_palette") {
            SectionCard(title = "配色") {
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val tileWidth = (maxWidth - 8.dp) / 2
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ThemePalette.entries.forEach { palette ->
                            PaletteTile(
                                palette = palette,
                                dark = prefs.themeMode == ThemeMode.DARK || prefs.themeMode == ThemeMode.OLED_DARK,
                                selected = !prefs.dynamicColor && prefs.themePalette == palette,
                                width = tileWidth,
                                onClick = { onApplyPalette(palette) },
                            )
                        }
                    }
                }
            }
        }

        // ---- 动态取色
        item(key = "dynamic_color") {
            SectionCard(title = null) {
                SettingToggleRow(
                    title = "跟随壁纸取色",
                    checked = prefs.dynamicColor,
                    onCheckedChange = onSetDynamicColor,
                )
            }
        }
    }
}

@Composable
private fun ModeTile(
    mode: ThemeMode,
    palette: ThemePalette,
    selected: Boolean,
    width: Dp,
    onClick: () -> Unit,
) {
    val label = when (mode) {
        ThemeMode.SYSTEM -> "跟随系统"
        ThemeMode.LIGHT -> "浅色"
        ThemeMode.DARK -> "深色"
        ThemeMode.OLED_DARK -> "纯黑"
    }
    SelectableTile(width = width, selected = selected, onClick = onClick) {
        when (mode) {
            ThemeMode.SYSTEM -> {
                // The two halves must meet flush in the middle: only the outer corners are
                // rounded. Rounding each half on all four sides cut a lens-shaped notch into
                // the seam.
                Row(
                    modifier = Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(6.dp)),
                ) {
                    val light = previewColors(palette, dark = false)
                    val dark = previewColors(palette, dark = true)
                    MiniScreen(
                        background = light.background,
                        surface = light.surface,
                        primary = light.primary,
                        shape = RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp),
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                    MiniScreen(
                        background = dark.background,
                        surface = dark.surface,
                        primary = dark.primary,
                        shape = RoundedCornerShape(topEnd = 6.dp, bottomEnd = 6.dp),
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
            }
            else -> {
                val colors = previewColors(palette, dark = mode != ThemeMode.LIGHT)
                MiniScreen(
                    background = if (mode == ThemeMode.OLED_DARK) Color.Black else colors.background,
                    surface = if (mode == ThemeMode.OLED_DARK) Color(0xFF101214) else colors.surface,
                    primary = colors.primary,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        TileLabel(text = label, selected = selected)
    }
}

@Composable
private fun PaletteTile(
    palette: ThemePalette,
    dark: Boolean,
    selected: Boolean,
    width: Dp,
    onClick: () -> Unit,
) {
    val colors = previewColors(palette, dark)
    SelectableTile(width = width, selected = selected, onClick = onClick) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(colors.background),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.72f)
                    .height(22.dp)
                    .padding(start = 0.dp)
                    .clip(RoundedCornerShape(topStart = 6.dp, bottomEnd = 8.dp))
                    .background(colors.primary),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
                    .width(42.dp)
                    .height(18.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(colors.surface),
            )
        }
        Spacer(Modifier.height(8.dp))
        TileLabel(text = palette.displayNameZh, selected = selected)
    }
}

@Composable
private fun MiniScreen(
    background: Color,
    surface: Color,
    primary: Color,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(6.dp),
) {
    Box(
        modifier = modifier
            .clip(shape)
            .background(background)
            .padding(7.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(9.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(primary),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(11.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(surface),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.55f)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(primary.copy(alpha = 0.45f)),
            )
        }
    }
}

/**
 * A tile that previews its own choice. Selection is carried by three signals at once — a 2dp
 * accent border, a filled check badge and bold label text — so it can never be mistaken.
 */
@Composable
private fun SelectableTile(
    width: Dp,
    selected: Boolean,
    onClick: () -> Unit,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .width(width)
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (selected) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f)
                },
            )
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                },
                shape = RoundedCornerShape(14.dp),
            )
            .clickable(onClick = onClick)
            .padding(9.dp),
    ) {
        content()
    }
}

@Composable
private fun TileLabel(text: String, selected: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
        if (selected) {
            Spacer(Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = "已选中",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(11.dp),
                )
            }
        }
    }
}

// ====================================================================== 安全与隐私

@Composable
private fun SecurityPage(
    state: SettingsUiState,
    contentPadding: PaddingValues,
    onHideAmounts: (Boolean) -> Unit,
    onAppLock: (Boolean) -> Unit,
    onBiometric: (Boolean) -> Unit,
    onEditPin: () -> Unit,
    onClearPin: () -> Unit,
) {
    val prefs = state.preferences
    val security = state.securitySettings

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(contentPadding),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (security.appLockEnabled && !security.hasPin) {
            item(key = "no_pin_warning") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                    ),
                ) {
                    Row(
                        modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "应用锁开着，但还没有 PIN 码",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onEditPin) { Text("设置") }
                    }
                }
            }
        }

        item(key = "app_lock") {
            SectionCard(title = "安全锁") {
                SettingToggleRow(
                    title = "打开应用需要验证",
                    checked = security.appLockEnabled,
                    onCheckedChange = onAppLock,
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                SettingToggleRow(
                    title = "用指纹 / 面容解锁",
                    checked = security.biometricEnabled,
                    onCheckedChange = onBiometric,
                    enabled = security.appLockEnabled,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Fingerprint,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "备用 PIN 码",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                        )
                        Spacer(Modifier.width(8.dp))
                        MetaTag(if (security.hasPin) "已设置" else "未设置")
                    }
                    if (security.hasPin) {
                        TextButton(onClick = onClearPin) {
                            Text("清除", color = MaterialTheme.colorScheme.error)
                        }
                    }
                    TextButton(onClick = onEditPin) {
                        Text(if (security.hasPin) "修改" else "设置")
                    }
                }
            }
        }

        item(key = "hide_amounts") {
            SectionCard(title = "金额显示") {
                SettingToggleRow(
                    title = "打开时先隐去金额",
                    checked = prefs.hideAmounts,
                    onCheckedChange = onHideAmounts,
                )
            }
        }
    }
}

// ====================================================================== 共用小部件

@Composable
private fun SectionCard(
    title: String?,
    subtitle: String? = null,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        // Same 20dp as the section cards on 我的 and 自动记账, so a group of settings looks
        // like the same kind of surface wherever it appears.
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (title != null || subtitle != null) {
                Column {
                    if (title != null) {
                        // 16sp sits above the 15sp row titles; at 14sp the section header read
                        // as smaller than the rows it was introducing.
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    if (subtitle != null) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            content()
        }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    description: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
            )
            if (description != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

/** A short neutral marker — the only kind of annotation a list row is allowed to carry. */
@Composable
private fun MetaTag(text: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 8.dp, vertical = 2.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun EmptyStateCard(
    icon: ImageVector,
    title: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(28.dp),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            FilledTonalButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}

// ====================================================================== helpers

private val fxDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy年M月d日")

private fun Long.toUpdatedText(): String {
    if (this <= 0L) return "从未更新"
    val date = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).toLocalDate()
    val today = LocalDate.now()
    return when {
        date == today -> "今天"
        date == today.minusDays(1) -> "昨天"
        else -> date.format(fxDateFormatter)
    }
}

private fun Long.toDateText(): String =
    LocalDate.ofEpochDay(this).format(DateTimeFormatter.ofPattern("M月d日"))

private fun currencyOrder(code: String): Int {
    val index = CurrencyCatalog.supported.indexOfFirst { it.code.equals(code, ignoreCase = true) }
    return if (index < 0) CurrencyCatalog.supported.size else index
}
