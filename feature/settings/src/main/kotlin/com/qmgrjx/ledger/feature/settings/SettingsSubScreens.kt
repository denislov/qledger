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
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it.take(20) },
                        label = { Text("账本名称") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        "改名不影响已经记下的账。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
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
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "归档后这个账本不再出现在切换列表里，但里面的账单一条都不会丢，之后可以在这里恢复。",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (ledger.id == state.preferences.activeLedgerId) {
                        Text(
                            "它正在使用中，归档后会自动切换到另一个账本。",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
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
                        "指纹认不出你的时候，用它进入清账。请设一个你记得住的 4~8 位数字。",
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
                            "保存后旧 PIN 码立即失效，下次打开用新的这个。"
                        } else {
                            "保存后应用锁会立即开启，下次打开需要验证。"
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
                        "清账现在上了锁。要拆掉这把锁，得先证明是你本人，别人拿到手机不能替你关。"
                    } else {
                        "先输入现在的 PIN 码，再设新的。别人拿到手机不能替你改。"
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
                                    errorText = "这次没验证成功，可以再试一次，或者输入 PIN 码。"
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
                                "PIN 码不对，再试一次。也可以改用指纹 / 面容。"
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
                    "清除后，打开清账不再需要验证，谁拿到这台手机都能直接看到账目。",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "应用锁会一起关掉，指纹 / 面容解锁也停用。想再上锁，回来重新设一个 PIN 就行。",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "账单、账户和账本一条都不会动，只是不再上锁。",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.primary,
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
        item(key = "ledger_explain") {
            InfoCard(
                icon = Icons.Rounded.Info,
                title = "账本是什么",
                lines = listOf(
                    "账本是一套分开记的账。日常开销放一个，旅行或装修另记一个，互相不打架。",
                    "「独立核算」的账本花的是它自己的账户，里面的钱不算进你的总资产。适合小店、装修工程这类要单独算清的事。",
                    "不开启独立核算的账本（比如「旅行」）用的是你共用的那几张卡，账分开记，余额和总资产还是连在一起的。",
                ),
            )
        }

        if (state.ledgers.isEmpty()) {
            item(key = "ledgers_empty") {
                EmptyStateCard(
                    icon = Icons.Rounded.Info,
                    title = "还没有账本",
                    message = "新建一个账本，就能开始记账了。之后想分清不同用途，再建第二个也不迟。",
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
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(ledger.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            Text(
                                "已归档 · 账单都还在",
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
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (active) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
        ),
    ) {
        Column(modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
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
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "${currency.symbol} ${currency.nameZh} ${currency.code}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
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
                            text = { Text(if (canArchive) "归档（账单保留）" else "归档（至少要留一个账本）") },
                            enabled = canArchive,
                            onClick = {
                                menuOpen = false
                                onArchive()
                            },
                        )
                    }
                }
            }

            Spacer(Modifier.height(6.dp))
            Text(
                text = if (ledger.isIsolatedAssets) {
                    "独立核算：只花这个账本自己的账户，钱不算进个人总资产"
                } else {
                    "共用账户：和你其他账本用同一批卡，余额与总资产一起算"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 8.dp),
            )

            if (!active) {
                Spacer(Modifier.height(4.dp))
                TextButton(onClick = onSwitch) { Text("切换到「${ledger.name}」") }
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
            text = "正在使用",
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
                        label = { Text("给它起个名字，比如「旅行」") },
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
                        description = if (isolated) {
                            "开启后，这个账本只用自己新建的账户，里面的钱不算进个人总资产。"
                        } else {
                            "关闭时与现有账本共用账户，余额和总资产一起算。适合「旅行」这类只是分开记的账本。"
                        },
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
        item(key = "recurring_what") {
            InfoCard(
                icon = Icons.Rounded.Info,
                title = "周期记账做什么",
                lines = listOf(
                    "房租、房贷、工资、会员费这种每月都会发生的事，设一次就不用月月手动记。",
                    "到了日子会自动记一笔，你只要在这里看一眼对不对。",
                ),
            )
        }

        if (state.recurringRules.isEmpty()) {
            item(key = "recurring_empty") {
                EmptyStateCard(
                    icon = Icons.Rounded.Info,
                    title = "还没有周期账单",
                    message = "设一个每月固定要花的钱，以后就不用惦记着记它了。",
                    actionLabel = "设一个周期账单",
                    onAction = onAdd,
                )
            }
        } else {
            itemsIndexed(state.recurringRules, key = { _, r -> r.id }) { _, rule ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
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
                                "${rule.frequency.displayNameZh} · 下次自动记一笔：${rule.nextRunEpochDay.toDateText()}"
                            } else {
                                "已暂停 · 不会自动记账，剩下的设置都还在"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            TextButton(onClick = { onRunNow(rule.id) }) { Text("现在就记一笔") }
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
            SectionCard(
                title = "主币种",
                subtitle = "所有统计、总资产都会换算成它来显示。换掉它不会改变已经记下的账。",
            ) {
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
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "现在用 ${baseInfo.symbol} ${baseInfo.nameZh}（$baseCode）做单位。",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // ---- 汇率表
        item(key = "fx_table") {
            SectionCard(
                title = "汇率表",
                subtitle = "每种外币值多少 ${baseCode}。数字来自网络，也可以自己校正。",
            ) {
                FilledTonalButton(
                    onClick = onRefresh,
                    enabled = !state.isRefreshingFx,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (state.isRefreshingFx) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("正在获取最新汇率…")
                    } else {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("一次更新全部汇率")
                    }
                }
                if (state.isRefreshingFx) {
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "正在向网络获取 ${rates.size} 种货币的最新价格，请稍等。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (newest > 0L) "上次更新：${newest.toUpdatedText()}" else "还没更新过，数字是安装时自带的参考值。",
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
                    message = "点上面的「一次更新全部汇率」，联网取到之后这里会列出每种货币的价格。",
                    actionLabel = "现在更新",
                    onAction = onRefresh,
                )
            }
        } else {
            item(key = "fx_list_header") {
                Text(
                    text = "共 ${rates.size} 条汇率 · 点任意一条可以手动校正",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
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

            if (missing.isNotEmpty()) {
                item(key = "fx_missing") {
                    Text(
                        text = "还有 ${missing.size} 种常用货币没有自己的汇率，用到时按参考值估算：" +
                            missing.joinToString("、") { "${it.nameZh}${it.code}" },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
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
                text = "${from.nameZh} · ${from.code}",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = "1 ${from.code} = ${rate.rateDecimal} ${to.code}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = rate.updatedAtMs.toUpdatedText(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
                maxLines = 1,
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = rate.rateDecimal,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = "${to.nameZh} / ${from.code}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
                maxLines = 1,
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
                    "1 ${from.nameZh}（${from.code}）等于多少 ${to.nameZh}（${to.code}）？",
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
                        text = "换算一下：100 ${from.code} ≈ ${BigDecimal(100).multiply(parsed).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()} ${to.code}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Text(
                    "改这里只影响以后的换算，已经记下的账不会变。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
        item(key = "appearance_intro") {
            Text(
                text = "下面每一项都直接画出用起来的样子，觉得顺眼再点。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }

        // ---- 深浅
        item(key = "theme_mode") {
            SectionCard(title = "深浅色", subtitle = "晚上用深色更省眼，纯黑在 OLED 屏上最省电。") {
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
            SectionCard(
                title = "配色",
                subtitle = if (prefs.dynamicColor) {
                    "现在跟随壁纸取色，选一个配色会替你关掉它。"
                } else {
                    "四种配色，点一下就能看出差别。"
                },
            ) {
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
                if (prefs.dynamicColor) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "跟随壁纸取色正在生效，现在的颜色来自壁纸；点任意一个配色会换成那套。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // ---- 动态取色
        item(key = "dynamic_color") {
            SectionCard(title = "跟随壁纸", subtitle = null) {
                SettingToggleRow(
                    title = "用手机壁纸的颜色",
                    description = if (prefs.dynamicColor) {
                        "开启后，清账的配色会跟着壁纸变，每换一次壁纸就像换了个新应用。"
                    } else {
                        "关闭后，使用上面选中的那套固定配色。"
                    },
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
                Row(
                    modifier = Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(10.dp)),
                ) {
                    val light = previewColors(palette, dark = false)
                    val dark = previewColors(palette, dark = true)
                    MiniScreen(
                        background = light.background,
                        surface = light.surface,
                        primary = light.primary,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                    MiniScreen(
                        background = dark.background,
                        surface = dark.surface,
                        primary = dark.primary,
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
                .clip(RoundedCornerShape(10.dp))
                .background(colors.background),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.72f)
                    .height(22.dp)
                    .padding(start = 0.dp)
                    .clip(RoundedCornerShape(topStart = 10.dp, bottomEnd = 8.dp))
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
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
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
        item(key = "lock_summary") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (security.appLockEnabled) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                ),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (security.appLockEnabled) "清账已上锁" else "清账还没有上锁",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = if (security.appLockEnabled) {
                                if (security.biometricEnabled) {
                                    "每次打开都要先验证指纹或 PIN 码。"
                                } else {
                                    "每次打开都要先输入 PIN 码。"
                                }
                            } else {
                                "现在任何人拿到手机都能直接看到你的账目。"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        if (security.appLockEnabled && !security.hasPin) {
            item(key = "no_pin_warning") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                    ),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            "应用锁开着，但还没有 PIN 码",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "指纹一旦认不出你，就进不了清账了。现在补一个 PIN 码，给自己留条后路。",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FilledTonalButton(onClick = onEditPin) { Text("现在设置 PIN 码") }
                    }
                }
            }
        }

        item(key = "app_lock") {
            SectionCard(title = "打开应用时", subtitle = null) {
                SettingToggleRow(
                    title = "打开应用需要验证",
                    description = if (security.appLockEnabled) {
                        "开启后每次打开清账都要先验证身份；关掉它，手机解锁后就能直接看账。"
                    } else {
                        "开启后每次打开清账都要先验证身份，别人拿到手机也看不到你的账。"
                    },
                    checked = security.appLockEnabled,
                    onCheckedChange = onAppLock,
                )

                if (security.appLockEnabled) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    SettingToggleRow(
                        title = "用指纹 / 面容解锁",
                        description = if (security.biometricEnabled) {
                            "开启后优先用指纹或面容，一碰就进；认不出时才让你输 PIN 码。"
                        } else {
                            "关闭后只能输 PIN 码解锁，慢一点，但不受指纹失灵影响。"
                        },
                        checked = security.biometricEnabled,
                        onCheckedChange = onBiometric,
                    )
                } else {
                    Text(
                        "现在没有开启。开启后，每次打开清账都需要验证身份。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item(key = "pin") {
            SectionCard(title = "备用 PIN 码", subtitle = "指纹认不出你的时候，靠它进门。") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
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
                        text = if (security.hasPin) "已设置" else "还没有设置",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onEditPin) {
                        Text(if (security.hasPin) "修改" else "去设置")
                    }
                }
                if (!security.hasPin) {
                    Text(
                        "没有 PIN 码时，指纹一旦失灵就打不开应用了，建议现在就设一个。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "清除 PIN 码",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                "清除后打开清账不再需要验证。清除前会先确认一次是你本人。",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = onClearPin) {
                            Text("清除", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }

        item(key = "recovery") {
            InfoCard(
                icon = Icons.Rounded.Info,
                title = "忘记 PIN 码怎么办",
                lines = listOf(
                    "① 还记得 PIN 码：点上面的「修改」，直接换成新的。",
                    "② 忘了，但指纹 / 面容还能用：先用它打开清账，回这一页点「清除 PIN 码」，再重新设一个。",
                    "③ 忘了，指纹也进不去：只能卸载重装，账单会跟着一起清空。清账没有服务器，我们也找不回来。",
                    "所以设 PIN 之前，建议先去「数据与备份」导出一次换机备份，万一进不去，账单还在。",
                ),
            )
        }

        item(key = "hide_amounts") {
            SectionCard(title = "金额显示", subtitle = null) {
                SettingToggleRow(
                    title = "打开时先隐去金额",
                    description = if (prefs.hideAmounts) {
                        "现在已隐去：首页和资产页的金额显示成 ****。关掉它，金额会一直显示。"
                    } else {
                        "开启后，首页和资产页的金额会显示成 ****，在公共场所看账不会被人瞄到。"
                    },
                    checked = prefs.hideAmounts,
                    onCheckedChange = onHideAmounts,
                )
            }
        }

        item(key = "privacy_note") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(
                    imageVector = Icons.Rounded.VisibilityOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "你的账单只存在这台手机里，清账不会上传到任何服务器。备份是你自己选的网盘，密码只在你手里。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

// ====================================================================== 共用小部件

@Composable
private fun SectionCard(
    title: String,
    subtitle: String?,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                if (subtitle != null) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            content()
        }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    description: String,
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
            Spacer(Modifier.height(2.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

@Composable
private fun InfoCard(
    icon: ImageVector,
    title: String,
    lines: List<String>,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f),
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            lines.forEach { line ->
                Text(
                    text = line,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun EmptyStateCard(
    icon: ImageVector,
    title: String,
    message: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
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
            Text(
                text = message,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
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
        date == today -> "今天更新"
        date == today.minusDays(1) -> "昨天更新"
        else -> "${date.format(fxDateFormatter)}更新"
    }
}

private fun Long.toDateText(): String =
    LocalDate.ofEpochDay(this).format(DateTimeFormatter.ofPattern("M月d日"))

private fun currencyOrder(code: String): Int {
    val index = CurrencyCatalog.supported.indexOfFirst { it.code.equals(code, ignoreCase = true) }
    return if (index < 0) CurrencyCatalog.supported.size else index
}
