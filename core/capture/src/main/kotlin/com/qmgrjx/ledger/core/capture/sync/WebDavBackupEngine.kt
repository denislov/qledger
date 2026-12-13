package com.qmgrjx.ledger.core.capture.sync

import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.TermDeposit
import android.os.Build
import androidx.room.withTransaction
import com.qmgrjx.ledger.core.database.QLedgerDatabase
import com.qmgrjx.ledger.core.database.entity.AccountEntity
import com.qmgrjx.ledger.core.database.entity.AccountLoanTermsEntity
import com.qmgrjx.ledger.core.database.entity.AccountProfileEntity
import com.qmgrjx.ledger.core.database.entity.DepositEntity
import com.qmgrjx.ledger.core.database.entity.AccountStatementRuleEntity
import com.qmgrjx.ledger.core.database.entity.AutoCaptureRuleEntity
import com.qmgrjx.ledger.core.database.entity.BudgetEntity
import com.qmgrjx.ledger.core.database.entity.CategoryEntity
import com.qmgrjx.ledger.core.database.entity.DebtRecordEntity
import com.qmgrjx.ledger.core.database.entity.FxRateEntity
import com.qmgrjx.ledger.core.database.entity.HoldingEntity
import com.qmgrjx.ledger.core.database.entity.InstallmentPlanEntity
import com.qmgrjx.ledger.core.database.entity.LedgerEntity
import com.qmgrjx.ledger.core.database.entity.RecurringRuleEntity
import com.qmgrjx.ledger.core.database.entity.TagEntity
import com.qmgrjx.ledger.core.database.entity.TransactionEntity
import com.qmgrjx.ledger.core.database.entity.TransactionTagCrossRef
import com.qmgrjx.ledger.core.model.BackupManifest
import com.qmgrjx.ledger.core.model.AccountType
import com.qmgrjx.ledger.core.model.DEFAULT_BILLING_DAY
import com.qmgrjx.ledger.core.model.DEFAULT_REPAYMENT_DAY
import com.qmgrjx.ledger.core.model.WebDavConfig
import com.qmgrjx.ledger.core.model.editingFields
import com.qmgrjx.ledger.core.model.hasStatementCycle
import com.qmgrjx.ledger.core.model.validateCardTerms
import com.qmgrjx.ledger.core.security.CryptoBox
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class BackupPayload(
    val formatVersion: Int = 1,
    val ledgers: List<LedgerDto>,
    val accounts: List<AccountDto>,
    val categories: List<CategoryDto>,
    val tags: List<TagDto>,
    val transactions: List<TransactionDto>,
    val tagRefs: List<TagRefDto>,
    val fxRates: List<FxRateDto>,
    val holdings: List<HoldingDto>,
    val budgets: List<BudgetDto>,
    val recurringRules: List<RecurringRuleDto>,
    val debts: List<DebtDto>,
    val installments: List<InstallmentDto>,
    val captureRules: List<CaptureRuleDto>,
    val statementRules: List<StatementRuleDto> = emptyList(),
    val loanPlans: LoanPlanBackup = LoanPlanBackup(),
)

@Serializable
data class StatementRuleDto(val accountId: Long, val startsEpochDay: Long, val billingDay: Int, val repaymentDay: Int)

@Serializable data class LedgerDto(val id: Long, val name: String, val icon: String, val defaultCurrency: String, val isIsolatedAssets: Boolean, val isArchived: Boolean, val sortOrder: Int)
@Serializable
data class AccountDto(
    val id: Long, val name: String, val type: String, val currencyCode: String, val balanceScaled: Long,
    val creditLimitScaled: Long, val billingDay: Int?, val repaymentDay: Int?, val scopeLedgerId: Long?,
    val includeInNetWorth: Boolean, val icon: String, val colorArgb: Long, val isArchived: Boolean,
    val sortOrder: Int, val profile: AccountProfileDto = AccountProfileDto(), val loan: AccountLoanDto? = null,
    val deposit: DepositDto? = null,
)

@Serializable
data class DepositDto(val principal: Long, val start: Long, val months: Int, val rate: String)

@Serializable
data class AccountProfileDto(
    val alias: String = "",
    val note: String = "",
    val displayGroup: String = "",
    val institution: String = "",
    val cardLastFour: String = "",
    val expirationEpochDay: Long? = null,
    val acquisitionEpochDay: Long? = null,
    val acquisitionCostScaled: Long? = null,
    val creditGroup: String = "",
    val annualFeeScaled: Long? = null,
    val annualFeeDay: String = "",
)

