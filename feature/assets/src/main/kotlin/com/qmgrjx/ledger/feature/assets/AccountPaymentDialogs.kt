package com.qmgrjx.ledger.feature.assets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.RepaymentAmounts
import com.qmgrjx.ledger.core.model.editingFields
import java.util.UUID

/**
 * Repay the card from the card's own page.
 *
 * All four figures come from the existing bill summary: 本期账单 is the gross spend of the live
 * cycle, 待还 is what CreditCardBillCalculator says is still owed, and the preview quotes the new
 * 待还 after this payment. The accounting itself is Phase2FinanceEngine.repayCreditCard.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RepayDialog(
    account: Account,
    state: AccountDetailUiState,
    onDismiss: () -> Unit,
    onConfirm: (fromAccountId: Long, amounts: RepaymentAmounts, requestId: String) -> Unit,
) {
    val bill = state.creditBill
    val loan = account.type.editingFields.loan
    val requestId = rememberSaveable(account.id) { UUID.randomUUID().toString() }
    val payableFrom = remember(state.pickerAccounts) {
        state.pickerAccounts.filter { it.id != account.id && !it.type.isLiability }
    }
    var fromId by remember(account.id) { mutableStateOf(payableFrom.firstOrNull()?.id) }
    val suggested = (bill?.billedDueAmount ?: Money.ZERO).takeIf { it.isPositive }
        ?: bill?.totalDebt?.takeIf { it.isPositive }
        ?: Money.ZERO
    // With 隐藏金额 on, pre-filling the real figure would leak it straight back through the
    // text field, so the user types it themselves; the row figures above stay masked.
    val from = payableFrom.firstOrNull { it.id == fromId }
    var amountInput by rememberSaveable(account.id) {
        mutableStateOf(if (!state.hideAmounts && from?.currencyCode == account.currencyCode && suggested.isPositive) suggested.formatPlain(4) else "")
    }
    var interestInput by rememberSaveable(account.id) { mutableStateOf("") }
    var feeInput by rememberSaveable(account.id) { mutableStateOf("") }
    val amount = if (loan && amountInput.isBlank()) Money.ZERO else Money.parse(amountInput)?.takeIf { !it.isNegative }
    val interest = if (interestInput.isBlank()) Money.ZERO else Money.parse(interestInput)?.takeUnless { it.isNegative }
    val fee = if (feeInput.isBlank()) Money.ZERO else Money.parse(feeInput)?.takeUnless { it.isNegative }
    val amounts = if (amount != null && interest != null && fee != null) RepaymentAmounts(amount, interest, fee) else null
    val total = amounts?.let { runCatching { it.total }.getOrNull() }
    val crossCurrency = from != null && !from.currencyCode.equals(account.currencyCode, ignoreCase = true)
    val quote = state.quote(from, account, amount)
    val converted = quote?.received
    val billedDue = bill?.billedDueAmount ?: Money.ZERO
    val remaining = converted?.let { paid ->
        maxOf(state.outstandingDebt - paid, Money.ZERO)
    } ?: state.outstandingDebt

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "还款 · ${account.name}", maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            // Scrolls inside the dialog instead of growing past the screen at font_scale 1.3.
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (bill != null && !loan) {
                    BillRow(
                        "本期账单",
                        state.currentCycleSpend.format(account.currencyCode, hideAmount = state.hideAmounts),
                    )
                }
                // 待还 only earns that name when there is a closed statement still open. A
                // fully-paid statement leaves 待还 at ¥0.00 while unbilled spend and any
                // carried balance still owe money, so the row switches to 当前欠款.
                if (billedDue.isPositive && !loan) {
                    BillRow(
                        "待还",
                        billedDue.format(account.currencyCode, hideAmount = state.hideAmounts),
                    )
                } else {
                    BillRow(
                        "当前欠款",
                        state.outstandingDebt.format(account.currencyCode, hideAmount = state.hideAmounts),
                    )
                }
                if (state.showsRevolvingLimit) {
                    BillRow(
                        state.availableLabel,
                        state.availableCredit.format(account.currencyCode, hideAmount = state.hideAmounts),
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                Text("从哪个账户扣款", style = MaterialTheme.typography.labelMedium)
                if (payableFrom.isEmpty()) {
                    Text(
                        text = if (account.scopeLedgerId != null) {
                            "这个账户在独立账本里。还款只会记在本账本，所以只能选本账本的账户——先去那个账本加一个扣款账户。"
                        } else {
                            "还没有可以扣款的账户，先在「资产」里加一个储蓄卡或电子钱包。"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        payableFrom.forEach { acc ->
                            FilterChip(
                                selected = fromId == acc.id,
                                onClick = {
                                    if (from?.currencyCode != acc.currencyCode) {
                                        amountInput = ""
                                        interestInput = ""
                                        feeInput = ""
                                    }
                                    fromId = acc.id
                                },
                                label = { Text(text = acc.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = amountInput,
                    onValueChange = { amountInput = it },
                    label = { Text("${if (loan) "偿还本金" else "还款金额"}（${from?.currencyCode ?: account.currencyCode}）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (loan) {
                    OutlinedTextField(interestInput, { interestInput = it }, label = { Text("利息（选填）") }, singleLine = true)
                    OutlinedTextField(feeInput, { feeInput = it }, label = { Text("手续费（选填）") }, singleLine = true)
                }
                if (from != null && total != null) {
                    Text(
                        text = "从「${from.name}」扣 ${total.format(from.currencyCode, hideAmount = state.hideAmounts)}，" +
                            "${account.name}剩余欠款 " +
                            remaining.format(account.currencyCode, hideAmount = state.hideAmounts),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (crossCurrency && converted != null) {
                        val rate = quote.rate
                        Text(
                            text = "两个账户币种不同，按 1 ${from.currencyCode} ≈ $rate ${account.currencyCode} " +
                                "折算为 ${converted.format(account.currencyCode, hideAmount = state.hideAmounts)} 入账。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = from != null && amounts != null && total?.isPositive == true && converted != null &&
                    (if (loan) converted <= state.outstandingDebt && (!amounts.principal.isPositive || converted.isPositive) else converted.isPositive),
                onClick = { if (from != null && amounts != null) onConfirm(from.id, amounts, requestId) },
            ) { Text("确认还款") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

/**
 * Transfer between the account being viewed and any other account. Mirrors the editor's
 * TRANSFER branch: amount in the outgoing currency, target amount converted with FxConverter,
 * and the same account can never sit on both sides.
 *
 * The fee is optional and defaults to empty, because most transfers cost nothing. When it is
 * filled in, the outgoing account is charged amount + fee while the incoming account receives
 * amount -- that split already lives in BalanceDeltaCalculator, this dialog only supplies the
 * number. Yimu's own transfer sheet has the same field on the same place, and 53 of the 81
 * transfers in a real export carry a fee, so a person migrating a loan repayment would otherwise
 * see the card drop more than the amount they typed, with nowhere to record the difference.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TransferDialog(
    account: Account,
    state: AccountDetailUiState,
    onDismiss: () -> Unit,
    onConfirm: (targetAccountId: Long, amount: Money, fee: Money, note: String) -> Unit,
) {
    val candidates = remember(state.pickerAccounts) { state.pickerAccounts.filter { it.id != account.id } }
    var targetId by remember(account.id) { mutableStateOf(candidates.firstOrNull()?.id) }
    var amountInput by remember(account.id) { mutableStateOf("") }
    var feeInput by remember(account.id) { mutableStateOf("") }
    var noteInput by remember(account.id) { mutableStateOf("") }

    val target = candidates.firstOrNull { it.id == targetId }
    val amount = Money.parse(amountInput)?.takeIf { it.isPositive }
    // A fee can be entered but never negative: unlike a balance calibration there is no
    // "discount" reading of a transfer fee, so a minus sign is a typo, not an intent.
    val fee = Money.parse(feeInput)?.takeIf { it.isPositive } ?: Money.ZERO
    val totalOut = amount?.let { runCatching { it + fee }.getOrNull() }
    val crossCurrency = target != null && !target.currencyCode.equals(account.currencyCode, ignoreCase = true)
    val quote = state.quote(account, target, amount)
    val converted = quote?.received

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "转账 · ${account.name}", maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                BillRow(
                    "转出",
                    "${account.name} · ${account.balance.format(account.currencyCode, hideAmount = state.hideAmounts)}",
                )

                Text("转到哪个账户", style = MaterialTheme.typography.labelMedium)
                if (candidates.isEmpty()) {
                    Text(
                        text = if (account.scopeLedgerId != null) {
                            "这个账户在独立账本里。转账只会记在本账本，所以只能选本账本的账户。"
                        } else {
                            "还没有其他账户可以转入，先去「资产」里加一个。"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        candidates.forEach { acc ->
                            FilterChip(
                                selected = targetId == acc.id,
                                onClick = { targetId = acc.id },
                                label = { Text(text = acc.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = amountInput,
                    onValueChange = { amountInput = it },
                    label = { Text("转出金额（${account.currencyCode}）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = feeInput,
                    onValueChange = { feeInput = it },
                    label = { Text("手续费（可选，${account.currencyCode}）") },
                    supportingText = if (feeInput.isNotBlank() && fee.isZero) {
                        { Text("填一个大于 0 的数，不用就留空") }
                    } else {
                        null
                    },
                    isError = feeInput.isNotBlank() && fee.isZero,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = noteInput,
                    onValueChange = { noteInput = it },
                    label = { Text("备注（可不填）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (target != null && amount != null) {
                    Text(
                        // The fee is spelled out on its own line rather than added into the
                        // amount: 503 is the number that appears on the card, 500 is the number
                        // that arrives, and a person checking their statement needs both.
                        text = buildString {
                            append("从「${account.name}」转 ")
                            append(amount.format(account.currencyCode, hideAmount = state.hideAmounts))
                            append(" 到「${target.name}」")
                            if (fee.isPositive && totalOut != null) {
                                append("，手续费 ")
                                append(fee.format(account.currencyCode, hideAmount = state.hideAmounts))
                                append("。")
                                append(account.name)
                                append("共扣 ")
                                append(totalOut.format(account.currencyCode, hideAmount = state.hideAmounts))
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (crossCurrency && converted != null) {
                        val rate = quote.rate
                        Text(
                            text = "转入账户是 ${target.currencyCode}，按 1 ${account.currencyCode} ≈ $rate " +
                                "${target.currencyCode} 到账 " +
                                converted.format(target.currencyCode, hideAmount = state.hideAmounts) + "。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = totalOut != null && converted?.isPositive == true && !(feeInput.isNotBlank() && fee.isZero),
                onClick = { if (target != null && amount != null) onConfirm(target.id, amount, fee, noteInput) },
            ) { Text("确认转账") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
internal fun BillRow(label: String, value: String) {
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
