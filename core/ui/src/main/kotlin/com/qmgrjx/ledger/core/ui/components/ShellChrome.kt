package com.qmgrjx.ledger.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.Role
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
enum class QmgrjxTab(
    val route: String,
    val label: String,
    val icon: ImageVector,
) {
    LEDGER("ledger", "账单", Icons.AutoMirrored.Rounded.ReceiptLong),
    ASSETS("assets", "资产", Icons.Rounded.AccountBalanceWallet),
    ANALYTICS("analytics", "统计", Icons.Rounded.PieChart),
    SETTINGS("settings", "我的", Icons.Rounded.Person),
}

@Composable
fun QmgrjxBottomBar(
    selectedTab: QmgrjxTab,
    onSelectTab: (QmgrjxTab) -> Unit,
    modifier: Modifier = Modifier,
    backdrop: GraphicsLayer? = null,
) {
    val neu = LocalNeuPalette.current
    val colors = MaterialTheme.colorScheme
    val highlight = Color.White.copy(alpha = if (neu.isDark) .24f else .96f)
    val glass = Brush.verticalGradient(listOf(
        neu.cardSurface.copy(alpha = .86f),
        colors.surfaceContainer.copy(alpha = .72f),
    ))
    Box(
        modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.widthIn(max = 480.dp).fillMaxWidth()
                .shadow(10.dp, CircleShape)
                .clip(CircleShape)
                .border(1.dp, Brush.linearGradient(listOf(highlight, colors.outline.copy(alpha = .18f), highlight)), CircleShape),
        ) {
            // Blur only the pixels under the dock. Keep the icons and type sharp.
            if (backdrop != null) {
                var origin by remember { mutableStateOf(Offset.Zero) }
                Box(Modifier.matchParentSize()
                    .onGloballyPositioned { origin = it.positionInRoot() }
                    .background(colors.background)
                    .blur(18.dp)
                    .drawBehind { translate(-origin.x, -origin.y) { drawLayer(backdrop) } })
            }
            Row(Modifier.fillMaxWidth().background(glass).padding(6.dp).selectableGroup()) {
                QmgrjxTab.entries.forEach { tab ->
                    val selected = tab == selectedTab
                    val tint = if (selected) colors.primary else colors.onSurfaceVariant
                    Column(
                        Modifier.weight(1f).clip(CircleShape)
                            .background(if (selected) colors.primary.copy(alpha = .14f) else Color.Transparent)
                            .selectable(selected, role = Role.Tab, onClick = { onSelectTab(tab) })
                            .padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(tab.icon, null, Modifier.size(22.dp), tint = tint)
                        Text(
                            tab.label, color = tint, style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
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
