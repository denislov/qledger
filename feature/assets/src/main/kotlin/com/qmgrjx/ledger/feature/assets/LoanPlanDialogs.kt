package com.qmgrjx.ledger.feature.assets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.qmgrjx.ledger.core.domain.FxConverter
import com.qmgrjx.ledger.core.domain.LoanPlanPolicy
import com.qmgrjx.ledger.core.domain.LoanPlanProposal
import com.qmgrjx.ledger.core.model.LoanContractDraft
import com.qmgrjx.ledger.core.model.LoanContractMethod
import com.qmgrjx.ledger.core.model.LoanPlanChange
import com.qmgrjx.ledger.core.model.LoanPlanOverview
import com.qmgrjx.ledger.core.model.LoanPlanSnapshot
import com.qmgrjx.ledger.core.model.LoanPrepayment
import com.qmgrjx.ledger.core.model.LoanScheduledPayment
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.RepaymentAmounts
import java.time.LocalDate
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LoanContractDialog(
    overview: LoanPlanOverview, hidden: Boolean, busy: Boolean,
    onDismiss: () -> Unit, onSave: (LoanContractDraft, LoanPlanSnapshot) -> Unit,
) {
    val previous = overview.plan.latestRevision?.contract
    val future = overview.plan.activePeriods.filter { it.payment.dueOn > overview.today }
    val firstFuture = future.firstOrNull()?.payment?.dueOn ?: overview.today.plusMonths(1)
    var method by rememberSaveable { mutableStateOf(previous?.method ?: LoanContractMethod.EQUAL_PRINCIPAL) }
    var firstDue by rememberSaveable { mutableStateOf(firstFuture.toString()) }
    var day by rememberSaveable { mutableStateOf((previous?.paymentDay ?: overview.account.repaymentDay ?: firstFuture.dayOfMonth).toString()) }
    var count by rememberSaveable { mutableStateOf(if (future.isEmpty()) "" else future.size.toString()) }
    var rate by rememberSaveable { mutableStateOf(previous?.annualRatePercent?.ifBlank { null } ?: overview.account.loanTerms.annualInterestPercent.orEmpty()) }
    var fee by rememberSaveable { mutableStateOf(previous?.recurringFee?.takeUnless { hidden || it.isZero }?.formatPlain(4).orEmpty()) }
    var manual by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<Pair<LoanPlanProposal, LoanPlanSnapshot>?>(null) }
    val current = preview

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(if (current == null) "贷款合同" else "确认还款计划") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (current == null) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        LoanContractMethod.entries.forEach { item ->
                            FilterChip(selected = method == item, onClick = { method = item }, label = { Text(item.label) })
                        }
                    }
                    if (method == LoanContractMethod.MANUAL) {
                        ManualLoanPayments(manual, { manual = it })
                    } else {
                        Text("按固定月利率估算，期数和日期请以合同为准。", style = MaterialTheme.typography.bodySmall)
                        LoanInput(firstDue, { firstDue = it }, "首期还款日（YYYY-MM-DD）")
                        LoanInput(day, { day = it }, "每月还款日（1–31）")
                        LoanInput(count, { count = it }, "剩余期数")
                        LoanInput(rate, { rate = it }, "合同年利率（%）")
                        LoanInput(fee, { fee = it }, "每期固定费用（选填）")
                    }
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                } else {
                    LoanPlanPreview(current.first, overview.account.currencyCode, hidden)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                if (current != null) {
                    onSave(current.first.contract, current.second)
                } else {
                    val refreshed = overview.copy(today = LocalDate.now())
                    runCatching {
                        val draft = if (method == LoanContractMethod.MANUAL) {
                            LoanContractDraft(method, firstFuture, firstFuture.dayOfMonth, 0, "", manualPayments = parseLoanPayments(manual))
                        } else {
                            val date = dateInput(firstDue)
                            LoanContractDraft(method, date, requireNotNull(day.trim().toIntOrNull()) { "请输入每月还款日" },
                                requireNotNull(count.trim().toIntOrNull()) { "请输入剩余期数" }, rate, optionalAmount(fee))
                        }
                        LoanPlanPolicy.revise(refreshed, draft) to refreshed.snapshot
                    }.onSuccess { preview = it; error = null }.onFailure { error = it.message ?: "请核对贷款合同" }
                }
            }) { Text(if (current == null) "预览计划" else "保存计划") }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = { if (current == null) onDismiss() else preview = null }) {
                Text(if (current == null) "取消" else "返回修改")
            }
        },
    )
}

