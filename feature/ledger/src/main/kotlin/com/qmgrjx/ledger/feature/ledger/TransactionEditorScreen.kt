package com.qmgrjx.ledger.feature.ledger

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.qmgrjx.ledger.core.model.CurrencyCatalog
import com.qmgrjx.ledger.core.model.FlowType
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.TransactionType
import com.qmgrjx.ledger.core.ui.calculator.CalculatorKeypad
import com.qmgrjx.ledger.core.ui.components.IconRegistry
import com.qmgrjx.ledger.core.ui.theme.LocalFinanceColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TransactionEditorScreen(
    transactionId: Long?,
    onDismiss: () -> Unit,
    viewModel: TransactionEditorViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val financeColors = LocalFinanceColors.current

    var showCurrencyMenu by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showDetailsExpanded by remember { mutableStateOf(false) }
    var showAddTagDialog by remember { mutableStateOf(false) }
    var newTagInput by remember { mutableStateOf("") }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showRefundDialog by remember { mutableStateOf(false) }
    var refundAmountInput by remember { mutableStateOf("") }
    var refundNoteInput by remember { mutableStateOf("") }

    LaunchedEffect(transactionId) {
        viewModel.load(transactionId)
    }
    LaunchedEffect(state.savedSuccessfully) {
        if (state.savedSuccessfully) onDismiss()
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            viewModel.updateReceiptUri(uri.toString())
        }
    }

    val amountTint = when (state.type) {
        TransactionType.EXPENSE -> financeColors.expense
        TransactionType.INCOME -> financeColors.income
        else -> financeColors.transfer
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "关闭")
                    }
                },
                title = {
                    val types = listOf(
                        TransactionType.EXPENSE to "支出",
                        TransactionType.INCOME to "收入",
                        TransactionType.TRANSFER to "转账",
                    )
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth(0.92f)) {
                        types.forEachIndexed { idx, (type, label) ->
                            SegmentedButton(
                                selected = state.type == type,
                                onClick = { viewModel.selectType(type) },
                                shape = SegmentedButtonDefaults.itemShape(idx, types.size),
                            ) {
                                Text(label)
                            }
                        }
                    }
                },
                actions = {
                    if (state.editingId > 0L && state.type == TransactionType.EXPENSE) {
                        TextButton(onClick = {
                            refundAmountInput = state.expression
                            refundNoteInput = ""
                            showRefundDialog = true
                        }) {
                            Text("退款")
                        }
                    }
                    if (state.editingId > 0L) {
                        IconButton(onClick = { showDeleteConfirm = true }) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "删除",
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                },
            )
        },
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                CalculatorKeypad(
                    expression = state.expression,
                    onExpressionChange = viewModel::updateExpression,
                    onConfirm = viewModel::save,
                    confirmLabel = if (state.editingId > 0L) "更新" else "保存",
                )
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Amount Display & Currency Selector
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Box {
                            Surface(
                                onClick = { showCurrencyMenu = true },
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                            ) {
                                Text(
                                    text = "${state.originalCurrency} ${CurrencyCatalog.symbolOf(state.originalCurrency)}",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                            }
                            DropdownMenu(
                                expanded = showCurrencyMenu,
                                onDismissRequest = { showCurrencyMenu = false },
                            ) {
                                CurrencyCatalog.supported.forEach { cur ->
                                    DropdownMenuItem(
                                        text = { Text("${cur.code} · ${cur.nameZh} (${cur.symbol})") },
                                        onClick = {
                                            viewModel.selectCurrency(cur.code)
                                            showCurrencyMenu = false
                                        },
                                    )
                                }
                            }
                        }

                        Text(
                            text = state.expression.ifEmpty { "0.00" },
                            style = MaterialTheme.typography.displaySmall,
                            color = amountTint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    if (state.isCrossCurrency) {
                        Spacer(Modifier.height(10.dp))
                        val accCur = state.activeAccount?.currencyCode.orEmpty()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = state.exchangeRateInput,
                                onValueChange = viewModel::updateExchangeRate,
                                label = { Text("汇率 (1 ${state.originalCurrency} → $accCur)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "账户入账",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = state.computedAccountAmount?.format(accCur) ?: "--",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }

                    state.errorMessage?.let { err ->
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = err,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }

            // Account selection
            if (state.type == TransactionType.TRANSFER) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("转出账户", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    AccountChipRow(
                        accounts = state.availableAccounts,
                        selectedId = state.selectedAccountId,
                        onSelect = viewModel::selectAccount,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("转入账户", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    AccountChipRow(
                        accounts = state.availableAccounts.filter { it.id != state.selectedAccountId },
                        selectedId = state.selectedTargetAccountId,
                        onSelect = viewModel::selectTargetAccount,
                    )
                    OutlinedTextField(
                        value = state.feeExpression,
                        onValueChange = viewModel::updateFeeExpression,
                        label = { Text("手续费（可选）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("资金账户", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    AccountChipRow(
                        accounts = state.availableAccounts,
                        selectedId = state.selectedAccountId,
                        onSelect = viewModel::selectAccount,
                    )
                }

                // 2-level Category Picker
                val flow = if (state.type == TransactionType.INCOME) FlowType.INCOME else FlowType.EXPENSE
                val flowCats = remember(state.allCategories, flow) {
                    state.allCategories.filter { it.flowType == flow }
                }
                val rootCats = remember(flowCats) { flowCats.filter { it.parentId == null } }
                val childCats = remember(flowCats, state.selectedRootCategoryId) {
                    flowCats.filter { it.parentId != null && it.parentId == state.selectedRootCategoryId }
                }

                Text("分类", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    rootCats.forEach { cat ->
                        val isRootSelected = state.selectedRootCategoryId == cat.id
                        val catColor = Color(cat.colorArgb)
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .width(64.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (isRootSelected) catColor.copy(alpha = 0.16f)
                                    else Color.Transparent,
                                )
                                .border(
                                    width = if (isRootSelected) 1.5.dp else 0.dp,
                                    color = if (isRootSelected) catColor else Color.Transparent,
                                    shape = RoundedCornerShape(14.dp),
                                )
                                .clickable { viewModel.selectCategory(cat.id) }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(catColor.copy(alpha = if (isRootSelected) 0.25f else 0.12f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = IconRegistry.resolve(cat.icon),
                                    contentDescription = cat.name,
                                    tint = catColor,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = cat.name,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                if (childCats.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        childCats.forEach { sub ->
                            FilterChip(
                                selected = state.selectedCategoryId == sub.id,
                                onClick = { viewModel.selectCategory(sub.id) },
                                label = { Text(sub.name) },
                            )
                        }
                    }
                }
            }

            // Date + Note + Photo + Details Toggle
            val dateFormatted = remember(state.occurredAtEpochMs) {
                Instant.ofEpochMilli(state.occurredAtEpochMs)
                    .atZone(ZoneId.systemDefault())
                    .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = false,
                    onClick = { showDatePicker = true },
                    leadingIcon = { Icon(Icons.Rounded.CalendarToday, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text(dateFormatted) },
                )
                if (state.type == TransactionType.EXPENSE) {
                    FilterChip(
                        selected = state.isReimbursable,
                        onClick = viewModel::toggleReimbursable,
                        label = { Text(if (state.isReimbursable) "待报销 ✓" else "标记报销") },
                    )
                }
                FilterChip(
                    selected = state.receiptUri != null,
                    onClick = {
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    leadingIcon = { Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text(if (state.receiptUri != null) "已附凭证" else "凭证图") },
                )
                FilterChip(
                    selected = showDetailsExpanded,
                    onClick = { showDetailsExpanded = !showDetailsExpanded },
                    label = { Text(if (showDetailsExpanded) "收起扩展" else "商家/标签") },
                )
            }

            OutlinedTextField(
                value = state.note,
                onValueChange = viewModel::updateNote,
                placeholder = { Text("添加备注...") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            if (state.receiptUri != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    AsyncImage(
                        model = state.receiptUri,
                        contentDescription = "凭证照片",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(64.dp)
                            .clip(RoundedCornerShape(12.dp)),
                    )
                    TextButton(onClick = { viewModel.updateReceiptUri(null) }) {
                        Text("移除凭证")
                    }
                }
            }

            if (showDetailsExpanded) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = state.merchant,
                        onValueChange = viewModel::updateMerchant,
                        label = { Text("商家") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = state.member,
                        onValueChange = viewModel::updateMember,
                        label = { Text("成员") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                OutlinedTextField(
                    value = state.project,
                    onValueChange = viewModel::updateProject,
                    label = { Text("项目（如：日本游 / 装修）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Text("标签", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val allTagNames = (state.allTags.map { it.name } + state.selectedTags).distinct()
                    allTagNames.forEach { tag ->
                        FilterChip(
                            selected = tag in state.selectedTags,
                            onClick = { viewModel.toggleTag(tag) },
                            label = { Text("#$tag") },
                        )
                    }
                    FilterChip(
                        selected = false,
                        onClick = { showAddTagDialog = true },
                        leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("新标签") },
                    )
                }
            }
        }
    }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = state.occurredAtEpochMs)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { picked ->
                        val oldTime = Instant.ofEpochMilli(state.occurredAtEpochMs)
                            .atZone(ZoneId.systemDefault()).toLocalTime()
                        val newDate = Instant.ofEpochMilli(picked).atZone(ZoneId.of("UTC")).toLocalDate()
                        val merged = newDate.atTime(oldTime).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                        viewModel.updateOccurredAt(merged)
                    }
                    showDatePicker = false
                }) { Text("确定") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("取消") }
            },
        ) {
            DatePicker(state = datePickerState)
        }
    }

    if (showAddTagDialog) {
        AlertDialog(
            onDismissRequest = { showAddTagDialog = false },
            title = { Text("新增标签") },
            text = {
                OutlinedTextField(
                    value = newTagInput,
                    onValueChange = { newTagInput = it },
                    placeholder = { Text("例如：出差、咖啡、聚餐") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.toggleTag(newTagInput)
                    newTagInput = ""
                    showAddTagDialog = false
                }) { Text("添加") }
            },
            dismissButton = {
                TextButton(onClick = { showAddTagDialog = false }) { Text("取消") }
            },
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("确认删除这笔记录？") },
            text = { Text("删除后将自动回滚对应账户余额，此操作不可撤销。") },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    viewModel.delete()
                }) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("取消") }
            },
        )
    }

    if (showRefundDialog) {
        AlertDialog(
            onDismissRequest = { showRefundDialog = false },
            title = { Text("发起消费退款") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "退款将原路退回至原支付账户，并自动冲减本月对应分类支出。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = refundAmountInput,
                        onValueChange = { refundAmountInput = it },
                        label = { Text("退款金额 (${state.originalCurrency})") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = refundNoteInput,
                        onValueChange = { refundNoteInput = it },
                        label = { Text("退款备注（可选）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val amt = Money.parse(refundAmountInput)
                    if (amt != null && amt.isPositive) {
                        showRefundDialog = false
                        viewModel.postRefund(amt, refundNoteInput)
                    }
                }) { Text("确认退款") }
            },
            dismissButton = {
                TextButton(onClick = { showRefundDialog = false }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun AccountChipRow(
    accounts: List<com.qmgrjx.ledger.core.model.Account>,
    selectedId: Long?,
    onSelect: (Long) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        accounts.forEach { acc ->
            FilterChip(
                selected = acc.id == selectedId,
                onClick = { onSelect(acc.id) },
                leadingIcon = {
                    Icon(
                        imageVector = IconRegistry.resolve(acc.icon),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
                label = { Text("${acc.name} (${acc.currencyCode})") },
            )
        }
    }
}