@Serializable
data class AccountLoanDto(
    val principalScaled: Long,
    val startEpochDay: Long? = null,
    val termMonths: Int? = null,
    val annualInterestPercent: String? = null,
)
@Serializable data class CategoryDto(val id: Long, val parentId: Long?, val name: String, val flowType: String, val icon: String, val colorArgb: Long, val sortOrder: Int, val isArchived: Boolean)
@Serializable data class TagDto(val id: Long, val name: String, val colorArgb: Long)
@Serializable data class TransactionDto(val id: Long, val ledgerId: Long, val type: String, val accountId: Long, val targetAccountId: Long?, val categoryId: Long?, val originalAmountScaled: Long, val originalCurrency: String, val exchangeRate: String, val accountAmountScaled: Long, val targetAmountScaled: Long?, val feeAmountScaled: Long, val occurredAtEpochMs: Long, val linkedTransactionId: Long?, val reimbursementStatus: String, val merchant: String, val member: String, val project: String, val note: String, val receiptUri: String?, val source: String, val dedupHash: String?)
@Serializable data class TagRefDto(val transactionId: Long, val tagId: Long)
@Serializable data class FxRateDto(val baseCurrency: String, val quoteCurrency: String, val rateDecimal: String, val updatedAtMs: Long)
@Serializable data class HoldingDto(val id: Long, val accountId: Long, val marketType: String, val symbol: String, val name: String, val sharesDecimal: String, val avgCostDecimal: String, val currencyCode: String, val latestPriceDecimal: String, val totalDividendsScaled: Long, val priceUpdatedAtMs: Long)
@Serializable data class BudgetDto(
    val id: Long,
    val ledgerId: Long,
    val categoryId: Long?,
    val periodType: String,
    val limitScaled: Long,
    val rolloverEnabled: Boolean,
    // Added in v1.0.2; defaults keep older backup files restorable.
    val currencyCode: String = "CNY",
    val startYearMonth: Int = 0,
)
@Serializable data class RecurringRuleDto(val id: Long, val name: String, val ledgerId: Long, val type: String, val accountId: Long, val targetAccountId: Long?, val categoryId: Long?, val amountScaled: Long, val currencyCode: String, val frequency: String, val dayOfMonthOrWeek: Int, val nextRunEpochDay: Long, val autoPost: Boolean, val isEnabled: Boolean, val note: String)
@Serializable data class DebtDto(val id: Long, val ledgerId: Long, val direction: String, val counterparty: String, val accountId: Long, val currencyCode: String, val principalScaled: Long, val repaidScaled: Long, val occurredAtEpochMs: Long, val dueEpochDay: Long?, val status: String, val note: String)
@Serializable data class InstallmentDto(val id: Long, val ledgerId: Long, val accountId: Long, val categoryId: Long?, val title: String, val currencyCode: String, val totalPrincipalScaled: Long, val feePerPeriodScaled: Long, val totalPeriods: Int, val completedPeriods: Int, val startEpochDay: Long, val nextDueEpochDay: Long, val note: String, val postedPrincipalScaled: Long? = null, val originalTransactionId: Long? = null)
@Serializable data class CaptureRuleDto(val id: Long, val name: String, val packageFilter: String, val keywordRegex: String, val targetFlowType: String, val targetCategoryId: Long?, val targetAccountId: Long?, val targetLedgerId: Long?, val priority: Int, val isEnabled: Boolean)

/**
 * End-to-end encrypted (GZIP + AES-256-GCM) WebDAV & local backup engine.
 * Compatible with Jianguoyun (坚果云), Nextcloud, Synology WebDAV, etc.
 */
