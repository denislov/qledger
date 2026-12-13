package com.qmgrjx.ledger.feature.assets

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.qmgrjx.ledger.core.domain.WalletIncome
import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.AccountType
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.TermDeposit
import com.qmgrjx.ledger.core.ui.components.NeuCard
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal sealed interface AssetAction {
    data class Register(val terms: TermDeposit?) : AssetAction
    data object Settle : AssetAction
    data class Dispose(val amount: Money, val targetId: Long?) : AssetAction
    data class Sync(val rows: List<WalletIncome>) : AssetAction
}

internal val AccountType.isPhysicalAsset get() = this == AccountType.FIXED_ASSET || this == AccountType.VALUABLE

internal fun Account.operationLabel() = when {
    type == AccountType.BANK -> if (deposit == null) "登记定期存款" else "管理定期存款"
    type.isPhysicalAsset -> "出售或报废"
    type == AccountType.E_WALLET -> "同步钱包收益"
    else -> null
}

@Composable
internal fun DepositSummary(terms: TermDeposit, currency: String, hidden: Boolean, today: LocalDate, manage: () -> Unit) {
    NeuCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("定期存款 · ${if (today >= terms.maturity) "已到期" else "存期内"}", style = MaterialTheme.typography.titleSmall)
            BillRow("本金", terms.principal.format(currency, hideAmount = hidden))
            BillRow("期限", "${terms.months} 个月 · ${terms.rate}%")
            BillRow("预计利息", terms.interest.format(currency, hideAmount = hidden))
            BillRow("到期日", terms.maturity.toString())
            TextButton(onClick = manage) { Text("管理定期存款") }
        }
    }
}

@Composable
private fun Entry(label: String, value: String, change: (String) -> Unit) {
    OutlinedTextField(value, change, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth())
}

