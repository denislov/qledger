package com.qmgrjx.ledger.feature.automation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.qmgrjx.ledger.core.capture.CapturePipeline
import com.qmgrjx.ledger.core.capture.CaptureResult
import com.qmgrjx.ledger.core.capture.accessibility.PaymentNodeTextParser
import com.qmgrjx.ledger.core.capture.ai.AiBookkeepingClient
import com.qmgrjx.ledger.core.capture.bill.BillImportExportService
import com.qmgrjx.ledger.core.capture.bill.BillImportPreview
import com.qmgrjx.ledger.core.capture.privileged.PrivilegedEnvironmentStatus
import com.qmgrjx.ledger.core.capture.privileged.PrivilegedMode
import com.qmgrjx.ledger.core.capture.privileged.ShizukuRootCaptureSource
import com.qmgrjx.ledger.core.capture.sync.WebDavBackupEngine
import com.qmgrjx.ledger.core.datastore.UserPreferencesRepository
import com.qmgrjx.ledger.core.domain.LedgerEngine
import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.AiConfig
import com.qmgrjx.ledger.core.model.AutoCaptureRule
import com.qmgrjx.ledger.core.model.BackupManifest
import com.qmgrjx.ledger.core.model.Category
import com.qmgrjx.ledger.core.model.FlowType
import com.qmgrjx.ledger.core.model.PendingDraft
import com.qmgrjx.ledger.core.model.TransactionSource
import com.qmgrjx.ledger.core.model.WebDavConfig
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AutomationUiState(
    val pendingDrafts: List<PendingDraft> = emptyList(),
    val rules: List<AutoCaptureRule> = emptyList(),
    val accounts: List<Account> = emptyList(),
    val categories: List<Category> = emptyList(),
    val aiConfig: AiConfig = AiConfig(),
    val webDavConfig: WebDavConfig = WebDavConfig(),
    val autoCaptureSilent: Boolean = false,
    val privilegedMode: PrivilegedMode = PrivilegedMode.AUTO,
    val privilegedEnabled: Boolean = false,
    val privilegedEnv: PrivilegedEnvironmentStatus = PrivilegedEnvironmentStatus(),
    val importPreview: BillImportPreview? = null,
    val remoteManifest: BackupManifest? = null,
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
)

