package com.qmgrjx.ledger.feature.assets

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.qmgrjx.ledger.core.model.AccountType
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.TransactionType
import com.qmgrjx.ledger.core.ui.components.IconRegistry
import com.qmgrjx.ledger.core.ui.theme.LocalFinanceColors
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Yimu-inspired account sub-page:
 * - Balance hero with month inflow / outflow / net
 * - Credit card billing block when applicable
 * - Month stepper + 全部 / 支出 / 收入 filter
 * - Day-grouped records with zero horizontal overflow
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AccountDetailScreen(
    onBack: () -> Unit,
    onEditTransaction: (Long) -> Unit,
    onAddTransaction: () -> Unit = { onEditTransaction(-1L) },
    modifier: Modifier = Modifier,
    viewModel: AccountDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val financeColors = LocalFinanceColors.current
    val account = state.account

    var showMenu by remember { mutableStateOf(false) }
    var showCalibrateDialog by remember { mutableStateOf(false) }

    val accent = Color(account?.colorArgb ?: 0xFF0E7C66)

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                }
            },
            title = {
                Column {
                    Text(
                        text = account?.name ?: "账户详情",
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    account?.let {
                        Text(
                            text = "${it.type.displayNameZh} · ${it.currencyCode}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            actions = {
                IconButton(onClick = onAddTransaction) {
                    Icon(Icons.Rounded.Add, contentDescription = "记一笔")
                }
                IconButton(onClick = viewModel::toggleHideAmounts) {
                    Icon(
                        imageVector = if (state.hideAmounts) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = "隐藏金额",
                    )
                }
                Box {
                    IconButton(onClick = { showMenu = true }) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "更多")
                    }
                    DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("余额校准") },
                            leadingIcon = { Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(20.dp)) },
                            onClick = {
                                showMenu = false
                                showCalibrateDialog = true
                            },
                        )
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text("收起到已归档", color = MaterialTheme.colorScheme.error)
                                    Text(
                                        text = "账户不再计入净资产，随时可以恢复",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Rounded.Archive,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            },
                            onClick = {
                                showMenu = false
                                viewModel.archiveAccount()
                                onBack()
                            },
                        )
                    }
                }
            },
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "balance_hero") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    accent.copy(alpha = 0.20f),
                                    MaterialTheme.colorScheme.surfaceContainerHigh,
                                ),
                            ),
                        )
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(accent.copy(alpha = 0.18f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = IconRegistry.resolve(account?.icon),
                                        contentDescription = null,
                                        tint = accent,
                                        modifier = Modifier.size(17.dp),
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (state.isCreditCard) "当前欠款" else "当前余额",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (state.isCreditCard && account?.creditLimit?.isPositive == true) {
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "额度 ${account.creditLimit.format(account.currencyCode, hideAmount = state.hideAmounts)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                )
                            }
                        }

                        Text(
                            text = if (state.isCreditCard) {
                                state.outstandingDebt.format(state.currencyCode, hideAmount = state.hideAmounts)
                            } else {
                                account?.balance?.format(state.currencyCode, hideAmount = state.hideAmounts) ?: "—"
                            },
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            color = if (!state.isCreditCard && (account?.balance?.isNegative == true)) {
                                financeColors.expense
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )

                        if (state.isCreditCard && account?.creditLimit?.isPositive == true) {
                            val usedRatio = (
                                state.outstandingDebt.scaled.toFloat() /
                                    account.creditLimit.scaled.toFloat()
                                ).coerceIn(0f, 1f)
                            if (usedRatio > 0f) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "已用额度",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = "${(usedRatio * 100f).roundToInt()}%",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = if (usedRatio > 0.8f) financeColors.expense else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { usedRatio },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(4.dp)),
                                    color = if (usedRatio > 0.8f) financeColors.expense else accent,
                                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(24.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            HeroMetric(
                                label = "${state.yearMonth.monthValue}月流入",
                                value = state.monthInflow.format(state.currencyCode, hideAmount = state.hideAmounts),
                                color = financeColors.income,
                            )
                            HeroMetric(
                                label = "${state.yearMonth.monthValue}月流出",
                                value = state.monthOutflow.format(state.currencyCode, hideAmount = state.hideAmounts),
                                color = financeColors.expense,
                            )
                            HeroMetric(
                                label = "净变动",
                                value = state.monthNet.format(
                                    state.currencyCode,
                                    showSign = true,
                                    hideAmount = state.hideAmounts,
                                ),
                                color = if (state.monthNet.isNegative) financeColors.expense else financeColors.income,
                                alignEnd = true,
                            )
                        }
                    }
                }
            }

            state.creditBill?.let { bill ->
                // A card whose 额度 was never filled in still gets a readable block:
                // we simply leave out 可用额度 instead of claiming a meaningless number.
                item(key = "credit_bill") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "信用卡账单",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = when {
                                        bill.daysUntilDue > 0 -> "距还款 ${bill.daysUntilDue} 天"
                                        bill.daysUntilDue == 0L -> "今天该还款"
                                        else -> "还款日已过 ${-bill.daysUntilDue} 天"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (bill.daysUntilDue <= 0L) {
                                        financeColors.expense
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    },
                                )
                            }
                            BillRow(
                                "本期已出账单",
                                bill.billedDueAmount.format(state.currencyCode, hideAmount = state.hideAmounts),
                            )
                            BillRow(
                                "未出账消费",
                                bill.unbilledAmount.format(state.currencyCode, hideAmount = state.hideAmounts),
                            )
                            if (account?.creditLimit?.isPositive == true) {
                                BillRow(
                                    "可用额度",
                                    bill.availableCredit.format(state.currencyCode, hideAmount = state.hideAmounts),
                                )
                            }
                            BillRow("最后还款日", bill.nextRepaymentDate.toString())
                            if (account?.creditLimit?.isPositive != true) {
                                Text(
                                    text = "还没填这张卡的额度，填上就能看到可用额度还剩多少。",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            item(key = "month_controls") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = viewModel::previousMonth, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "上一月")
                                }
                                Text(
                                    text = "${state.yearMonth.year}年${state.yearMonth.monthValue}月",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                IconButton(
                                    onClick = viewModel::nextMonth,
                                    modifier = Modifier.size(32.dp),
                                    enabled = state.canStepForward,
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                        contentDescription = "下一月",
                                        tint = if (state.canStepForward) {
                                            MaterialTheme.colorScheme.onSurface
                                        } else {
                                            MaterialTheme.colorScheme.outlineVariant
                                        },
                                    )
                                }
                            }
                        }

                        // The filter sits on its own line: at a larger text size it would
                        // otherwise be pushed off the right edge by the month stepper.
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            FlowFilter.entries.forEach { filter ->
                                val selected = state.flowFilter == filter
                                Surface(
                                    onClick = { viewModel.setFlowFilter(filter) },
                                    shape = RoundedCornerShape(9.dp),
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    },
                                ) {
                                    Text(
                                        text = filter.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        text = "这个账户的记录会按日期归到这里，切换月份就能翻看历史。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
            }

            if (state.dayGroups.isEmpty()) {
                item(key = "empty") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            val hasAnyRecordThisMonth = state.totalRecordCount > 0
                            Text(
                                text = when {
                                    state.flowFilter == FlowFilter.EXPENSE && hasAnyRecordThisMonth ->
                                        "这个月没有支出，只有收入"
                                    state.flowFilter == FlowFilter.INCOME && hasAnyRecordThisMonth ->
                                        "这个月没有收入，只有支出"
                                    state.flowFilter == FlowFilter.ALL ->
                                        "${state.yearMonth.monthValue}月还没有记录"
                                    else -> "这个月没有${state.flowFilter.label}记录"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = when {
                                    hasAnyRecordThisMonth -> "点「全部」可以看到这个月其他 ${state.totalRecordCount} 条记录。"
                                    state.canStepForward -> "还没走到今天，先记一笔就会出现在这里。"
                                    else -> "可以往前翻看之前的月份，或者现在就记一笔。"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(4.dp))
                            if (hasAnyRecordThisMonth) {
                                FilledTonalButton(onClick = { viewModel.setFlowFilter(FlowFilter.ALL) }) {
                                    Text("看全部记录")
                                }
                            } else {
                                FilledTonalButton(onClick = onAddTransaction) { Text("记一笔") }
                            }
                        }
                    }
                }
            } else {
                items(state.dayGroups, key = { it.date.toEpochDay() }) { group ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    ) {
                        Column(modifier = Modifier.padding(vertical = 8.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = buildString {
                                        append("${group.date.monthValue}月${group.date.dayOfMonth}日 ")
                                        append(
                                            group.date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.CHINA),
                                        )
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                Spacer(Modifier.width(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    if (group.inflow.isPositive) {
                                        Text(
                                            text = "入 ${group.inflow.format(state.currencyCode, hideAmount = state.hideAmounts)}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                        )
                                    }
                                    if (group.outflow.isPositive) {
                                        Text(
                                            text = "出 ${group.outflow.format(state.currencyCode, hideAmount = state.hideAmounts)}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }

                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                            )

                            group.records.forEachIndexed { index, record ->
                                AccountRecordRow(
                                    record = record,
                                    currencyCode = state.currencyCode,
                                    hideAmounts = state.hideAmounts,
                                    onClick = { onEditTransaction(record.detail.transaction.id) },
                                )
                                if (index < group.records.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(start = 66.dp, end = 16.dp),
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCalibrateDialog) {
        val acc = account
        var input by remember(acc?.id, acc?.balance) {
            mutableStateOf(acc?.balance?.formatPlain(2) ?: "0")
        }
        AlertDialog(
            onDismissRequest = { showCalibrateDialog = false },
            title = { Text("余额校准") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "系统会生成一笔「余额校准」差额流水，保证账务可追溯。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        label = { Text("实际余额 (${state.currencyCode})") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val target = Money.parse(input)
                    if (target != null) {
                        viewModel.calibrateBalance(target)
                        showCalibrateDialog = false
                    }
                }) { Text("确认校准") }
            },
            dismissButton = {
                TextButton(onClick = { showCalibrateDialog = false }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun HeroMetric(
    label: String,
    value: String,
    color: Color,
    alignEnd: Boolean = false,
) {
    Column(
        horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = color,
            maxLines = 1,
        )
    }
}

@Composable
private fun BillRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f, fill = false),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
        )
    }
}

@Composable
private fun AccountRecordRow(
    record: AccountRecord,
    currencyCode: String,
    hideAmounts: Boolean,
    onClick: () -> Unit,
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
            .clickable(onClick = onClick)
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
            if (record.subtitle.isNotBlank()) {
                Text(
                    text = record.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(Modifier.width(8.dp))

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
            maxLines = 1,
        )

        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = "查看这笔",
            tint = MaterialTheme.colorScheme.outlineVariant,
            modifier = Modifier.size(16.dp),
        )
    }
}
