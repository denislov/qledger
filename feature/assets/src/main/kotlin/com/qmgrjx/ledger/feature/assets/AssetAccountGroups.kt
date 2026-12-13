package com.qmgrjx.ledger.feature.assets

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.ui.components.NeuCard
import com.qmgrjx.ledger.core.ui.theme.LocalFinanceColors

internal fun LazyListScope.assetAccountGroups(
    state: AssetsUiState,
    collapsedGroups: MutableMap<String, Boolean>,
    onOpenAccount: (Long) -> Unit,
    onMore: (Account) -> Unit,
) {
    // 4. Collapsible account group cards
    orderedAssetGroups(state.overview.groupedAccounts).forEach { (groupTitle, accounts) ->
        item(key = "group_$groupTitle") {
            val financeColors = LocalFinanceColors.current
            val isCollapsed = collapsedGroups[groupTitle] == true
            val counted = accounts.filter { state.countsTowardNetWorth(it) }
            val excludedCount = accounts.size - counted.size
            val groupSum = counted.fold(Money.ZERO) { acc, item -> acc + state.convertToBase(item) }

            NeuCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 16.dp,
            ) {
                Column(modifier = Modifier.padding(vertical = 6.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { collapsedGroups[groupTitle] = !isCollapsed }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            // The count rides in the title of a collapsed group, the way the
                            // reference app does it, and is dropped once the rows are visible —
                            // the reader can count them, and the header stays one line.
                            Text(
                                text = if (isCollapsed) "$groupTitle（${accounts.size}）" else groupTitle,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            // "计入净资产" is the default and says nothing, so the line only
                            // appears when some account here is actually left out of the total.
                            if (excludedCount > 0) {
                                Text(
                                    text = "其中 $excludedCount 个不计入净资产",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.outline,
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (counted.isEmpty()) {
                                Text(
                                    text = "不计入净资产",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.outline,
                                )
                            } else {
                                Text(
                                    text = groupSum.format(state.overview.baseCurrency, showSymbol = false, hideAmount = state.hideAmounts),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (groupSum.isNegative) financeColors.expense else financeColors.income,
                                )
                            }
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                // "›" when closed and "⌄" when open, as the reference app
                                // draws them: the pair reads as "there is more this way".
                                imageVector = if (isCollapsed) {
                                    Icons.AutoMirrored.Rounded.KeyboardArrowRight
                                } else {
                                    Icons.Rounded.ExpandMore
                                },
                                contentDescription = if (isCollapsed) "展开" else "收起",
                                tint = MaterialTheme.colorScheme.outline,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    if (!isCollapsed) {
                        if (accounts.isEmpty()) {
                            Text(
                                text = "这一类还没有账户",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.outline,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            )
                        }
                        // No rule between rows: the reference app separates them with
                        // whitespace alone, and the row already carries an icon and a
                        // right-aligned amount to anchor the eye.
                        accounts.forEach { acc ->
                            AccountRowCompact(
                                account = acc,
                                baseCurrency = state.overview.baseCurrency,
                                convertedBalance = state.convertToBase(acc),
                                creditBill = state.creditCardBills[acc.id],
                                sharedCredit = state.sharedCredit[acc.id],
                                hideAmounts = state.hideAmounts,
                                countsTowardNetWorth = state.countsTowardNetWorth(acc),
                                onClick = { onOpenAccount(acc.id) },
                                onMore = { onMore(acc) },
                            )
                        }
                    }
                }
            }
        }
    }
}

internal fun orderedAssetGroups(
    groups: Map<String, List<Account>>,
): List<Pair<String, List<Account>>> = groups.entries
    .sortedBy { (_, accounts) -> if (accounts.any { it.type.isLiability }) 0 else 1 }
    .map { it.key to it.value }
