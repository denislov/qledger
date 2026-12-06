package com.qmgrjx.ledger

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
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
import com.qmgrjx.ledger.core.ui.theme.QLedgerTheme
import com.qmgrjx.ledger.feature.analytics.AnalyticsScreen
import com.qmgrjx.ledger.feature.assets.AccountDetailScreen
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

private enum class TopDestination(
    val route: String,
    val label: String,
    val icon: ImageVector,
) {
    LEDGER("ledger", "明细", Icons.AutoMirrored.Rounded.ReceiptLong),
    ASSETS("assets", "资产", Icons.Rounded.AccountBalanceWallet),
    ANALYTICS("analytics", "统计", Icons.Rounded.PieChart),
    SETTINGS("settings", "我的", Icons.Rounded.Settings),
}

private const val ROUTE_EDITOR = "editor?txId={txId}"
private const val ROUTE_INVESTMENT = "investment"
private const val ROUTE_AUTOMATION = "automation?tab={tab}"
private const val ROUTE_SETTINGS_SUB = "settings_sub/{page}"
private const val ROUTE_ACCOUNT_DETAIL = "account/{accountId}"

@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject
    lateinit var prefsRepo: UserPreferencesRepository

    private val pendingOpenRoute = MutableStateFlow<String?>(null)
    private var isUnlockedState = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pendingOpenRoute.value = intent?.getStringExtra("open_route")

        setContent {
            val prefs by prefsRepo.preferences.collectAsStateWithLifecycle(initialValue = UserPreferences())
            val security by prefsRepo.securitySettings.collectAsStateWithLifecycle(initialValue = SecuritySettings())
            val openRoute by pendingOpenRoute.collectAsStateWithLifecycle()

            QLedgerTheme(
                themeMode = prefs.themeMode,
                dynamicColor = prefs.dynamicColor,
                palette = prefs.themePalette,
            ) {
                if (security.appLockEnabled && !isUnlockedState.value) {
                    AppLockGate(
                        security = security,
                        activity = this,
                        onUnlocked = { isUnlockedState.value = true },
                    )
                } else {
                    QLedgerRoot(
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

@Composable
private fun AppLockGate(
    security: SecuritySettings,
    activity: FragmentActivity,
    onUnlocked: () -> Unit,
) {
    var pinInput by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    val triggerBiometric = {
        if (BiometricAuthHelper.canUseBiometrics(activity)) {
            BiometricAuthHelper.authenticate(
                activity = activity,
                onSuccess = onUnlocked,
                onError = { err -> errorText = err },
            )
        } else {
            errorText = "设备未开启系统生物识别，请使用 PIN 码解锁"
        }
    }

    LaunchedEffect(security.biometricEnabled) {
        if (security.biometricEnabled && BiometricAuthHelper.canUseBiometrics(activity)) {
            triggerBiometric()
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(56.dp),
                )
                Text("清账已锁定", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(
                    text = "请验证身份以访问您的个人财务数据",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (security.hasPin) {
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = {
                            pinInput = it.filter(Char::isDigit).take(8)
                            errorText = null
                        },
                        label = { Text("输入 PIN 码") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        enabled = pinInput.length >= 4,
                        onClick = {
                            if (CryptoBox.verifyPin(pinInput, security.pinHash, security.pinSalt)) {
                                onUnlocked()
                            } else {
                                errorText = "PIN 码不正确"
                                pinInput = ""
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("PIN 码解锁") }
                }

                if (security.biometricEnabled) {
                    FilledTonalButton(onClick = triggerBiometric, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.Fingerprint, contentDescription = null)
                        Spacer(Modifier.size(8.dp))
                        Text("使用指纹 / 面容解锁")
                    }
                }

                errorText?.let {
                    Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun QLedgerRoot(
    pendingRoute: String?,
    onConsumedPendingRoute: () -> Unit,
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showBottomChrome = TopDestination.entries.any { it.route == currentRoute }

    LaunchedEffect(pendingRoute) {
        when (pendingRoute) {
            "editor" -> {
                navController.navigate("editor?txId=-1")
                onConsumedPendingRoute()
            }
            "automation" -> {
                navController.navigate("automation?tab=0")
                onConsumedPendingRoute()
            }
            "investment" -> {
                navController.navigate(ROUTE_INVESTMENT)
                onConsumedPendingRoute()
            }
        }
    }

    Scaffold(
        bottomBar = {
            if (showBottomChrome) {
                NavigationBar {
                    TopDestination.entries.forEach { dest ->
                        val selected = backStackEntry?.destination?.hierarchy?.any { it.route == dest.route } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(dest.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(dest.icon, contentDescription = dest.label) },
                            label = { Text(dest.label) },
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            if (showBottomChrome && currentRoute == TopDestination.ASSETS.route) {
                FloatingActionButton(
                    onClick = { navController.navigate("editor?txId=-1") },
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "记一笔")
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = TopDestination.LEDGER.route,
            modifier = if (showBottomChrome) Modifier.padding(bottom = innerPadding.calculateBottomPadding()) else Modifier,
        ) {
            composable(TopDestination.LEDGER.route) {
                LedgerScreen(
                    onEditTransaction = { txId ->
                        navController.navigate("editor?txId=$txId")
                    },
                    onAddTransaction = {
                        navController.navigate("editor?txId=-1")
                    },
                )
            }
            composable(TopDestination.ASSETS.route) {
                AssetsScreen(
                    onOpenInvestments = { navController.navigate(ROUTE_INVESTMENT) },
                    onOpenAccount = { accountId -> navController.navigate("account/$accountId") },
                )
            }
            composable(
                route = ROUTE_ACCOUNT_DETAIL,
                arguments = listOf(
                    navArgument("accountId") {
                        type = NavType.LongType
                        defaultValue = 0L
                    },
                ),
            ) {
                AccountDetailScreen(
                    onBack = { navController.popBackStack() },
                    onEditTransaction = { txId -> navController.navigate("editor?txId=$txId") },
                )
            }
            composable(ROUTE_INVESTMENT) {
                InvestmentScreen(
                    onBack = { navController.popBackStack() },
                )
            }
            composable(TopDestination.ANALYTICS.route) {
                AnalyticsScreen()
            }
            composable(TopDestination.SETTINGS.route) {
                SettingsScreen(
                    onOpenAutomation = { tab -> navController.navigate("automation?tab=$tab") },
                    onOpenSubPage = { page -> navController.navigate("settings_sub/${page.name}") },
                )
            }
            composable(
                route = ROUTE_SETTINGS_SUB,
                arguments = listOf(navArgument("page") { type = NavType.StringType }),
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
                ),
            ) { entry ->
                val tab = entry.arguments?.getInt("tab") ?: 0
                AutomationScreen(
                    initialTab = tab,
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
                ),
            ) { entry ->
                val rawId = entry.arguments?.getLong("txId") ?: -1L
                TransactionEditorScreen(
                    transactionId = rawId.takeIf { it > 0L },
                    onDismiss = { navController.popBackStack() },
                )
            }
        }
    }
}
