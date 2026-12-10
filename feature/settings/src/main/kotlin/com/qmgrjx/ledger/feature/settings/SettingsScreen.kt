package com.qmgrjx.ledger.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.qmgrjx.ledger.core.model.AutomationEntry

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
 * Kept deliberately quiet: a row is an icon, the name of the thing, and at most one word of state
 * ("未开启", "v1.0.3"). No row explains itself here — the page it opens does that. Shortcut tiles
 * carry a name only.
 */
@Composable
fun SettingsScreen(
    onOpenAutomation: (AutomationEntry) -> Unit = {},
    onOpenSubPage: (SettingsSubPage) -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showAboutDialog by remember { mutableStateOf(false) }

    // The version shown must be the one actually installed, not a constant somebody forgot to
    // bump. Read it from the package manager so it can never lie.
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

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 48.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // 1. 记账天数 — two lines, nothing else.
        item(key = "profile_banner") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                            ),
                        ),
                    )
                    .padding(horizontal = 20.dp, vertical = 22.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "清",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Spacer(Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (state.totalTransactionCount > 0) {
                                "已记账 ${state.bookkeepingDays} 天"
                            } else {
                                "开始记第一笔账"
                            },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (state.totalTransactionCount > 0) {
                                "已记录 ${state.totalTransactionCount} 笔账单"
                            } else {
                                "还没有账目"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // 2. 4x2 shortcut grid (equal width tiles, no horizontal scrolling anywhere)
        item(key = "quick_grid") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 14.dp, horizontal = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        GridShortcutItem(
                            icon = Icons.Rounded.AutoMode,
                            label = "自动记账",
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenAutomation(AutomationEntry.RULES) },
                        )
                        GridShortcutItem(
                            icon = Icons.Rounded.EventRepeat,
                            label = "周期记账",
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenSubPage(SettingsSubPage.RECURRING) },
                        )
                        GridShortcutItem(
                            icon = Icons.Rounded.AutoAwesome,
                            label = "AI 记账",
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenAutomation(AutomationEntry.AI) },
                        )
                        GridShortcutItem(
                            icon = Icons.AutoMirrored.Rounded.Rule,
                            label = "自动分类",
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenAutomation(AutomationEntry.CATEGORY) },
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth()) {
                        GridShortcutItem(
                            icon = Icons.AutoMirrored.Rounded.MenuBook,
                            label = "账本管理",
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenSubPage(SettingsSubPage.LEDGERS) },
                        )
                        GridShortcutItem(
                            icon = Icons.Rounded.CurrencyExchange,
                            label = "币种汇率",
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenSubPage(SettingsSubPage.CURRENCY_FX) },
                        )
                        GridShortcutItem(
                            icon = Icons.Rounded.Palette,
                            label = "主题外观",
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenSubPage(SettingsSubPage.APPEARANCE) },
                        )
                        GridShortcutItem(
                            icon = Icons.Rounded.Lock,
                            label = "安全隐私",
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenSubPage(SettingsSubPage.SECURITY) },
                        )
                    }
                }
            }
        }

        // 3. 数据管理
        item(key = "group_data") {
            MenuGroup(title = "数据管理") {
                MenuRowItem(
                    icon = Icons.Rounded.CloudSync,
                    title = "云端备份",
                    trailingText = if (backupConfigured) "已开启" else "未开启",
                    onClick = { onOpenAutomation(AutomationEntry.CLOUD) },
                )
                MenuDivider()
                MenuRowItem(
                    icon = Icons.Rounded.Backup,
                    title = "换机备份",
                    onClick = { onOpenAutomation(AutomationEntry.MIGRATE) },
                )
                MenuDivider()
                MenuRowItem(
                    icon = Icons.Rounded.SwapVert,
                    title = "导入账单",
                    onClick = { onOpenAutomation(AutomationEntry.IMPORT) },
                )
            }
        }

        // 4. 更多
        item(key = "group_preferences") {
            MenuGroup(title = "更多") {
                MenuRowItem(
                    icon = Icons.AutoMirrored.Rounded.MenuBook,
                    title = "账本",
                    trailingText = activeLedgerName,
                    onClick = { onOpenSubPage(SettingsSubPage.LEDGERS) },
                )
                MenuDivider()
                MenuRowItem(
                    icon = Icons.Rounded.CurrencyExchange,
                    title = "币种与汇率",
                    trailingText = state.preferences.baseCurrency,
                    onClick = { onOpenSubPage(SettingsSubPage.CURRENCY_FX) },
                )
                MenuDivider()
                MenuRowItem(
                    icon = Icons.Rounded.Palette,
                    title = "主题与外观",
                    trailingText = state.preferences.themeMode.displayNameZh,
                    onClick = { onOpenSubPage(SettingsSubPage.APPEARANCE) },
                )
                MenuDivider()
                MenuRowItem(
                    icon = Icons.Rounded.Lock,
                    title = "安全与隐私",
                    trailingText = if (security.appLockEnabled) "已上锁" else "未上锁",
                    onClick = { onOpenSubPage(SettingsSubPage.SECURITY) },
                )
                MenuDivider()
                MenuRowItem(
                    icon = Icons.Rounded.Info,
                    title = "关于清账",
                    trailingText = if (appVersion.isNotBlank()) "v$appVersion" else null,
                    onClick = { showAboutDialog = true },
                )
            }
        }
    }

    if (showAboutDialog) {
        AlertDialog(
            onDismissRequest = { showAboutDialog = false },
            title = { Text("关于清账") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (appVersion.isNotBlank()) "版本 v$appVersion" else "清账 QLedger",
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
private fun GridShortcutItem(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.11f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 2,
            softWrap = true,
        )
    }
}

/**
 * Grey group name above a card of rows — the name lives outside the card, so the card itself
 * holds nothing but rows.
 */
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
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        ) {
            Column(modifier = Modifier.padding(vertical = 4.dp)) { content() }
        }
    }
}

/** One navigable row: icon, name, optional state, chevron. */
@Composable
private fun MenuRowItem(
    icon: ImageVector,
    title: String,
    trailingText: String? = null,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 18.dp, end = 12.dp, top = 15.dp, bottom = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(14.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f),
        )
        if (trailingText != null) {
            Spacer(Modifier.width(8.dp))
            // Bounded so a long ledger name can wrap instead of squeezing the label or
            // pushing the chevron off the right edge at large font scales.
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
        modifier = Modifier.padding(start = 54.dp, end = 18.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
    )
}