@Composable
internal fun AssetActionDialog(
    account: Account,
    state: AccountDetailUiState,
    today: LocalDate,
    onDismiss: () -> Unit,
    onApply: (AssetAction) -> Unit,
) {
    var amount by remember { mutableStateOf("") }
    var start by remember { mutableStateOf(today.toString()) }
    var months by remember { mutableStateOf("12") }
    var rate by remember { mutableStateOf("") }
    var target by remember { mutableStateOf<Long?>(null) }
    var cancel by remember { mutableStateOf(false) }
    var rows by remember { mutableStateOf(emptyList<WalletIncome>()) }
    val currency = account.currencyCode
    val money = Money.parse(amount).takeIf { amount.matches(Regex("""[0-9]{1,15}(\.[0-9]{1,4})?""")) }
    val existing = account.deposit
    val terms = if (account.type == AccountType.BANK && existing == null && money != null) {
        runCatching { TermDeposit(money, LocalDate.parse(start), months.toInt(), rate) }.getOrNull()
    } else null
    val action = when {
        account.type == AccountType.E_WALLET -> AssetAction.Sync(rows).takeIf { rows.isNotEmpty() }
        account.type.isPhysicalAsset -> money?.takeIf { it.isZero || target != null }
            ?.let { price -> AssetAction.Dispose(price, if (price.isPositive) target else null) }
        cancel -> AssetAction.Register(null)
        existing != null -> AssetAction.Settle.takeIf { today >= existing.maturity }
        terms != null && terms.start <= today && terms.principal <= account.balance -> AssetAction.Register(terms)
        else -> null
    }
    val confirm = when {
        account.type == AccountType.E_WALLET -> "确认同步"
        account.type.isPhysicalAsset -> if (money?.isZero == true) "确认报废" else "确认出售"
        cancel -> "确认取消登记"
        existing != null -> "结算利息"
        else -> "登记"
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(account.operationLabel().orEmpty()) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${account.name} · $currency", style = MaterialTheme.typography.titleSmall)
                when {
                    account.type == AccountType.E_WALLET -> WalletFile(rows, state.hideAmounts, currency) { rows = it }
                    account.type.isPhysicalAsset -> {
                        Text("出售后将估值调整为成交价，回款按转账记录，资产归档。报废请填 0。确认后不能重复处置。")
                        Entry("实际回款", amount) { amount = it }
                        if (money?.isPositive == true) {
                            Text("回款账户")
                            val eligible = state.pickerAccounts.filter {
                                it.currencyCode == currency && it.scopeLedgerId == account.scopeLedgerId &&
                                    it.type in setOf(AccountType.CASH, AccountType.BANK, AccountType.E_WALLET)
                            }
                            if (eligible.isEmpty()) Text("请先添加同币种的现金、储蓄卡或钱包账户")
                            for (cash in eligible) {
                                TextButton(onClick = { target = cash.id }) {
                                    RadioButton(selected = target == cash.id, onClick = null)
                                    Text(cash.name)
                                }
                            }
                        }
                    }
                    existing != null -> {
                        Text("${existing.start} 至 ${existing.maturity} · 年利率 ${existing.rate}%")
                        BillRow("利息", existing.interest.format(currency, hideAmount = state.hideAmounts))
                        Text(when {
                            cancel -> "只移除登记，不改变余额，也不计息。"
                            today < existing.maturity -> "到期后可结算，未到期不入账。"
                            else -> "确认后只将利息计入本卡收入，本金仍留在本卡。"
                        })
                        TextButton(onClick = { cancel = !cancel }) { Text(if (cancel) "返回" else "取消定期登记") }
                    }
                    else -> {
                        Text("本金已包含在当前余额中，登记不重复入账。每张储蓄卡可登记一笔，按月单利计算。")
                        Entry("本金", amount) { amount = it }
                        Entry("起存日 YYYY-MM-DD", start) { start = it }
                        Entry("期限（月）", months) { months = it }
                        Entry("年利率（%）", rate) { rate = it }
                        if (terms != null) {
                            BillRow("到期日", terms.maturity.toString())
                            BillRow("预计利息", terms.interest.format(currency, hideAmount = state.hideAmounts))
                            if (action == null) Text("起存日不能晚于今天，本金不能超过当前余额。")
                        } else if (amount.isNotBlank() && rate.isNotBlank()) Text("请检查金额、日期、期限和年利率。")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = action != null, onClick = { action?.let(onApply) }) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}

@Composable
private fun WalletFile(rows: List<WalletIncome>, hidden: Boolean, currency: String, update: (List<WalletIncome>) -> Unit) {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            update(emptyList())
            error = null
            loading = true
            try {
                update(withContext(Dispatchers.IO) {
                    val bytes = ByteArray(128 * 1024 + 1)
                    var size = 0
                    checkNotNull(resolver.openInputStream(uri)).use { input ->
                        while (size < bytes.size) {
                            val read = input.read(bytes, size, bytes.size - size)
                            if (read < 0) break
                            size += read
                        }
                    }
                    require(size < bytes.size) { "文件过大，请分批同步" }
                    WalletIncome.parse(bytes.decodeToString(endIndex = size, throwOnInvalidSequence = true)).also { list ->
                        list.fold(Money.ZERO) { sum, row -> sum + row.amount }
                    }
                })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "读取失败，请检查文件"
            } finally {
                loading = false
            }
        }
    }
    Text("选择 UTF-8 CSV 文件，每批最多 500 行。首行及示例")
    Text("流水号,日期,收益\nA001,2026-01-01,1.25")
    Text("仅同步本钱包的正收益。重复流水号跳过，历史金额或日期冲突时整批取消。")
    TextButton(enabled = !loading, onClick = { picker.launch(arrayOf("*/*")) }) { Text("选择收益文件") }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    if (rows.isNotEmpty()) {
        val total = rows.fold(Money.ZERO) { sum, row -> sum + row.amount }
        BillRow("文件合计（去重前）", total.format(currency, hideAmount = hidden))
        Text("${rows.size} 笔 · ${rows.minOf { it.day }} 至 ${rows.maxOf { it.day }}")
    }
}

@Composable
internal fun AccountValueDialog(account: Account, hidden: Boolean, dismiss: () -> Unit, apply: (Money) -> Unit) {
    val physical = account.type.isPhysicalAsset
    var input by rememberSaveable(account.id, account.balance.scaled, hidden) {
        mutableStateOf(if (hidden) "" else account.balance.toBigDecimal().toPlainString())
    }
    val amount = Money.parse(input)?.takeUnless { physical && it.isNegative }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(if (physical) "更新估值" else "余额校准") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (physical) "估值差额会写入今天的流水，不计入日常收支。" else "系统会生成一笔余额校准流水，记录差额。",
                    style = MaterialTheme.typography.bodySmall,
                )
                Entry((if (physical) "当前估值" else "实际余额") + " (${account.currencyCode})", input) { input = it }
            }
        },
        confirmButton = {
            TextButton(enabled = amount != null && amount != account.balance, onClick = {
                amount?.let(apply)
                dismiss()
            }) { Text(if (physical) "确认更新" else "确认校准") }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text("取消") } },
    )
}
