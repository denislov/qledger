package com.qmgrjx.ledger.feature.assets

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.qmgrjx.ledger.core.domain.AccountReconciliation
import com.qmgrjx.ledger.core.model.Money
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.UUID

@Composable
internal fun AccountReconciliationDialog(
    currency: String,
    hideAmounts: Boolean,
    onDismiss: () -> Unit,
    onPreview: suspend (Money, Long?, ZoneId) -> AccountReconciliation,
    onConfirm: suspend (AccountReconciliation, String) -> Long?,
) {
    val zone = remember { ZoneId.systemDefault() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var current by rememberSaveable { mutableStateOf(true) }
    var time by rememberSaveable { mutableStateOf(LocalDateTime.now(zone).format(DISPLAY_TIME)) }
    var bank by rememberSaveable { mutableStateOf("") }
    val requestId = rememberSaveable { UUID.randomUUID().toString() }
    var preview by remember { mutableStateOf<AccountReconciliation?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val result = preview

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(if (result == null) "流水对账" else "核对余额差额") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (result == null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(current, { current = true }, { Text("当前") }, enabled = !busy)
                        FilterChip(!current, { current = false }, { Text("指定时点") }, enabled = !busy)
                    }
                    if (!current) {
                        OutlinedTextField(time, { time = it }, singleLine = true, enabled = !busy,
                            label = { Text("当地时间") }, supportingText = { Text("YYYY-MM-DD HH:mm:ss · ${zone.id}") },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    OutlinedTextField(bank, { bank = it }, singleLine = true, enabled = !busy,
                        label = { Text("银行余额（$currency）") }, modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Text(Instant.ofEpochMilli(result.cutoffMs).atZone(result.zone).format(DISPLAY_TIME))
                    Text("银行余额 ${result.bankBalance.format(currency, hideAmount = hideAmounts)}")
                    Text("账面余额 ${result.bookBalance.format(currency, hideAmount = hideAmounts)}")
                    Text("差额 ${result.difference.format(currency, showSign = true, hideAmount = hideAmounts)}")
                    Text(
                        if (result.difference.isZero) "余额一致。" else "确认后将在该时点记一笔差额校准。",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && bank.isNotBlank(), onClick = {
                if (result?.difference?.isZero == true) {
                    onDismiss()
                } else {
                    busy = true
                    error = null
                    scope.launch {
                        try {
                            if (result == null) {
                                val amount = requireNotNull(Money.parse(bank)) { "请输入有效的银行余额" }
                                preview = onPreview(amount, if (current) null else reconciliationCutoff(time, zone), zone)
                            } else {
                                onConfirm(result, requestId)
                                Toast.makeText(context, "差额校准已入账", Toast.LENGTH_SHORT).show()
                                onDismiss()
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            error = failure.message ?: "暂时无法完成对账"
                        } finally {
                            busy = false
                        }
                    }
                }
            }) { Text(if (result == null) "预览差额" else if (result.difference.isZero) "完成" else "确认校准") }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = {
                if (result == null) onDismiss() else {
                    preview = null
                    error = null
                }
            }) { Text(if (result == null) "取消" else "返回修改") }
        },
    )
}

private val DISPLAY_TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss")
private val CUTOFF_INPUT = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm[:ss]").withResolverStyle(ResolverStyle.STRICT)

internal fun reconciliationCutoff(value: String, zone: ZoneId): Long {
    val time = runCatching { LocalDateTime.parse(value.trim(), CUTOFF_INPUT) }
        .getOrElse { throw IllegalArgumentException("请输入有效的日期和当地时间") }
    val offset = zone.rules.getValidOffsets(time).singleOrNull()
    requireNotNull(offset) { "该当地时间因时区切换而不明确，请选择其他时点" }
    return time.toInstant(offset).toEpochMilli()
}
