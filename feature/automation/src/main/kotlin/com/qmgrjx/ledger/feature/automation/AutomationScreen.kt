package com.qmgrjx.ledger.feature.automation

import android.content.Intent
import android.provider.Settings
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.qmgrjx.ledger.core.capture.accessibility.PaymentAccessibilityService
import com.qmgrjx.ledger.core.capture.privileged.PrivilegedMode
import com.qmgrjx.ledger.core.capture.privileged.ShizukuStatus
import com.qmgrjx.ledger.core.model.FlowType
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.WebDavConfig
import com.qmgrjx.ledger.core.ui.theme.LocalFinanceColors
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutomationScreen(
    onBack: () -> Unit,
    initialTab: Int = 0,
    modifier: Modifier = Modifier,
    viewModel: AutomationViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var activeTab by remember { mutableStateOf(initialTab) } // 0=AI/草稿, 1=账单导入导出, 2=自动捕获规则, 3=WebDAV加密同步
    var aiPrompt by remember { mutableStateOf("") }
    var showAiConfigDialog by remember { mutableStateOf(false) }
    var showNewRuleDialog by remember { mutableStateOf(false) }
    var localEncPassphrase by remember { mutableStateOf("qledger-2026") }

    val isAccessibilityEnabled = remember(activeTab) {
        PaymentAccessibilityService.isServiceEnabled(context)
    }

    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessage()
        }
    }

    val voiceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!spoken.isNullOrBlank()) {
            aiPrompt = spoken
            viewModel.parseWithAiText(spoken)
        }
    }

    val receiptPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            if (bytes != null) viewModel.parseReceiptImageBytes(bytes)
        }
    }

    val billFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            val name = uri.lastPathSegment ?: "statement.csv"
            if (bytes != null) viewModel.previewBillFile(bytes, name)
        }
    }

    val csvExporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val bytes = viewModel.exportCsvBytes()
                context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                snackbarHostState.showSnackbar("已导出标准 CSV 账单")
            }
        }
    }

    val jsonExporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val bytes = viewModel.exportJsonBytes()
                context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                snackbarHostState.showSnackbar("已导出标准 JSON 账单")
            }
        }
    }

    val localEncExporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val bytes = viewModel.exportLocalEncrypted(localEncPassphrase)
                context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                snackbarHostState.showSnackbar("已导出本地 AES-256 加密备份")
            }
        }
    }

    val localEncImporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            if (bytes != null) viewModel.importLocalEncrypted(bytes, localEncPassphrase)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                    }
                },
                title = { Text("自动化与加密同步中心", fontWeight = FontWeight.SemiBold) },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (state.isBusy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = activeTab == 0,
                    onClick = { activeTab = 0 },
                    label = { Text("AI 与草稿 (${state.pendingDrafts.size})") },
                )
                FilterChip(
                    selected = activeTab == 1,
                    onClick = { activeTab = 1 },
                    label = { Text("账单导入导出") },
                )
                FilterChip(
                    selected = activeTab == 2,
                    onClick = { activeTab = 2 },
                    label = { Text("无障碍与规则") },
                )
                FilterChip(
                    selected = activeTab == 3,
                    onClick = { activeTab = 3 },
                    label = { Text("WebDAV 加密同步") },
                )
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (activeTab) {
                    // TAB 0: AI BYOK & Pending Drafts
                    0 -> {
                        item(key = "ai_card") {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(18.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            ) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                            Spacer(Modifier.width(6.dp))
                                            Text("AI 一句话 / 语音 / OCR 记账", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                        }
                                        TextButton(onClick = { showAiConfigDialog = true }) {
                                            Text(if (state.aiConfig.isConfigured) "已配置" else "配置 Key")
                                        }
                                    }

                                    OutlinedTextField(
                                        value = aiPrompt,
                                        onValueChange = { aiPrompt = it },
                                        placeholder = { Text("例如：中午在星巴克买咖啡38元，晚上打车26元用支付宝") },
                                        minLines = 2,
                                        modifier = Modifier.fillMaxWidth(),
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        FilledTonalButton(
                                            onClick = {
                                                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.CHINA.toLanguageTag())
                                                    putExtra(RecognizerIntent.EXTRA_PROMPT, "请说出记账内容...")
                                                }
                                                runCatching { voiceLauncher.launch(intent) }
                                                    .onFailure {
                                                        scope.launch { snackbarHostState.showSnackbar("设备未安装语音识别服务，可直接文字输入") }
                                                    }
                                            },
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("语音")
                                        }
                                        FilledTonalButton(
                                            onClick = {
                                                receiptPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                            },
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("小票", maxLines = 1)
                                        }
                                        Button(
                                            enabled = aiPrompt.isNotBlank() && !state.isBusy,
                                            onClick = { viewModel.parseWithAiText(aiPrompt) },
                                            modifier = Modifier.weight(1.2f),
                                        ) {
                                            Text("AI 解析", maxLines = 1)
                                        }
                                    }
                                }
                            }
                        }

                        item(key = "drafts_header") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("待确认自动记账草稿", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                if (state.pendingDrafts.isNotEmpty()) {
                                    TextButton(onClick = viewModel::confirmAllDrafts) { Text("全部确认入账") }
                                }
                            }
                        }

                        if (state.pendingDrafts.isEmpty()) {
                            item(key = "empty_drafts") {
                                Text(
                                    text = "暂无待确认草稿。可通过上方 AI 解析，或在「无障碍与规则」页测试支付自动捕获。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        } else {
                            items(state.pendingDrafts, key = { it.id }) { draft ->
                                val financeColors = LocalFinanceColors.current
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(16.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${draft.suggestedCategoryName} · ${draft.merchant.ifBlank { draft.note.ifBlank { draft.source.name } }}",
                                                style = MaterialTheme.typography.bodyLarge,
                                                fontWeight = FontWeight.Medium,
                                            )
                                            Text(
                                                text = "${draft.suggestedAccountName} · 来源 ${draft.source.name}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Text(
                                            text = draft.amount.format(draft.currencyCode),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = financeColors.expense,
                                        )
                                        IconButton(onClick = { viewModel.confirmDraft(draft.id) }) {
                                            Icon(Icons.Rounded.Check, contentDescription = "确认入账", tint = financeColors.income)
                                        }
                                        IconButton(onClick = { viewModel.dismissDraft(draft.id) }) {
                                            Icon(Icons.Rounded.Close, contentDescription = "忽略")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // TAB 1: Bill Import / Export
                    1 -> {
                        item(key = "bill_import_card") {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(18.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            ) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("微信 / 支付宝 / 银行账单导入", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        text = "原生支持 .csv（自动识别 UTF-8 / GB18030）与 .xlsx 表格文件，导入时自动执行规则匹配与交易单号/时间窗口去重。",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Button(
                                        onClick = { billFilePicker.launch(arrayOf("*/*")) },
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Icon(Icons.Rounded.FileUpload, contentDescription = null)
                                        Spacer(Modifier.width(6.dp))
                                        Text("选择 CSV / XLSX 账单文件")
                                    }

                                    state.importPreview?.let { preview ->
                                        HorizontalDivider()
                                        Text(
                                            text = "识别为：${preview.formatLabel}（共 ${preview.drafts.size} 条有效记录，跳过 ${preview.skippedRows} 行）",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        preview.drafts.take(5).forEach { d ->
                                            Text(
                                                text = "• ${d.merchant.ifBlank { d.suggestedCategoryHint }} · ${Money(d.amountScaled).format(d.currencyCode)}",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Button(onClick = viewModel::commitBillPreview, modifier = Modifier.weight(1f)) {
                                                Text("确认去重导入")
                                            }
                                            OutlinedButton(onClick = viewModel::clearImportPreview, modifier = Modifier.weight(1f)) {
                                                Text("取消")
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        item(key = "bill_export_card") {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(18.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            ) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("标准数据导出（自由迁移）", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        FilledTonalButton(
                                            onClick = { csvExporter.launch("qledger_export.csv") },
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("导出 CSV")
                                        }
                                        FilledTonalButton(
                                            onClick = { jsonExporter.launch("qledger_export.json") },
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("导出 JSON")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // TAB 2: Accessibility & Rules & Phase 4 Shizuku Hook
                    2 -> {
                        item(key = "accessibility_card") {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(18.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            ) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("无障碍支付自动识别", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        text = "状态：${if (isAccessibilityEnabled) "已开启（监听微信/支付宝/云闪付支付完成页）" else "未开启"}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (isAccessibilityEnabled) LocalFinanceColors.current.income else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text("高置信度直接静默入账（免二次确认）", style = MaterialTheme.typography.bodyMedium)
                                        Switch(checked = state.autoCaptureSilent, onCheckedChange = viewModel::setAutoCaptureSilent)
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = {
                                                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                                            },
                                            modifier = Modifier.weight(1f),
                                        ) { Text("开启无障碍", maxLines = 1) }
                                        OutlinedButton(
                                            onClick = viewModel::simulateWeChatPaymentCapture,
                                            modifier = Modifier.weight(1f),
                                        ) { Text("模拟捕获测试", maxLines = 1) }
                                    }
                                }
                            }
                        }

                        item(key = "rules_card") {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(18.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            ) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text("自动分类/账户匹配规则", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                        IconButton(onClick = { showNewRuleDialog = true }) {
                                            Icon(Icons.Rounded.Add, contentDescription = "新增规则")
                                        }
                                    }
                                    if (state.rules.isEmpty()) {
                                        Text(
                                            text = "已内置常见中文商家语义识别（美团/瑞幸/滴滴/京东等），也可添加自定义正则规则优先覆盖。",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    } else {
                                        state.rules.forEach { rule ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(rule.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                                    Text("正则：${rule.keywordRegex}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                                Switch(checked = rule.isEnabled, onCheckedChange = { viewModel.toggleRule(rule, it) })
                                                IconButton(onClick = { viewModel.deleteRule(rule.id) }) {
                                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除")
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        item(key = "shizuku_privileged_card") {
                            val env = state.privilegedEnv
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(18.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            ) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text("Shizuku / Root 高权限自动记账", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                        TextButton(onClick = viewModel::probePrivilegedEnvironment) { Text("检测环境") }
                                    }
                                    Text(
                                        text = "通过高权限读取未脱敏系统通知（微信/支付宝/主流银行 App 与短信动账），免无障碍服务保活与系统卡顿。",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = "Shizuku：${env.shizukuStatus.displayNameZh} · Root：${if (env.hasRoot) "已获取" else "未检测到"} · 当前后端：${env.activeBackend}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (env.isReady) LocalFinanceColors.current.income else MaterialTheme.colorScheme.primary,
                                    )
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        PrivilegedMode.entries.forEach { mode ->
                                            FilterChip(
                                                selected = state.privilegedMode == mode,
                                                onClick = { viewModel.setPrivilegedMode(mode) },
                                                label = { Text(mode.displayNameZh) },
                                            )
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text("启用高权限通知采集", style = MaterialTheme.typography.bodyMedium)
                                        Switch(checked = state.privilegedEnabled, onCheckedChange = viewModel::setPrivilegedEnabled)
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (env.shizukuStatus == ShizukuStatus.PERMISSION_DENIED || env.shizukuStatus == ShizukuStatus.SERVICE_NOT_RUNNING) {
                                            FilledTonalButton(
                                                onClick = viewModel::requestShizukuPermission,
                                                modifier = Modifier.weight(1f),
                                            ) { Text("申请 Shizuku", maxLines = 1) }
                                        } else {
                                            Button(
                                                enabled = !state.isBusy,
                                                onClick = viewModel::scanPrivilegedNotificationsNow,
                                                modifier = Modifier.weight(1f),
                                            ) { Text("立即扫描通知", maxLines = 1) }
                                        }
                                        OutlinedButton(
                                            onClick = viewModel::simulatePrivilegedBankCapture,
                                            modifier = Modifier.weight(1f),
                                        ) { Text("模拟银行动账", maxLines = 1) }
                                    }
                                }
                            }
                        }
                    }

                    // TAB 3: WebDAV AES-256-GCM Encrypted Backup & Sync
                    3 -> {
                        item(key = "webdav_card") {
                            WebDavSyncCard(
                                initialConfig = state.webDavConfig,
                                remoteManifest = state.remoteManifest,
                                isBusy = state.isBusy,
                                onSave = viewModel::saveWebDavConfig,
                                onTest = viewModel::testWebDav,
                                onBackup = viewModel::backupToWebDav,
                                onFetchManifest = viewModel::fetchRemoteManifest,
                                onRestore = viewModel::restoreFromWebDav,
                            )
                        }
                        item(key = "local_encrypted_card") {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(18.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            ) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("本地端到端加密换机备份（.enc）", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    OutlinedTextField(
                                        value = localEncPassphrase,
                                        onValueChange = { localEncPassphrase = it },
                                        label = { Text("本地加密口令（AES-256-GCM）") },
                                        visualTransformation = PasswordVisualTransformation(),
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FilledTonalButton(
                                            enabled = localEncPassphrase.length >= 4,
                                            onClick = { localEncExporter.launch("qledger_backup.enc") },
                                            modifier = Modifier.weight(1f),
                                        ) { Text("导出 .enc") }
                                        OutlinedButton(
                                            enabled = localEncPassphrase.length >= 4,
                                            onClick = { localEncImporter.launch(arrayOf("*/*")) },
                                            modifier = Modifier.weight(1f),
                                        ) { Text("导入恢复") }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAiConfigDialog) {
        var baseUrl by remember(state.aiConfig) { mutableStateOf(state.aiConfig.baseUrl) }
        var apiKey by remember(state.aiConfig) { mutableStateOf(state.aiConfig.apiKey) }
        var model by remember(state.aiConfig) { mutableStateOf(state.aiConfig.model) }

        AlertDialog(
            onDismissRequest = { showAiConfigDialog = false },
            title = { Text("配置 AI BYOK（OpenAI 兼容协议）") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FilterChip(selected = false, onClick = { baseUrl = "https://api.deepseek.com/v1"; model = "deepseek-chat" }, label = { Text("DeepSeek") })
                        FilterChip(selected = false, onClick = { baseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1"; model = "qwen-plus" }, label = { Text("通义千问") })
                        FilterChip(selected = false, onClick = { baseUrl = "https://api.openai.com/v1"; model = "gpt-4o-mini" }, label = { Text("OpenAI") })
                    }
                    OutlinedTextField(value = baseUrl, onValueChange = { baseUrl = it }, label = { Text("Base URL") }, singleLine = true)
                    OutlinedTextField(value = apiKey, onValueChange = { apiKey = it }, label = { Text("API Key") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
                    OutlinedTextField(value = model, onValueChange = { model = it }, label = { Text("模型名称") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.saveAiConfig(baseUrl, apiKey, model)
                    showAiConfigDialog = false
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { showAiConfigDialog = false }) { Text("取消") } },
        )
    }

    if (showNewRuleDialog) {
        var name by remember { mutableStateOf("") }
        var regex by remember { mutableStateOf("") }
        var categoryId by remember { mutableStateOf(state.categories.firstOrNull { it.parentId == null && it.flowType == FlowType.EXPENSE }?.id) }
        var accountId by remember { mutableStateOf<Long?>(null) }

        AlertDialog(
            onDismissRequest = { showNewRuleDialog = false },
            title = { Text("新增自动匹配规则") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("规则名称（如：咖啡规则）") }, singleLine = true)
                    OutlinedTextField(value = regex, onValueChange = { regex = it }, label = { Text("商家/备注正则（如：瑞幸|星巴克|Manner）") }, singleLine = true)
                    Text("匹配后归类到：", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        state.categories.filter { it.parentId == null && it.flowType == FlowType.EXPENSE }.forEach { cat ->
                            FilterChip(selected = categoryId == cat.id, onClick = { categoryId = cat.id }, label = { Text(cat.name) })
                        }
                    }
                    Text("绑定账户（可选）：", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FilterChip(selected = accountId == null, onClick = { accountId = null }, label = { Text("不指定") })
                        state.accounts.filter { it.scopeLedgerId == null }.forEach { acc ->
                            FilterChip(selected = accountId == acc.id, onClick = { accountId = acc.id }, label = { Text(acc.name) })
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank() && regex.isNotBlank(),
                    onClick = {
                        viewModel.saveRule(name, regex, FlowType.EXPENSE, categoryId, accountId)
                        showNewRuleDialog = false
                    },
                ) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { showNewRuleDialog = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun WebDavSyncCard(
    initialConfig: WebDavConfig,
    remoteManifest: com.qmgrjx.ledger.core.model.BackupManifest?,
    isBusy: Boolean,
    onSave: (WebDavConfig) -> Unit,
    onTest: (WebDavConfig) -> Unit,
    onBackup: (WebDavConfig) -> Unit,
    onFetchManifest: (WebDavConfig) -> Unit,
    onRestore: (WebDavConfig) -> Unit,
) {
    var serverUrl by remember(initialConfig) { mutableStateOf(initialConfig.serverUrl) }
    var username by remember(initialConfig) { mutableStateOf(initialConfig.username) }
    var password by remember(initialConfig) { mutableStateOf(initialConfig.password) }
    var passphrase by remember(initialConfig) { mutableStateOf(initialConfig.encryptionPassphrase) }
    var folder by remember(initialConfig) { mutableStateOf(initialConfig.remoteFolder) }

    fun currentConfig() = WebDavConfig(serverUrl, username, password, passphrase, folder)

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("WebDAV 端到端加密同步", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                TextButton(onClick = { serverUrl = "https://dav.jianguoyun.com/dav/" }) {
                    Text("填坚果云地址")
                }
            }
            Text(
                text = "所有数据在上传前均使用 PBKDF2 + AES-256-GCM 本地加密，云端服务商无法读取任何明文财务数据。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(value = serverUrl, onValueChange = { serverUrl = it }, label = { Text("WebDAV 服务器地址") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = username, onValueChange = { username = it }, label = { Text("账号") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = folder, onValueChange = { folder = it }, label = { Text("远端目录") }, singleLine = true, modifier = Modifier.weight(0.7f))
            }
            OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text("WebDAV 应用密码") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = passphrase, onValueChange = { passphrase = it }, label = { Text("端到端加密主密码（至少 6 位，请牢记）") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(enabled = !isBusy, onClick = { onSave(currentConfig()) }, modifier = Modifier.weight(1f)) { Text("保存配置") }
                OutlinedButton(enabled = !isBusy, onClick = { onTest(currentConfig()) }, modifier = Modifier.weight(1f)) { Text("测试连接") }
                OutlinedButton(enabled = !isBusy, onClick = { onFetchManifest(currentConfig()) }, modifier = Modifier.weight(1f)) { Text("查云端") }
            }

            remoteManifest?.let { m ->
                val timeStr = Instant.ofEpochMilli(m.createdAtEpochMs)
                    .atZone(ZoneId.systemDefault())
                    .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
                Text(
                    text = "云端最新备份：$timeStr · 设备 ${m.deviceName} · ${m.transactionCount} 条流水 / ${m.accountCount} 个账户",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = !isBusy, onClick = { onBackup(currentConfig()) }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("加密上传")
                }
                FilledTonalButton(enabled = !isBusy, onClick = { onRestore(currentConfig()) }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("解密恢复")
                }
            }
        }
    }
}
