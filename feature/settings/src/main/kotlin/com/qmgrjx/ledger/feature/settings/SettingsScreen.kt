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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoMode
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.CurrencyExchange
import androidx.compose.material.icons.rounded.EventRepeat
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Rule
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

enum class SettingsSubPage {
    LEDGERS,
    RECURRING,
    CURRENCY_FX,
    APPEARANCE,
    SECURITY,
}

/**
 * Level-1 "我的" screen inspired by Yimu's crisp hierarchy:
 * - Compact profile & bookkeeping stats header banner
 * - 4x2 icon grid for high-frequency modules (zero horizontal scroll)
 * - Clean grouped L1 menu rows navigating into dedicated L2 detail pages
 */
@Composable
fun SettingsScreen(
    onOpenAutomation: (Int) -> Unit = {},
    onOpenSubPage: (SettingsSubPage) -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showAboutDialog by remember { mutableStateOf(false) }

    val activeLedgerName = state.ledgers.firstOrNull { it.id == state.preferences.activeLedgerId }?.name ?: "日常账本"

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 48.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // 1. Profile & Bookkeeping Stats Banner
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
                            text = "清账 QLedger",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "已记录 ${state.bookkeepingDays} 天 · 累计 ${state.totalTransactionCount} 条账单 · ${state.accounts.size} 个账户",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // 2. 4x2 Function Grid (Zero horizontal scroll, crisp equal-width tiles)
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
                            onClick = { onOpenAutomation(2) },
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
                            onClick = { onOpenAutomation(0) },
                        )
                        GridShortcutItem(
                            icon = Icons.Rounded.Rule,
                            label = "规则匹配",
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenAutomation(2) },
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
                            label = "汇率币种",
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
                            label = "隐私锁屏",
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenSubPage(SettingsSubPage.SECURITY) },
                        )
                    }
                }
            }
        }

        // 3. Group 1: 数据管理
        item(key = "group_data") {
            MenuGroupCard(title = "数据管理") {
                MenuRowItem(
                    icon = Icons.Rounded.CloudSync,
                    title = "WebDAV 加密同步",
                    subtitle = if (state.webDavConfig.isConfigured) "AES-256 端到端加密已配置" else "支持坚果云 / Nextcloud / NAS",
                    trailingText = if (state.webDavConfig.isConfigured) "已配置" else "未开启",
                    onClick = { onOpenAutomation(3) },
                )
                MenuDivider()
                MenuRowItem(
                    icon = Icons.Rounded.Backup,
                    title = "本地加密备份",
                    subtitle = "导出或恢复 .enc 加密换机文件",
                    onClick = { onOpenAutomation(3) },
                )
                MenuDivider()
                MenuRowItem(
                    icon = Icons.Rounded.SwapVert,
                    title = "账单导入导出",
                    subtitle = "微信 / 支付宝 CSV & XLSX 智能去重",
                    onClick = { onOpenAutomation(1) },
                )
            }
        }

        // 4. Group 2: 偏好与系统
        item(key = "group_preferences") {
            MenuGroupCard(title = "偏好与系统") {
                MenuRowItem(
                    icon = Icons.AutoMirrored.Rounded.MenuBook,
                    title = "当前账本",
                    trailingText = activeLedgerName,
                    onClick = { onOpenSubPage(SettingsSubPage.LEDGERS) },
                )
                MenuDivider()
                MenuRowItem(
                    icon = Icons.Rounded.CurrencyExchange,
                    title = "主币种与汇率表",
                    trailingText = state.preferences.baseCurrency,
                    onClick = { onOpenSubPage(SettingsSubPage.CURRENCY_FX) },
                )
                MenuDivider()
                MenuRowItem(
                    icon = Icons.Rounded.Palette,
                    title = "主题外观",
                    trailingText = state.preferences.themeMode.displayNameZh,
                    onClick = { onOpenSubPage(SettingsSubPage.APPEARANCE) },
                )
                MenuDivider()
                MenuRowItem(
                    icon = Icons.Rounded.Lock,
                    title = "隐私与应用锁",
                    trailingText = if (state.securitySettings.appLockEnabled) "已开启" else "未开启",
                    onClick = { onOpenSubPage(SettingsSubPage.SECURITY) },
                )
                MenuDivider()
                MenuRowItem(
                    icon = Icons.Rounded.Info,
                    title = "关于清账",
                    trailingText = "v1.0.0",
                    onClick = { showAboutDialog = true },
                )
            }
        }
    }

    if (showAboutDialog) {
        AlertDialog(
            onDismissRequest = { showAboutDialog = false },
            title = { Text("关于清账 QLedger") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("版本：v1.0.0（开源本地离线优先个人财务管理）", style = MaterialTheme.typography.bodyMedium)
                    Text("核心特性：定点数准复式账务、独立核算多账本、信用卡账单周期、报销/退款/借贷/分期、A 股/基金/ETF/加密货币行情、无障碍与 Shizuku/Root 高权限采集、AI BYOK 与 WebDAV AES-256 加密同步。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
            .padding(vertical = 8.dp, horizontal = 4.dp),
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
            maxLines = 1,
        )
    }
}

@Composable
private fun MenuGroupCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(modifier = Modifier.padding(vertical = 6.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 18.dp, top = 8.dp, bottom = 4.dp),
            )
            content()
        }
    }
}

@Composable
private fun MenuRowItem(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    trailingText: String? = null,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (trailingText != null) {
            Text(
                text = trailingText,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(4.dp))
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
