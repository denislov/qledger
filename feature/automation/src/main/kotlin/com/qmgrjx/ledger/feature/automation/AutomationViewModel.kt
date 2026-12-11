package com.qmgrjx.ledger.feature.automation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.qmgrjx.ledger.core.capture.CapturePipeline
import com.qmgrjx.ledger.core.capture.CaptureResult
import com.qmgrjx.ledger.core.capture.accessibility.PaymentNodeTextParser
import com.qmgrjx.ledger.core.capture.ai.AiBookkeepingClient
import com.qmgrjx.ledger.core.capture.bill.BillImportExportService
import com.qmgrjx.ledger.core.capture.bill.BillImportCommitSummary
import com.qmgrjx.ledger.core.capture.bill.BillImportPreview
import com.qmgrjx.ledger.core.capture.guessAccountTypeForImportedName
import com.qmgrjx.ledger.core.capture.privileged.PrivilegedEnvironmentStatus
import com.qmgrjx.ledger.core.capture.privileged.PrivilegedMode
import com.qmgrjx.ledger.core.capture.privileged.ShizukuRootCaptureSource
import com.qmgrjx.ledger.core.capture.sync.WebDavBackupEngine
import com.qmgrjx.ledger.core.datastore.UserPreferencesRepository
import com.qmgrjx.ledger.core.domain.LedgerEngine
import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.AccountType
import com.qmgrjx.ledger.core.model.AiConfig
import com.qmgrjx.ledger.core.model.AutoCaptureRule
import com.qmgrjx.ledger.core.model.BackupManifest
import com.qmgrjx.ledger.core.model.Category
import com.qmgrjx.ledger.core.model.FlowType
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.PendingDraft
import com.qmgrjx.ledger.core.model.TransactionSource
import com.qmgrjx.ledger.core.model.WebDavConfig
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

/**
 * The stand-in account for repayment rows whose paying side the export never recorded.
 *
 * Named after what it means rather than after 一木's `无账户` sentinel: that string is data, and a
 * renamed sentinel on the next export would silently stop matching. The user is shown this name
 * and may point the rows somewhere else instead, so nothing depends on the two agreeing.
 */
internal const val UNSPECIFIED_PAYER_NAME = "未指定付款来源"

/** Last in the list on purpose: a placeholder should not sit among the accounts used every day. */
internal const val UNSPECIFIED_PAYER_SORT_ORDER = 999

/**
 * The two halves of a 一木 export, and which one a file is.
 *
 * 一木 exports spending and repayments separately. Neither file alone is a migration: without the
 * transfer sheet every repayment is missing and no credit line's debt ever moves, and without the
 * bill sheet all the spending is missing. Both outcomes still look like a successful import, which
 * is why the screen has to say which half it just read.
 */
enum class BillSheetKind {
    BILLS,
    TRANSFERS,
    ;

    /**
     * The other half of the export.
     *
     * Computed rather than passed to the constructor: naming TRANSFERS from BILLS's own constructor
     * is a forward reference, which Kotlin rejects as an uninitialised entry.
     */
    val companion: BillSheetKind
        get() = if (this == BILLS) TRANSFERS else BILLS

    companion object {
        /** The kind of an already-parsed file, or null when it is not a 一木 sheet at all. */
        fun of(formatLabel: String): BillSheetKind? = when (formatLabel) {
            "一木记账导出的账单" -> BILLS
            "一木记账导出的转账还款" -> TRANSFERS
            else -> null
        }
    }
}