private data class PrepaymentPreview(val fromId: Long, val amounts: RepaymentAmounts, val request: LoanPrepayment, val proposal: LoanPlanProposal)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LoanPrepaymentDialog(
    overview: LoanPlanOverview, state: LoanPlanPageState, busy: Boolean,
    onDismiss: () -> Unit, onSave: (Long, RepaymentAmounts, LoanPrepayment, String) -> Unit,
) {
    val contractMethod = overview.plan.latestRevision?.contract?.method
    val changes = if (contractMethod == LoanContractMethod.MANUAL) listOf(LoanPlanChange.MANUAL_PREPAYMENT)
        else listOf(LoanPlanChange.SHORTEN_TERM, LoanPlanChange.LOWER_PAYMENT, LoanPlanChange.MANUAL_PREPAYMENT)
    var change by rememberSaveable { mutableStateOf(changes.first()) }
    var from by rememberSaveable { mutableStateOf(state.fundingAccounts.firstOrNull()?.id) }
    var principal by rememberSaveable { mutableStateOf("") }
    var interest by rememberSaveable { mutableStateOf("") }
    var fee by rememberSaveable { mutableStateOf("") }
    var manual by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<PrepaymentPreview?>(null) }
    val requestId = rememberSaveable { UUID.randomUUID().toString() }
    val payer = state.fundingAccounts.firstOrNull { it.id == from }
    val current = preview
    val currency = overview.account.currencyCode
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(if (current == null) "提前还款" else "确认提前还款") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (current == null) {
                    Text("提前偿还未来期本金，已到期款项可从普通还款入口结算。")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        state.fundingAccounts.forEach { account ->
                            FilterChip(selected = account.id == from, onClick = {
                                if (payer?.currencyCode != account.currencyCode) { principal = ""; interest = ""; fee = "" }
                                from = account.id
                            }, label = { Text(account.name) })
                        }
                    }
                    LoanInput(principal, { principal = it }, "提前偿还本金（${payer?.currencyCode ?: currency}）")
                    LoanInput(interest, { interest = it }, "本次利息（选填）")
                    LoanInput(fee, { fee = it }, "本次手续费（选填）")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        changes.forEach { item ->
                            FilterChip(selected = change == item, onClick = { change = item }, label = { Text(item.label.substringAfter(" · ")) })
                        }
                    }
                    if (change == LoanPlanChange.MANUAL_PREPAYMENT) ManualLoanPayments(manual, { manual = it })
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                } else {
                    val payerCurrency = payer?.currencyCode ?: currency
                    Text("扣款 ${current.amounts.total.format(payerCurrency, hideAmount = state.hideAmounts)} · 归还本金 ${current.request.principalInLoanCurrency.format(currency, hideAmount = state.hideAmounts)}")
                    LoanPlanPreview(current.proposal, currency, state.hideAmounts)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && payer != null, onClick = {
                if (current != null) {
                    onSave(current.fromId, current.amounts, current.request, requestId)
                } else if (payer != null) {
                    runCatching {
                        val amounts = RepaymentAmounts(optionalAmount(principal), optionalAmount(interest), optionalAmount(fee))
                        require(amounts.total.isPositive) { "请输入提前还款金额" }
                        val converted = FxConverter.convert(amounts.principal, payer.currencyCode, currency, state.fxRates)
                        val refreshed = overview.copy(today = LocalDate.now())
                        val request = LoanPrepayment(change, refreshed.snapshot, converted,
                            if (change == LoanPlanChange.MANUAL_PREPAYMENT) parseLoanPayments(manual) else emptyList())
                        PrepaymentPreview(payer.id, amounts, request, LoanPlanPolicy.prepay(refreshed, converted, request))
                    }.onSuccess { preview = it; error = null }.onFailure { error = it.message ?: "请核对提前还款金额" }
                }
            }) { Text(if (current == null) "预览调整" else "确认扣款并调整") }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = { if (current == null) onDismiss() else preview = null }) {
                Text(if (current == null) "取消" else "返回修改")
            }
        },
    )
}

@Composable
private fun LoanPlanPreview(proposal: LoanPlanProposal, currency: String, hidden: Boolean) {
    val remaining = proposal.payments.zip(proposal.credits).map { (row, credit) -> row.amounts - credit }
    val total = remaining.fold(RepaymentAmounts()) { sum, amounts -> sum + amounts }
    Text("${proposal.effectiveOn} 起 · ${proposal.payments.size} 期")
    Text("后续各期应还合计 ${total.total.format(currency, hideAmount = hidden)}")
    LoanAmountBreakdown(total, currency, hidden)
    proposal.payments.firstOrNull()?.let { first ->
        Text("首期 ${first.dueOn} · ${remaining.first().total.format(currency, hideAmount = hidden)}")
        LoanAmountBreakdown(remaining.first(), currency, hidden)
        Text("末期 ${proposal.payments.last().dueOn} · ${remaining.last().total.format(currency, hideAmount = hidden)}")
    }
}

@Composable
private fun ManualLoanPayments(value: String, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, modifier = Modifier.fillMaxWidth(), minLines = 4,
        label = { Text("未来各期未付金额") }, placeholder = { Text("2027-01-31 1000 35.50 0") },
        supportingText = { Text("每行填写日期、本金、利息、费用，用空格隔开。利息和费用可省略。") },
    )
}

@Composable
private fun LoanInput(value: String, onChange: (String) -> Unit, label: String) {
    OutlinedTextField(value, onChange, modifier = Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true)
}

private fun dateInput(value: String): LocalDate = runCatching { LocalDate.parse(value.trim()) }
    .getOrElse { throw IllegalArgumentException("请输入 YYYY-MM-DD 格式的日期") }

private fun optionalAmount(value: String): Money = if (value.isBlank()) Money.ZERO else
    requireNotNull(Money.parse(value)?.takeUnless { it.isNegative }) { "金额须为有效的非负数" }

internal fun parseLoanPayments(value: String): List<LoanScheduledPayment> = value.lineSequence().filter { it.isNotBlank() }
    .mapIndexed { index, line ->
        runCatching {
            val fields = line.trim().split(Regex("\\s+"))
            require(fields.size in 2..4)
            LoanScheduledPayment(dateInput(fields[0]), RepaymentAmounts(optionalAmount(fields[1]), optionalAmount(fields.getOrElse(2) { "" }),
                optionalAmount(fields.getOrElse(3) { "" })))
        }.getOrElse { throw IllegalArgumentException("第 ${index + 1} 行有无效的日期或金额") }
    }.toList()
