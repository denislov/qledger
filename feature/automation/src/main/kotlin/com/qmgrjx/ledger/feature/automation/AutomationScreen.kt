package com.qmgrjx.ledger.feature.automation

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.provider.Settings
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoMode
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.qmgrjx.ledger.core.capture.accessibility.PaymentAccessibilityService
import com.qmgrjx.ledger.core.capture.CaptureFailureReason
import com.qmgrjx.ledger.core.capture.bill.BillImportCommitSummary
import com.qmgrjx.ledger.core.capture.bill.BillImportUnmatchedAccount
import com.qmgrjx.ledger.core.capture.bill.payerlessCost
import com.qmgrjx.ledger.core.capture.bill.payerlessGroups
import com.qmgrjx.ledger.core.capture.privileged.PrivilegedMode
import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.AccountType
import com.qmgrjx.ledger.core.model.AutomationBlock
import com.qmgrjx.ledger.core.model.AutomationLanding
import com.qmgrjx.ledger.core.model.AutomationSection
import com.qmgrjx.ledger.core.model.FlowType
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.PendingDraft
import com.qmgrjx.ledger.core.model.TransactionSource
import com.qmgrjx.ledger.core.model.TransactionType
import com.qmgrjx.ledger.core.model.WebDavConfig
import com.qmgrjx.ledger.core.ui.theme.LocalFinanceColors
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 自动记账.
 *
 * Four things a person can turn on here: let an AI write the record from a sentence, a voice note
 * or a receipt; import a statement; let payments be recorded as they happen; keep an encrypted
 * backup in their own cloud drive. Every card starts with one plain sentence about what the user
 * gets. Technical names never appear in body copy, card summaries or the main flow: they live
 * inside a 详情 block the user chooses to open, next to a sentence saying what that thing is and
 * why it is needed. Raw diagnostics sit there too, never inline.
 *
 * Entered two ways, and the difference is what the user asked for — see [AutomationLanding]. From
 * a settings row that names one job, the section chips are not drawn: the user picked that job, and
 * a row of three other jobs on top of it invites them to wander off it. The title then says which
 * job is on screen — the settings row's own words, not a re-labelling of the section, because two
 * rows can open the same section and each should see its own words back.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AutomationScreen(
    onBack: () -> Unit,
    landing: AutomationLanding = AutomationLanding.Sections,
    modifier: Modifier = Modifier,
    viewModel: AutomationViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    // 0 = 待确认 (AI 记账 + 待确认队列), 1 = 导入导出, 2 = 自动规则, 3 = 云端备份
    var activeTab by remember {
        mutableStateOf(
            when (landing) {
                AutomationLanding.Sections -> 0
                is AutomationLanding.FromSettings -> landing.entry.section.ordinal
            },
        )
    }
    /*
     * Whether the chips are drawn. Deliberately not a second piece of state: it is a property of
     * the request the screen was opened with, and it must not change while the screen is open.
     */
    val showsSectionChips = landing.showsSectionChips
    var aiPrompt by remember { mutableStateOf("") }
    var showAiConfigDialog by remember { mutableStateOf(false) }
    var showNewRuleDialog by remember { mutableStateOf(false) }
    var showRestoreConfirm by remember { mutableStateOf(false) }
    var pendingRestoreConfig by remember { mutableStateOf<WebDavConfig?>(null) }
    var localEncPassphrase by remember { mutableStateOf("") }

    var accessEnabled by remember {
        mutableStateOf(PaymentAccessibilityService.isServiceEnabled(context))
    }

    // Coming back from the system settings page or from Shizuku is the normal way these get
    // turned on, so re-read the real state every time the screen comes back to the front.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, activeTab) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                accessEnabled = PaymentAccessibilityService.isServiceEnabled(context)
                if (activeTab == 2) viewModel.probePrivilegedEnvironment()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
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
            val bytes = runCatching {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }.getOrNull()
            if (bytes != null) {
                viewModel.parseReceiptImageBytes(bytes)
            } else {
                scope.launch { snackbarHostState.showSnackbar("这张图片打不开，换一张再试") }
            }
        }
    }

    val billFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            val bytes = runCatching {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }.getOrNull()
            if (bytes != null) {
                viewModel.previewBillFile(bytes, displayNameOf(context, uri))
            } else {
                scope.launch { snackbarHostState.showSnackbar("这个文件打不开，换一个再试") }
            }
        }
    }

    val csvExporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val bytes = viewModel.exportCsvBytes()
                if (bytes == null) {
                    snackbarHostState.showSnackbar("导出没有完成，稍后再试一次")
                    return@launch
                }
                val ok = runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } != null
                }.getOrDefault(false)
                snackbarHostState.showSnackbar(
                    if (ok) "表格已保存到你选的位置" else "没能保存，换一个位置再试",
                )
            }
        }
    }

    val jsonExporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val bytes = viewModel.exportJsonBytes()
                if (bytes == null) {
                    snackbarHostState.showSnackbar("导出没有完成，稍后再试一次")
                    return@launch
                }
                val ok = runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } != null
                }.getOrDefault(false)
                snackbarHostState.showSnackbar(
                    if (ok) "备份数据已保存到你选的位置" else "没能保存，换一个位置再试",
                )
            }
        }
    }

    val localEncExporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val bytes = viewModel.exportLocalEncrypted(localEncPassphrase)
                if (bytes == null) {
                    snackbarHostState.showSnackbar("没能生成备份文件，稍后再试一次")
                    return@launch
                }
                val ok = runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } != null
                }.getOrDefault(false)
                snackbarHostState.showSnackbar(
                    if (ok) "备份文件已保存，记得记好这个密码" else "没能保存，换一个位置再试",
                )
            }
        }
    }

    val localEncImporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            val bytes = runCatching {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }.getOrNull()
            if (bytes != null) {
                viewModel.importLocalEncrypted(bytes, localEncPassphrase)
            } else {
                scope.launch { snackbarHostState.showSnackbar("这个备份文件打不开，换一个再试") }
            }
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
                title = {
                    /*
                     * Always the name of what is on screen. In the whole-area form that is the
                     * area's name; in the one-job form it is the job the user pressed — and it
                     * follows `activeTab`, because 「去开启自动记录」 on 待确认 moves to 自动规则 by
                     * itself, and a title still naming the row they came in through would then be
                     * pointing at a section they are no longer looking at.
                     */
                    Text(
                        text = landing.titleFor(AutomationSection.ofOrdinal(activeTab)),
                        fontWeight = FontWeight.SemiBold,
                    )
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (state.isBusy) {
                if (state.importProgress != null) {
                    LinearProgressIndicator(
                        progress = { state.importProgressFraction ?: 0f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }

            // Wrap instead of scrolling sideways: at a large font size the row simply gets taller.
            if (showsSectionChips) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(0.dp),
                ) {
                    TabChip(
                        icon = Icons.Rounded.TaskAlt,
                        label = if (state.pendingDrafts.isNotEmpty()) {
                            "待确认 ${state.pendingDrafts.size}"
                        } else {
                            "待确认"
                        },
                        selected = activeTab == 0,
                        onClick = { activeTab = 0 },
                    )
                    TabChip(
                        icon = Icons.Rounded.Description,
                        label = "导入导出",
                        selected = activeTab == 1,
                        onClick = { activeTab = 1 },
                    )
                    TabChip(
                        icon = Icons.Rounded.AutoMode,
                        label = "自动规则",
                        selected = activeTab == 2,
                        onClick = { activeTab = 2 },
                    )
                    TabChip(
                        icon = Icons.Rounded.CloudSync,
                        label = "云端备份",
                        selected = activeTab == 3,
                        onClick = { activeTab = 3 },
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (activeTab) {

                    // ---------- 0 · 待确认 ----------
                    0 -> {
                        item(key = "intro_drafts") {
                            IntroCard(
                                icon = Icons.Rounded.TaskAlt,
                                text = "自动认出来的账目先放在这里，你点确认才会真正记进账本。",
                            )
                        }

                        item(key = "ai_card") {
                            SectionCard(
                                icon = Icons.Rounded.AutoAwesome,
                                title = "AI 记账",
                                subtitle = "需要你自己准备一个 AI 服务的密钥",
                                trailing = {
                                    TextButton(onClick = { showAiConfigDialog = true }) {
                                        Text(if (state.isAiReady) "已设置" else "去设置")
                                    }
                                },
                            ) {
                                Text(
                                    text = "把「午饭 38，打车 26」说出来，帮你分成一条条账目。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )

                                OutlinedTextField(
                                    value = aiPrompt,
                                    onValueChange = { aiPrompt = it },
                                    placeholder = { Text("例如：中午在星巴克买咖啡38元，晚上打车26元用支付宝") },
                                    minLines = 2,
                                    modifier = Modifier.fillMaxWidth(),
                                )

                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    FilledTonalButton(
                                        onClick = {
                                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                                putExtra(
                                                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                                                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                                                )
                                                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN")
                                                putExtra(RecognizerIntent.EXTRA_PROMPT, "请说出记账内容")
                                            }
                                            runCatching { voiceLauncher.launch(intent) }
                                                .onFailure {
                                                    scope.launch {
                                                        snackbarHostState.showSnackbar(
                                                            "这台手机没有语音输入，直接打字也可以",
                                                        )
                                                    }
                                                }
                                        },
                                    ) {
                                        Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("语音")
                                    }
                                    FilledTonalButton(
                                        onClick = {
                                            receiptPicker.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                            )
                                        },
                                    ) {
                                        Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("拍小票")
                                    }
                                    Button(
                                        enabled = aiPrompt.isNotBlank() && !state.isBusy,
                                        onClick = { viewModel.parseWithAiText(aiPrompt) },
                                    ) {
                                        Text("帮我记下来")
                                    }
                                }

                                if (!state.isAiReady) {
                                    InlineHint(
                                        text = "还没填服务商和密钥，填好之后这些按钮才能用。",
                                        actionLabel = "去设置",
                                        onAction = { showAiConfigDialog = true },
                                    )
                                } else {
                                    Text(
                                        text = "服务密钥只保存在这台手机上，不会发给别人。",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }

                        item(key = "drafts_header") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "等你确认的账目",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = if (state.pendingDrafts.isEmpty()) {
                                            "自动识别到的记录会排在这里"
                                        } else {
                                            "共 ${state.pendingDrafts.size} 条，确认后才会算进收支"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (state.pendingDrafts.isNotEmpty()) {
                                    TextButton(
                                        enabled = !state.isBusy,
                                        onClick = viewModel::confirmAllDrafts,
                                    ) { Text("全部确认") }
                                }
                            }
                        }

                        if (state.pendingDrafts.isEmpty()) {
                            item(key = "empty_drafts") {
                                EmptyCard(
                                    icon = Icons.Rounded.TaskAlt,
                                    title = "现在没有要确认的账目",
                                    body = "等你用了自动识别、或者开启了下面的付款自动记录，新账目会出现在这里，先让你过一眼。",
                                    actionLabel = "去开启自动记录",
                                    onAction = { activeTab = 2 },
                                )
                            }
                        } else {
                            items(state.pendingDrafts, key = { it.id }) { draft ->
                                DraftCard(
                                    draft = draft,
                                    enabled = !state.isBusy,
                                    onConfirm = { viewModel.confirmDraft(draft.id) },
                                    onDismiss = { viewModel.dismissDraft(draft.id) },
                                )
                            }
                        }
                    }

                    // ---------- 1 · 导入导出 ----------
                    1 -> {
                        item(key = "intro_import") {
                            IntroCard(
                                icon = Icons.Rounded.Description,
                                text = "把别处的账单搬进来，也可以把账本导出留个底。",
                            )
                        }

                        item(key = "bill_import_card") {
                            SectionCard(
                                icon = Icons.Rounded.FileUpload,
                                title = "导入账单",
                                subtitle = "微信、支付宝、银行 App 里导出的对账单",
                            ) {
                                Text(
                                    text = "重复导入不会记两遍。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )

                                Disclosure(collapsedLabel = "能读哪些文件？点开看看") {
                                    Text(
                                        text = ".csv、.xlsx、.xls 都能读，一木导出的也认。",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }

                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Button(
                                        enabled = !state.isBusy,
                                        onClick = { billFilePicker.launch(arrayOf("*/*")) },
                                    ) {
                                        Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("选择账单文件")
                                    }
                                }

                                val preview = state.importPreview
                                if (preview == null) {
                                    InlineHint(
                                        text = "还没有选文件。选好后先给你看预览，确认才会记账。",
                                    )
                                } else {
                                    HorizontalDivider()
                                    Text(
                                        text = "从「${preview.formatLabel}」读到 ${preview.drafts.size} 条记录" +
                                            if (preview.skippedRows > 0) "，另有 ${preview.skippedRows} 行没看懂、已跳过" else "",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    if (preview.skippedDuplicateFeeRows > 0) {
                                        Text(
                                            text = "省了 ${preview.skippedDuplicateFeeRows} 条还款利息和转账手续费——" +
                                                "它们在上面的账单里已经记过一次，再记一遍会重复算钱。",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    /*
                                     * The preview card keeps this job until a commit produces a
                                     * result card that says the same thing more accurately. After a
                                     * partial import the preview stays on screen, so without this
                                     * gate a 788-row import with 786 failures drew two versions of
                                     * "the other sheet is missing" a few lines apart.
                                     */
                                    if (shouldShowCompanionPrompt(
                                            companionMissing = state.importCompanionMissing,
                                            resultExplainsCompanion = resultExplainsCompanion(
                                                hasResult = state.importResult != null,
                                                committed = state.committedSheetKinds,
                                            ),
                                        )
                                    ) {
                                        ImportCompanionPrompt(kind = state.importSheetKind)
                                    }
                                    preview.drafts.take(5).forEach { d ->
                                        Text(
                                            text = "· " +
                                                (d.merchant.ifBlank {
                                                    d.suggestedCategoryHint.ifBlank { "未写商家的记录" }
                                                }) +
                                                "  " + Money(d.amountScaled).format(d.currencyCode),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    if (preview.drafts.size > 5) {
                                        Text(
                                            text = "另外还有 ${preview.drafts.size - 5} 条，导入后可以在明细里看",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    if (preview.drafts.isEmpty()) {
                                        InlineHint(
                                            text = "这个文件里没有能记进账本的内容，可能不是账单文件。",
                                            actionLabel = "换一个文件",
                                            onAction = { billFilePicker.launch(arrayOf("*/*")) },
                                        )
                                    } else {
                                        FlowRow(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Button(
                                                enabled = !state.isBusy,
                                                /*
                                                 * Not a method reference: the function returns
                                                 * an outcome and Compose wants Unit. Here the
                                                 * button is already disabled while busy and only
                                                 * drawn with a preview present, so the outcome is
                                                 * deliberately ignored — the callers that must act
                                                 * on it are the ones that write a mapping first.
                                                 */
                                                onClick = { viewModel.commitBillPreview() },
                                            ) { Text("确认导入 ${preview.drafts.size} 条") }
                                            OutlinedButton(onClick = viewModel::clearImportPreview) {
                                                Text("先不导入")
                                            }
                                        }
                                    }
                                }

                                ImportProgressBlock(
                                    state = state,
                                    onCancel = viewModel::cancelBillImport,
                                )

                                ImportResultBlock(
                                    summary = state.importResult,
                                    hideAmounts = state.hideAmounts,
                                    accounts = state.accounts,
                                    previewSheetKind = state.importSheetKind,
                                    committedSheetKinds = state.committedSheetKinds,
                                    mappedAccountCount = state.mappedAccountCount,
                                    onClearMapping = viewModel::clearAccountMapping,
                                    onMapAccount = viewModel::mapAccountAndRetry,
                                    onCreateAccountForHint = viewModel::createAccountForHint,
                                    onCreateAllAccountHints = viewModel::createAccountsForEveryUnmatchedHint,
                                    onCreatePayerAccount = viewModel::createUnspecifiedPayerAccount,
                                    onDismiss = viewModel::clearImportResult,
                                )

                                val importSummary = state.importResult
                                if (importSummary != null && !importSummary.rolledBack) {
                                    ImportResultNotes()
                                }
                            }
                        }

                        item(key = "bill_export_card") {
                            SectionCard(
                                icon = Icons.Rounded.FileDownload,
                                title = "导出账本",
                                subtitle = "表格给孩子报账、备份数据留给换机用",
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = "导出表格",
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    FilledTonalButton(onClick = { csvExporter.launch("账本导出.csv") }) {
                                        Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("导出表格")
                                    }
                                }

                                HorizontalDivider()

                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = "导出备份数据",
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    Text(
                                        text = "一份完整的数据文件，适合留档，或者换到别的记账软件。",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    FilledTonalButton(onClick = { jsonExporter.launch("账本备份.json") }) {
                                        Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("导出备份数据")
                                    }
                                }

                                Disclosure(collapsedLabel = "导出的文件长什么样？点开看看") {
                                    Text(
                                        text = ".csv：第一行表头，一条账目一行。",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = ".json：内容更全，原样导回来不会丢东西。",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }

                    // ---------- 2 · 自动规则 ----------
                    2 -> {
                        if (landing.drawsBlock(AutomationSection.RULES, AutomationBlock.Rules.PAYMENT)) {
                            item(key = "intro_rules") {
                                IntroCard(
                                    icon = Icons.Rounded.AutoMode,
                                    text = "打开以后，你付完款，账目会自己出现，不用再一笔一笔地输。",
                                )
                            }
    
                            item(key = "accessibility_card") {
                                SectionCard(
                                    icon = Icons.Rounded.AutoMode,
                                    title = "付款页面自动识别",
                                    subtitle = "打开系统的辅助功能即可，不用额外装工具",
                                ) {
                                    Text(
                                        text = "在微信、支付宝、云闪付付款完成的那一页认出金额，自动记一笔。",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
    
                                    StatusLine(
                                        text = if (accessEnabled) {
                                            "已开启，正在帮你看着付款页面"
                                        } else {
                                            "尚未开启 · 需要打开系统的辅助功能"
                                        },
                                        positive = accessEnabled,
                                        actionLabel = if (accessEnabled) "去系统设置确认" else "去打开",
                                        onAction = {
                                            runCatching {
                                                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                                            }.onFailure {
                                                scope.launch {
                                                    snackbarHostState.showSnackbar("打不开系统设置，请在手机的「设置」里找辅助功能")
                                                }
                                            }
                                        },
                                    )
    
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "认得很准的时候直接入账",
                                                style = MaterialTheme.typography.bodyMedium,
                                            )
                                            Text(
                                                text = "打开后不再逐条问你。",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Switch(
                                            checked = state.autoCaptureSilent,
                                            onCheckedChange = viewModel::setAutoCaptureSilent,
                                        )
                                    }
    
                                    InlineHint(
                                        text = "试记一笔「瑞幸咖啡 ¥19.90」，看看认出来是什么样。",
                                        actionLabel = "试一下",
                                        onAction = viewModel::simulateWeChatPaymentCapture,
                                    )
                                }
                            }
    
                            item(key = "deep_capture_card") {
                                val env = state.privilegedEnv
                                val ready = env.isReady
                                SectionCard(
                                    icon = Icons.Rounded.Lock,
                                    title = "深度自动识别",
                                    subtitle = "需要额外授权，点开看怎么开",
                                    trailing = {
                                        TextButton(onClick = viewModel::probePrivilegedEnvironment) {
                                            Text("重新检查")
                                        }
                                    },
                                ) {
                                    Text(
                                        text = "银行短信、付款通知都能认出来，不用一直开着辅助功能。",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
    
                                    StatusLine(
                                        text = when {
                                            !ready && !state.privilegedEnabled -> "尚未开启 · 还没拿到系统授权"
                                            !ready -> "已经打开，但还没拿到系统授权"
                                            !state.privilegedEnabled -> "授权好了，还没打开开关"
                                            else -> "正在工作：付款通知会自动变成账目"
                                        },
                                        positive = ready && state.privilegedEnabled,
                                        actionLabel = if (!ready) "去授权" else "马上扫一遍",
                                        onAction = {
                                            if (!ready) {
                                                viewModel.requestShizukuPermission()
                                            } else {
                                                viewModel.scanPrivilegedNotificationsNow()
                                            }
                                        },
                                    )
    
                                    if (!ready) {
                                        Text(
                                            text = "先装上授权工具并打开它，回来点「去授权」。",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
    
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("开启深度识别", style = MaterialTheme.typography.bodyMedium)
                                            Text(
                                                text = "打开后才去读付款通知，关掉就完全不动。",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Switch(
                                            checked = state.privilegedEnabled,
                                            onCheckedChange = viewModel::setPrivilegedEnabled,
                                        )
                                    }
    
                                    Text(
                                        text = "授权方式：" + when (state.privilegedMode) {
                                            PrivilegedMode.AUTO -> "自动挑选（哪种能用就用哪种）"
                                            PrivilegedMode.SHIZUKU -> "你指定了授权工具一"
                                            PrivilegedMode.ROOT -> "你指定了授权工具二"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Disclosure(collapsedLabel = "想自己指定授权方式？点开看看") {
                                        Text(
                                            text = "不确定就选自动，本应用会自己挑能用的那一种。",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        FlowRow(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(0.dp),
                                        ) {
                                            PrivilegedModeChip(
                                                label = "自动选择",
                                                selected = state.privilegedMode == PrivilegedMode.AUTO,
                                                onClick = { viewModel.setPrivilegedMode(PrivilegedMode.AUTO) },
                                            )
                                            PrivilegedModeChip(
                                                label = "Shizuku",
                                                selected = state.privilegedMode == PrivilegedMode.SHIZUKU,
                                                onClick = { viewModel.setPrivilegedMode(PrivilegedMode.SHIZUKU) },
                                            )
                                            PrivilegedModeChip(
                                                label = "Root",
                                                selected = state.privilegedMode == PrivilegedMode.ROOT,
                                                onClick = { viewModel.setPrivilegedMode(PrivilegedMode.ROOT) },
                                            )
                                        }
                                    }
    
                                    InlineHint(
                                        text = "不确定能不能用？可以拿一条示例银行短信试一下。",
                                        actionLabel = "试一笔",
                                        onAction = viewModel::simulatePrivilegedBankCapture,
                                    )
    
                                    DiagnosticsDisclosure(state.diagnostic)
                                }
                            }
                        }

                        if (landing.drawsBlock(AutomationSection.RULES, AutomationBlock.Rules.CATEGORY)) {
                            item(key = "rules_card") {
                                SectionCard(
                                    icon = Icons.Rounded.Description,
                                    title = "自动归类规则",
                                    subtitle = "自己定：看到哪些字，就归到哪个分类",
                                    trailing = {
                                        IconButton(onClick = { showNewRuleDialog = true }) {
                                            Icon(Icons.Rounded.Add, contentDescription = "新建规则")
                                        }
                                    },
                                ) {
                                    Text(
                                        text = "常见的商家名称本来就会自动猜分类，自己加一条可以盖过它们。",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
    
                                    if (state.rules.isEmpty()) {
                                        InlineHint(
                                            text = "还没有自己的规则。不加也能用，系统会帮你猜。",
                                            actionLabel = "新建一条规则",
                                            onAction = { showNewRuleDialog = true },
                                        )
                                    } else {
                                        state.rules.forEach { rule ->
                                            val catName = state.categories
                                                .firstOrNull { it.id == rule.targetCategoryId }?.name
                                            HorizontalDivider()
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = rule.name,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = FontWeight.Medium,
                                                    )
                                                    Text(
                                                        text = "备注里出现「${rule.keywordRegex}」时" +
                                                            (catName?.let { "，记到 $it" } ?: "，自动归类"),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                                Switch(
                                                    checked = rule.isEnabled,
                                                    onCheckedChange = { viewModel.toggleRule(rule, it) },
                                                )
                                                IconButton(onClick = { viewModel.deleteRule(rule.id) }) {
                                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除规则")
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // ---------- 3 · 云端备份 ----------
                    3 -> {
                        /*
                         * Drawn per block, not filtered by scroll position: 「云端备份」 is block 0 and
                         * 「换机备份」 is block 1 (see [AutomationEntry.block]). Each draws its own sentence
                         * and its own form, so a user asking for an offline file never sees a 网盘地址
                         * field. The intro sentence belongs to block 0 because it describes the network
                         * backup, not the offline file.
                         */
                        if (landing.drawsBlock(AutomationSection.BACKUP, AutomationBlock.Backup.NETWORK)) {
                            item(key = "intro_cloud") {
                                IntroCard(
                                    icon = Icons.Rounded.CloudSync,
                                    text = "把账本加密备份到你自己的网盘。",
                                )
                            }

                            item(key = "cloud_card") {
                                WebDavBackupCard(
                                    initialConfig = state.webDavConfig,
                                    remoteManifest = state.remoteManifest,
                                    manifestError = state.remoteManifestError,
                                    isBusy = state.isBusy,
                                    diagnostic = state.diagnostic,
                                    onSave = viewModel::saveWebDavConfig,
                                    onTest = viewModel::testWebDav,
                                    onFetchManifest = viewModel::fetchRemoteManifest,
                                    onBackup = viewModel::backupToWebDav,
                                    onRestore = { config ->
                                        pendingRestoreConfig = config
                                        showRestoreConfirm = true
                                    },
                                )
                            }
                        }

                        if (landing.drawsBlock(AutomationSection.BACKUP, AutomationBlock.Backup.OFFLINE)) {
                            item(key = "local_encrypted_card") {
                                SectionCard(
                                    icon = Icons.Rounded.Lock,
                                    title = "换机备份",
                                    subtitle = "不用联网，在本机生成一个加密文件",
                                ) {
                                    Text(
                                        text = "生成一个加密文件，拷到新手机后用同一个密码恢复。",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    OutlinedTextField(
                                        value = localEncPassphrase,
                                        onValueChange = { localEncPassphrase = it },
                                        label = { Text("备份密码（至少 4 位）") },
                                        supportingText = { Text("这个密码忘了，备份文件就打不开") },
                                        visualTransformation = PasswordVisualTransformation(),
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    if (localEncPassphrase.isEmpty()) {
                                        InlineHint(text = "先设一个密码，才能生成备份文件。")
                                    }
                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        FilledTonalButton(
                                            enabled = localEncPassphrase.length >= 4 && !state.isBusy,
                                            onClick = { localEncExporter.launch("账本备份.enc") },
                                        ) {
                                            Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("保存备份文件")
                                        }
                                        OutlinedButton(
                                            enabled = localEncPassphrase.length >= 4 && !state.isBusy,
                                            onClick = { localEncImporter.launch(arrayOf("*/*")) },
                                        ) {
                                            Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("从文件恢复")
                                        }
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
            title = { Text("AI 记账设置") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "填服务商给你的地址和密钥就行。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "服务商",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(0.dp),
                    ) {
                        listOf(
                            Triple("DeepSeek", "https://api.deepseek.com/v1", "deepseek-chat"),
                            Triple("通义千问", "https://dashscope.aliyuncs.com/compatible-mode/v1", "qwen-plus"),
                        ).forEach { (name, url, m) ->
                            FilterChip(
                                selected = baseUrl == url,
                                onClick = { baseUrl = url; model = m },
                                label = { Text(name) },
                            )
                        }
                    }
                    Text(
                        text = if (baseUrl.isBlank() || baseUrl == "https://api.deepseek.com/v1" ||
                            baseUrl == "https://dashscope.aliyuncs.com/compatible-mode/v1"
                        ) {
                            "不知道挑哪个就选第一个。"
                        } else {
                            "当前用的是「其他服务商」，地址填在「服务商地址」那一栏。"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Disclosure(collapsedLabel = "还想用别的服务商？点开看看") {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(0.dp),
                        ) {
                            FilterChip(
                                selected = baseUrl == "https://api.openai.com/v1",
                                onClick = {
                                    baseUrl = "https://api.openai.com/v1"
                                    model = "gpt-4o-mini"
                                },
                                label = { Text("OpenAI") },
                            )
                        }
                        Text(
                            text = "其他服务商也支持，把地址填在「服务商地址」那一栏。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        label = { Text("服务密钥") },
                        placeholder = { Text("服务商给你的那串密钥") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = model,
                        onValueChange = { model = it },
                        label = { Text("用哪个模型") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = baseUrl,
                        onValueChange = { baseUrl = it },
                        label = { Text("服务商地址（一般不用改）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = "密钥只保存在这台手机上，不会上传给我们。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Disclosure(collapsedLabel = "账目会发给服务商吗？点开看看") {
                        Text(
                            text = "会，发给服务商算一次；密钥只存在你手机里。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = apiKey.isNotBlank() && model.isNotBlank() && baseUrl.isNotBlank(),
                    onClick = {
                        viewModel.saveAiConfig(baseUrl, apiKey, model)
                        showAiConfigDialog = false
                    },
                ) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { showAiConfigDialog = false }) { Text("取消") } },
        )
    }

    if (showNewRuleDialog) {
        var name by remember { mutableStateOf("") }
        var keyword by remember { mutableStateOf("") }
        var categoryId by remember {
            mutableStateOf(
                state.categories.firstOrNull { it.parentId == null && it.flowType == FlowType.EXPENSE }?.id,
            )
        }
        var accountId by remember { mutableStateOf<Long?>(null) }

        AlertDialog(
            onDismissRequest = { showNewRuleDialog = false },
            title = { Text("新建自动归类规则") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "定一条自己的规矩：备注里出现这些字，就自动归到你说的分类。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("给这条规则起个名字") },
                        placeholder = { Text("例如：咖啡") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = keyword,
                        onValueChange = { keyword = it },
                        label = { Text("备注里出现这些字") },
                        placeholder = { Text("例如：瑞幸|星巴克|Manner") },
                        supportingText = { Text("多个词用 | 隔开，也能写更复杂的匹配式") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = "归到哪个分类",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val expenseCats = state.categories.filter { it.parentId == null && it.flowType == FlowType.EXPENSE }
                    if (expenseCats.isEmpty()) {
                        Text(
                            text = "还没有支出分类，先在分类管理里建一个吧。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(0.dp),
                        ) {
                            expenseCats.forEach { cat ->
                                FilterChip(
                                    selected = categoryId == cat.id,
                                    onClick = { categoryId = cat.id },
                                    label = { Text(cat.name) },
                                )
                            }
                        }
                    }
                    Text(
                        text = "从哪个账户出（可不选）",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(0.dp),
                    ) {
                        FilterChip(
                            selected = accountId == null,
                            onClick = { accountId = null },
                            label = { Text("不指定") },
                        )
                        state.accounts.filter { it.scopeLedgerId == null }.forEach { acc ->
                            FilterChip(
                                selected = accountId == acc.id,
                                onClick = { accountId = acc.id },
                                label = { Text(acc.name) },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank() && keyword.isNotBlank(),
                    onClick = {
                        viewModel.saveRule(name, keyword, FlowType.EXPENSE, categoryId, accountId)
                        showNewRuleDialog = false
                    },
                ) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { showNewRuleDialog = false }) { Text("取消") } },
        )
    }

    if (showRestoreConfirm) {
        AlertDialog(
            onDismissRequest = { showRestoreConfirm = false },
            title = { Text("用云端备份恢复？") },
            text = {
                Text(
                    "会用云端的那份备份覆盖这台手机上的账本，现在记的内容会被替换掉。确定要恢复吗？",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showRestoreConfirm = false
                        viewModel.restoreFromWebDav(pendingRestoreConfig ?: state.webDavConfig)
                    },
                ) { Text("恢复") }
            },
            dismissButton = {
                TextButton(onClick = { showRestoreConfirm = false }) { Text("算了") }
            },
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Cards and small pieces. All private to this file.
// ---------------------------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TabChip(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        leadingIcon = {
            Icon(icon, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize))
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PrivilegedModeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(selected = selected, onClick = onClick, label = { Text(label) })
}

/** One plain sentence about what the tab does, shown before any control. */
@Composable
private fun IntroCard(icon: ImageVector, text: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SectionCard(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth()) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (subtitle != null) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                trailing?.invoke()
            }
            content()
        }
    }
}

/** A one-line state in words a person understands, plus the next step. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatusLine(
    text: String,
    positive: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = if (positive) {
                LocalFinanceColors.current.income
            } else {
                MaterialTheme.colorScheme.primary
            },
            modifier = Modifier.padding(top = 8.dp),
        )
        FilledTonalButton(onClick = onAction) { Text(actionLabel) }
    }
}

/**
 * Live import progress: "正在导入 1200 / 3000" plus a bar and a way out.
 *
 * A few thousand rows previously showed only an indeterminate spinner, which is exactly what
 * a frozen app looks like. Showing the count makes it obvious that something is happening.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ImportProgressBlock(
    state: AutomationUiState,
    onCancel: () -> Unit,
) {
    val progress = state.importProgress ?: return
    val (done, total) = progress
    val fraction = state.importProgressFraction

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "正在导入 $done / $total",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
            )
            if (fraction != null) {
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            Text(
                text = "可以随时停。停下的话这一批都不会进账本，账单还在上面。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = onCancel) { Text("停止导入") }
        }
    }
}

/**
 * What came out of the import: how many landed, how many were already there, how many did not,
 * and — the part that matters for a migration — which account names this ledger is missing.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ImportResultBlock(
    summary: BillImportCommitSummary?,
    hideAmounts: Boolean,
    accounts: List<Account>,
    previewSheetKind: BillSheetKind?,
    committedSheetKinds: Set<BillSheetKind>,
    mappedAccountCount: Int,
    onClearMapping: () -> Unit,
    onMapAccount: (hint: String, accountId: Long) -> Unit,
    onCreateAccountForHint: (hint: String) -> Unit,
    onCreateAllAccountHints: () -> Unit,
    onCreatePayerAccount: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (summary == null) return
    val hasProblems = summary.failedCount > 0 || summary.unmatchedAccounts.isNotEmpty() || summary.rolledBack

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (hasProblems) {
                MaterialTheme.colorScheme.surfaceContainerHigh
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
        ),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "这次导入的结果",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "进账本 ${summary.importedCount} 笔" +
                    "，之前就有、跳过 ${summary.duplicateCount} 笔" +
                    "，没能导入 ${summary.failedCount} 笔",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (summary.rolledBack) {
                Text(
                    text = "这次整体没有写入，账本是原来的样子，可以直接重试。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            /*
             * 一木 exports two files, and one preview holds one file, so the result on screen is
             * always half a migration. Saying which half arrived is the difference between "my
             * debts are wrong" and "I still have one file to import".
             *
             * The sentence names the sheet, never a position: this card shows the unmatched groups
             * truncated at five, so "上面那张" could point at a row that is not on screen.
             */
            missingCompanionSentence(committedSheetKinds)?.let { sentence ->
                Text(
                    text = sentence,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (summary.unmatchedAccounts.isNotEmpty()) {
                HorizontalDivider()
                Text(
                    text = "这些账户在一木里有，清账里没有：",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                )
                val creatable = summary.unmatchedAccounts
                    .filter { !it.isTargetSide && !it.payerNotRecorded }
                if (creatable.size > 1) {
                    // One press for the whole list. Eighteen separate presses would each re-run the
                    // file, which means eighteen passes over 869 rows before anything looks done.
                    OutlinedButton(onClick = onCreateAllAccountHints) {
                        Text("把这 ${creatable.size} 个账户一起建好")
                    }
                    Text(
                        text = "按文件里的名字建，余额从 0 开始，建完自动再导一次。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                // Already ordered by UNMATCHED_ACCOUNT_ORDER in the engine: the groups that cost
                // the user something first, then by size. Truncation can only hide the small ones.
                summary.unmatchedAccounts.take(5).forEach { acc ->
                    UnmatchedAccountRow(
                        account = acc,
                        candidates = accounts,
                        onMap = { accountId -> onMapAccount(acc.accountHint, accountId) },
                        onCreate = { onCreateAccountForHint(acc.accountHint) },
                    )
                }
                if (summary.unmatchedAccounts.size > 5) {
                    Text(
                        text = "还有 ${summary.unmatchedAccounts.size - 5} 个账户没列出来，对应完看到的这些再导一次会接着报",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = "对应好会自动再导一次，只补没进来的。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                UnmatchedFeeNote(
                    summary = summary,
                    payerAccountExists = accounts.any {
                        it.name == UNSPECIFIED_PAYER_NAME && it.type == AccountType.PAYABLE
                    },
                    previewSheetKind = previewSheetKind,
                    committedSheetKinds = committedSheetKinds,
                    onCreatePayerAccount = onCreatePayerAccount,
                )
            }

            if (summary.failures.isNotEmpty()) {
                HorizontalDivider()
                Text(
                    text = "没导进来的前 ${summary.failures.size} 笔：",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                )
                summary.failures.forEach { failure ->
                    Text(
                        // Not 「第 N 行」: the number the engine can produce is the row's position
                        // among the attempted drafts, and on the reference export that was wrong for
                        // all 788 rows. The amount is the one thing the user can find in their file.
                        text = failedRowSentence(
                            amountScaled = failure.amountScaled,
                            reasonText = failure.reason.explainZh(),
                            detail = failure.detail,
                            hideAmount = hideAmounts,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            /*
             * Offered only when both halves are in and nothing was left over. Before that the
             * mapping is still load-bearing: it is what the next press resolves through.
             */
            if (shouldOfferMappingReset(committedSheetKinds, mappedAccountCount)) {
                Text(
                    text = "都导完了。之前的对应关系可以忘掉，下次导入会重新按名字找。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(onClick = onClearMapping) { Text("忘掉之前的对应关系") }
            }

            OutlinedButton(onClick = onDismiss) { Text("知道了") }
        }
    }
}

/**
 * What to do about the rows 一木 never recorded a payer for, priced.
 *
 * Only the rows the export wrote nothing for belong here — its `无账户` sentinel or a blank cell.
 * A name the file *did* write (`花呗`, `工商银行7232`) is an account this ledger lacks, not an
 * unrecorded payer: that row gets its own 「新建」 button, and offering to fold it in here is how one
 * press once mapped all 869 rows of the reference export onto a single placeholder and reported
 * success.
 *
 * A row count alone reads as a rounding error — "50 笔而已" — while the same rows carry most of the
 * fee, because the unrecorded ones are exactly the large monthly repayments. Both numbers come from
 * the committed file, never from a constant: on the reference export's transfer sheet the fifty
 * `无账户` rows carry 6,418.09 of the 8,403.73 fee, and on any other export it is whatever that
 * export says.
 *
 * The copy never says 「上面」. The list above is truncated at five groups, and 无账户 sorts sixth by
 * row count alone, so "the ones above" pointed at rows that were not on the screen. The sentence
 * names what the file wrote instead, and both counts come from [payerlessGroups].
 *
 * The button creates the account only because the user pressed it, and then points every
 * unrecorded-payer gap at it and re-runs the import. Creating the account alone would achieve
 * nothing: an account hint resolves by *name* (`resolveAccountId` prefers an explicit mapping, then
 * an exact name, then a contained name), and 一木's `无账户` equals 「$UNSPECIFIED_PAYER_NAME」 under no
 * rule, so the mapping is what actually lets those rows land.
 */
@Composable
private fun UnmatchedFeeNote(
    summary: BillImportCommitSummary,
    payerAccountExists: Boolean,
    previewSheetKind: BillSheetKind?,
    committedSheetKinds: Set<BillSheetKind>,
    onCreatePayerAccount: () -> Unit,
) {
    val groups = summary.payerlessGroups()
    if (groups.isEmpty()) return
    // Two counts, both true, answering different questions: every row the stand-in would take, and
    // the subset that carries a fee — only those can be priced, and on the reference export only 39
    // of the 50 named-repayment rows do. Saying "其中 N 笔是还款" from the fee count would have
    // understated the repayments by eleven.
    val standInRows = groups.sumOf { it.rowCount }
    val cost = summary.payerlessCost()
    val priced = cost?.let { pricedFee(it.feeScaled, it.percentOfFee) }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = if (cost == null || priced == null) {
                // Real, and worth saying even with no fee attached: these rows cannot land until
                // an account exists, and nothing else on the screen offers to make one.
                "另外还有 $standInRows 笔记录，一木里没记是从哪个账户付的（写成「无账户」或空着），" +
                    "现在还没有账户能接住它们。"
            } else {
                "一木没记付款账户的一共 $standInRows 笔，带手续费的 ${cost.rowCount} 笔合计 " +
                    "$priced —— 这些钱确实花了，只是不知道从哪张卡出去的。"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!payerAccountExists) {
            Text(
                text = "点下面这个按钮，会建一个「$UNSPECIFIED_PAYER_NAME」账户，" +
                    "把这 $standInRows 笔一起记进去。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            /*
             * What this button can reach, said before it is pressed. It reads the names left over by
             * the last commit and re-runs the file currently selected; one preview holds one file,
             * so it fills the sheet it was pressed on and nothing else. Saying that turned `867`
             * from a number that looked like a bug into a number that reads as "one file left".
             */
            standInScopeSentence(
                rows = standInRows,
                sheet = previewSheetKind,
                companionCommitted = previewSheetKind?.let { it.companion in committedSheetKinds } == true,
            )?.let { sentence ->
                Text(
                    text = sentence,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OutlinedButton(onClick = onCreatePayerAccount) {
                Text("建一个「$UNSPECIFIED_PAYER_NAME」并补进来")
            }
        } else {
            Text(
                text = "「$UNSPECIFIED_PAYER_NAME」已经在你的账户里了，" +
                    "在列表里点「对应到已有账户」选它就行。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = standInExistingAccountSentence(standInRows),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = onCreatePayerAccount) {
                Text("把这 $standInRows 笔补到「$UNSPECIFIED_PAYER_NAME」里")
            }
        }
        Text(
            text = "卡本来就有、只是名字不一样，对应过去就行，不用新建。",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** "6,418.09，占这次手续费的 76%", or just the amount when there is no denominator. */
private fun pricedFee(feeScaled: Long, percent: Int?): String {
    val money = Money(feeScaled).format()
    return percent?.let { "$money，占这次手续费的 $it%" } ?: money
}

/**
 * Says which half of a 一木 export is on screen, and what the other half is for.
 *
 * Not a blocking step: some people only ever record spending in 一木 and never use its repayment
 * feature, and stopping them would be wrong. But staying silent is worse — importing only the bill
 * sheet leaves every credit line's debt untouched, and the screen would still report success.
 *
 * The warning names what actually goes missing rather than saying "some records", because "81 笔还款
 * 没导进来，欠款不会变成 0" is something a user can act on and "部分数据未导入" is not.
 */
@Composable
private fun ImportCompanionPrompt(kind: BillSheetKind?) {
    val (title, detail) = when (kind) {
        BillSheetKind.BILLS -> "这只是账单，还差一张「转账还款」表" to
            "一木把还款和转账单独导出成另一个文件。只导账单的话，消费都进来了，但还款和转账没有——" +
            "信用卡和贷款的欠款不会跟着变成 0。"
        BillSheetKind.TRANSFERS -> "这只是转账还款，还差一张「账单」表" to
            "消费记录在另一个文件里。只导这一张的话，还款记上了，平日的消费一条都没有。"
        else -> return
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "两张一起导才算完整。没在一木里用过还款，只导这张也行。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * The four things about the source app's numbers that are not obvious, and would otherwise look
 * like bugs in 清账 the moment a migrated user opens the assets screen.
 *
 * All four are consequences of faithfully copying what 一木 recorded, not of this import:
 *
 * 1. The export only contains rows from the chosen start date. Whatever an account held before that
 *    date is simply not in the file, and that single fact shows up in two opposite directions: a
 *    credit line that started already owing reads as "holding money", while a savings account
 *    that started with a balance reads as short by that amount. One cause, so one sentence: the
 *    two directions are a parenthetical, not two bullets — earlier drafts gave them separate
 *    explanations naming 「账户余额补齐」, which made one problem look like two.
 * 2. 一木 charges installment fees to the paying account and never adds them to the debt, so the
 *    migrated balance matches 一木 exactly. The fee itself is a real cost and is counted once as
 *    spending. Earlier drafts said the card's debt would read "slightly low", which is wrong:
 *    two limit-versus-balance closures on the source data show the fee touches neither the limit
 *    nor the debt account. Telling a user his number is off when it is not is worse than saying
 *    nothing, because he goes and checks and finds no discrepancy — and then distrusts the note.
 * 3. 一木 cannot tell borrowed money from earned money: a loan paid out to a bank card is an income
 *    row on one side and an expense on the other, so the income total reads high. The net-worth
 *    line does not move, because the same amount is on both sides.
 * 4. 一木 only exports accounts that had at least one row inside the window. An account with no
 *    activity is absent, and if the same name already exists here (a seeded account, or one the
 *    user made) it keeps its own number — which looks perfectly normal and is wrong. This is the
 *    one error a user cannot detect by comparing totals, which is exactly why it is said out loud,
 *    and why it is a sentence of its own rather than a clause.
 *
 * Five sentences, in this order. Every one of them is a fact that changes a number on the assets
 * screen — none of them is here to explain the design. Earlier drafts ran to six paragraphs and
 * opened with what the export window is; a user mid-migration does not need the mechanism, only
 * the number he is about to see and whether it is a defect.
 *
 * Split across separate `Text`s rather than bulleted in one paragraph: at `font_scale 1.3` a
 * single block ran to eleven lines and the four facts stopped reading as four.
 *
 * Deliberately no counts. "N accounts show a positive balance" depends on where the export window
 * starts, so it is true for one file and false for the next; the sentence that is always true is
 * "if the opening balance was a debt, this account may read positive".
 *
 * Saying these once, plainly, at the end of an import is cheaper than answering "why does my debt
 * not match my bank".
 */
@Composable
private fun ImportResultNotes() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "迁完之后，几件事你会看到",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "流水从你选的开始日期算起，期初的余额不在文件里。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "所以欠款可能读成正数、存款少一截，不是导入错误。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "分期手续费在付款那张卡上，不在欠款里，不是漏记。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "两年没记过账的账户不会迁过来。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "同名账户会留着原来的数字，看着正常但不是一木的余额。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "放款到银行卡、取现这类操作，收入会算高，净资产不受影响。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * How many borrowing accounts currently show a positive balance.
 *
 * No longer used by the notes — the count depends on where the export window starts, so quoting it
 * in user-facing copy made one file's truth look like a general rule. Kept because it answers the
 * question "is this account holding money of its own" the same way everywhere, which is what the
 * acceptance SQL asks; the query and this function must never disagree.
 *
 * Uses [AccountType.isLiability] rather than a hardcoded list of types on purpose. The list would
 * have to be repeated in every module that asks the question, and it goes stale the moment a new
 * borrowing kind is added — which is exactly what happened while this was being written (the
 * credit-pay and loan kinds are being added in another branch, so a fixed list here would report
 * zero after merging and the note would silently disappear).
 */
internal fun countPositiveLiabilityAccounts(accounts: List<Account>): Int =
    accounts.count { it.type.isLiability && it.balance.isPositive }

/**
 * One account name from the imported file that this ledger does not have, plus a way to point it
 * at a real account.
 *
 * The name is reported and settled by the user rather than guessed: no account name is
 * special-cased anywhere in the import, so if the source app renames its "no account" sentinel
 * this keeps working instead of silently falling back to "put it on the first account".
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UnmatchedAccountRow(
    account: BillImportUnmatchedAccount,
    candidates: List<Account>,
    onMap: (Long) -> Unit,
    onCreate: () -> Unit,
) {
    var expanded by remember(account.accountHint) { mutableStateOf(false) }
    val sideLabel = if (account.isTargetSide) "（转入方）" else "（转出方）"
    // An unnamed account is a normal outcome on migrated data, not a defect to hide: the source
    // app simply left the column empty. It still needs a name here, or the user is asked to map a
    // blank row.
    val hintLabel = account.accountHint.ifBlank { "没写付款账户" }

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = "· $hintLabel$sideLabel — ${account.rowCount} 笔",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
            if (candidates.isNotEmpty()) {
                TextButton(onClick = { expanded = true }) { Text("对应到已有账户") }
            }
            // Only for a name the file actually wrote. 一木's `无账户` is its word for "nobody
            // recorded the payer", not an account name — and a blank cell even less so. Both are
            // the stand-in payer's job, and creating an account called 无账户 would be a bug with
            // a label on it.
            if (!account.payerNotRecorded) {
                TextButton(onClick = onCreate) {
                    Text("新建「${account.accountHint.trim()}」")
                }
            }
        }

        if (expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                /*
                 * Pinned accounts and the stand-in payer come first, then the ten most recently
                 * ordered others.
                 *
                 * It used to be a flat `take(12)`. With twenty-five accounts the stand-in payer —
                 * stored at sort order 999 so it stays out of the way of everyday accounts — sorted
                 * 24th and was cut off, and it is precisely the account the user had just created
                 * and was trying to select. The copy then told them to go pin it on another screen,
                 * which is asking someone to repair a list that should have been right.
                 */
                val sections = accountPickerSections(candidates, UNSPECIFIED_PAYER_NAME)
                sections.visible.forEach { candidate ->
                    TextButton(
                        onClick = {
                            expanded = false
                            onMap(candidate.id)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = candidate.name,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                hiddenAccountSentence(sections.overflow.size)?.let { sentence ->
                    Text(
                        text = sentence,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = { expanded = false }) { Text("先不对应") }
            }
        }
    }
}

/** Plain words for why a row was left out; never the enum name. */
private fun CaptureFailureReason.explainZh(): String = when (this) {
    CaptureFailureReason.INVALID_AMOUNT -> "金额读不出来"
    CaptureFailureReason.UNKNOWN_SOURCE_ACCOUNT -> "账户在清账里不存在"
    CaptureFailureReason.UNKNOWN_TARGET_ACCOUNT -> "转入账户在清账里不存在"
    CaptureFailureReason.STORAGE_ERROR -> "写入时出错"
}

/** Quiet helper text with an optional inline action. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InlineHint(
    text: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
    ) {
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (actionLabel != null && onAction != null) {
                TextButton(onClick = onAction) { Text(actionLabel) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmptyCard(
    icon: ImageVector,
    title: String,
    body: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
            Text(text = title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FilledTonalButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}

/**
 * A collapsed help block. Anything technical lives in one of these: the user has to open it, and it
 * always opens with a plain sentence before any technical name shows up.
 */
@Composable
private fun Disclosure(
    collapsedLabel: String,
    expandedLabel: String = "收起",
    content: @Composable ColumnScope.() -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (expanded) expandedLabel else collapsedLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Icon(
                imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
            )
        }
        if (expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 2.dp, top = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                content = content,
            )
        }
    }
}

/** Raw technical detail, kept collapsed so support can ask for it. */
@Composable
private fun DiagnosticsDisclosure(detail: String?) {
    if (detail.isNullOrBlank()) return
    Disclosure(collapsedLabel = "看不懂？点这里看原始信息（一般不用管）") {
        Text(
            text = detail,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DraftCard(
    draft: PendingDraft,
    enabled: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val financeColors = LocalFinanceColors.current
    val outgoing = isOutgoing(draft.type)
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = draftTitle(draft),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = draftDetail(draft),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = (if (outgoing) "-" else "+") + draft.amount.format(draft.currencyCode),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (outgoing) financeColors.expense else financeColors.income,
                )
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                Button(enabled = enabled, onClick = onConfirm) { Text("确认入账") }
                OutlinedButton(enabled = enabled, onClick = onDismiss) { Text("忽略这笔") }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WebDavBackupCard(
    initialConfig: WebDavConfig,
    remoteManifest: com.qmgrjx.ledger.core.model.BackupManifest?,
    manifestError: String?,
    isBusy: Boolean,
    diagnostic: String?,
    onSave: (WebDavConfig) -> Unit,
    onTest: (WebDavConfig) -> Unit,
    onFetchManifest: (WebDavConfig) -> Unit,
    onBackup: (WebDavConfig) -> Unit,
    onRestore: (WebDavConfig) -> Unit,
) {
    var serverUrl by remember(initialConfig) { mutableStateOf(initialConfig.serverUrl) }
    var username by remember(initialConfig) { mutableStateOf(initialConfig.username) }
    var password by remember(initialConfig) { mutableStateOf(initialConfig.password) }
    var passphrase by remember(initialConfig) { mutableStateOf(initialConfig.encryptionPassphrase) }
    var folder by remember(initialConfig) { mutableStateOf(initialConfig.remoteFolder) }

    fun currentConfig() = currentWebDavConfig(
        WebDavConfig(serverUrl, username, password, passphrase, folder),
    )

    val ready = initialConfig.isConfigured

    SectionCard(
        icon = Icons.Rounded.CloudSync,
        title = "云端备份",
        subtitle = "坚果云、Nextcloud、自己的 NAS 都行",
        trailing = {
            TextButton(onClick = { serverUrl = "https://dav.jianguoyun.com/dav/" }) {
                Text("填坚果云地址")
            }
        },
    ) {
        Text(
            text = "上传前先在手机上加密，网盘方看不到账目内容。密码忘了就打不开。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        StatusLine(
            text = if (ready) "已设置好，可以备份了" else "还没设置 · 填好下面几项就能备份",
            positive = ready,
            actionLabel = if (ready) "检查一下" else "先存起来",
            onAction = {
                if (ready) onTest(currentConfig()) else onSave(currentConfig())
            },
        )

        OutlinedTextField(
            value = serverUrl,
            onValueChange = { serverUrl = it },
            label = { Text("网盘地址") },
            placeholder = { Text("例如 https://dav.jianguoyun.com/dav/") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = username,
            onValueChange = { username = it },
            label = { Text("网盘账号") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("网盘应用密码") },
            supportingText = { Text("在网盘的设置里单独生成的密码，不是登录密码") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = passphrase,
            onValueChange = { passphrase = it },
            label = { Text("备份密码（至少 6 位，请记牢）") },
            supportingText = { Text("恢复时要填同一个，忘了就打不开备份") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = folder,
            onValueChange = { folder = it },
            label = { Text("放在网盘的哪个文件夹") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(enabled = !isBusy, onClick = { onSave(currentConfig()) }) { Text("保存设置") }
            OutlinedButton(enabled = !isBusy, onClick = { onTest(currentConfig()) }) { Text("连一下试试") }
            OutlinedButton(enabled = !isBusy, onClick = { onFetchManifest(currentConfig()) }) { Text("看看云端有什么") }
        }

        HorizontalDivider()

        when {
            remoteManifest != null -> {
                val m = remoteManifest
                val timeStr = Instant.ofEpochMilli(m.createdAtEpochMs)
                    .atZone(ZoneId.systemDefault())
                    .format(DateTimeFormatter.ofPattern("yyyy 年 M 月 d 日 HH:mm"))
                Text(
                    text = "云端上一次备份：$timeStr",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = "来自「${m.deviceName}」，${m.transactionCount} 条流水、${m.accountCount} 个账户",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            manifestError != null -> {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = manifestError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(enabled = !isBusy, onClick = { onFetchManifest(currentConfig()) }) {
                            Text("再试一次")
                        }
                    }
                }
            }

            else -> {
                InlineHint(
                    text = "还没有云端备份。填好上面几项，点下面的「立即备份」。",
                )
            }
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(enabled = !isBusy, onClick = { onBackup(currentConfig()) }) {
                Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("立即备份")
            }
            FilledTonalButton(enabled = !isBusy, onClick = { onRestore(currentConfig()) }) {
                Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("从云端恢复")
            }
        }

        DiagnosticsDisclosure(diagnostic)
    }
}

// ---------------------------------------------------------------------------------------------
// Copy helpers
// ---------------------------------------------------------------------------------------------

private val draftTimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("M月d日 HH:mm")

private fun currentWebDavConfig(config: WebDavConfig): WebDavConfig =
    WebDavConfig(
        serverUrl = config.serverUrl.trim(),
        username = config.username.trim(),
        password = config.password.trim(),
        encryptionPassphrase = config.encryptionPassphrase,
        remoteFolder = config.remoteFolder.trim().ifBlank { "QLedger" },
    )

private fun isOutgoing(type: TransactionType): Boolean = when (type) {
    TransactionType.EXPENSE,
    TransactionType.REIMBURSE_EXPENSE,
    TransactionType.LOAN_OUT,
    TransactionType.REPAYMENT,
    TransactionType.TRANSFER,
    -> true
    else -> false
}

private fun draftTitle(draft: PendingDraft): String = when {
    draft.merchant.isNotBlank() -> draft.merchant
    draft.note.isNotBlank() -> draft.note
    draft.suggestedCategoryName.isNotBlank() -> draft.suggestedCategoryName
    else -> "一笔${draft.type.displayNameZh}"
}

private fun draftDetail(draft: PendingDraft): String {
    val parts = mutableListOf<String>()
    parts += draft.type.displayNameZh
    if (draft.suggestedCategoryName.isNotBlank()) parts += draft.suggestedCategoryName
    if (draft.suggestedAccountName.isNotBlank()) parts += draft.suggestedAccountName
    parts += sourceLabel(draft.source)
    val time = runCatching {
        Instant.ofEpochMilli(draft.occurredAtEpochMs)
            .atZone(ZoneId.systemDefault())
            .format(draftTimeFormatter)
    }.getOrNull()
    if (!time.isNullOrBlank()) parts += time
    return parts.joinToString(" · ")
}

/** Source names a person can read, instead of the enum name. */
private fun sourceLabel(source: TransactionSource): String = when (source) {
    TransactionSource.MANUAL -> "手动记的"
    TransactionSource.ACCESSIBILITY -> "付款页面识别"
    TransactionSource.BILL_IMPORT -> "账单导入"
    TransactionSource.AI_VOICE -> "AI 语音"
    TransactionSource.AI_OCR -> "小票识别"
    TransactionSource.RECURRING -> "周期记账"
    TransactionSource.SHIZUKU_ROOT -> "深度识别"
}

private fun displayNameOf(context: Context, uri: Uri): String {
    val fromProvider = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
    }.getOrNull()
    return fromProvider ?: uri.lastPathSegment ?: "账单文件"
}
