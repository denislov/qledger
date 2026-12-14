package com.qmgrjx.ledger.feature.ledger

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.qmgrjx.ledger.core.model.TransactionType
import com.qmgrjx.ledger.core.ui.components.IconRegistry
import com.qmgrjx.ledger.core.ui.theme.LocalFinanceColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
internal fun TransactionReceipt(state: TransactionEditorState, modifier: Modifier = Modifier) {
    val tx = state.original
    if (tx == null) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (state.errorMessage != null) Text(state.errorMessage) else CircularProgressIndicator()
        }
        return
    }
    val colors = MaterialTheme.colorScheme
    val finance = LocalFinanceColors.current
    val category = state.allCategories.find { it.id == tx.categoryId } ?: state.recordedCategory
    val parent = state.allCategories.find { it.id == category?.parentId }
    val transfer = tx.targetAccountId != null
    val incoming = when (tx.type) {
        TransactionType.INCOME, TransactionType.REFUND, TransactionType.REIMBURSE_SETTLE,
        TransactionType.LOAN_IN, TransactionType.LOAN_COLLECT, TransactionType.INVESTMENT_SELL,
        TransactionType.INVESTMENT_DIVIDEND -> true
        else -> false
    }
    val tint = when {
        transfer -> finance.transfer
        incoming -> finance.income
        else -> finance.expense
    }
    val amount = when {
        transfer || incoming || tx.type == TransactionType.BALANCE_ADJUSTMENT -> tx.originalAmount
        else -> -tx.originalAmount.abs()
    }
    val account = state.activeAccount
    val currency = account?.currencyCode ?: tx.originalCurrency
    val title = listOfNotNull(parent?.name, category?.name).joinToString(" · ").ifBlank {
        when {
            transfer -> "账户间转账"
            tx.categoryId != null -> "分类不可用"
            else -> "未分类"
        }
    }
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().background(
                Brush.linearGradient(listOf(colors.primaryContainer.copy(alpha = .55f), colors.surfaceContainerLow)),
                RoundedCornerShape(26.dp),
            ).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(
                    IconRegistry.resolve(category?.icon ?: "wallet"), null,
                    Modifier.background(colors.surface, CircleShape).padding(10.dp).size(24.dp),
                    tint = colors.primary,
                )
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    tx.type.displayNameZh,
                    Modifier.background(tint.copy(alpha = .10f), CircleShape).padding(horizontal = 12.dp, vertical = 5.dp),
                    color = tint, style = MaterialTheme.typography.labelLarge,
                )
            }
            Text(
                amount.format(tx.originalCurrency, showSign = incoming && !transfer, hideAmount = state.hideAmounts),
                style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, color = tint,
            )
            HorizontalDivider(color = colors.outlineVariant.copy(alpha = .55f))
            ReceiptField(when {
                transfer -> "转出账户"
                incoming -> "收款账户"
                tx.type == TransactionType.BALANCE_ADJUSTMENT -> "对账账户"
                else -> "付款账户"
            }, account?.name ?: "账户不可用", account?.icon)
            if (transfer) {
                ReceiptField("转入账户", state.targetAccount?.name ?: "账户不可用", state.targetAccount?.icon)
            }
            if (state.isCrossCurrency) ReceiptField("入账金额", tx.accountAmount.format(currency, hideAmount = state.hideAmounts))
            if (tx.feeAmount.isPositive) ReceiptField("手续费", tx.feeAmount.format(currency, hideAmount = state.hideAmounts))
        }
        Surface(shape = RoundedCornerShape(22.dp), color = colors.surfaceContainerLow) {
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                ReceiptField("商户", tx.merchant.ifBlank { "未填写" })
                ReceiptField("备注", tx.note.ifBlank { "未填写" })
                HorizontalDivider(color = colors.outlineVariant.copy(alpha = .55f))
                ReceiptField("时间", Instant.ofEpochMilli(tx.occurredAtEpochMs).atZone(ZoneId.systemDefault())
                    .format(DateTimeFormatter.ofPattern("yyyy-MM-dd  HH:mm")))
                state.ledgers.find { it.id == tx.ledgerId }?.let { ReceiptField("账本", it.name) }
                if (tx.member.isNotBlank()) ReceiptField("成员", tx.member)
                if (tx.project.isNotBlank()) ReceiptField("项目", tx.project)
                if (state.selectedTags.isNotEmpty()) ReceiptField("标签", state.selectedTags.joinToString("  ") { "#$it" })
                tx.receiptUri?.let { AsyncImage(it, "账单凭证", Modifier.fillMaxWidth().heightIn(max = 240.dp)) }
            }
        }
    }
}

@Composable
private fun ReceiptField(label: String, value: String, icon: String? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(84.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium)
        if (icon != null) {
            Icon(IconRegistry.resolve(icon), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(8.dp))
        }
        Text(value, style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (icon == null) FontWeight.Normal else FontWeight.Bold)
    }
}
