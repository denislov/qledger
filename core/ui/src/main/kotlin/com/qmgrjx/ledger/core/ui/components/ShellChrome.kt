package com.qmgrjx.ledger.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * The four top-level destinations.
 *
 * 明细 is called 账单 here on purpose: it is the word the rest of the app already uses for
 * a record (累计 N 条账单, 账单导入, 四项账单周期), so the tab now matches the vocabulary the
 * user meets on the 我的 screen instead of introducing a fifth synonym.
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

/** Height of the bar's own content, excluding the system navigation inset. */
val QLedgerBottomBarHeight = 64.dp

/**
 * The app's single bottom bar.
 *
 * The middle slot is a raised 「记一笔」 button rather than a floating action button.
 * A floating button has to hover over content to stay reachable, and at font scale 1.3 it
 * covered the 招行信用卡 row on 资产 — a button must never sit on top of data the user is
 * reading. Docked in the bar it cannot overlap anything, and because it is part of the
 * shell it is now present on all four tabs rather than only on 资产.
 */
@Composable
fun QLedgerBottomBar(
    selectedTab: QLedgerTab,
    onSelectTab: (QLedgerTab) -> Unit,
    onAddRecord: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 0.dp,
    ) {
        Column {
            // A hairline rather than a shadow: shadows smear into a grey band on the OLED
            // palette, where the surface is pure black.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .heightIn(min = QLedgerBottomBarHeight)
                    .selectableGroup()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Two read tabs, the record action, two more read tabs: the action sits in
                // the middle of the thumb's sweep and splits reading from reviewing.
                BottomBarTab(QLedgerTab.LEDGER, selectedTab, onSelectTab, Modifier.weight(1f))
                BottomBarTab(QLedgerTab.ASSETS, selectedTab, onSelectTab, Modifier.weight(1f))
                AddRecordSlot(onAddRecord, Modifier.weight(1.1f))
                BottomBarTab(QLedgerTab.ANALYTICS, selectedTab, onSelectTab, Modifier.weight(1f))
                BottomBarTab(QLedgerTab.SETTINGS, selectedTab, onSelectTab, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun BottomBarTab(
    tab: QLedgerTab,
    selectedTab: QLedgerTab,
    onSelectTab: (QLedgerTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val selected = tab == selectedTab
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Column(
        modifier = modifier
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(14.dp))
            .selectable(
                selected = selected,
                role = Role.Tab,
                onClick = { onSelectTab(tab) },
            )
            .semantics { contentDescription = if (selected) "${tab.label}，当前页面" else tab.label }
            .padding(vertical = 3.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        // Every slot gives its icon the same 38dp of height, including the raised 记一笔
        // button. The selection pill is smaller than that button but centred on the same
        // axis, so the five labels all start on one line instead of the action label
        // dropping 3dp below the other four.
        Box(
            modifier = Modifier
                .height(38.dp)
                .width(46.dp),
            contentAlignment = Alignment.Center,
        ) {
            // The pill behind the icon is the unmistakable "you are here" marker. Colour alone
            // is easy to miss at a glance and unreadable for a colour-blind user, and the icon
            // tint on its own was too subtle a difference between selected and not.
            Box(
                modifier = Modifier
                    .height(27.dp)
                    .width(46.dp)
                    .clip(RoundedCornerShape(percent = 50))
                    .background(
                        if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = tab.icon,
                    contentDescription = null,
                    tint = if (selected) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        contentColor
                    },
                    modifier = Modifier.size(21.dp),
                )
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = tab.label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = contentColor,
            // Two short labels per slot must survive font scale 1.3 on a five-slot bar.
            // Allowing two lines and letting the slot grow beats clipping or ellipsising
            // the tab the user is standing on.
            maxLines = 2,
            textAlign = TextAlign.Center,
            overflow = TextOverflow.Visible,
        )
    }
}

@Composable
private fun AddRecordSlot(onAddRecord: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(14.dp))
            .selectable(
                selected = false,
                role = Role.Button,
                onClick = onAddRecord,
            )
            .semantics { contentDescription = "记一笔，新增一条账目" }
            .padding(vertical = 3.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = "记一笔",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            textAlign = TextAlign.Center,
        )
    }
}
