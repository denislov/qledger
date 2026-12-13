package com.qmgrjx.ledger.feature.assets

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.CreditCardBillSummary
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.SharedCredit
import com.qmgrjx.ledger.core.model.hasStatementCycle
import com.qmgrjx.ledger.core.model.limitUsage
import com.qmgrjx.ledger.core.ui.components.IconRegistry
import com.qmgrjx.ledger.core.ui.components.NeuIconBadge
import com.qmgrjx.ledger.core.ui.theme.LocalFinanceColors

/**
 * One account. Two separate targets on purpose:
 * the row on the left opens the account's records, the ⋮ on the right opens account actions,
 * and the chevron sits with the balance so nobody has to guess.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AccountRowCompact(
    account: Account,
    baseCurrency: String,
    convertedBalance: Money,
    creditBill: CreditCardBillSummary?,
    sharedCredit: SharedCredit?,
    hideAmounts: Boolean,
    countsTowardNetWorth: Boolean,
    onClick: () -> Unit,
    onMore: () -> Unit,
) {
    val accent = Color(account.colorArgb)
    val financeColors = LocalFinanceColors.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            NeuIconBadge(
                icon = IconRegistry.resolve(account.icon),
                tint = accent,
                size = 38.dp,
                cornerRadius = 12.dp,
                iconSize = 19.dp,
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = account.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val detailParts = buildList {
                    if (!countsTowardNetWorth) add("不计入净资产")
                    val hasStatement = account.type.hasStatementCycle &&
                        account.billingDay != null && account.repaymentDay != null
                    if (hasStatement) {
                        add("账单${account.billingDay}日 · 还款${account.repaymentDay}日")
                        // Only when something is actually owed. A countdown on a card with
                        // nothing due reads as "overdue", and a negative day count printed raw
                        // ("距还款-17天") means nothing to anyone.
                        creditBill?.let { bill ->
                            if (bill.billedDueAmount.isPositive) {
                                val days = bill.daysUntilDue
                                add(
                                    when {
                                        days < 0 -> "已逾期 ${-days} 天"
                                        days == 0L -> "今天到期"
                                        else -> "$days 天后还款"
                                    },
                                )
                            }
                        }
                    } else if (!account.currencyCode.equals(baseCurrency, ignoreCase = true)) {
                        add("${account.currencyCode} · 折合 ${convertedBalance.format(baseCurrency, hideAmount = hideAmounts)}")
                    }
                }
                if (detailParts.isNotEmpty()) {
                    Text(
                        text = detailParts.joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                // No chevron: the whole row opens the account, and an arrow next to a number
                // that is itself the widest thing on the row only narrows the name.
                Text(
                    text = account.balance.format(account.currencyCode, showSymbol = false, hideAmount = hideAmounts),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (account.balance.isNegative) financeColors.expense else financeColors.income,
                )
            }
            IconButton(
                onClick = onMore,
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "账户操作",
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        // A card has to answer two questions at a glance: how much is left to spend, and how
        // much is due next. Both are derived from the balance and the limit that are already
        // stored; nothing here re-derives the statement.
        //
        // A loan has the same two stored numbers but they mean something else: there is no limit
        // left to spend, only 借了多少 and 还了多少. Drawing 可用 ¥50,000 for a 网贷 that owes
        // nothing states money that does not exist, so the two cases are built apart.
        val usage = sharedCredit?.usage ?: account.type.limitUsage(account.balance, account.principalOrLimit)
        if (usage != null) {
            Spacer(Modifier.height(8.dp))
            if (!hideAmounts) LinearProgressIndicator(
                progress = { usage.ratio },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(4.dp)),
                // Opposite directions on purpose: a card's bar filling up is bad news, a loan's
                // filling up means it is nearly repaid.
                color = when {
                    usage.isRevolving && usage.ratio > 0.8f -> financeColors.expense
                    !usage.isRevolving && usage.ratio >= 0.999f -> financeColors.income
                    else -> MaterialTheme.colorScheme.primary
                },
            )
            Spacer(Modifier.height(4.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                usage.leftToSpend?.let { left ->
                    Text(
                        text = (if (sharedCredit == null) "可用 " else "共享可用 ") + left.format(account.currencyCode, hideAmount = hideAmounts),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = if (usage.isRevolving) {
                        (if (sharedCredit == null) "已用 " else "组内已用 ") +
                            usage.spent.format(account.currencyCode, hideAmount = hideAmounts) +
                            " / ${usage.total.format(account.currencyCode, hideAmount = hideAmounts)}"
                    } else {
                        "已还 ${usage.spent.format(account.currencyCode, hideAmount = hideAmounts)}"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!usage.isRevolving) {
                    Text(
                        text = "${limitLabelShortFor(account.type)} " +
                            usage.total.format(account.currencyCode, hideAmount = hideAmounts),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (creditBill != null) {
                    val phase = phaseOf(creditBill)
                    Text(
                        text = billStatusText(creditBill, account.currencyCode, hideAmounts, withAmount = true),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (phase == BillPhase.Due) FontWeight.Medium else FontWeight.Normal,
                        color = when (phase) {
                            BillPhase.Due ->
                                if (creditBill.daysUntilDue <= 3) financeColors.expense else MaterialTheme.colorScheme.primary
                            BillPhase.Settled -> financeColors.income
                            BillPhase.NotYetBilled, BillPhase.NoBill -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                } else if (account.billingDay != null) {
                    Text(
                        text = if (account.repaymentDay != null) {
                            "${account.repaymentDay} 号还款"
                        } else {
                            "${account.billingDay} 号出账"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

internal enum class BillPhase { Due, NotYetBilled, NoBill, Settled }

internal fun phaseOf(bill: CreditCardBillSummary): BillPhase = when {
    bill.billedDueAmount.isPositive -> BillPhase.Due
    bill.unbilledAmount.isPositive -> BillPhase.NotYetBilled
    bill.totalDebt.isPositive -> BillPhase.NoBill
    else -> BillPhase.Settled
}

/** The one place that words a bill. Every caller goes through here so the three copies stay one. */
internal fun billStatusText(
    bill: CreditCardBillSummary,
    currency: String,
    hideAmounts: Boolean,
    withAmount: Boolean,
): String {
    val dueDays = bill.daysUntilDue
    val dueText = bill.billedDueAmount.format(currency, hideAmount = hideAmounts)
    return when (phaseOf(bill)) {
        BillPhase.Due -> when {
            dueDays < 0 -> if (withAmount) "已逾期 ${-dueDays} 天，待还 $dueText" else "已逾期 ${-dueDays} 天"
            dueDays == 0L -> if (withAmount) "今天到期，待还 $dueText" else "今天到期"
            else -> if (withAmount) "$dueDays 天后待还 $dueText" else "$dueDays 天后还款"
        }
        BillPhase.NotYetBilled ->
            "本期未出账 " + bill.unbilledAmount.format(currency, hideAmount = hideAmounts)
        // Not "已还清": nothing was billed here at all, so there is nothing to have paid.
        BillPhase.NoBill -> "本期无账单"
        BillPhase.Settled -> "本期已还清"
    }
}
