package com.qmgrjx.ledger.feature.ledger

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.rounded.Edit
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
import androidx.compose.ui.text.style.TextAlign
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
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TransactionEditorScreen(
    transactionId: Long?,
    onDismiss: () -> Unit,
    // Optional, and last, so every existing call site keeps working: opening the editor from a
    // particular account's page has to start on that account, not on whichever one sorts first.
    initialAccountId: Long? = null,
    viewModel: TransactionEditorViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val financeColors = LocalFinanceColors.current

    var showCurrencyMenu by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showMoreExpanded by rememberSaveable(transactionId) { mutableStateOf((transactionId ?: 0L) > 0L) }
    var showAddTagDialog by remember { mutableStateOf(false) }
    var newTagInput by remember { mutableStateOf("") }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showRefundDialog by remember { mutableStateOf(false) }
    var refundAmountInput by remember { mutableStateOf("") }
    var refundNoteInput by remember { mutableStateOf("") }

    val isEditing = state.editingId > 0L
    var formOpen by rememberSaveable(transactionId) { mutableStateOf(false) }
    val showDetail = (transactionId ?: 0L) > 0L && !formOpen

    LaunchedEffect(transactionId, initialAccountId) {
        viewModel.load(transactionId, initialAccountId)
    }
    LaunchedEffect(state.savedSuccessfully) {
        if (state.savedSuccessfully) onDismiss()
    }

    val reconciliation = state.reconciliation
    if (reconciliation != null) {
        Scaffold(topBar = {
            TopAppBar(title = { Text("对账记录") }, navigationIcon = {
                IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = "关闭") }
            })
        }) { padding ->
            Column(Modifier.padding(padding).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(Instant.ofEpochMilli(reconciliation.occurredAtEpochMs).atZone(ZoneId.systemDefault())
                    .format(DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss")))
                if (state.hideAmounts) {
                    Text("金额已隐藏")
                } else {
                    Text(reconciliation.note.substringAfter(" · ").replace(" · ", "\n"))
                }
            }
        }
        return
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

    val selectedCategoryName = remember(state.allCategories, state.selectedCategoryId) {
        state.allCategories.firstOrNull { it.id == state.selectedCategoryId }?.name
    }
    val selectedAccountName = state.activeAccount?.name

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "关闭")
                    }
                },
                title = {
                    Text(
                        text = if (showDetail) "账单详情" else if (isEditing) "修改这笔" else "记一笔",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                actions = {
                    // Deleting only makes sense for a record that already exists.
                    if (isEditing) {
                        IconButton(onClick = { showDeleteConfirm = true }) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "删除这笔记录",
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                },
            )
        },
        bottomBar = bar@{
            if (showDetail) {
                Button(
                    onClick = { formOpen = true },
                    enabled = isEditing,
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp).height(52.dp),
                ) {
                    Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("编辑账单")
                }
                return@bar
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                SaveHintRow(
                    isEditing = isEditing,
                    type = state.type,
                    categoryName = selectedCategoryName,
                    accountName = selectedAccountName,
                    targetAccountName = state.targetAccount?.name,
                )
                Spacer(Modifier.height(6.dp))
                CalculatorKeypad(
                    expression = state.expression,
                    onExpressionChange = viewModel::updateExpression,
                    onConfirm = viewModel::save,
                    confirmLabel = if (isEditing) "保存修改" else "保存这笔",
                )
            }
        },
    ) { innerPadding ->
        if (showDetail) {
            TransactionReceipt(state, Modifier.padding(innerPadding))
            return@Scaffold
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 1. Amount
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    val types = listOf(
                        TransactionType.EXPENSE to "支出",
                        TransactionType.INCOME to "收入",
                        TransactionType.TRANSFER to "转账",
                    )
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        types.forEachIndexed { idx, (type, label) ->
                            SegmentedButton(
                                selected = state.type == type,
                                onClick = { viewModel.selectType(type) },
                                shape = SegmentedButtonDefaults.itemShape(idx, types.size),
                            ) {
                                Text(label, maxLines = 1)
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    // Currency chip on its own line, amount on its own line: a long expression
                    // next to the chip squeezes into ellipsis at font_scale 1.3.
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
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
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "金额",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = state.expression.ifEmpty { "0.00" },
                        style = MaterialTheme.typography.displaySmall,
                        color = amountTint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.End,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    if (state.isCrossCurrency) {
                        Spacer(Modifier.height(10.dp))
                        val accCur = state.activeAccount?.currencyCode.orEmpty()
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            OutlinedTextField(
                                value = state.exchangeRateInput,
                                onValueChange = viewModel::updateExchangeRate,
                                label = { Text("汇率（1 ${state.originalCurrency} 换多少 $accCur）") },
                                singleLine = true,
                                modifier = Modifier.width(180.dp),
                            )
                            Column {
                                Text(
                                    text = "账户实际入账",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = state.computedAccountAmount?.format(accCur, hideAmount = state.hideAmounts) ?: "--",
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

                    Spacer(Modifier.height(10.dp))
                    DateRow(
                        occurredAtEpochMs = state.occurredAtEpochMs,
                        onClick = { showDatePicker = true },
                    )
                }
            }

            // 2. Category
            if (state.type != TransactionType.TRANSFER) {
                val flow = if (state.type == TransactionType.INCOME) FlowType.INCOME else FlowType.EXPENSE
                val flowCats = remember(state.allCategories, flow) {
                    state.allCategories.filter { it.flowType == flow }
                }
                val rootCats = remember(flowCats) { flowCats.filter { it.parentId == null } }
                val childCats = remember(flowCats, state.selectedRootCategoryId) {
                    flowCats.filter { it.parentId != null && it.parentId == state.selectedRootCategoryId }
                }

                SectionTitle("花在哪儿")
                if (rootCats.isEmpty()) {
                    Text(
                        text = "还没有分类，可以先存下这一笔，改天再调整。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        rootCats.forEach { cat ->
                            val isRootSelected = state.selectedRootCategoryId == cat.id
                            val catColor = Color(cat.colorArgb)
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .width(70.dp)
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
                                        contentDescription = null,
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
                }

                if (childCats.isNotEmpty()) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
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

            // 3. Account
            if (state.type == TransactionType.TRANSFER) {
                SectionTitle("从哪个账户转出")
                AccountChipRow(
                    accounts = state.availableAccounts,
                    selectedId = state.selectedAccountId,
                    onSelect = viewModel::selectAccount,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("转到哪个账户", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                AccountChipRow(
                    accounts = state.availableAccounts.filter { it.id != state.selectedAccountId },
                    selectedId = state.selectedTargetAccountId,
                    onSelect = viewModel::selectTargetAccount,
                )
                if (state.availableAccounts.size < 2) {
                    Text(
                        text = if (state.availableAccounts.isEmpty()) {
                            "还没有账户，先在「资产」里加一个吧。"
                        } else {
                            "转账需要至少两个账户，先在「资产」里再加一个吧。"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                SectionTitle("用哪个账户")
                AccountChipRow(
                    accounts = state.availableAccounts,
                    selectedId = state.selectedAccountId,
                    onSelect = viewModel::selectAccount,
                )
                if (state.availableAccounts.isEmpty()) {
                    Text(
                        text = "还没有账户，先在「资产」里加一个吧。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // 4. Show the saved merchant and note without requiring another tap.
            MoreSection(
                expanded = showMoreExpanded,
                onToggle = { showMoreExpanded = !showMoreExpanded },
                state = state,
                summary = buildMoreSummary(state),
            ) {
                OutlinedTextField(
                    value = state.note,
                    onValueChange = viewModel::updateNote,
                    placeholder = { Text("备注：这笔钱花在什么上") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (state.type == TransactionType.EXPENSE) {
                        FilterChip(
                            selected = state.isReimbursable,
                            onClick = viewModel::toggleReimbursable,
                            label = { Text(if (state.isReimbursable) "等公司报销" else "这笔记作待报销") },
                        )
                    }
                    if (state.receiptUri == null) {
                        FilterChip(
                            selected = false,
                            onClick = {
                                photoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                )
                            },
                            leadingIcon = {
                                Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = { Text("存一张凭证") },
                        )
                    }
                }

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
                        Column {
                            Text(
                                text = "已存一张凭证",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            TextButton(
                                onClick = { viewModel.updateReceiptUri(null) },
                                contentPadding = PaddingValues(0.dp),
                            ) {
                                Text("去掉这张凭证")
                            }
                        }
                    }
                }

                // Full-width fields stacked, not side by side: two 150dp boxes would clip their
                // hint text at font_scale 1.3 and leave a ragged right edge.
                OutlinedTextField(
                    value = state.merchant,
                    onValueChange = viewModel::updateMerchant,
                    label = { Text("商家") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = state.member,
                    onValueChange = viewModel::updateMember,
                    label = { Text("谁花的") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = state.project,
                    onValueChange = viewModel::updateProject,
                    label = { Text("归到哪个项目（如：装修、旅行）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (state.type == TransactionType.TRANSFER) {
                    OutlinedTextField(
                        value = state.feeExpression,
                        onValueChange = viewModel::updateFeeExpression,
                        label = { Text("手续费（没有可以留空）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                Text("标签", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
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

                if (isEditing && state.type == TransactionType.EXPENSE) {
                    Spacer(Modifier.height(4.dp))
                    TextButton(
                        onClick = {
                            refundAmountInput = state.expression
                            refundNoteInput = ""
                            showRefundDialog = true
                        },
                    ) {
                        Text("这笔退过钱？记一笔退款")
                    }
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
            text = { Text("删除后账户余额会一并还原，删除的记录找不回来。") },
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
            title = { Text("记一笔退款") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "退款会回到原来的付款账户，并自动少算这笔支出。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = refundAmountInput,
                        onValueChange = { refundAmountInput = it },
                        label = { Text("退回来多少钱（${state.originalCurrency}）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = refundNoteInput,
                        onValueChange = { refundNoteInput = it },
                        label = { Text("说明（可以不填）") },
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
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** One compact line instead of the old chip row: when it happened, and how to change it. */
@Composable
private fun DateRow(
    occurredAtEpochMs: Long,
    onClick: () -> Unit,
) {
    val label = remember(occurredAtEpochMs) {
        val zoned = Instant.ofEpochMilli(occurredAtEpochMs).atZone(ZoneId.systemDefault())
        val date = zoned.toLocalDate()
        val today = LocalDate.now()
        val dayWord = when (date) {
            today -> "今天"
            today.minusDays(1) -> "昨天"
            today.plusDays(1) -> "明天"
            else -> "${date.monthValue}月${date.dayOfMonth}日"
        }
        val week = date.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.CHINA)
        "$dayWord $week ${zoned.format(DateTimeFormatter.ofPattern("HH:mm"))}"
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.CalendarToday,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "改日期",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/** What the user gains by opening 更多: a one-line recap of everything already filled in. */
@Composable
private fun MoreSection(
    expanded: Boolean,
    onToggle: () -> Unit,
    state: TransactionEditorState,
    summary: String?,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(vertical = 4.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "更多（备注、凭证、标签…）",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                    )
                    if (!expanded && summary != null) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "收起" else "展开",
                    modifier = Modifier.size(20.dp),
                )
            }
            if (expanded) {
                Column(
                    modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    content()
                }
            }
        }
    }
}

private fun buildMoreSummary(state: TransactionEditorState): String? {
    val parts = buildList {
        if (state.note.isNotBlank()) add(state.note.trim())
        if (state.merchant.isNotBlank()) add(state.merchant.trim())
        if (state.member.isNotBlank()) add("@${state.member.trim()}")
        if (state.project.isNotBlank()) add(state.project.trim())
        if (state.isReimbursable) add("待报销")
        if (state.receiptUri != null) add("有凭证")
        if (state.selectedTags.isNotEmpty()) add("${state.selectedTags.size} 个标签")
    }
    return if (parts.isEmpty()) null else parts.joinToString(" · ")
}

/**
 * Names exactly what pressing save will do, so the primary action is never a mystery.
 */
@Composable
private fun SaveHintRow(
    isEditing: Boolean,
    type: TransactionType,
    categoryName: String?,
    accountName: String?,
    targetAccountName: String?,
) {
    val where = when (type) {
        TransactionType.TRANSFER -> buildString {
            append(accountName ?: "转出账户")
            append(" → ")
            append(targetAccountName ?: "转入账户")
        }
        else -> listOfNotNull(categoryName, accountName).joinToString(" · ")
    }
    val text = when {
        where.isBlank() -> if (isEditing) "改完点「保存修改」" else "选好分类和账户，再点「保存这笔」"
        isEditing -> "点「保存修改」，更新到：$where"
        else -> "点「保存这笔」，记入：$where"
    }

    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccountChipRow(
    accounts: List<com.qmgrjx.ledger.core.model.Account>,
    selectedId: Long?,
    onSelect: (Long) -> Unit,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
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
                label = { Text(acc.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            )
        }
    }
}
