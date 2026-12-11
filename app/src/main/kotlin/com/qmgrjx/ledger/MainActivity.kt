package com.qmgrjx.ledger

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.qmgrjx.ledger.core.datastore.UserPreferencesRepository
import com.qmgrjx.ledger.core.model.SecuritySettings
import com.qmgrjx.ledger.core.model.UserPreferences
import com.qmgrjx.ledger.core.security.BiometricAuthHelper
import com.qmgrjx.ledger.core.security.CryptoBox
import com.qmgrjx.ledger.core.ui.components.NeuFab
import com.qmgrjx.ledger.core.ui.components.QmgrjxBottomBar
import com.qmgrjx.ledger.core.model.AutomationEntry
import com.qmgrjx.ledger.core.model.AutomationLanding
import com.qmgrjx.ledger.core.model.AutomationSection
import com.qmgrjx.ledger.core.ui.components.QmgrjxTab
import com.qmgrjx.ledger.core.ui.theme.QmgrjxTheme
import com.qmgrjx.ledger.core.ui.theme.resolveDarkTheme
import com.qmgrjx.ledger.feature.analytics.AnalyticsScreen
import com.qmgrjx.ledger.feature.assets.AccountActivitySelection
import com.qmgrjx.ledger.feature.assets.AccountEditorScreen
import com.qmgrjx.ledger.feature.assets.AccountLedgerScreen
import com.qmgrjx.ledger.feature.assets.AccountStatisticsScreen
import com.qmgrjx.ledger.feature.assets.LoanPlanScreen
import com.qmgrjx.ledger.feature.assets.AssetsScreen
import com.qmgrjx.ledger.feature.automation.AutomationScreen
import com.qmgrjx.ledger.feature.investment.InvestmentScreen
import com.qmgrjx.ledger.feature.ledger.LedgerScreen
import com.qmgrjx.ledger.feature.ledger.TransactionEditorScreen
import com.qmgrjx.ledger.feature.settings.SettingsScreen
import com.qmgrjx.ledger.feature.settings.SettingsSubPage
import com.qmgrjx.ledger.feature.settings.SettingsSubPageScreen
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow
import javax.inject.Inject

// Routes are unchanged on purpose: editor?txId=, investment, automation?tab=, settings_sub/{page}
// and account/{accountId} are reachable from widgets, shortcuts and notification taps.
private const val ROUTE_EDITOR = "editor?txId={txId}&accountId={accountId}"
private const val ROUTE_INVESTMENT = "investment"
private const val ROUTE_AUTOMATION = "automation?tab={tab}&entry={entry}"
private const val ROUTE_SETTINGS_SUB = "settings_sub/{page}"
private const val ACCOUNT_SCOPE_ARGS = "?ledgerId={ledgerId}&startDay={startDay}&endDay={endDay}"
private const val ROUTE_ACCOUNT_DETAIL = "account/{accountId}$ACCOUNT_SCOPE_ARGS"
private const val ROUTE_ACCOUNT_STATISTICS = "account/{accountId}/statistics$ACCOUNT_SCOPE_ARGS"
private const val ROUTE_ACCOUNT_EDITOR = "account/{accountId}/edit?scopeId={scopeId}"
private const val ROUTE_LOAN_PLAN = "account/{accountId}/loan-plan"

private fun accountEditorRoute(id: Long, scopeId: Long?): String = "account/$id/edit?scopeId=${scopeId ?: 0L}"

private fun accountRouteArguments() = listOf(
    navArgument("accountId") { type = NavType.LongType },
    navArgument("ledgerId") {
        type = NavType.LongType
        defaultValue = 0L
    },
    navArgument("startDay") {
        type = NavType.LongType
        defaultValue = Long.MIN_VALUE
    },
    navArgument("endDay") {
        type = NavType.LongType
        defaultValue = Long.MIN_VALUE
    },
)

private fun scopedAccountRoute(path: String, selection: AccountActivitySelection): String =
    "$path?ledgerId=${selection.ledgerId ?: 0L}" +
        "&startDay=${selection.dates?.start?.toEpochDay() ?: Long.MIN_VALUE}" +
        "&endDay=${selection.dates?.end?.toEpochDay() ?: Long.MIN_VALUE}"