@HiltViewModel
class AutomationViewModel @Inject constructor(
    private val ledgerEngine: LedgerEngine,
    private val capturePipeline: CapturePipeline,
    private val privilegedCaptureSource: ShizukuRootCaptureSource,
    private val billService: BillImportExportService,
    private val aiClient: AiBookkeepingClient,
    private val webDavEngine: WebDavBackupEngine,
    private val prefsRepo: UserPreferencesRepository,
) : ViewModel() {

    private val importPreview = MutableStateFlow<BillImportPreview?>(null)
    private val remoteManifest = MutableStateFlow<BackupManifest?>(null)
    private val privilegedEnv = MutableStateFlow(PrivilegedEnvironmentStatus())
    private val isBusy = MutableStateFlow(false)
    private val statusMessage = MutableStateFlow<String?>(null)

    private val coreDataFlow = combine(
        capturePipeline.observePendingDrafts(),
        capturePipeline.observeRules(),
        ledgerEngine.observeAccounts(),
        ledgerEngine.observeCategories(),
    ) { drafts, rules, accounts, cats -> CoreData(drafts, rules, accounts, cats) }

    private val configFlow = combine(
        prefsRepo.aiConfig,
        prefsRepo.webDavConfig,
        prefsRepo.autoCaptureSilent,
        prefsRepo.privilegedMode,
        prefsRepo.privilegedCaptureEnabled,
    ) { ai, dav, silent, privModeRaw, privEnabled ->
        val mode = runCatching { PrivilegedMode.valueOf(privModeRaw) }.getOrDefault(PrivilegedMode.AUTO)
        ConfigBundle(ai, dav, silent, mode, privEnabled)
    }

    private val transientFlow = combine(
        importPreview,
        remoteManifest,
        privilegedEnv,
        isBusy,
        statusMessage,
    ) { preview, manifest, env, busy, msg -> TransientState(preview, manifest, env, busy, msg) }

    val uiState: StateFlow<AutomationUiState> = combine(
        coreDataFlow,
        configFlow,
        transientFlow,
    ) { core, cfg, tr ->
        AutomationUiState(
            pendingDrafts = core.drafts,
            rules = core.rules,
            accounts = core.accounts,
            categories = core.categories,
            aiConfig = cfg.ai,
            webDavConfig = cfg.dav,
            autoCaptureSilent = cfg.silent,
            privilegedMode = cfg.privilegedMode,
            privilegedEnabled = cfg.privilegedEnabled,
            privilegedEnv = tr.privilegedEnv,
            importPreview = tr.preview,
            remoteManifest = tr.manifest,
            isBusy = tr.busy,
            statusMessage = tr.msg,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AutomationUiState(),
    )

    init {
        probePrivilegedEnvironment()
    }

    fun clearMessage() { statusMessage.value = null }

    // --- Drafts ---

    fun confirmDraft(draftId: Long) {
        viewModelScope.launch {
            if (capturePipeline.confirmDraft(draftId)) {
                statusMessage.value = "已确认入账并更新账户余额"
            }
        }
    }

    fun confirmAllDrafts() {
        viewModelScope.launch {
            val count = capturePipeline.confirmAllDrafts()
            statusMessage.value = "已批量入账 $count 条记录"
        }
    }

    fun dismissDraft(draftId: Long) {
        viewModelScope.launch { capturePipeline.dismissDraft(draftId) }
    }

    // --- Rules & Accessibility ---

    fun setAutoCaptureSilent(silent: Boolean) {
        viewModelScope.launch { prefsRepo.setAutoCaptureSilent(silent) }
    }

    // --- Phase 4: Shizuku / Root Privileged Capture ---

    fun probePrivilegedEnvironment() {
        viewModelScope.launch {
            val modeRaw = prefsRepo.privilegedMode.first()
            val mode = runCatching { PrivilegedMode.valueOf(modeRaw) }.getOrDefault(PrivilegedMode.AUTO)
            privilegedEnv.value = privilegedCaptureSource.probeEnvironment(mode)
        }
    }

    fun setPrivilegedMode(mode: PrivilegedMode) {
        viewModelScope.launch {
            prefsRepo.setPrivilegedMode(mode.name)
            privilegedEnv.value = privilegedCaptureSource.probeEnvironment(mode)
        }
    }

    fun setPrivilegedEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setPrivilegedCaptureEnabled(enabled) }
    }

    fun requestShizukuPermission() {
        val requested = privilegedCaptureSource.requestShizukuPermission()
        statusMessage.value = if (requested) {
            "已向 Shizuku 发起授权请求"
        } else {
            "未检测到运行中的 Shizuku 服务，请先在 Shizuku App 中启动服务"
        }
    }

    fun scanPrivilegedNotificationsNow() {
        if (isBusy.value) return
        viewModelScope.launch {
            isBusy.value = true
            val res = privilegedCaptureSource.scanSystemNotificationsOnce(uiState.value.privilegedMode)
            res.fold(
                onSuccess = { sum ->
                    statusMessage.value = "扫描 ${sum.scannedNotifications} 条系统通知：识别 ${sum.parsedPayments} 笔支付，新增 ${sum.newlyCaptured} 条，去重 ${sum.duplicatesSkipped} 条"
                },
                onFailure = { err ->
                    statusMessage.value = "高权限扫描失败：${err.message}"
                },
            )
            isBusy.value = false
        }
    }

    fun simulatePrivilegedBankCapture() {
        viewModelScope.launch {
            val res = privilegedCaptureSource.simulateBankSmsNotification()
            statusMessage.value = when (res) {
                CaptureResult.SAVED_AS_DRAFT -> "高权限模拟捕获成功：招行信用卡消费 ¥268.00（山姆会员商店）已进入草稿队列"
                CaptureResult.COMMITTED_AUTO -> "高权限模拟捕获成功：已静默自动入账 ¥268.00"
                CaptureResult.SKIPPED_DUPLICATE -> "去重生效：3 分钟内已存在相同动账通知"
                CaptureResult.INVALID -> "解析无效"
            }
        }
    }

    fun saveRule(name: String, keywordRegex: String, flowType: FlowType, categoryId: Long?, accountId: Long?) {
        viewModelScope.launch {
            capturePipeline.saveRule(
                AutoCaptureRule(
                    name = name.trim(),
                    keywordRegex = keywordRegex.trim(),
                    targetFlowType = flowType,
                    targetCategoryId = categoryId,
                    targetAccountId = accountId,
                ),
            )
            statusMessage.value = "已保存自动匹配规则：$name"
        }
    }

    fun toggleRule(rule: AutoCaptureRule, enabled: Boolean) {
        viewModelScope.launch { capturePipeline.toggleRule(rule, enabled) }
    }

    fun deleteRule(id: Long) {
        viewModelScope.launch { capturePipeline.deleteRule(id) }
    }

    fun simulateWeChatPaymentCapture() {
        viewModelScope.launch {
            val draft = PaymentNodeTextParser.parse(
                packageName = "com.tencent.mm",
                nodeTexts = listOf("微信支付", "支付成功", "瑞幸咖啡", "¥19.90", "零钱", "完成"),
            ) ?: return@launch
            val res = capturePipeline.submitDraft(draft, packageName = "com.tencent.mm")
            statusMessage.value = when (res) {
                CaptureResult.SAVED_AS_DRAFT -> "模拟捕获成功：已生成待确认草稿（瑞幸咖啡 ¥19.90）"
                CaptureResult.COMMITTED_AUTO -> "模拟捕获成功：已静默自动入账（瑞幸咖啡 ¥19.90）"
                CaptureResult.SKIPPED_DUPLICATE -> "去重生效：3 分钟内已存在相同支付记录"
                CaptureResult.INVALID -> "无效草稿"
            }
        }
    }

    // --- AI BYOK ---

    fun saveAiConfig(baseUrl: String, apiKey: String, model: String) {
        viewModelScope.launch {
            prefsRepo.saveAiConfig(AiConfig(baseUrl, apiKey, model))
            statusMessage.value = "已保存 AI BYOK 配置"
        }
    }

    fun parseWithAiText(text: String) {
        if (text.isBlank() || isBusy.value) return
        viewModelScope.launch {
            isBusy.value = true
            val state = uiState.value
            val res = aiClient.parseNaturalLanguage(
                inputText = text.trim(),
                config = state.aiConfig,
                accountNames = state.accounts.map { it.name },
                categoryNames = state.categories.map { it.name },
                source = TransactionSource.AI_VOICE,
            )
            res.fold(
                onSuccess = { drafts ->
                    var added = 0
                    for (d in drafts) {
                        val r = capturePipeline.submitDraft(d)
                        if (r == CaptureResult.SAVED_AS_DRAFT || r == CaptureResult.COMMITTED_AUTO) added++
                    }
                    statusMessage.value = if (added > 0) "AI 解析成功，已生成 $added 条待确认草稿" else "未解析出新记录（或已去重）"
                },
                onFailure = { err ->
                    statusMessage.value = "AI 解析失败：${err.message}"
                },
            )
            isBusy.value = false
        }
    }

    fun parseReceiptImageBytes(jpegBytes: ByteArray) {
        if (isBusy.value) return
        viewModelScope.launch {
            isBusy.value = true
            val state = uiState.value
            val res = aiClient.parseReceiptImage(
                jpegBytes = jpegBytes,
                config = state.aiConfig,
                accountNames = state.accounts.map { it.name },
                categoryNames = state.categories.map { it.name },
            )
            res.fold(
                onSuccess = { drafts ->
                    var added = 0
                    for (d in drafts) {
                        val r = capturePipeline.submitDraft(d)
                        if (r == CaptureResult.SAVED_AS_DRAFT || r == CaptureResult.COMMITTED_AUTO) added++
                    }
                    statusMessage.value = "小票 OCR 完成，已生成 $added 条待确认草稿"
                },
                onFailure = { err -> statusMessage.value = "OCR 识别失败：${err.message}" },
            )
            isBusy.value = false
        }
    }

    // --- Bill Import / Export ---

    fun previewBillFile(bytes: ByteArray, fileName: String) {
        viewModelScope.launch {
            isBusy.value = true
            val preview = billService.previewFile(bytes, fileName)
            importPreview.value = preview
            statusMessage.value = "解析完成（${preview.formatLabel}）：识别 ${preview.drafts.size} 条，跳过 ${preview.skippedRows} 行"
            isBusy.value = false
        }
    }

    fun commitBillPreview() {
        val preview = importPreview.value ?: return
        viewModelScope.launch {
            isBusy.value = true
            val summary = billService.commitDrafts(preview.drafts)
            importPreview.value = null
            statusMessage.value = "导入完成：成功 ${summary.importedCount} 条，智能去重 ${summary.duplicateCount} 条"
            isBusy.value = false
        }
    }

    fun clearImportPreview() { importPreview.value = null }

    suspend fun exportCsvBytes(): ByteArray = billService.exportStandardCsv()
    suspend fun exportJsonBytes(): ByteArray = billService.exportStandardJson()

    // --- WebDAV E2EE Sync ---

    fun saveWebDavConfig(config: WebDavConfig) {
        viewModelScope.launch {
            prefsRepo.saveWebDavConfig(config)
            statusMessage.value = "已保存 WebDAV 加密备份配置"
        }
    }

    fun testWebDav(config: WebDavConfig) {
        if (isBusy.value) return
        viewModelScope.launch {
            isBusy.value = true
            prefsRepo.saveWebDavConfig(config)
            val res = webDavEngine.testConnection(config)
            statusMessage.value = res.fold({ it }, { "连接失败：${it.message}" })
            isBusy.value = false
        }
    }

    fun backupToWebDav(config: WebDavConfig) {
        if (isBusy.value) return
        viewModelScope.launch {
            isBusy.value = true
            prefsRepo.saveWebDavConfig(config)
            val res = webDavEngine.backupToWebDav(config)
            res.fold(
                onSuccess = { m ->
                    remoteManifest.value = m
                    statusMessage.value = "AES-256 加密备份成功（${m.transactionCount} 条流水 / ${m.accountCount} 个账户）"
                },
                onFailure = { err -> statusMessage.value = "备份失败：${err.message}" },
            )
            isBusy.value = false
        }
    }

    fun fetchRemoteManifest(config: WebDavConfig) {
        if (isBusy.value) return
        viewModelScope.launch {
            isBusy.value = true
            val res = webDavEngine.fetchRemoteManifest(config)
            res.fold(
                onSuccess = { m ->
                    remoteManifest.value = m
                    statusMessage.value = "已读取云端清单（设备：${m.deviceName}，${m.transactionCount} 条流水）"
                },
                onFailure = { err -> statusMessage.value = "读取清单失败：${err.message}" },
            )
            isBusy.value = false
        }
    }

    fun restoreFromWebDav(config: WebDavConfig) {
        if (isBusy.value) return
        viewModelScope.launch {
            isBusy.value = true
            val res = webDavEngine.restoreFromWebDav(config)
            res.fold(
                onSuccess = { m -> statusMessage.value = "云端恢复成功（${m.transactionCount} 条流水）" },
                onFailure = { err -> statusMessage.value = "恢复失败：${err.message}" },
            )
            isBusy.value = false
        }
    }

    suspend fun exportLocalEncrypted(passphrase: String): ByteArray =
        webDavEngine.exportEncryptedLocal(passphrase).first

    fun importLocalEncrypted(bytes: ByteArray, passphrase: String) {
        viewModelScope.launch {
            isBusy.value = true
            runCatching { webDavEngine.importEncryptedLocal(bytes, passphrase) }
                .fold(
                    onSuccess = { statusMessage.value = "本地加密备份恢复成功" },
                    onFailure = { err -> statusMessage.value = "解密/恢复失败：${err.message}" },
                )
            isBusy.value = false
        }
    }

    private data class CoreData(
        val drafts: List<PendingDraft>,
        val rules: List<AutoCaptureRule>,
        val accounts: List<Account>,
        val categories: List<Category>,
    )

    private data class ConfigBundle(
        val ai: AiConfig,
        val dav: WebDavConfig,
        val silent: Boolean,
        val privilegedMode: PrivilegedMode,
        val privilegedEnabled: Boolean,
    )

    private data class TransientState(
        val preview: BillImportPreview?,
        val manifest: BackupManifest?,
        val privilegedEnv: PrivilegedEnvironmentStatus,
        val busy: Boolean,
        val msg: String?,
    )
}
