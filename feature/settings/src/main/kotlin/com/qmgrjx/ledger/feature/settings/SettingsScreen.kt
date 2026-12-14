package com.qmgrjx.ledger.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.Rule
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoMode
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.CurrencyExchange
import androidx.compose.material.icons.rounded.EventRepeat
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.qmgrjx.ledger.core.model.AutomationEntry
import com.qmgrjx.ledger.core.ui.components.NeuCard
import com.qmgrjx.ledger.core.ui.components.NeuIconBadge
import com.qmgrjx.ledger.core.ui.theme.LocalFinanceColors
import com.qmgrjx.ledger.core.ui.theme.QmgrjxTokens

enum class SettingsSubPage {
    LEDGERS,
    RECURRING,
    CURRENCY_FX,
    APPEARANCE,
    SECURITY,
}

/**
 * Level-1 "我的" screen.
 *
 * Vibrant Soft-UI grouped settings list: standard TopAppBar, a clean ledger summary strip,
 * and four tactile raised groups with colorful soft-3D icon cushions and zero duplicate entries.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onOpenAutomation: (AutomationEntry) -> Unit = {},
    onOpenSubPage: (SettingsSubPage) -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
    dockPadding: Dp = 0.dp,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val financeColors = LocalFinanceColors.current
    var showAboutDialog by remember { mutableStateOf(false) }

    // Read the installed version from PackageManager so it stays accurate across releases.
    val context = LocalContext.current
    val appVersion = remember(context) {
        @Suppress("DEPRECATION")
        val info = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0)
        }.getOrNull()
        info?.versionName.orEmpty()
    }

    val activeLedgerName = state.ledgers.firstOrNull { it.id == state.preferences.activeLedgerId }?.name ?: "日常账本"
    val security = state.securitySettings
    val backupConfigured = state.webDavConfig.isConfigured

    val primaryAccent = MaterialTheme.colorScheme.primary
    val secondaryAccent = MaterialTheme.colorScheme.tertiary
    val amberAccent = Color(0xFFD97706)
    val violetAccent = Color(0xFF7C3AED)

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text(
                    text = "我的",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                )
            },
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = QmgrjxTokens.PageHorizontalPadding,
                end = QmgrjxTokens.PageHorizontalPadding,
                top = 4.dp,
                bottom = QmgrjxTokens.PlainListBottomPadding + dockPadding,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "ledger_summary_strip") {
                NeuCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 16.dp,
                    elevation = 3.dp,
                ) {
                    Text(
                        text = if (state.totalTransactionCount > 0) {
                            "已记账 ${state.bookkeepingDays} 天 · 累计 ${state.totalTransactionCount} 笔账单"
                        } else {
                            "本地离线记账 · 数据仅存于本机"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    )
                }
            }

            item(key = "group_automation") {
                MenuGroup(title = "记账与自动化") {
                    MenuRowItem(
                        icon = Icons.Rounded.AutoMode,
                        iconTint = primaryAccent,
                        title = "自动记账",
                        onClick = { onOpenAutomation(AutomationEntry.RULES) },
                    )
                    MenuDivider()
                    MenuRowItem(
                        icon = Icons.Rounded.EventRepeat,
                        iconTint = financeColors.transfer,
                        title = "周期记账",
                        onClick = { onOpenSubPage(SettingsSubPage.RECURRING) },
                    )
                    MenuDivider()
                    MenuRowItem(
                        icon = Icons.Rounded.AutoAwesome,
                        iconTint = violetAccent,
                        title = "AI 记账",
                        onClick = { onOpenAutomation(AutomationEntry.AI) },
                    )
                    MenuDivider()
                    MenuRowItem(
                        icon = Icons.AutoMirrored.Rounded.Rule,
                        iconTint = amberAccent,
                        title = "自动分类",
                        onClick = { onOpenAutomation(AutomationEntry.CATEGORY) },
                    )
                }
            }

            item(key = "group_finance") {
                MenuGroup(title = "账本与财务") {
                    MenuRowItem(
                        icon = Icons.AutoMirrored.Rounded.MenuBook,
                        iconTint = financeColors.income,
                        title = "账本管理",
                        trailingText = activeLedgerName,
                        onClick = { onOpenSubPage(SettingsSubPage.LEDGERS) },
                    )
                    MenuDivider()
                    MenuRowItem(
                        icon = Icons.Rounded.CurrencyExchange,
                        iconTint = amberAccent,
                        title = "币种与汇率",
                        trailingText = state.preferences.baseCurrency,
                        onClick = { onOpenSubPage(SettingsSubPage.CURRENCY_FX) },
                    )
                }
            }

            item(key = "group_data") {
                MenuGroup(title = "数据与备份") {
                    MenuRowItem(
                        icon = Icons.Rounded.CloudSync,
                        iconTint = financeColors.transfer,
                        title = "云端备份",
                        trailingText = if (backupConfigured) "已开启" else "未开启",
                        onClick = { onOpenAutomation(AutomationEntry.CLOUD) },
                    )
                    MenuDivider()
                    MenuRowItem(
                        icon = Icons.Rounded.Backup,
                        iconTint = secondaryAccent,
                        title = "换机备份",
                        onClick = { onOpenAutomation(AutomationEntry.MIGRATE) },
                    )
                    MenuDivider()
                    MenuRowItem(
                        icon = Icons.Rounded.SwapVert,
                        iconTint = primaryAccent,
                        title = "导入账单",
                        onClick = { onOpenAutomation(AutomationEntry.IMPORT) },
                    )
                }
            }

            item(key = "group_preferences") {
                MenuGroup(title = "偏好与安全") {
                    MenuRowItem(
                        icon = Icons.Rounded.Palette,
                        iconTint = violetAccent,
                        title = "主题与外观",
                        trailingText = state.preferences.themeMode.displayNameZh,
                        onClick = { onOpenSubPage(SettingsSubPage.APPEARANCE) },
                    )
                    MenuDivider()
                    MenuRowItem(
                        icon = Icons.Rounded.Lock,
                        iconTint = financeColors.expense,
                        title = "安全与隐私",
                        trailingText = if (security.appLockEnabled) "已上锁" else "未上锁",
                        onClick = { onOpenSubPage(SettingsSubPage.SECURITY) },
                    )
                    MenuDivider()
                    MenuRowItem(
                        icon = Icons.Rounded.Info,
                        iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                        title = "关于钱管家",
                        trailingText = if (appVersion.isNotBlank()) "v$appVersion" else null,
                        onClick = { showAboutDialog = true },
                    )
                }
            }
        }
    }

    if (showAboutDialog) {
        AlertDialog(
            onDismissRequest = { showAboutDialog = false },
            title = { Text("关于钱管家") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (appVersion.isNotBlank()) "版本 v$appVersion" else "钱管家",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        "本地记账。数据只存在这台手机上，不注册也能用。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showAboutDialog = false }) { Text("知道了") }
            },
        )
    }
}

@Composable
private fun MenuGroup(
    title: String,
    content: @Composable () -> Unit,
) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp, bottom = 6.dp),
        )
        NeuCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 16.dp,
        ) {
            Column(modifier = Modifier.padding(vertical = 4.dp)) { content() }
        }
    }
}

@Composable
private fun MenuRowItem(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    trailingText: String? = null,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 14.dp, end = 12.dp, top = 11.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NeuIconBadge(
            icon = icon,
            tint = iconTint,
            size = 36.dp,
            cornerRadius = 11.dp,
            iconSize = 18.dp,
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f),
        )
        if (trailingText != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = trailingText,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                textAlign = TextAlign.End,
                modifier = Modifier.widthIn(max = 120.dp),
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun MenuDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 62.dp, end = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
    )
}