@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject
    lateinit var prefsRepo: UserPreferencesRepository

    private val pendingOpenRoute = MutableStateFlow<String?>(null)

    /** Held on the application so rotating the device does not re-lock the app mid-read. */
    private val app: QmgrjxApplication
        get() = application as QmgrjxApplication

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pendingOpenRoute.value = intent?.getStringExtra("open_route")

        setContent {
            val prefs by prefsRepo.preferences.collectAsStateWithLifecycle(initialValue = UserPreferences())
            val security by prefsRepo.securitySettings.collectAsStateWithLifecycle(initialValue = SecuritySettings())
            val openRoute by pendingOpenRoute.collectAsStateWithLifecycle()

            QmgrjxTheme(
                themeMode = prefs.themeMode,
                dynamicColor = prefs.dynamicColor,
                palette = prefs.themePalette,
            ) {
                // Status-bar icons must follow the in-app theme, not the system one: a user
                // on 浅色模式 over a dark system theme would otherwise get white icons on a
                // near-white bar. Unreadable, and it looks like the app is broken.
                val darkTheme = resolveDarkTheme(prefs.themeMode, isSystemInDarkTheme())
                LaunchedEffect(darkTheme) {
                    WindowCompat.getInsetsController(window, window.decorView).apply {
                        isAppearanceLightStatusBars = !darkTheme
                        isAppearanceLightNavigationBars = !darkTheme
                    }
                }

                if (security.appLockEnabled && !app.isUnlocked.value) {
                    AppLockGate(
                        security = security,
                        activity = this,
                        onUnlocked = { app.isUnlocked.value = true },
                    )
                } else {
                    QmgrjxRoot(
                        pendingRoute = openRoute,
                        onConsumedPendingRoute = { pendingOpenRoute.value = null },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        pendingOpenRoute.value = intent.getStringExtra("open_route")
    }
}

private enum class UnlockMode { BIOMETRIC, PIN }

/**
 * The app lock.
 *
 * Everything here is presentation: the PIN check still goes through CryptoBox and the
 * fingerprint prompt still goes through BiometricAuthHelper, unchanged. What changed is
 * that the screen never shows raw platform text, always offers a second way in, and never
 * leaves someone standing at a dead end without saying what to do next.
 */
@Composable
private fun AppLockGate(
    security: SecuritySettings,
    activity: FragmentActivity,
    onUnlocked: () -> Unit,
) {
    val context = LocalContext.current
    val biometricUsable = remember { BiometricAuthHelper.canUseBiometrics(activity) }

    var pinInput by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }
    var isPrompting by remember { mutableStateOf(false) }
    var mode by remember {
        mutableStateOf(
            if (security.biometricEnabled && biometricUsable) UnlockMode.BIOMETRIC else UnlockMode.PIN,
        )
    }
    var hasAttemptedBiometric by remember { mutableStateOf(false) }
    val pinFocus = remember { FocusRequester() }

    val startBiometric = {
        isPrompting = true
        hasAttemptedBiometric = true
        BiometricAuthHelper.authenticate(
            activity = activity,
            onSuccess = {
                isPrompting = false
                onUnlocked()
            },
            onError = {
                // The platform's error string is either meaningless to a person ("[13]
                // Canceled") or in the wrong language. Say something we chose instead.
                isPrompting = false
                errorText = null
                mode = if (security.hasPin) UnlockMode.PIN else UnlockMode.BIOMETRIC
            },
        )
    }

    // Offer the fingerprint straight away when that is the chosen way in. Only once: after
    // a dismissal, re-opening the prompt on every recomposition would trap the user.
    LaunchedEffect(Unit) {
        if (mode == UnlockMode.BIOMETRIC && !hasAttemptedBiometric) {
            startBiometric()
        }
    }

    // Keep the typed-PIN path in step with the stored setting (e.g. PIN added elsewhere).
    LaunchedEffect(security.hasPin, biometricUsable) {
        if (mode == UnlockMode.PIN && !security.hasPin) {
            mode = if (security.biometricEnabled && biometricUsable) UnlockMode.BIOMETRIC else UnlockMode.PIN
        }
    }

    val showPinEntry = security.hasPin
    val canOfferBiometric = security.biometricEnabled && biometricUsable
    val nothingUsable = !showPinEntry && !canOfferBiometric

    // Focus the PIN box once it exists. Calling requestFocus() in the click handler instead
    // would fire before the field is composed and throw "FocusRequester is not attached".
    LaunchedEffect(mode) {
        if (mode == UnlockMode.PIN) {
            runCatching { pinFocus.requestFocus() }
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .imePadding(),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 28.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(30.dp),
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "钱管家已锁定",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "确认是你本人，才能查看账目",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(8.dp))

                when {
                    nothingUsable -> NoCredentialPanel(
                        biometricEnabledInApp = security.biometricEnabled,
                        biometricUsableOnDevice = biometricUsable,
                        onOpenSystemSettings = {
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_BIOMETRIC_ENROLL))
                            }
                        },
                    )

                    mode == UnlockMode.BIOMETRIC && canOfferBiometric -> {
                        FilledTonalButton(
                            onClick = { startBiometric() },
                            enabled = !isPrompting,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp),
                        ) {
                            if (isPrompting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                                Spacer(Modifier.width(10.dp))
                                Text("正在等待指纹或面容确认")
                            } else {
                                Icon(Icons.Rounded.Fingerprint, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (hasAttemptedBiometric) "再试一次指纹或面容" else "用指纹或面容解锁",
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                        if (showPinEntry) {
                            TextButton(onClick = {
                                mode = UnlockMode.PIN
                                errorText = null
                            }) {
                                Text("改用 PIN 码解锁")
                            }
                        } else {
                            Text(
                                text = "还没有设置备用 PIN 码，可以在「安全与隐私」里添加。",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }

                    showPinEntry -> {
                        // The label sits above the box rather than floating inside it. With a floating
                        // label the single line is pushed to the bottom of the field, and at
                        // font_scale 1.3 the caret's text-selection handle then drew on top of the
                        // bottom border. Holding the text in the middle of a taller box leaves room
                        // for the handle underneath it at any font scale.
                        Text(
                            text = "PIN 码",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(
                            value = pinInput,
                            onValueChange = {
                                pinInput = it.filter(Char::isDigit).take(8)
                                errorText = null
                            },
                            placeholder = { Text("输入 4 到 8 位数字") },
                            isError = errorText != null,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.NumberPassword,
                                imeAction = ImeAction.Done,
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    if (pinInput.length >= 4) {
                                        if (CryptoBox.verifyPin(pinInput, security.pinHash, security.pinSalt)) {
                                            onUnlocked()
                                        } else {
                                            errorText = "PIN 码不对，请再输一次"
                                            pinInput = ""
                                        }
                                    }
                                },
                            ),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 76.dp)
                                .focusRequester(pinFocus),
                        )
                        Button(
                            enabled = pinInput.length >= 4,
                            onClick = {
                                if (CryptoBox.verifyPin(pinInput, security.pinHash, security.pinSalt)) {
                                    onUnlocked()
                                } else {
                                    errorText = "PIN 码不对，请再输一次"
                                    pinInput = ""
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp),
                        ) {
                            Text("解锁", fontWeight = FontWeight.SemiBold)
                        }
                        if (canOfferBiometric) {
                            TextButton(onClick = {
                                errorText = null
                                mode = UnlockMode.BIOMETRIC
                                startBiometric()
                            }) {
                                Icon(Icons.Rounded.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("改用指纹或面容解锁")
                            }
                        } else if (security.biometricEnabled) {
                            Text(
                                text = "这台设备还没有录入指纹或面容，目前只能用 PIN 码解锁。",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }

                errorText?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                    )
                }

                if (!nothingUsable) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "验证只在手机上完成，账目不会被上传。",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.outline,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

/**
 * Shown only when the lock is on but there is no way in: no PIN stored, and either the
 * fingerprint option was switched off in 安全与隐私 or the device has none enrolled.
 * The copy names whichever of the two it actually is, because "go enroll a fingerprint" is
 * wrong advice for someone who deliberately turned the fingerprint off.
 */
@Composable
private fun NoCredentialPanel(
    biometricEnabledInApp: Boolean,
    biometricUsableOnDevice: Boolean,
    onOpenSystemSettings: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = if (biometricEnabledInApp) {
                "应用锁已开启，但这台手机还没有录入指纹或面容，也没有设置 PIN 码。"
            } else {
                "应用锁已开启，但指纹解锁被关掉了，也还没有设置 PIN 码。"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Text(
            text = "打开钱管家后，到「我的 → 安全与隐私」设置一个 4~8 位数字的 PIN 码即可解锁。",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (biometricEnabledInApp && !biometricUsableOnDevice) {
            OutlinedButton(
                onClick = onOpenSystemSettings,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("去系统设置录入指纹或面容")
            }
        }
    }
}

/** Detail pages slide in over the tab they came from; pinning the origin makes this obvious. */
private const val TRANSITION_MS = 260

private fun detailEnter(): EnterTransition =
    slideInHorizontally(animationSpec = tween(TRANSITION_MS)) { full -> full / 5 } + fadeIn(tween(TRANSITION_MS))

private fun detailExit(): ExitTransition = fadeOut(tween(TRANSITION_MS / 2))

private fun detailPopEnter(): EnterTransition = fadeIn(tween(TRANSITION_MS))

private fun detailPopExit(): ExitTransition =
    slideOutHorizontally(animationSpec = tween(TRANSITION_MS)) { full -> full / 5 } + fadeOut(tween(TRANSITION_MS))

@Composable
private fun QmgrjxRoot(
    pendingRoute: String?,
    onConsumedPendingRoute: () -> Unit,
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val currentTab = QmgrjxTab.entries.firstOrNull { it.route == currentRoute }
    val showBottomChrome = currentTab != null
    val showFabForTab = currentTab != null && currentTab != QmgrjxTab.SETTINGS
    var fabVisible by remember { mutableStateOf(true) }

    LaunchedEffect(currentTab) {
        fabVisible = true
    }

    val openEditor: () -> Unit = { navController.navigate("editor?txId=-1") }
    // Same editor, but started on a specific account: 记一笔 from an account's own page has to
    // book against that account, not against whichever one happens to sort first.
    val openEditorFor: (Long) -> Unit = { accountId ->
        navController.navigate("editor?txId=-1&accountId=$accountId")
    }

    LaunchedEffect(pendingRoute) {
        when (pendingRoute) {
            "editor" -> {
                navController.navigate("editor?txId=-1")
                onConsumedPendingRoute()
            }
            "automation" -> {
                // The capture notification means "the automation area": it was fired by an event,
                // not by a person pressing a feature, so it lands on 待确认 with the chips, where
                // the draft it just captured is waiting. 
                navController.navigate("automation?tab=0&entry=")
                onConsumedPendingRoute()
            }
            /*
             * The launcher shortcut is labelled 「AI 记账」, so it opens that one job instead of the
             * whole area — otherwise the user presses a shortcut naming AI and lands among three
             * other sections. A separate route value is required, not `automation?tab=0&entry=AI`:
             * this is an exact-match `when`, so a full route would match nothing and the shortcut
             * would silently do nothing. `enumValueOf` is deliberate — a typo in the XML should
             * throw in a debug build rather than quietly land on the wrong job.
             */
            "automation_ai" -> {
                navController.navigate(
                    "automation?tab=${AutomationEntry.AI.section.ordinal}&entry=${AutomationEntry.AI.name}",
                )
                onConsumedPendingRoute()
            }
            "investment" -> {
                navController.navigate(ROUTE_INVESTMENT)
                onConsumedPendingRoute()
            }
        }
    }

    Scaffold(
        // Edge-to-edge is handled per screen: every top-level tab draws a standard TopAppBar
        // (which consumes the status-bar inset), so the shell adds no top inset of its own.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            currentTab?.let { tab ->
                QmgrjxBottomBar(
                    selectedTab = tab,
                    onSelectTab = { target -> navController.switchTab(target) },
                )
            }
        },
        floatingActionButton = {
            AnimatedVisibility(
                visible = showFabForTab && fabVisible,
                enter = scaleIn(tween(180)) + fadeIn(tween(180)),
                exit = scaleOut(tween(150)) + fadeOut(tween(150)),
            ) {
                NeuFab(
                    onClick = openEditor,
                    contentDescription = "记一笔",
                )
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = QmgrjxTab.LEDGER.route,
            // Every top-level tab draws a standard TopAppBar that consumes the status-bar inset;
            // only the bottom bar padding belongs to the shell.
            modifier = if (showBottomChrome) {
                Modifier.padding(bottom = innerPadding.calculateBottomPadding())
            } else {
                Modifier
            },
            // Tabs cross-fade: they are siblings, and a sideways slide would imply a stack
            // that the system back button does not walk. Detail pages slide in from the
            // trailing edge and slide back out, matching the back arrow.
            enterTransition = { fadeIn(tween(TRANSITION_MS)) },
            exitTransition = { fadeOut(tween(TRANSITION_MS / 2)) },
        ) {
            composable(QmgrjxTab.LEDGER.route) {
                LedgerScreen(
                    onEditTransaction = { txId ->
                        navController.navigate("editor?txId=$txId")
                    },
                    onAddTransaction = openEditor,
                    onFabVisibilityChange = { fabVisible = it },
                )
            }
            composable(QmgrjxTab.ASSETS.route) {
                AssetsScreen(
                    onOpenInvestments = { navController.navigate(ROUTE_INVESTMENT) },
                    onOpenAccount = { accountId -> navController.navigate("account/$accountId") },
                    onEditAccount = { accountId, scopeId -> navController.navigate(accountEditorRoute(accountId, scopeId)) },
                    // Wires the 报销 card and the whole-screen empty state to the editor; without
                    // it those two primary buttons render but do nothing.
                    onAddTransaction = openEditor,
                    onFabVisibilityChange = { fabVisible = it },
                )
            }
            composable(
                route = ROUTE_ACCOUNT_DETAIL,
                arguments = accountRouteArguments(),
                enterTransition = { detailEnter() },
                exitTransition = { detailExit() },
                popEnterTransition = { detailPopEnter() },
                popExitTransition = { detailPopExit() },
            ) {
                AccountLedgerScreen(
                    onBack = { navController.popBackStack() },
                    onEditTransaction = { txId -> navController.navigate("editor?txId=$txId") },
                    onEditAccount = { accountId -> navController.navigate(accountEditorRoute(accountId, null)) },
                    onOpenLoanPlan = { accountId -> navController.navigate("account/$accountId/loan-plan") },
                    onOpenStatistics = { accountId, selection ->
                        navController.navigate(scopedAccountRoute("account/$accountId/statistics", selection))
                    },
                    // Explicit rather than relying on the parameter's default, which falls
                    // back to onEditTransaction(-1L).
                    onAddTransaction = { accountId -> openEditorFor(accountId) },
                )
            }
            composable(
                route = ROUTE_ACCOUNT_EDITOR,
                arguments = listOf(
                    navArgument("accountId") { type = NavType.LongType },
                    navArgument("scopeId") {
                        type = NavType.LongType
                        defaultValue = 0L
                    },
                ),
                enterTransition = { detailEnter() },
                exitTransition = { detailExit() },
                popEnterTransition = { detailPopEnter() },
                popExitTransition = { detailPopExit() },
            ) {
                AccountEditorScreen(onBack = { navController.popBackStack() })
            }
            composable(
                route = ROUTE_LOAN_PLAN,
                arguments = listOf(navArgument("accountId") { type = NavType.LongType }),
                enterTransition = { detailEnter() },
                exitTransition = { detailExit() },
                popEnterTransition = { detailPopEnter() },
                popExitTransition = { detailPopExit() },
            ) {
                LoanPlanScreen(
                    onBack = { navController.popBackStack() },
                    onOpenTransaction = { id -> navController.navigate("editor?txId=$id") },
                )
            }
            composable(
                route = ROUTE_ACCOUNT_STATISTICS,
                arguments = accountRouteArguments(),
                enterTransition = { detailEnter() },
                exitTransition = { detailExit() },
                popEnterTransition = { detailPopEnter() },
                popExitTransition = { detailPopExit() },
            ) {
                AccountStatisticsScreen(
                    onBack = { navController.popBackStack() },
                    onOpenLedger = { accountId, selection ->
                        navController.navigate(scopedAccountRoute("account/$accountId", selection))
                    },
                )
            }
            composable(
                route = ROUTE_INVESTMENT,
                enterTransition = { detailEnter() },
                exitTransition = { detailExit() },
                popEnterTransition = { detailPopEnter() },
                popExitTransition = { detailPopExit() },
            ) {
                InvestmentScreen(
                    onBack = { navController.popBackStack() },
                )
            }
            composable(QmgrjxTab.ANALYTICS.route) {
                AnalyticsScreen(
                    onFabVisibilityChange = { fabVisible = it },
                )
            }
            composable(QmgrjxTab.SETTINGS.route) {
                SettingsScreen(
                    onOpenAutomation = { row ->
                        // `entry=`: the user pressed the row that names this job, so the screen must
                        // not open with three other jobs on top of it.
                        navController.navigate("automation?tab=${row.section.ordinal}&entry=${row.name}")
                    },
                    onOpenSubPage = { page -> navController.navigate("settings_sub/${page.name}") },
                )
            }
            composable(
                route = ROUTE_SETTINGS_SUB,
                arguments = listOf(navArgument("page") { type = NavType.StringType }),
                enterTransition = { detailEnter() },
                exitTransition = { detailExit() },
                popEnterTransition = { detailPopEnter() },
                popExitTransition = { detailPopExit() },
            ) { entry ->
                val raw = entry.arguments?.getString("page").orEmpty()
                val page = runCatching { SettingsSubPage.valueOf(raw) }.getOrDefault(SettingsSubPage.LEDGERS)
                SettingsSubPageScreen(
                    page = page,
                    onBack = { navController.popBackStack() },
                )
            }
            composable(
                route = ROUTE_AUTOMATION,
                arguments = listOf(
                    navArgument("tab") {
                        type = NavType.IntType
                        defaultValue = 0
                    },
                    navArgument("entry") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                ),
                enterTransition = { detailEnter() },
                exitTransition = { detailExit() },
                popEnterTransition = { detailPopEnter() },
                popExitTransition = { detailPopExit() },
            ) { entry ->
                val tab = entry.arguments?.getInt("tab") ?: 0
                /*
                 * An entry name means the settings list sent us, so the user asked for one job by
                 * name. Anything else (the launcher shortcut, the capture notification, a route
                 * written before this existed) means the automation area as a whole.
                 */
                val row = entry.arguments?.getString("entry").orEmpty()
                val fromSettings = AutomationEntry.entries.firstOrNull { it.name == row }
                AutomationScreen(
                    landing = fromSettings
                        ?.let { AutomationLanding.FromSettings(it) }
                        ?: AutomationLanding.Sections,
                    onBack = { navController.popBackStack() },
                )
            }
            composable(
                route = ROUTE_EDITOR,
                arguments = listOf(
                    navArgument("txId") {
                        type = NavType.LongType
                        defaultValue = -1L
                    },
                    navArgument("accountId") {
                        type = NavType.LongType
                        defaultValue = 0L
                    },
                ),
                // The editor rises from the bottom: it is a modal task over the list, not a
                // page further into it, and it is dismissed rather than popped.
                enterTransition = {
                    slideInHorizontally(animationSpec = tween(TRANSITION_MS)) { full -> full / 8 } +
                        fadeIn(tween(TRANSITION_MS))
                },
                exitTransition = { fadeOut(tween(TRANSITION_MS / 2)) },
                popEnterTransition = { fadeIn(tween(TRANSITION_MS)) },
                popExitTransition = {
                    slideOutHorizontally(animationSpec = tween(TRANSITION_MS)) { full -> full / 8 } +
                        fadeOut(tween(TRANSITION_MS))
                },
            ) { entry ->
                val rawId = entry.arguments?.getLong("txId") ?: -1L
                val initialAccountId = entry.arguments?.getLong("accountId") ?: 0L
                TransactionEditorScreen(
                    transactionId = rawId.takeIf { it > 0L },
                    onDismiss = { navController.popBackStack() },
                    initialAccountId = initialAccountId.takeIf { it > 0L },
                )
            }
        }
    }
}

/**
 * Switch to a top-level tab without stacking tabs on top of each other, and without
 * restoring a stale detail page when the user taps the tab they are already on: tapping
 * the current tab should return to that tab's root, which is what a person expects.
 */
private fun NavHostController.switchTab(tab: QmgrjxTab) {
    navigate(tab.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