@Singleton
class WebDavBackupEngine @Inject constructor(
    private val db: QLedgerDatabase,
    private val client: OkHttpClient,
    private val json: Json,
) {
    private val octetMedia = "application/octet-stream".toMediaType()
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    suspend fun testConnection(config: WebDavConfig): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(config.serverUrl.isNotBlank() && config.username.isNotBlank()) { "请填写服务器地址与账号" }
            val auth = Credentials.basic(config.username, config.password)
            val folderUrl = buildFolderUrl(config)
            ensureFolder(folderUrl, auth)
            "WebDAV 连接成功（目录已就绪）"
        }
    }

    suspend fun backupToWebDav(config: WebDavConfig): Result<BackupManifest> = withContext(Dispatchers.IO) {
        runCatching {
            require(config.isConfigured) { "请先完整填写 WebDAV 信息与至少 6 位加密主密码" }
            val auth = Credentials.basic(config.username, config.password)
            val folderUrl = buildFolderUrl(config)
            ensureFolder(folderUrl, auth)

            val (encrypted, manifest) = buildEncryptedSnapshot(config.encryptionPassphrase)
            putBytes("$folderUrl/qledger-backup.enc", encrypted, octetMedia, auth)
            putBytes("$folderUrl/manifest.json", json.encodeToString(manifest).toByteArray(Charsets.UTF_8), jsonMedia, auth)
            manifest
        }
    }

    suspend fun fetchRemoteManifest(config: WebDavConfig): Result<BackupManifest> = withContext(Dispatchers.IO) {
        runCatching {
            require(config.serverUrl.isNotBlank()) { "请先配置 WebDAV 服务器" }
            val auth = Credentials.basic(config.username, config.password)
            val folderUrl = buildFolderUrl(config)
            val bytes = getBytes("$folderUrl/manifest.json", auth)
            json.decodeFromString<BackupManifest>(String(bytes, Charsets.UTF_8))
        }
    }

    suspend fun restoreFromWebDav(config: WebDavConfig): Result<BackupManifest> = withContext(Dispatchers.IO) {
        runCatching {
            require(config.isConfigured) { "请先完整填写 WebDAV 信息与加密主密码" }
            val auth = Credentials.basic(config.username, config.password)
            val folderUrl = buildFolderUrl(config)
            val manifest = runCatching {
                val mBytes = getBytes("$folderUrl/manifest.json", auth)
                json.decodeFromString<BackupManifest>(String(mBytes, Charsets.UTF_8))
            }.getOrNull()

            val encrypted = getBytes("$folderUrl/qledger-backup.enc", auth)
            restoreEncryptedBytes(encrypted, config.encryptionPassphrase, manifest?.payloadSha256)
            manifest ?: BackupManifest(
                deviceName = "WebDAV",
                createdAtEpochMs = System.currentTimeMillis(),
                transactionCount = db.transactionDao().getAllOnce().size,
                accountCount = db.accountDao().getAllOnce().size,
                holdingCount = db.holdingDao().getAllOnce().size,
                payloadSha256 = "",
            )
        }
    }

    suspend fun exportEncryptedLocal(passphrase: String): Pair<ByteArray, BackupManifest> =
        withContext(Dispatchers.IO) { buildEncryptedSnapshot(passphrase) }

    suspend fun importEncryptedLocal(encrypted: ByteArray, passphrase: String) =
        withContext(Dispatchers.IO) { restoreEncryptedBytes(encrypted, passphrase, expectedSha256 = null) }

    private suspend fun buildEncryptedSnapshot(passphrase: String): Pair<ByteArray, BackupManifest> {
        val payload = readBackupPayload()
        val plainJsonBytes = json.encodeToString(payload).toByteArray(Charsets.UTF_8)
        val compressed = gzip(plainJsonBytes)
        val sha256 = CryptoBox.sha256Hex(compressed)
        val encrypted = CryptoBox.encrypt(compressed, passphrase)

        val manifest = BackupManifest(
            deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim().ifBlank { "Android" },
            createdAtEpochMs = System.currentTimeMillis(),
            transactionCount = payload.transactions.size,
            accountCount = payload.accounts.size,
            holdingCount = payload.holdings.size,
            payloadSha256 = sha256,
        )
        return encrypted to manifest
    }

    private suspend fun readBackupPayload(): BackupPayload = db.withTransaction {
        BackupPayload(
            ledgers = db.ledgerDao().getAllOnce().map { LedgerDto(it.id, it.name, it.icon, it.defaultCurrency, it.isIsolatedAssets, it.isArchived, it.sortOrder) },
            accounts = db.accountDao().getAllOnce().map { it.toBackupAccount() },
            categories = db.categoryDao().getAllOnce().map { CategoryDto(it.id, it.parentId, it.name, it.flowType, it.icon, it.colorArgb, it.sortOrder, it.isArchived) },
            tags = db.tagDao().getAllOnce().map { TagDto(it.id, it.name, it.colorArgb) },
            transactions = db.transactionDao().getAllOnce().map { TransactionDto(it.id, it.ledgerId, it.type, it.accountId, it.targetAccountId, it.categoryId, it.originalAmountScaled, it.originalCurrency, it.exchangeRate, it.accountAmountScaled, it.targetAmountScaled, it.feeAmountScaled, it.occurredAtEpochMs, it.linkedTransactionId, it.reimbursementStatus, it.merchant, it.member, it.project, it.note, it.receiptUri, it.source, it.dedupHash) },
            tagRefs = db.transactionDao().getAllTagCrossRefsOnce().map { TagRefDto(it.transactionId, it.tagId) },
            fxRates = db.fxRateDao().getAllOnce().map { FxRateDto(it.baseCurrency, it.quoteCurrency, it.rateDecimal, it.updatedAtMs) },
            holdings = db.holdingDao().getAllOnce().map { HoldingDto(it.id, it.accountId, it.marketType, it.symbol, it.name, it.sharesDecimal, it.avgCostDecimal, it.currencyCode, it.latestPriceDecimal, it.totalDividendsScaled, it.priceUpdatedAtMs) },
            budgets = db.budgetDao().getAllOnce().map {
                BudgetDto(
                    id = it.id,
                    ledgerId = it.ledgerId,
                    categoryId = it.categoryId,
                    periodType = it.periodType,
                    limitScaled = it.limitScaled,
                    rolloverEnabled = it.rolloverEnabled,
                    currencyCode = it.currencyCode,
                    startYearMonth = it.startYearMonth,
                )
            },
            recurringRules = db.recurringRuleDao().getAllOnce().map { RecurringRuleDto(it.id, it.name, it.ledgerId, it.type, it.accountId, it.targetAccountId, it.categoryId, it.amountScaled, it.currencyCode, it.frequency, it.dayOfMonthOrWeek, it.nextRunEpochDay, it.autoPost, it.isEnabled, it.note) },
            debts = db.debtRecordDao().getAllOnce().map { DebtDto(it.id, it.ledgerId, it.direction, it.counterparty, it.accountId, it.currencyCode, it.principalScaled, it.repaidScaled, it.occurredAtEpochMs, it.dueEpochDay, it.status, it.note) },
            installments = db.installmentPlanDao().getAllOnce().map { InstallmentDto(it.id, it.ledgerId, it.accountId, it.categoryId, it.title, it.currencyCode, it.totalPrincipalScaled, it.feePerPeriodScaled, it.totalPeriods, it.completedPeriods, it.startEpochDay, it.nextDueEpochDay, it.note, it.postedPrincipalScaled, it.originalTransactionId) },
            captureRules = db.autoCaptureRuleDao().getAllOnce().map { CaptureRuleDto(it.id, it.name, it.packageFilter, it.keywordRegex, it.targetFlowType, it.targetCategoryId, it.targetAccountId, it.targetLedgerId, it.priority, it.isEnabled) },
            statementRules = db.accountDao().getAllStatementRules().map {
                StatementRuleDto(it.accountId, it.startsEpochDay, it.billingDay, it.repaymentDay)
            },
            loanPlans = db.loanPlanDao().exportPlans(),
        )
    }

    private suspend fun restoreEncryptedBytes(
        encrypted: ByteArray,
        passphrase: String,
        expectedSha256: String?,
    ) {
        val compressed = CryptoBox.decrypt(encrypted, passphrase)
        if (!expectedSha256.isNullOrBlank()) {
            require(CryptoBox.sha256Hex(compressed) == expectedSha256) { "备份文件 SHA-256 校验失败，可能已损坏" }
        }
        val plainJson = String(gunzip(compressed), Charsets.UTF_8)
        val payload = json.decodeFromString<BackupPayload>(plainJson)
        validateBackup(payload)

        db.withTransaction {
            db.transactionDao().deleteAll()
            db.tagDao().deleteAll()
            db.holdingDao().deleteAll()
            db.budgetDao().deleteAll()
            db.recurringRuleDao().deleteAll()
            db.debtRecordDao().deleteAll()
            db.installmentPlanDao().deleteAll()
            db.autoCaptureRuleDao().deleteAll()
            db.categoryDao().deleteAll()
            db.accountDao().deleteAll()
            db.ledgerDao().deleteAll()

            db.ledgerDao().insertAll(payload.ledgers.map { LedgerEntity(it.id, it.name, it.icon, it.defaultCurrency, it.isIsolatedAssets, it.isArchived, it.sortOrder) })
            db.accountDao().insertAll(payload.accounts.map { it.toAccountEntity() })
            val accountRules = payload.statementRules.groupBy { it.accountId }
            db.accountDao().putStatementRules(payload.accounts.filter { isStatementAccountType(it.type) }.flatMap { account ->
                accountRules[account.id].orEmpty().map {
                    AccountStatementRuleEntity(it.accountId, it.startsEpochDay, it.billingDay, it.repaymentDay)
                }.ifEmpty {
                    listOf(AccountStatementRuleEntity(
                        account.id, LocalDate.MIN.toEpochDay(),
                        (account.billingDay ?: DEFAULT_BILLING_DAY).coerceIn(1, 28),
                        (account.repaymentDay ?: DEFAULT_REPAYMENT_DAY).coerceIn(1, 28),
                    ))
                }
            })
            db.categoryDao().insertAll(payload.categories.map { CategoryEntity(it.id, it.parentId, it.name, it.flowType, it.icon, it.colorArgb, it.sortOrder, it.isArchived) })
            db.tagDao().insertAll(payload.tags.map { TagEntity(it.id, it.name, it.colorArgb) })
            db.transactionDao().insertAll(payload.transactions.map { TransactionEntity(it.id, it.ledgerId, it.type, it.accountId, it.targetAccountId, it.categoryId, it.originalAmountScaled, it.originalCurrency, it.exchangeRate, it.accountAmountScaled, it.targetAmountScaled, it.feeAmountScaled, it.occurredAtEpochMs, it.linkedTransactionId, it.reimbursementStatus, it.merchant, it.member, it.project, it.note, it.receiptUri, it.source, it.dedupHash) })
            db.loanPlanDao().importPlans(payload.loanPlans)
            db.transactionDao().insertTagCrossRefs(payload.tagRefs.map { TransactionTagCrossRef(it.transactionId, it.tagId) })
            db.fxRateDao().upsertAll(payload.fxRates.map { FxRateEntity(it.baseCurrency, it.quoteCurrency, it.rateDecimal, it.updatedAtMs) })
            db.holdingDao().insertAll(payload.holdings.map { HoldingEntity(it.id, it.accountId, it.marketType, it.symbol, it.name, it.sharesDecimal, it.avgCostDecimal, it.currencyCode, it.latestPriceDecimal, it.totalDividendsScaled, it.priceUpdatedAtMs) })
            db.budgetDao().insertAll(
                payload.budgets.map {
                    BudgetEntity(
                        id = it.id,
                        ledgerId = it.ledgerId,
                        categoryId = it.categoryId,
                        periodType = it.periodType,
                        limitScaled = it.limitScaled,
                        currencyCode = it.currencyCode,
                        rolloverEnabled = it.rolloverEnabled,
                        startYearMonth = it.startYearMonth,
                    )
                },
            )
            db.recurringRuleDao().insertAll(payload.recurringRules.map { RecurringRuleEntity(it.id, it.name, it.ledgerId, it.type, it.accountId, it.targetAccountId, it.categoryId, it.amountScaled, it.currencyCode, it.frequency, it.dayOfMonthOrWeek, it.nextRunEpochDay, it.autoPost, it.isEnabled, it.note) })
            db.debtRecordDao().insertAll(payload.debts.map { DebtRecordEntity(it.id, it.ledgerId, it.direction, it.counterparty, it.accountId, it.currencyCode, it.principalScaled, it.repaidScaled, it.occurredAtEpochMs, it.dueEpochDay, it.status, it.note) })
            db.installmentPlanDao().insertAll(payload.installments.map { InstallmentPlanEntity(it.id, it.ledgerId, it.accountId, it.categoryId, it.title, it.currencyCode, it.totalPrincipalScaled, it.feePerPeriodScaled, it.totalPeriods, it.completedPeriods, it.startEpochDay, it.nextDueEpochDay, it.note, it.postedPrincipalScaled, it.originalTransactionId) })
            db.autoCaptureRuleDao().insertAll(payload.captureRules.map { AutoCaptureRuleEntity(it.id, it.name, it.packageFilter, it.keywordRegex, it.targetFlowType, it.targetCategoryId, it.targetAccountId, it.targetLedgerId, it.priority, it.isEnabled) })
        }
    }

    private fun validateBackup(payload: BackupPayload) {
        payload.loanPlans.validate(payload.accounts, payload.transactions)
        require(payload.formatVersion == 1) { "此版本无法读取该备份格式" }
        val ledgerIds = payload.ledgers.mapTo(mutableSetOf()) { it.id }
        val accountIds = payload.accounts.mapTo(mutableSetOf()) { it.id }
        val transactionIds = payload.transactions.mapTo(mutableSetOf()) { it.id }
        val tagIds = payload.tags.mapTo(mutableSetOf()) { it.id }
        require(ledgerIds.size == payload.ledgers.size && accountIds.size == payload.accounts.size &&
            transactionIds.size == payload.transactions.size && tagIds.size == payload.tags.size
        ) { "备份中存在重复的账本、账户、账单或标签编号" }
        require(payload.accounts.all { it.scopeLedgerId == null || it.scopeLedgerId in ledgerIds }) {
            "备份中有账户缺少所属账本"
        }
        val statementAccounts = payload.accounts.filter { isStatementAccountType(it.type) }.mapTo(hashSetOf()) { it.id }
        require(payload.statementRules.groupBy { it.accountId }.all { (accountId, rules) ->
            accountId in statementAccounts && rules.minOf { it.startsEpochDay } == LocalDate.MIN.toEpochDay() &&
                rules.distinctBy { it.startsEpochDay }.size == rules.size && rules.all {
                    it.billingDay in 1..31 && it.repaymentDay in 1..31 &&
                        it.startsEpochDay in LocalDate.MIN.toEpochDay()..LocalDate.MAX.toEpochDay()
                }
        }) { "备份中有无效的账户账期规则" }
        for (account in payload.accounts) {
            val profile = account.profile
            account.deposit?.let {
                require(account.type == AccountType.BANK.name) { "定期存款需要储蓄卡" }
                TermDeposit(Money(it.principal), LocalDate.ofEpochDay(it.start), it.months, it.rate)
            }
            validateCardTerms(
                account.type == AccountType.CREDIT_CARD.name, account.creditLimitScaled,
                profile.creditGroup, profile.annualFeeScaled, profile.annualFeeDay,
            )
            require(profile.cardLastFour.isEmpty() || profile.cardLastFour.matches(Regex("[0-9]{4}"))) {
                "备份中有无效的卡号末四位"
            }
            require(profile.acquisitionCostScaled == null || profile.acquisitionCostScaled >= 0L) { "备份中有无效的购置成本" }
            listOfNotNull(profile.expirationEpochDay, profile.acquisitionEpochDay, account.loan?.startEpochDay).forEach {
                require(runCatching { LocalDate.ofEpochDay(it) }.isSuccess) { "备份中有无效的账户日期" }
            }
            account.loan?.let { loan ->
                require(loan.termMonths == null || loan.termMonths > 0) { "备份中有无效的贷款期数" }
                require(loan.annualInterestPercent == null || (loan.annualInterestPercent.toBigDecimalOrNull()?.signum() ?: -1) >= 0) {
                    "备份中有无效的贷款利率"
                }
            }
        }
        require(payload.transactions.all { transaction ->
            transaction.ledgerId in ledgerIds && transaction.accountId in accountIds &&
                (transaction.targetAccountId == null || transaction.targetAccountId in accountIds)
        }) { "备份中有账单缺少所属账本或关联账户" }
        val originalPurchases = payload.transactions.filter { it.type == "INSTALLMENT_BUY" }.mapTo(hashSetOf()) { it.id }
        val originalIds = payload.installments.mapNotNull { it.originalTransactionId }
        require(originalIds.all { it in originalPurchases } && originalIds.size == originalIds.toSet().size &&
            payload.installments.all { it.postedPrincipalScaled?.let { paid -> paid in 0..it.totalPrincipalScaled } != false }
        ) { "备份中有无效的分期进度或原消费" }
        require(payload.tagRefs.all { it.transactionId in transactionIds && it.tagId in tagIds }) {
            "备份中有标签引用了不存在的账单或标签"
        }
        val hashes = payload.transactions.mapNotNull { it.dedupHash }
        require(hashes.size == hashes.toSet().size) { "备份中有重复的导入记录" }
    }

    private fun AccountEntity.toBackupAccount(): AccountDto {
        val loan = loanTerms.takeIf { isLoanAccountType(type) }
        return AccountDto(
            id, name, type, currencyCode, balanceScaled,
            // Keep this amount readable by format-v1 clients that stored it under creditLimitScaled.
            loan?.loanPrincipalScaled ?: creditLimitScaled, billingDay, repaymentDay, scopeLedgerId,
            includeInNetWorth, icon, colorArgb, isArchived, sortOrder,
            AccountProfileDto(
                profile.alias, profile.note, profile.displayGroup, profile.institution, profile.cardLastFour,
                profile.expirationEpochDay, profile.acquisitionEpochDay, profile.acquisitionCostScaled,
                profile.creditGroup, profile.annualFeeScaled, profile.annualFeeDay,
            ),
            loan?.let { AccountLoanDto(it.loanPrincipalScaled, it.loanStartEpochDay, it.loanTermMonths, it.loanAnnualInterestPercent) },
            deposit?.let { DepositDto(it.depositPrincipal, it.depositStart, it.depositMonths, it.depositRate) },
        )
    }

    private fun AccountDto.toAccountEntity(): AccountEntity {
        val isLoan = isLoanAccountType(type)
        return AccountEntity(
            id, name, type, currencyCode, balanceScaled, if (isLoan) 0L else creditLimitScaled,
            billingDay, repaymentDay, scopeLedgerId, includeInNetWorth, icon, colorArgb, isArchived, sortOrder,
            AccountProfileEntity(
                profile.alias, profile.note, profile.displayGroup, profile.institution, profile.cardLastFour,
                profile.expirationEpochDay, profile.acquisitionEpochDay, profile.acquisitionCostScaled,
                profile.creditGroup, profile.annualFeeScaled, profile.annualFeeDay,
            ),
            if (isLoan) AccountLoanTermsEntity(
                loan?.principalScaled ?: creditLimitScaled, loan?.startEpochDay, loan?.termMonths, loan?.annualInterestPercent,
            ) else AccountLoanTermsEntity(),
            deposit?.let { DepositEntity(it.principal, it.start, it.months, it.rate) },
        )
    }

    private fun isLoanAccountType(type: String): Boolean = AccountType.entries.any { it.name == type && it.editingFields.loan }

    private fun isStatementAccountType(type: String): Boolean = AccountType.entries.any { it.name == type && it.hasStatementCycle }

    private fun buildFolderUrl(config: WebDavConfig): String {
        val base = config.serverUrl.trim().trimEnd('/')
        val folder = config.remoteFolder.trim().trim('/')
        return if (folder.isEmpty()) base else "$base/$folder"
    }

    private fun ensureFolder(folderUrl: String, auth: String) {
        val check = Request.Builder()
            .url(folderUrl)
            .header("Authorization", auth)
            .header("Depth", "0")
            .method("PROPFIND", ByteArray(0).toRequestBody(null))
            .build()
        client.newCall(check).execute().use { resp ->
            if (resp.code in 200..299 || resp.code == 207) return
            if (resp.code == 401 || resp.code == 403) error("WebDAV 认证失败 (HTTP ${resp.code})")
        }
        val mkcol = Request.Builder()
            .url(folderUrl)
            .header("Authorization", auth)
            .method("MKCOL", ByteArray(0).toRequestBody(null))
            .build()
        client.newCall(mkcol).execute().use { resp ->
            if (resp.code !in 200..299 && resp.code != 405) {
                error("创建远端目录失败 (HTTP ${resp.code})")
            }
        }
    }

    private fun putBytes(url: String, bytes: ByteArray, mediaType: okhttp3.MediaType, auth: String) {
        val req = Request.Builder()
            .url(url)
            .header("Authorization", auth)
            .put(bytes.toRequestBody(mediaType))
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("WebDAV 上传失败 (HTTP ${resp.code})")
        }
    }

    private fun getBytes(url: String, auth: String): ByteArray {
        val req = Request.Builder()
            .url(url)
            .header("Authorization", auth)
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("WebDAV 下载失败 (HTTP ${resp.code})")
            return resp.body?.bytes() ?: error("远端文件为空")
        }
    }

    private fun gzip(data: ByteArray): ByteArray {
        val bos = ByteArrayOutputStream()
        GZIPOutputStream(bos).use { it.write(data) }
        return bos.toByteArray()
    }

    private fun gunzip(data: ByteArray): ByteArray =
        GZIPInputStream(ByteArrayInputStream(data)).use { it.readBytes() }
}
