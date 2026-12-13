package com.qmgrjx.ledger.feature.assets

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.qmgrjx.ledger.core.domain.isAccountReconciliation
import com.qmgrjx.ledger.core.model.BillCycleStatus
import com.qmgrjx.ledger.core.model.TransactionType
import com.qmgrjx.ledger.core.ui.components.IconRegistry
import com.qmgrjx.ledger.core.ui.components.NeuCard
import com.qmgrjx.ledger.core.ui.theme.LocalFinanceColors
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** The statement-cycle header: cycle name, span, amount and whether it is settled. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CycleHeader(cycle: AccountCycleGroup, currencyCode: String, hideAmounts: Boolean) {
    val financeColors = LocalFinanceColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = cycle.label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.width(8.dp))
            CycleBadge(cycle.status, cycle.isCurrentStatement)
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = cycle.dateRange,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            Text(
                text = "账单 ${cycle.billAmount.format(currencyCode, hideAmount = hideAmounts)}",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
            if (cycle.dueAmount.isPositive && cycle.status != BillCycleStatus.UNBILLED) {
                Text(
                    text = "待还 ${cycle.dueAmount.format(currencyCode, hideAmount = hideAmounts)}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = financeColors.expense,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun CycleBadge(status: BillCycleStatus, isCurrent: Boolean) {
    val financeColors = LocalFinanceColors.current
    val container: Color
    val content: Color
    when (status) {
        BillCycleStatus.PENDING, BillCycleStatus.PARTIAL, BillCycleStatus.OVERDUE -> {
            container = MaterialTheme.colorScheme.errorContainer
            content = MaterialTheme.colorScheme.onErrorContainer
        }
        BillCycleStatus.PAID -> {
            container = financeColors.income.copy(alpha = 0.16f)
            content = financeColors.income
        }
        BillCycleStatus.UNBILLED -> {
            container = MaterialTheme.colorScheme.surfaceContainerHighest
            content = MaterialTheme.colorScheme.onSurfaceVariant
        }
    }
    val text = if (isCurrent) "${status.label} · 本期" else status.label
    Surface(shape = RoundedCornerShape(8.dp), color = container) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = content,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.accountDays(
    groups: List<AccountDayGroup>,
    currencyCode: String,
    hideAmounts: Boolean,
    onEditTransaction: ((Long) -> Unit)?,
    today: LocalDate,
    nextRecordDate: LocalDate? = null,
) {
    groups.forEach { group ->
        item(key = "date_${group.date.toEpochDay()}", contentType = "day") {
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                val date = group.date
                val weekday = date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.CHINA)
                val year = if (date.year == today.year) "" else "${date.year}年"
                Text("$year${date.monthValue}月${date.dayOfMonth}日 $weekday",
                    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                if (group.inflow.isPositive) {
                    Text("入 ${group.inflow.format(currencyCode, hideAmount = hideAmounts)}",
                        style = MaterialTheme.typography.labelMedium)
                }
                if (group.outflow.isPositive) {
                    Text("出 ${group.outflow.format(currencyCode, hideAmount = hideAmounts)}",
                        style = MaterialTheme.typography.labelMedium)
                }
                if (date == nextRecordDate) {
                    Text("已加载小计", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        items(group.records, key = { it.detail.transaction.id }, contentType = { "bill" }) { record ->
            NeuCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 12.dp) {
                AccountRecordRow(record, currencyCode, hideAmounts, onEditTransaction?.let { edit ->
                    { edit(record.detail.transaction.id) }
                })
            }
        }
    }
}

@Composable
private fun AccountRecordRow(
    record: AccountRecord,
    currencyCode: String,
    hideAmounts: Boolean,
    onClick: (() -> Unit)?,
) {
    val financeColors = LocalFinanceColors.current
    val tx = record.detail.transaction

    val iconColor = when (tx.type) {
        TransactionType.TRANSFER, TransactionType.REPAYMENT -> financeColors.transfer
        TransactionType.BALANCE_ADJUSTMENT -> MaterialTheme.colorScheme.secondary
        else -> record.detail.category?.let { Color(it.colorArgb) } ?: MaterialTheme.colorScheme.primary
    }
    val iconKey = when (tx.type) {
        TransactionType.TRANSFER, TransactionType.REPAYMENT -> "transfer"
        TransactionType.BALANCE_ADJUSTMENT -> "tune"
        else -> record.detail.category?.icon
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = onClick != null) { onClick?.invoke() }
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(iconColor.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = IconRegistry.resolve(iconKey),
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(20.dp),
            )
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = record.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val time = record.time.format(ACCOUNT_ROW_TIME)
            val subtitle = record.subtitle.takeIf { it.isNotBlank() && (!tx.isAccountReconciliation || !hideAmounts) }
            val detailLine = listOfNotNull(time, record.detail.ledger?.name, subtitle)
            Text(
                text = detailLine.joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(Modifier.width(8.dp))

        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = record.delta.format(
                    currencyCode = currencyCode,
                    showSign = record.delta.isPositive,
                    hideAmount = hideAmounts,
                ),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = when (record.direction) {
                    RecordDirection.IN -> financeColors.income
                    RecordDirection.OUT -> financeColors.expense
                    RecordDirection.NEUTRAL -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            if (!tx.originalCurrency.equals(currencyCode, ignoreCase = true)) {
                Text(
                    text = tx.originalAmount.format(tx.originalCurrency, hideAmount = hideAmounts),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            record.balanceAfter?.let { balance ->
                Text(
                    text = "余额 ${balance.format(currencyCode, hideAmount = hideAmounts)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }

        if (onClick != null) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = "查看这笔",
                tint = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

private val ACCOUNT_ROW_TIME = DateTimeFormatter.ofPattern("HH:mm")
