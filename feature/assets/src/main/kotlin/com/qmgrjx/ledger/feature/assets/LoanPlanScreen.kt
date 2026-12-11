package com.qmgrjx.ledger.feature.assets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.qmgrjx.ledger.core.model.LoanPlanOverview
import com.qmgrjx.ledger.core.model.LoanPlanPayment
import com.qmgrjx.ledger.core.model.LoanPlanPeriod
import com.qmgrjx.ledger.core.model.RepaymentAmounts
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoanPlanScreen(onBack: () -> Unit, onOpenTransaction: (Long) -> Unit, viewModel: LoanPlanViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val completed by viewModel.completedWrites.collectAsStateWithLifecycle()
    var showEditor by rememberSaveable { mutableStateOf(false) }
    var showPrepayment by rememberSaveable { mutableStateOf(false) }
    var showHistory by rememberSaveable { mutableStateOf(false) }
    var observedWrites by rememberSaveable { mutableStateOf(completed) }
    LaunchedEffect(completed) {
        if (completed > observedWrites) {
            observedWrites = completed
            showEditor = false
            showPrepayment = false
        }
    }
    val overview = state.overview
    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        TopAppBar(
            title = { Text("贷款计划") },
            navigationIcon = {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回") }
            },
        )
        when {
            state.loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
            overview == null -> Text("贷款账户不可用", Modifier.padding(16.dp))
            else -> LoanPlanContents(overview, state.hideAmounts, showHistory, { showHistory = it },
                { showEditor = true }, { showPrepayment = true }, onOpenTransaction)
        }
    }
    if (overview != null && showEditor) {
        LoanContractDialog(overview, state.hideAmounts, busy, onDismiss = { showEditor = false }, onSave = viewModel::save)
    }
    if (overview != null && showPrepayment) {
        LoanPrepaymentDialog(overview, state, busy, onDismiss = { showPrepayment = false }, onSave = viewModel::prepay)
    }
    AccountWriteErrorDialog(error, viewModel::dismissError)
}

@Composable
private fun LoanPlanContents(
    overview: LoanPlanOverview, hidden: Boolean, history: Boolean, onHistory: (Boolean) -> Unit,
    onEdit: () -> Unit, onPrepay: () -> Unit, onOpenTransaction: (Long) -> Unit,
) {
    val plan = overview.plan
    val latest = plan.latestRevision
    val currency = overview.account.currencyCode
    val active = plan.activePeriods
    val due = active.filter { it.payment.dueOn <= overview.today }.fold(RepaymentAmounts()) { total, row -> total + row.remaining }
    val upcoming = active.firstOrNull { it.payment.dueOn > overview.today && it.remaining.total.isPositive }
    val byPeriod = remember(plan.payments) { plan.payments.groupBy { it.revisionId to it.periodNumber } }
    val readOnly = overview.account.isArchived
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(overview.account.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("账面未还本金 ${overview.bookPrincipal.format(currency, hideAmount = hidden)}")
                    if (latest == null) {
                        Text("根据合同录入未来每期应还，实际扣款仍从还款入口记录。", style = MaterialTheme.typography.bodySmall)
                    } else {
                        Text("已到期待还 ${due.total.format(currency, hideAmount = hidden)}")
                        if (due.total.isPositive) LoanAmountBreakdown(due, currency, hidden)
                        upcoming?.let { Text("下期 ${it.payment.dueOn} · ${it.remaining.total.format(currency, hideAmount = hidden)}") }
                        if (overview.bookPrincipal != overview.scheduledPrincipal) {
                            Text("账面本金与计划有差额，请核对流水并调整后续计划。", color = MaterialTheme.colorScheme.error)
                        }
                    }
                    if (!readOnly) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onEdit, enabled = overview.bookPrincipal.isPositive) {
                                Text(if (latest == null) "新建计划" else "调整计划")
                            }
                            if (latest != null) Button(onClick = onPrepay, enabled = overview.bookPrincipal.isPositive && upcoming != null) {
                                Text("提前还款")
                            }
                        }
                    }
                }
            }
        }
        if (latest != null) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !history, onClick = { onHistory(false) }, label = { Text("逐期计划") })
                    FilterChip(selected = history, onClick = { onHistory(true) }, label = { Text("历史版本") })
                }
            }
            if (history) {
                for (revision in plan.revisions.asReversed()) {
                    item(key = "rev-${revision.id}") {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(revision.change.label, fontWeight = FontWeight.SemiBold)
                            Text("${revision.effectiveOn} 生效 · ${revision.contract.method.label} · ${revision.contract.periodCount} 期")
                            Text("版本起始本金 ${revision.openingPrincipal.format(currency, hideAmount = hidden)}")
                            val extra = byPeriod[revision.id to 0].orEmpty()
                            if (extra.isNotEmpty()) LoanPaymentLinks(extra, currency, hidden, onOpenTransaction)
                        }
                    }
                    items(plan.periods.filter { it.revisionId == revision.id }, key = { "history-${it.revisionId}-${it.number}" }) { period ->
                        LoanPeriodCard(period, overview.today, currency, hidden, byPeriod[period.revisionId to period.number].orEmpty(), onOpenTransaction)
                    }
                }
            } else {
                items(active, key = { "active-${it.revisionId}-${it.number}" }) { period ->
                    LoanPeriodCard(period, overview.today, currency, hidden, byPeriod[period.revisionId to period.number].orEmpty(), onOpenTransaction)
                }
            }
        }
    }
}

@Composable
private fun LoanPeriodCard(
    period: LoanPlanPeriod, today: LocalDate, currency: String, hidden: Boolean,
    payments: List<LoanPlanPayment>, onOpenTransaction: (Long) -> Unit,
) {
    val status = when {
        period.superseded -> "已被新计划替代"
        period.remaining.total.isZero -> "已结清"
        period.payment.dueOn < today -> "逾期"
        period.paid.total.isPositive -> "部分已还"
        else -> "待还"
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("${period.payment.dueOn} · $status", fontWeight = FontWeight.Medium)
            LoanAmountBreakdown(period.payment.amounts, currency, hidden)
            if (period.paid.total.isPositive) Text("已抵扣 ${period.paid.total.format(currency, hideAmount = hidden)}")
            if (!period.superseded) Text("剩余 ${period.remaining.total.format(currency, hideAmount = hidden)}")
            LoanPaymentLinks(payments, currency, hidden, onOpenTransaction)
        }
    }
}

@Composable
private fun LoanPaymentLinks(payments: List<LoanPlanPayment>, currency: String, hidden: Boolean, onOpenTransaction: (Long) -> Unit) {
    for (payment in payments) {
        TextButton(onClick = { onOpenTransaction(payment.transactionId) }) {
            Text("${payment.postedOn} 实还 ${payment.amounts.total.format(currency, hideAmount = hidden)} · 查看流水")
        }
    }
}

@Composable
internal fun LoanAmountBreakdown(amounts: RepaymentAmounts, currency: String, hidden: Boolean) {
    Text(
        "本金 ${amounts.principal.format(currency, hideAmount = hidden)} · 利息 ${amounts.interest.format(currency, hideAmount = hidden)} · 费用 ${amounts.fee.format(currency, hideAmount = hidden)}",
        style = MaterialTheme.typography.bodySmall,
    )
}
