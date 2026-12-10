package com.qmgrjx.ledger.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.qmgrjx.ledger.core.ui.theme.LocalNeuPalette
import kotlin.math.abs

/**
 * The four top-level destinations.
 */
enum class QLedgerTab(
    val route: String,
    val label: String,
    val icon: ImageVector,
) {
    LEDGER("ledger", "账单", Icons.AutoMirrored.Rounded.ReceiptLong),
    ASSETS("assets", "资产", Icons.Rounded.AccountBalanceWallet),
    ANALYTICS("analytics", "统计", Icons.Rounded.PieChart),
    SETTINGS("settings", "我的", Icons.Rounded.Person),
}

/**
 * Standard 4-tab Material 3 NavigationBar with an OLED-safe 1dp hairline divider.
 *
 * The primary 「记一笔」 action lives in the scaffold's floating action button instead of a
 * fifth docked bar slot, keeping the chrome native Material 3 while scroll-aware hiding and
 * list bottom clearance prevent the FAB from covering data rows.
 */
@Composable
fun QLedgerBottomBar(
    selectedTab: QLedgerTab,
    onSelectTab: (QLedgerTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val neu = LocalNeuPalette.current
    Column(modifier = modifier.fillMaxWidth()) {
        // Subtle Soft-UI hairline bevel along the top edge (clean on Light, Dark, and OLED).
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(if (neu.isDark) neu.bevelTopLeft else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        )
        NavigationBar(
            containerColor = neu.cardSurface,
            tonalElevation = 0.dp,
        ) {
            QLedgerTab.entries.forEach { tab ->
                val selected = tab == selectedTab
                NavigationBarItem(
                    selected = selected,
                    onClick = { onSelectTab(tab) },
                    icon = {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.label,
                        )
                    },
                    label = {
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                )
            }
        }
    }
}

/**
 * Hides the shell's FAB while scrolling down through a list and restores it when scrolling back
 * up or resting at the top, preventing the FAB from obscuring rows the user is actively reading.
 */
@Composable
fun SyncFabVisibilityWithList(
    listState: LazyListState,
    onVisibilityChange: (Boolean) -> Unit,
) {
    val latestCallback by rememberUpdatedState(onVisibilityChange)
    LaunchedEffect(listState) {
        var prevIndex = listState.firstVisibleItemIndex
        var prevOffset = listState.firstVisibleItemScrollOffset
        var lastVisible = true
        latestCallback(true)
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .collect { (index, offset) ->
                val nextVisible = when {
                    index == 0 && offset < 24 -> true
                    index != prevIndex -> index < prevIndex
                    abs(offset - prevOffset) < 8 -> lastVisible
                    else -> offset < prevOffset
                }
                prevIndex = index
                prevOffset = offset
                if (nextVisible != lastVisible) {
                    lastVisible = nextVisible
                    latestCallback(nextVisible)
                }
            }
    }
}