/**
 * Everything the screen draws. Every string here is written for the person using the app:
 * plain sentences, never a raw exception message or an error code. Detail that support may need
 * lives in [diagnostic], which the screen only shows inside a collapsed 详情 block.
 */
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
    /**
     * 「隐藏金额」, which every other screen already honours and this one never did.
     *
     * A user who masks their ledger to use it in public still saw real amounts on the import card,
     * and the failed-row list made that worse by adding one more real amount per line. Defaulted
     * like the rest of this state, so nothing that builds it has to change.
     */
    val hideAmounts: Boolean = false,
    val privilegedEnv: PrivilegedEnvironmentStatus = PrivilegedEnvironmentStatus(),
    val importPreview: BillImportPreview? = null,
    /**
     * Which of 一木's two sheets the preview on screen came from, or null for a third-party file.
     *
     * 一木 splits its export: a bill sheet of ordinary spending, and a separate transfer sheet of
     * repayments and transfers. Importing only one leaves the ledger half-migrated in a way that
     * looks finished — with only the bill sheet every repayment is missing and no credit line's
     * debt ever changes, while the result screen still says the import succeeded.
     */
    val importSheetKind: BillSheetKind? = null,
    /**
     * Which halves of 一木's export have actually been written to this ledger.
     *
     * Recorded at commit time, not when a file is read: choosing a file and then pressing
     * 「先不导入」 must not leave the app believing that half is done, or the warning about the other
     * half disappears for a migration that never happened.
     */
    val committedSheetKinds: Set<BillSheetKind> = emptySet(),
    /**
     * How many account names the user has pointed somewhere by hand.
     *
     * Only used to decide whether offering to clear them is meaningful; the mapping itself is not
     * persisted, so this is at most the size of one migration's worth of decisions.
     */
    val mappedAccountCount: Int = 0,
    /**
     * True when the previewed sheet is one of 一木's pair and the other one has not been imported.
     *
     * Derived from the sheets actually read rather than from what the user believes they own, so
     * it clears by itself as soon as the companion file arrives.
     */
    val importCompanionMissing: Boolean = false,
    val remoteManifest: BackupManifest? = null,
    /** Plain sentence shown when the cloud backup list could not be read. */
    val remoteManifestError: String? = null,
    val isBusy: Boolean = false,
    /** "正在导入 1200 / 3000", null when no import is running. */
    val importProgress: Pair<Int, Int>? = null,
    /** Kept after a finished import so the user can still read it while fixing an account. */
    val importResult: BillImportCommitSummary? = null,
    val statusMessage: String? = null,
    /** Raw technical detail, for the collapsed 详情 block only. */
    val diagnostic: String? = null,
) {
    val isAiReady: Boolean get() = aiConfig.isConfigured
    val isCloudReady: Boolean get() = webDavConfig.isConfigured

    /** 0f..1f for the import bar, or null when nothing is being imported. */
    val importProgressFraction: Float?
        get() = importProgress?.let { (done, total) ->
            if (total <= 0) null else (done.toFloat() / total).coerceIn(0f, 1f)
        }
}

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
    /**
     * Halves of the export that have been committed, so the companion warning clears once both are
     * really in. Deliberately not updated when a file is merely read — see
     * [AutomationUiState.committedSheetKinds].
     */
    private val committedSheetKinds = MutableStateFlow<Set<BillSheetKind>>(emptySet())
    private val remoteManifest = MutableStateFlow<BackupManifest?>(null)
    private val remoteManifestError = MutableStateFlow<String?>(null)
    private val privilegedEnv = MutableStateFlow(PrivilegedEnvironmentStatus())
    private val isBusy = MutableStateFlow(false)
    private val importProgress = MutableStateFlow<Pair<Int, Int>?>(null)
    private val importResult = MutableStateFlow<BillImportCommitSummary?>(null)
    /** "name in the file -> account id here", chosen by the user for accounts this ledger lacks. */
    private val accountMapping = MutableStateFlow<Map<String, Long>>(emptyMap())
    /**
     * The one-line status the screen shows in a snackbar.
     *
     * Three values, and only two of them are "no message":
     *
     *     null       clears the bar. `clearMessage()` is the only thing that should write it —
     *                the screen keys its LaunchedEffect on this value, so setting null cancels a
     *                snackbar that is still on screen, which is an action, not a no-op.
     *     ""         shows an EMPTY snackbar. It passes the `?.let` null check, so it looks like a
     *                message and renders as nothing, and it sits there until it times out. Never
     *                write it "to avoid null"; a branch with nothing to say should write nothing.
     *     otherwise  a real message.
     *
     * That "" trap is why the outcome announcement is a `when` *statement* with `-> Unit` rather
     * than an expression: an expression would have had to produce a String for the branch that
     * does nothing, and neither "" nor null is that.
     */
    private val statusMessage = MutableStateFlow<String?>(null)
    private val diagnostic = MutableStateFlow<String?>(null)

    /** Non-null while an import is running, so the user can stop it. */
    private var importJob: Job? = null

    private val coreDataFlow = combine(
        capturePipeline.observePendingDrafts(),
        capturePipeline.observeRules(),
        ledgerEngine.observeAccounts(),
        ledgerEngine.observeCategories(),
    ) { drafts, rules, accounts, cats -> CoreData(drafts, rules, accounts, cats) }

    /*
     * 隐藏金额 folded in beside the silent flag rather than added as a sixth flow.
     *
     * `combine` has no typed overload past five, and the array form needs an unchecked cast — a
     * price not worth paying to avoid one nested combine. The two presentation toggles are read
     * together and handed on together.
     */
    private val displayPrefsFlow: Flow<Pair<Boolean, Boolean>> = combine(
        prefsRepo.autoCaptureSilent,
        prefsRepo.preferences,
    ) { silent, prefs -> silent to prefs.hideAmounts }

    private val configFlow = combine(
        prefsRepo.aiConfig,
        prefsRepo.webDavConfig,
        displayPrefsFlow,
        prefsRepo.privilegedMode,
        prefsRepo.privilegedCaptureEnabled,
    ) { ai, dav, display, privModeRaw, privEnabled ->
        val mode = runCatching { PrivilegedMode.valueOf(privModeRaw) }.getOrDefault(PrivilegedMode.AUTO)
        ConfigBundle(
            ai = ai,
            dav = dav,
            silent = display.first,
            privilegedMode = mode,
            privilegedEnabled = privEnabled,
            hideAmounts = display.second,
        )
    }

    private val transientFlow = combine(
        importPreview,
        remoteManifest,
        privilegedEnv,
        isBusy,
        statusMessage,
    ) { preview, manifest, env, busy, msg -> TransientState(preview, manifest, env, busy, msg) }

    private val importStateFlow = combine(
        importProgress,
        importResult,
        committedSheetKinds,
        accountMapping,
    ) { progress, result, sheets, mapping ->
        ImportState(progress, result, sheets, mapping.size)
    }

    private val transientExtFlow = combine(
        transientFlow,
        remoteManifestError,
        diagnostic,
    ) { tr, manifestError, diag -> TransientExt(tr, manifestError, diag) }

    val uiState: StateFlow<AutomationUiState> = combine(
        coreDataFlow,
        configFlow,
        transientExtFlow,
        importStateFlow,
    ) { core, cfg, tr, importState ->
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
            hideAmounts = cfg.hideAmounts,
            privilegedEnv = tr.state.privilegedEnv,
            importPreview = tr.state.preview,
            remoteManifest = tr.state.manifest,
            remoteManifestError = tr.manifestError,
            isBusy = tr.state.busy,
            importProgress = importState.progress,
            importResult = importState.result,
            importSheetKind = tr.state.preview?.let { BillSheetKind.of(it.formatLabel) },
            importCompanionMissing = tr.state.preview?.let { BillSheetKind.of(it.formatLabel) }
                ?.let { kind -> kind.companion !in importState.committedSheets } == true,
            committedSheetKinds = importState.committedSheets,
            mappedAccountCount = importState.mappedAccountCount,
            statusMessage = tr.state.msg,
            diagnostic = tr.diag,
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

    fun confirmDraft(draftId: Long, fromId: Long? = null, toId: Long? = null) {
        viewModelScope.launch {
            val ok = capturePipeline.confirmDraft(draftId, overrideAccountId = fromId, overrideTargetAccountId = toId)
            statusMessage.value = if (ok) {
                "已经记进账本，账户余额也一起更新了"
            } else {
                "草稿已保留。请核对转出和转入账户是否属于这笔账单的账本。"
            }
        }
    }

    fun confirmAllDrafts() {
        viewModelScope.launch {
            val count = runCatching { capturePipeline.confirmAllDrafts() }.getOrDefault(0)
            statusMessage.value = if (count > 0) {
                "已经记进账本，共 $count 笔"
            } else {
                "这次没有可以确认的记录"
            }
        }
    }

    fun dismissDraft(draftId: Long) {
        viewModelScope.launch { runCatching { capturePipeline.dismissDraft(draftId) } }
    }

    // --- Rules & accessibility ---

    fun setAutoCaptureSilent(silent: Boolean) {
        viewModelScope.launch { prefsRepo.setAutoCaptureSilent(silent) }
    }

    // --- Deep capture (Shizuku / Root) ---

    fun probePrivilegedEnvironment() {
        viewModelScope.launch {
            val modeRaw = prefsRepo.privilegedMode.first()
            val mode = runCatching { PrivilegedMode.valueOf(modeRaw) }.getOrDefault(PrivilegedMode.AUTO)
            runCatching { privilegedCaptureSource.probeEnvironment(mode) }
                .onSuccess { env ->
                    privilegedEnv.value = env
                    diagnostic.value = envDiagnostic(env, mode)
                }
                .onFailure { err ->
                    diagnostic.value = describeErrorForSupport("检测环境", err)
                    statusMessage.value = "暂时查不出手机能不能深度识别，稍后再点一次"
                }
        }
    }

    fun setPrivilegedMode(mode: PrivilegedMode) {
        viewModelScope.launch {
            prefsRepo.setPrivilegedMode(mode.name)
            runCatching { privilegedCaptureSource.probeEnvironment(mode) }
                .onSuccess { env ->
                    privilegedEnv.value = env
                    diagnostic.value = envDiagnostic(env, mode)
                }
        }
    }

    fun setPrivilegedEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setPrivilegedCaptureEnabled(enabled)
            statusMessage.value = if (enabled) {
                "深度识别已打开，付款通知会自己变成账目"
            } else {
                "深度识别已关闭"
            }
        }
    }

    fun requestShizukuPermission() {
        val requested = runCatching { privilegedCaptureSource.requestShizukuPermission() }.getOrDefault(false)
        statusMessage.value = if (requested) {
            "已经发出授权请求，请在弹出的小窗里点「允许」"
        } else {
            "还没找到能做深度授权的工具，请先装好并打开它，再回来点一次"
        }
    }

    fun scanPrivilegedNotificationsNow() {
        if (isBusy.value) return
        viewModelScope.launch {
            isBusy.value = true
            val res = runCatching { privilegedCaptureSource.scanSystemNotificationsOnce(uiState.value.privilegedMode) }
                .getOrElse { Result.failure(it) }
            res.fold(
                onSuccess = { sum ->
                    statusMessage.value = when {
                        sum.parsedPayments == 0 -> "看了一遍通知，里面没有新的付款"
                        sum.newlyCaptured == 0 -> "认出 ${sum.parsedPayments} 笔付款，都是已经记过的"
                        else -> "新记下 ${sum.newlyCaptured} 笔付款，另外 ${sum.duplicatesSkipped} 笔之前已经记过"
                    }
                },
                onFailure = { err ->
                    diagnostic.value = describeErrorForSupport("扫描通知", err)
                    statusMessage.value = "这次没读成通知：${describeFailure(err)}"
                },
            )
            isBusy.value = false
        }
    }

    fun simulatePrivilegedBankCapture() {
        viewModelScope.launch {
            val res = runCatching { privilegedCaptureSource.simulateBankSmsNotification() }
                .getOrElse { CaptureResult.INVALID }
            statusMessage.value = when (res) {
                CaptureResult.SAVED_AS_DRAFT -> "试成功：招行 ¥268.00（山姆会员商店）已经放进待确认"
                CaptureResult.COMMITTED_AUTO -> "试成功：¥268.00 已经直接记进账本"
                CaptureResult.SKIPPED_DUPLICATE -> "这条刚刚已经记过了，重复的会被跳过"
                CaptureResult.INVALID -> "这条通知里没读出金额，换一条试试"
            }
        }
    }

    fun saveRule(name: String, keywordRegex: String, flowType: FlowType, categoryId: Long?, accountId: Long?) {
        viewModelScope.launch {
            runCatching {
                capturePipeline.saveRule(
                    AutoCaptureRule(
                        name = name.trim(),
                        keywordRegex = keywordRegex.trim(),
                        targetFlowType = flowType,
                        targetCategoryId = categoryId,
                        targetAccountId = accountId,
                    ),
                )
            }.fold(
                onSuccess = { statusMessage.value = "规则已保存：以后看到「$name」这样的账目会自动归类" },
                onFailure = { err ->
                    diagnostic.value = describeErrorForSupport("保存规则", err)
                    statusMessage.value = "规则没保存成功，稍后再试一次"
                },
            )
        }
    }

    fun toggleRule(rule: AutoCaptureRule, enabled: Boolean) {
        viewModelScope.launch { runCatching { capturePipeline.toggleRule(rule, enabled) } }
    }

    fun deleteRule(id: Long) {
        viewModelScope.launch {
            runCatching { capturePipeline.deleteRule(id) }
            statusMessage.value = "规则已删除"
        }
    }

    fun simulateWeChatPaymentCapture() {
        viewModelScope.launch {
            val draft = PaymentNodeTextParser.parse(
                packageName = "com.tencent.mm",
                nodeTexts = listOf("微信支付", "支付成功", "瑞幸咖啡", "¥19.90", "零钱", "完成"),
            ) ?: run {
                statusMessage.value = "这次没能从付款页认出金额，换个页面再试"
                return@launch
            }
            val res = runCatching { capturePipeline.submitDraft(draft, packageName = "com.tencent.mm") }
                .getOrElse { CaptureResult.INVALID }
            statusMessage.value = when (res) {
                CaptureResult.SAVED_AS_DRAFT -> "试成功：瑞幸咖啡 ¥19.90 已经放进待确认"
                CaptureResult.COMMITTED_AUTO -> "试成功：瑞幸咖啡 ¥19.90 已经直接记进账本"
                CaptureResult.SKIPPED_DUPLICATE -> "这笔刚刚已经记过了，重复的会被跳过"
                CaptureResult.INVALID -> "这次没能从付款页认出金额，换个页面再试"
            }
        }
    }

    // --- AI bookkeeping ---

    fun saveAiConfig(baseUrl: String, apiKey: String, model: String) {
        viewModelScope.launch {
            prefsRepo.saveAiConfig(AiConfig(baseUrl.trim(), apiKey.trim(), model.trim()))
            statusMessage.value = if (apiKey.isBlank()) {
                "已清空服务密钥，AI 记账暂时用不了"
            } else {
                "AI 记账设置好了，可以开始用"
            }
        }
    }

    fun parseWithAiText(text: String) {
        if (text.isBlank() || isBusy.value) return
        if (!uiState.value.isAiReady) {
            statusMessage.value = "先设置一下 AI 记账的服务商和密钥，才能用它记账"
            return
        }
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
                    statusMessage.value = if (added > 0) {
                        "听懂了，$added 条记录已经放进待确认"
                    } else {
                        "没听出新的账目，换个说法试试，比如「午饭 38」"
                    }
                },
                onFailure = { err ->
                    diagnostic.value = describeErrorForSupport("AI 解析", err)
                    statusMessage.value = "这次没听懂：${describeFailure(err)}"
                },
            )
            isBusy.value = false
        }
    }

    fun parseReceiptImageBytes(jpegBytes: ByteArray) {
        if (isBusy.value) return
        if (!uiState.value.isAiReady) {
            statusMessage.value = "要用小票记账，需要先设置 AI 记账的服务商和密钥"
            return
        }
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
                    statusMessage.value = if (added > 0) {
                        "小票认出来了，$added 条记录已经放进待确认"
                    } else {
                        "这张小票上没找到金额，换一张清楚的再试"
                    }
                },
                onFailure = { err ->
                    diagnostic.value = describeErrorForSupport("识别小票", err)
                    statusMessage.value = "这张小票没认出来：${describeFailure(err)}"
                },
            )
            isBusy.value = false
        }
    }

    // --- Bill import / export ---

    fun previewBillFile(bytes: ByteArray, fileName: String) {
        viewModelScope.launch {
            isBusy.value = true
            val preview = runCatching { billService.previewFile(bytes, fileName) }.getOrNull()
            if (preview == null) {
                importPreview.value = null
                statusMessage.value = "这个文件打不开，换一个账单文件试试"
            } else {
                importPreview.value = preview
                statusMessage.value = when {
                    preview.drafts.isEmpty() -> "这个文件里没找到能记账的内容，换一个试试"
                    preview.skippedRows > 0 -> "读出 ${preview.drafts.size} 条记录，另有 ${preview.skippedRows} 行没看懂、已跳过"
                    else -> "读出 ${preview.drafts.size} 条记录，等你确认"
                }
            }
            isBusy.value = false
        }
    }

    /**
     * Whether one of the four 「write the mapping and import again」 buttons may start.
     *
     * They end in [commitBillPreview], they write a status message first, and they used to return
     * silently when an import was in flight — so the user pressed a button, was told 「正在补进来」,
     * and watched nothing happen. This is the *first* of the two reasons an import cannot start;
     * asking here is what lets the screen say why at the moment the press is refused.
     */
    private fun canStartImport(): Boolean {
        if (importJob?.isActive != true) return true
        statusMessage.value = "上一批还在导，等它跑完再按一次"
        return false
    }

    /**
     * What to tell the user when a mapping was written but the import it was written for did not
     * start. One function so every call site gives the same advice for the same reason — and so the
     * two very different instructions cannot quietly collapse back into one.
     *
     * [recount] is what the user was about to import, already phrased for the sentence.
     */
    private fun announceNotStarted(outcome: CommitOutcome, recount: String) {
        /*
         * A statement, not an expression, and no `return` tucked inside an arm.
         *
         * `statusMessage` is a `MutableStateFlow<String?>`: a STARTED branch in an expression has to
         * produce something, and the something it produces is a status the user sees. Writing ""
         * there would post an empty snackbar if the branch were ever reached; writing null would
         * silently clear the message. A statement lets the only no-op outcome be an actual no-op,
         * and the compiler still insists every value is covered.
         */
        when (outcome) {
            CommitOutcome.STARTED -> Unit
            CommitOutcome.BUSY ->
                statusMessage.value = "对应关系记下了，等这一批导完再点一次就能补进来"
            // Nothing is running, so waiting would be waiting forever: the file has to be chosen again.
            CommitOutcome.NO_PREVIEW ->
                statusMessage.value = "对应关系记下了。再把一木那份账单选一次，$recount 就会补进来"
        }
    }

    /**
     * Runs the file currently in [importPreview] through the ledger.
     *
     * Callers that announce an outcome have to ask first: writing the message and calling regardless
     * is how 「建好了，正在把那 50 笔补进来」 once appeared above a screen where nothing happened.
     */
    fun commitBillPreview(): CommitOutcome {
        val preview = importPreview.value
        val outcome = commitOutcomeFor(
            hasPreview = preview != null,
            isActive = importJob?.isActive == true,
        )
        if (outcome != CommitOutcome.STARTED) return outcome
        // Non-null here: that is exactly what STARTED means.
        preview ?: return CommitOutcome.NO_PREVIEW
        importJob = viewModelScope.launch {
            isBusy.value = true
            importResult.value = null
            importProgress.value = 0 to preview.drafts.size
            try {
                val summary = billService.commitDrafts(
                    drafts = preview.drafts,
                    onProgress = { done, total -> importProgress.value = done to total },
                    accountMapping = accountMapping.value,
                )
                importResult.value = summary
                // A half of the export counts as imported once its rows are actually written. The
                // preview used to record this the moment a file was read, so choosing a file and
                // then pressing 「先不导入」 left the app believing that half was done.
                if (!summary.rolledBack) {
                    BillSheetKind.of(preview.formatLabel)?.let { kind ->
                        committedSheetKinds.value = committedSheetKinds.value + kind
                    }
                }
                // Keep the preview while anything still needs the user's attention: it is what
                // the retry button re-runs. Re-importing the same rows is safe — the dedup hash
                // index skips what already landed and only the failed rows are inserted.
                if (!summary.rolledBack && summary.failedCount == 0) importPreview.value = null
                // The mapping has done its job once both halves are in and nothing is left over.
                // Clearing it anywhere else breaks something: on every commit it re-fails the rows
                // the mapping had just fixed, and on every file selection it costs a second click
                // for two sheets that share thirteen of fourteen account names.
                if (summary.leftNothingToResolve(committedSheetKinds.value)) clearAccountMapping()
                statusMessage.value = describeImportResult(summary)
            } catch (cancel: CancellationException) {
                // The rows are committed in one transaction, so a cancelled import left the
                // ledger untouched. Saying "nothing was changed" is true here, not a comfort.
                statusMessage.value = "已取消导入，账本没有变动，账单还在上面，可以重新导入"
                importResult.value = null
                throw cancel
            } catch (err: Throwable) {
                diagnostic.value = describeErrorForSupport("导入账单", err)
                statusMessage.value = "导入没有完成，账本没有变动，账单还在上面，可以再点一次"
            } finally {
                importProgress.value = null
                isBusy.value = false
            }
        }
        return CommitOutcome.STARTED
    }

    /**
     * Points one account name from the imported file at an account that exists here, then runs
     * the import again. Already-imported rows are skipped as duplicates, so only the rows that
     * were left out are written.
     */
    fun mapAccountAndRetry(hint: String, accountId: Long) {
        // A blank hint is mappable: it means the file left the account column empty, and the user
        // still has to be able to say where those rows belong.
        if (accountId <= 0L) return
        accountMapping.value = accountMapping.value + (hint.trim() to accountId)
        /*
         * The mapping is kept either way — it is this name's destination from now on — but a
         * press that cannot start the import must say so rather than look like it worked.
         */
        announceNotStarted(commitBillPreview(), "这几笔")
    }

    /**
     * Forgets every 「this name means that account」 decision.
     *
     * Two callers, and both are points where the mapping cannot still be needed: the end of a
     * migration (both halves committed, nothing failed, nothing unmatched — see [commitBillPreview])
     * and the user asking. It must never be called from the middle of a retry: [mapAccountAndRetry]
     * writes a mapping and immediately re-runs the import, so clearing there re-fails the rows the
     * mapping had just fixed and a migration with eighteen missing accounts never converges.
     */
    fun clearAccountMapping() {
        accountMapping.value = emptyMap()
    }

    /**
     * True once both halves of the export are in and this commit left nothing behind.
     *
     * That is the whole test. A migration with a single failed row, or a single unmatched name, is
     * not over: the user is still going to press something, and the mapping is what makes that
     * press work.
     */
    private fun BillImportCommitSummary.leftNothingToResolve(
        committed: Set<BillSheetKind>,
    ): Boolean = !rolledBack &&
        failedCount == 0 &&
        unmatchedAccounts.isEmpty() &&
        isMigrationFinished(committed)

    /** Stops a running import. The batch runs in one transaction, so this rolls back cleanly. */
    fun cancelBillImport() {
        importJob?.cancel()
    }

    private fun describeImportResult(summary: BillImportCommitSummary): String {
        if (summary.rolledBack) {
            return "导入没有完成，账本没有变动，账单还在上面，可以再点一次"
        }
        val parts = mutableListOf("导入完成：新增 ${summary.importedCount} 笔")
        if (summary.duplicateCount > 0) parts += "${summary.duplicateCount} 笔之前就有、已跳过"
        if (summary.failedCount > 0) parts += "${summary.failedCount} 笔还没进来"
        val unmatched = summary.unmatchedAccounts
        if (unmatched.isNotEmpty()) {
            val names = unmatched.take(3).joinToString("、") { "「${it.accountHint}」" }
            val more = if (unmatched.size > 3) " 等 ${unmatched.size} 个账户" else ""
            parts += "$names$more 钱管家里还没有，对应一下再导一次就行"
        }
        return parts.joinToString("，")
    }

    fun clearImportResult() { importResult.value = null }

    fun clearImportPreview() { importPreview.value = null }

    /**
     * Creates the stand-in payer if it is missing, points every unresolved payer at it, and runs
     * the import again — one click instead of four screens.
     *
     * Creating the account alone would accomplish nothing: an account hint resolves by *name*
     * (`resolveAccountId` prefers an explicit mapping, then an exact name, then a contained name),
     * and 一木's `无账户` or a blank cell equals "未指定付款来源" under none of those rules. So the
     * mapping is what actually lets those rows land; the account is just its destination.
     *
     * Only *payer-side* gaps are mapped, and only the ones the file left blank: a missing
     * receiving card has charged nothing yet, and quietly parking it would invent a destination the
     * user never chose. Nor may a name the file *did* write end up here — `花呗` is an account this
     * ledger lacks, not an unnamed payer, and folding it in is how 869 rows once became one
     * placeholder on a fresh install.
     *
     * Balance starts at zero on purpose. The rows replay their own delta when they land
     * (`BalanceDeltaCalculator` takes amount + fee out of the paying side), so seeding the total
     * here as well would count it twice. Verified against the transfer sheet: the 50 unnamed payers
     * are 55,615.15 principal + 6,418.09 fee = exactly 62,033.24.
     *
     * The balance this account ends at is −62,151.24, not −62,033.24: the 118.00 difference is two
     * ordinary bill-sheet expenses whose account cell is blank, and a blank hint is mappable on
     * purpose, so they land here too. Pinned by a test — every total closes either way.
     */
    fun createUnspecifiedPayerAccount() {
        // Same guard as the other two creator buttons, and it was missing here. Without it the
        // account is created, the mapping is written, and then commitBillPreview() quietly returns
        // because an import is still running — so the screen promises rows that are not coming.
        if (!canStartImport()) return
        viewModelScope.launch {
            val gaps = importResult.value
                ?.unmatchedAccounts
                ?.filter { !it.isTargetSide && it.payerNotRecorded }
                ?: emptyList()
            // A hint the user already pointed at an account keeps that destination: pressing this
            // button must not silently undo a choice made in the list above it.
            val pending = gaps.filterNot { accountMapping.value.containsKey(it.accountHint) }
            val hints = pending.map { it.accountHint }.distinct()
            // Rows, not groups. Two hints can stand for 50 rows and 2 rows, and "正在补 2 组"
            // reads as two entries to anyone watching the screen. Counted from the summary, which
            // counted them from the file — never from a constant.
            val gapRows = pending.sumOf { it.rowCount }

            val existing = uiState.value.accounts.firstOrNull {
                it.name == UNSPECIFIED_PAYER_NAME && it.type == AccountType.PAYABLE
            }
            val payerId = existing?.id ?: runCatching {
                ledgerEngine.saveAccount(
                    Account(
                        name = UNSPECIFIED_PAYER_NAME,
                        type = AccountType.PAYABLE,
                        balance = Money.ZERO,
                        creditLimit = Money.ZERO,
                        // Counted in net worth: that money really is owed. Hiding it because the
                        // paying card was not recorded would understate a real debt.
                        includeInNetWorth = true,
                        icon = "payments",
                        // The red of the account palette, so it does not read as a normal wallet.
                        colorArgb = 0xFFC62828L,
                        // Last in the list: a placeholder has no business among accounts used
                        // every day.
                        sortOrder = UNSPECIFIED_PAYER_SORT_ORDER,
                    ),
                )
            }.getOrNull()

            if (payerId == null || payerId <= 0L) {
                statusMessage.value = "这个账户没建成，稍后再试一次"
                return@launch
            }

            if (gapRows == 0) {
                statusMessage.value = if (gaps.isEmpty()) {
                    "「$UNSPECIFIED_PAYER_NAME」已经建好了，下次导入时没有写付款账户的那些会落到它里面"
                } else {
                    "「$UNSPECIFIED_PAYER_NAME」已经建好了，上面那几笔你已经手动指过账户了，没有再动它们"
                }
                return@launch
            }

            accountMapping.value = accountMapping.value + hints.associateWith { payerId }
            /*
             * The mapping is kept whatever happens next — it is what resolves these rows on any
             * later press — but the sentence is only written once the import has actually started.
             * Claiming 「正在补进来」 over a no-op is the one thing the user can see and disprove.
             */
            announceNotStarted(commitBillPreview(), "这 $gapRows 笔")
        }
    }

    /**
     * Creates one account under the exact name a bill file used, then re-runs the import.
     *
     * Only from a click, one name at a time: the user is looking at a row that says
     * 「花呗」 209 笔 when they press it, so the account they get is the one they asked for. This is
     * the difference between this and guessing — a guess happens without them and cannot be
     * undone, this happens because they said so and can be renamed or archived afterwards.
     *
     * The name is copied verbatim, never trimmed into something prettier: the next import matches
     * by name, so 「花呗」 must stay 「花呗」 or the rows it was created for still will not land.
     *
     * Balance is zero. A migrated account's balance is whatever its rows add up to; seeding it with
     * a guessed number would double every row that lands.
     *
     * The type is a guess and is allowed to be one — nothing in the balance arithmetic reads it,
     * only the grouping on the assets screen. See [guessAccountTypeForImportedName].
     */
    fun createAccountForHint(hint: String) {
        val name = hint.trim()
        if (name.isEmpty()) {
            // A blank hint is 「一木没写付款账户」, not an account name. The stand-in payer exists for
            // exactly that case; making an account called "" would be a bug with a nice label.
            statusMessage.value = "这几行一木没写账户名，用上面那个「$UNSPECIFIED_PAYER_NAME」"
            return
        }
        if (!canStartImport()) return

        viewModelScope.launch {
            val existing = uiState.value.accounts.firstOrNull { it.name == name }
            val accountId = existing?.id ?: runCatching {
                ledgerEngine.saveAccount(
                    Account(
                        name = name,
                        type = guessAccountTypeForImportedName(name),
                        balance = Money.ZERO,
                        creditLimit = Money.ZERO,
                        includeInNetWorth = true,
                    ),
                )
            }.getOrNull()

            if (accountId == null || accountId <= 0L) {
                statusMessage.value = "「$name」没建成，稍后再试一次"
                return@launch
            }

            accountMapping.value = accountMapping.value + (name to accountId)
            announceNotStarted(commitBillPreview(), "「$name」的那些记录")
        }
    }

    /**
     * Creates every named account still missing, then imports once.
     *
     * The single-name button is right for one gap and unusable for eighteen: each press re-runs
     * the whole file, so a migration would replay 869 rows eighteen times before anything looked
     * finished. This does the same work with one import at the end.
     *
     * Same rules as [createAccountForHint], applied to each name: verbatim name, zero balance,
     * guessed type, skipped if the account already exists. Groups with no recorded payer are left
     * out — 一木 writing `无账户` is not a name to create, and the stand-in payer covers those rows.
     *
     * Nothing is created that the user did not click for: they are looking at a list of the exact
     * names and row counts when they press this.
     */
    fun createAccountsForEveryUnmatchedHint() {
        if (!canStartImport()) return
        viewModelScope.launch {
            val pending = importResult.value
                ?.unmatchedAccounts
                ?.filter { !it.isTargetSide && !it.payerNotRecorded && it.accountHint.isNotBlank() }
                ?.filterNot { accountMapping.value.containsKey(it.accountHint) }
                ?.distinctBy { it.accountHint }
                ?: emptyList()

            if (pending.isEmpty()) {
                statusMessage.value = "上面没有还要新建的账户了"
                return@launch
            }

            val known = uiState.value.accounts.toMutableList()
            val added = mutableMapOf<String, Long>()
            var reused = 0
            var failed = 0

            for (gap in pending) {
                val name = gap.accountHint.trim()
                val existing = known.firstOrNull { it.name == name }
                if (existing != null) {
                    added[name] = existing.id
                    reused++
                    continue
                }
                val newId = runCatching {
                    ledgerEngine.saveAccount(
                        Account(
                            name = name,
                            type = guessAccountTypeForImportedName(name),
                            balance = Money.ZERO,
                            creditLimit = Money.ZERO,
                            includeInNetWorth = true,
                        ),
                    )
                }.getOrNull()
                if (newId != null && newId > 0L) {
                    added[name] = newId
                    // Kept in step so a name appearing twice in the list is not created twice.
                    known += Account(id = newId, name = name, type = guessAccountTypeForImportedName(name))
                } else {
                    failed++
                }
            }

            if (added.isEmpty()) {
                statusMessage.value = "这些账户都没建成，稍后再试一次"
                return@launch
            }

            val rows = pending
                .filter { added.containsKey(it.accountHint.trim()) }
                .sumOf { it.rowCount }
            accountMapping.value = accountMapping.value + added
            statusMessage.value = buildString {
                append("建好了 ${added.size} 个账户")
                if (reused > 0) append("（其中 $reused 个本来就有）")
                if (failed > 0) append("，$failed 个没建成")
                append("，正在把那 $rows 笔补进来")
            }
            announceNotStarted(commitBillPreview(), "这些账户的记录")
        }
    }

    /** Returns null when the export could not be produced, so the screen can explain it. */
    suspend fun exportCsvBytes(): ByteArray? =
        runCatching { billService.exportStandardCsv() }.getOrNull()

    suspend fun exportJsonBytes(): ByteArray? =
        runCatching { billService.exportStandardJson() }.getOrNull()

    // --- Cloud backup (WebDAV) ---

    fun saveWebDavConfig(config: WebDavConfig) {
        viewModelScope.launch {
            prefsRepo.saveWebDavConfig(config)
            statusMessage.value = configProblem(config) ?: "云端备份设置已保存"
        }
    }

    fun testWebDav(config: WebDavConfig) {
        if (isBusy.value) return
        configProblem(config)?.let { statusMessage.value = it; return }
        viewModelScope.launch {
            isBusy.value = true
            prefsRepo.saveWebDavConfig(config)
            runCatching { webDavEngine.testConnection(config) }.fold(
                onSuccess = { result ->
                    result.fold(
                        onSuccess = { statusMessage.value = "连上了，网盘可以正常备份" },
                        onFailure = { err -> reportCloudFailure("测试连接", "连不上这个网盘", err) },
                    )
                },
                onFailure = { err -> reportCloudFailure("测试连接", "连不上这个网盘", err) },
            )
            isBusy.value = false
        }
    }

    fun backupToWebDav(config: WebDavConfig) {
        if (isBusy.value) return
        configProblem(config)?.let { statusMessage.value = it; return }
        viewModelScope.launch {
            isBusy.value = true
            prefsRepo.saveWebDavConfig(config)
            runCatching { webDavEngine.backupToWebDav(config) }.fold(
                onSuccess = { result ->
                    result.fold(
                        onSuccess = { m ->
                            remoteManifest.value = m
                            remoteManifestError.value = null
                            statusMessage.value = "备份完成：${m.transactionCount} 条流水、${m.accountCount} 个账户已加密上传"
                        },
                        onFailure = { err -> reportCloudFailure("上传备份", "备份没完成", err) },
                    )
                },
                onFailure = { err -> reportCloudFailure("上传备份", "备份没完成", err) },
            )
            isBusy.value = false
        }
    }

    fun fetchRemoteManifest(config: WebDavConfig) {
        if (isBusy.value) return
        configProblem(config)?.let { statusMessage.value = it; return }
        viewModelScope.launch {
            isBusy.value = true
            remoteManifestError.value = null
            runCatching { webDavEngine.fetchRemoteManifest(config) }.fold(
                onSuccess = { result ->
                    result.fold(
                        onSuccess = { m ->
                            remoteManifest.value = m
                            remoteManifestError.value = null
                            statusMessage.value = "找到云端备份了，设备名是「${m.deviceName}」"
                        },
                        onFailure = { err ->
                            remoteManifestError.value = "没读到云端的备份。${describeFailure(err)}"
                            diagnostic.value = describeErrorForSupport("读取云端备份", err)
                        },
                    )
                },
                onFailure = { err ->
                    remoteManifestError.value = "没读到云端的备份。${describeFailure(err)}"
                    diagnostic.value = describeErrorForSupport("读取云端备份", err)
                },
            )
            isBusy.value = false
        }
    }

    fun clearRemoteManifestError() { remoteManifestError.value = null }

    fun restoreFromWebDav(config: WebDavConfig) {
        if (isBusy.value) return
        configProblem(config)?.let { statusMessage.value = it; return }
        viewModelScope.launch {
            isBusy.value = true
            runCatching { webDavEngine.restoreFromWebDav(config) }.fold(
                onSuccess = { result ->
                    result.fold(
                        onSuccess = { m ->
                            statusMessage.value = "恢复完成，${m.transactionCount} 条流水已经回到账本"
                        },
                        onFailure = { err -> reportCloudFailure("云端恢复", "恢复没完成", err) },
                    )
                },
                onFailure = { err -> reportCloudFailure("云端恢复", "恢复没完成", err) },
            )
            isBusy.value = false
        }
    }

    /** Returns null when the encrypted file could not be built. */
    suspend fun exportLocalEncrypted(passphrase: String): ByteArray? =
        runCatching { webDavEngine.exportEncryptedLocal(passphrase).first }.getOrNull()

    fun importLocalEncrypted(bytes: ByteArray, passphrase: String) {
        viewModelScope.launch {
            isBusy.value = true
            runCatching { webDavEngine.importEncryptedLocal(bytes, passphrase) }
                .fold(
                    onSuccess = { statusMessage.value = "恢复完成，账本已经回到这台手机" },
                    onFailure = { err -> reportCloudFailure("恢复换机备份", "没能恢复", err) },
                )
            isBusy.value = false
        }
    }

    // --- Copy helpers -------------------------------------------------------

    private fun reportCloudFailure(step: String, lead: String, err: Throwable) {
        diagnostic.value = describeErrorForSupport(step, err)
        statusMessage.value = "$lead：${describeFailure(err)}"
    }

    private fun envDiagnostic(env: PrivilegedEnvironmentStatus, mode: PrivilegedMode): String =
        "这说明：手机上有没有可用的授权工具，以及现在用的是哪一种。\n" +
            "授权工具一（Shizuku）：" + env.shizukuStatus.displayNameZh + "\n" +
            "授权工具二（Root）：" + (if (env.hasRoot) "可用" else "不可用") + "\n" +
            "当前识别通道：" + env.activeBackend + "\n" +
            "识别方式：" + mode.displayNameZh

    /**
     * What the person reads when something fails. Never the exception text: the raw detail goes to
     * [diagnostic] instead, behind the collapsed 详情 block.
     */
    private fun describeFailure(err: Throwable): String = when (err) {
        is UnknownHostException, is ConnectException -> "连不上网络，检查一下网络或网盘地址再试"
        is SocketTimeoutException -> "等太久没回应，网速慢的时候稍后再试"
        is IOException -> "网络断了一下，稍后再试一次"
        else -> {
            val raw = err.message.orEmpty()
            when {
                raw.contains("填写") || raw.contains("完整") -> "上面的信息还没填完整"
                raw.contains("密码") || raw.contains("解密") || raw.contains("passphrase") ->
                    "备份密码不对，或者这个文件不是这台手机导出的"
                raw.contains("401") || raw.contains("403") ->
                    "账号或应用密码不对，请到网盘里重新生成一个"
                raw.contains("404") -> "网盘地址或文件夹不存在，检查一下地址"
                else -> "这次没有成功，过一会儿再试一次"
            }
        }
    }

    private fun describeErrorForSupport(step: String, err: Throwable): String =
        step + " 失败：" + err::class.java.simpleName +
            (err.message?.let { "：" + it } ?: "")

    private fun configProblem(config: WebDavConfig): String? = when {
        config.serverUrl.isBlank() -> "还没填网盘地址"
        config.username.isBlank() -> "还没填网盘账号"
        config.password.isBlank() -> "还没填网盘的应用密码（不是登录密码）"
        config.encryptionPassphrase.length < 6 -> "备份密码至少要 6 位，改好再试"
        else -> null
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
        val hideAmounts: Boolean,
    )

    private data class TransientState(
        val preview: BillImportPreview?,
        val manifest: BackupManifest?,
        val privilegedEnv: PrivilegedEnvironmentStatus,
        val busy: Boolean,
        val msg: String?,
    )

    private data class ImportState(
        val progress: Pair<Int, Int>?,
        val result: BillImportCommitSummary?,
        val committedSheets: Set<BillSheetKind>,
        val mappedAccountCount: Int,
    )

    private data class TransientExt(
        val state: TransientState,
        val manifestError: String?,
        val diag: String?,
    )
}
