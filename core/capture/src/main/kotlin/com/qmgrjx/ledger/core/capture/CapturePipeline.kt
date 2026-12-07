package com.qmgrjx.ledger.core.capture

import com.qmgrjx.ledger.core.database.QLedgerDatabase
import com.qmgrjx.ledger.core.database.entity.PendingDraftEntity
import com.qmgrjx.ledger.core.database.mapper.toDomain
import com.qmgrjx.ledger.core.database.mapper.toEntity
import com.qmgrjx.ledger.core.datastore.UserPreferencesRepository
import com.qmgrjx.ledger.core.domain.FxConverter
import com.qmgrjx.ledger.core.domain.LedgerEngine
import com.qmgrjx.ledger.core.domain.Phase2FinanceEngine
import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.AutoCaptureRule
import com.qmgrjx.ledger.core.model.Category
import com.qmgrjx.ledger.core.model.FlowType
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.PendingDraft
import com.qmgrjx.ledger.core.model.Transaction
import com.qmgrjx.ledger.core.model.TransactionDraft
import com.qmgrjx.ledger.core.model.TransactionSource
import com.qmgrjx.ledger.core.model.TransactionType
import com.qmgrjx.ledger.core.security.CryptoBox
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

enum class CaptureResult {
    COMMITTED_AUTO,
    SAVED_AS_DRAFT,
    SKIPPED_DUPLICATE,
    INVALID,
}

@Singleton
class CapturePipeline @Inject constructor(
    private val db: QLedgerDatabase,
    private val ledgerEngine: LedgerEngine,
    private val phase2Engine: Phase2FinanceEngine,
    private val prefsRepo: UserPreferencesRepository,
) {
    fun observePendingDrafts(): Flow<List<PendingDraft>> =
        db.pendingDraftDao().observeAll().map { list -> list.map { it.toDomain() } }

    fun observePendingDraftCount(): Flow<Int> =
        db.pendingDraftDao().observeCount()

    fun observeRules(): Flow<List<AutoCaptureRule>> =
        db.autoCaptureRuleDao().observeAll().map { list -> list.map { it.toDomain() } }

    suspend fun saveRule(rule: AutoCaptureRule): Long =
        if (rule.id > 0L) {
            db.autoCaptureRuleDao().update(rule.toEntity())
            rule.id
        } else {
            db.autoCaptureRuleDao().insert(rule.toEntity())
        }

    suspend fun deleteRule(id: Long) = db.autoCaptureRuleDao().deleteById(id)

    suspend fun toggleRule(rule: AutoCaptureRule, enabled: Boolean) {
        db.autoCaptureRuleDao().update(rule.copy(isEnabled = enabled).toEntity())
    }

    /**
     * Unified entry point for AccessibilityService, Bill Import, AI BYOK, and future Shizuku/Root.
     */
    suspend fun submitDraft(
        raw: TransactionDraft,
        packageName: String = "",
        forceAutoCommit: Boolean = false,
        skipSnapshot: Boolean = false,
    ): CaptureResult {
        val amount = Money(raw.amountScaled)
        if (!amount.isPositive) return CaptureResult.INVALID

        val txType = runCatching { TransactionType.valueOf(raw.typeName) }
            .getOrDefault(TransactionType.EXPENSE)
        val source = runCatching { TransactionSource.valueOf(raw.sourceName) }
            .getOrDefault(TransactionSource.MANUAL)

        val dedupHash = raw.dedupHash?.takeIf { it.isNotBlank() } ?: computeFallbackHash(
            type = txType.name,
            amountScaled = amount.scaled,
            occurredAtMs = raw.occurredAtEpochMs,
            merchant = raw.merchant,
        )

        // 1. Enrich via custom regex rules + built-in Chinese semantic matcher
        val prefs = prefsRepo.preferences.first()
        val accounts = db.accountDao().observeActive().first().map { it.toDomain() }
        val categories = db.categoryDao().observeActive().first().map { it.toDomain() }
        val rules = db.autoCaptureRuleDao().getEnabledOnce().map { it.toDomain() }

        val enriched = resolveMappings(
            raw = raw,
            txType = txType,
            packageName = packageName,
            defaultLedgerId = prefs.activeLedgerId,
            accounts = accounts,
            categories = categories,
            rules = rules,
        )

        // 2. Fuzzy deduplication (same type, amount and account, within 3 minutes).
        //    Runs after enrichment because the account is what makes the check meaningful.
        //    Exact-hash duplicates are rejected later by the unique index, atomically.
        if (isFuzzyDuplicate(txType.name, enriched.accountId, amount.scaled, raw.occurredAtEpochMs)) {
            return CaptureResult.SKIPPED_DUPLICATE
        }

        val silentAuto = forceAutoCommit || (prefsRepo.autoCaptureSilent.first() && raw.confidence >= 0.85f)

        return if (silentAuto && enriched.accountId != null) {
            val storedId = commitResolved(
                type = txType,
                amount = amount,
                currencyCode = raw.currencyCode,
                occurredAtEpochMs = raw.occurredAtEpochMs,
                merchant = raw.merchant,
                note = raw.note,
                accountId = enriched.accountId,
                categoryId = enriched.categoryId,
                ledgerId = enriched.ledgerId,
                source = source,
                dedupHash = dedupHash,
                skipSnapshot = skipSnapshot,
            )
            if (storedId == LedgerEngine.DUPLICATE_TRANSACTION_ID) {
                CaptureResult.SKIPPED_DUPLICATE
            } else {
                CaptureResult.COMMITTED_AUTO
            }
        } else {
            val draftId = db.pendingDraftDao().insert(
                PendingDraftEntity(
                    type = txType.name,
                    amountScaled = amount.scaled,
                    currencyCode = raw.currencyCode.uppercase(),
                    occurredAtEpochMs = raw.occurredAtEpochMs,
                    merchant = raw.merchant,
                    note = raw.note,
                    suggestedAccountId = enriched.accountId,
                    suggestedAccountName = enriched.accountName,
                    suggestedCategoryId = enriched.categoryId,
                    suggestedCategoryName = enriched.categoryName,
                    suggestedLedgerId = enriched.ledgerId,
                    source = source.name,
                    dedupHash = dedupHash,
                    confidence = raw.confidence,
                    createdAtMs = System.currentTimeMillis(),
                ),
            )
            if (draftId <= 0L) CaptureResult.SKIPPED_DUPLICATE else CaptureResult.SAVED_AS_DRAFT
        }
    }

    suspend fun confirmDraft(
        draftId: Long,
        overrideAccountId: Long? = null,
        overrideCategoryId: Long? = null,
        skipSnapshot: Boolean = false,
    ): Boolean {
        val draft = db.pendingDraftDao().getById(draftId)?.toDomain() ?: return false
        val accounts = db.accountDao().observeActive().first().map { it.toDomain() }
        val targetAccId = overrideAccountId ?: draft.suggestedAccountId ?: accounts.firstOrNull()?.id ?: return false

        commitResolved(
            type = draft.type,
            amount = draft.amount,
            currencyCode = draft.currencyCode,
            occurredAtEpochMs = draft.occurredAtEpochMs,
            merchant = draft.merchant,
            note = draft.note,
            accountId = targetAccId,
            categoryId = overrideCategoryId ?: draft.suggestedCategoryId,
            ledgerId = draft.suggestedLedgerId,
            source = draft.source,
            dedupHash = draft.dedupHash,
            skipSnapshot = skipSnapshot,
        )
        db.pendingDraftDao().deleteById(draftId)
        return true
    }

    /**
     * Confirms every pending draft and recomputes net worth exactly once, instead of once per
     * draft. Confirming 800 imported rows used to run 800 full account/holding/FX recomputes.
     */
    suspend fun confirmAllDrafts(): Int {
        val all = db.pendingDraftDao().observeAll().first()
        var count = 0
        for (entity in all) {
            if (confirmDraft(entity.id, skipSnapshot = true)) count++
        }
        if (count > 0) phase2Engine.captureTodayNetWorthSnapshot()
        return count
    }

    suspend fun dismissDraft(draftId: Long) {
        db.pendingDraftDao().deleteById(draftId)
    }

    suspend fun clearAllDrafts() {
        db.pendingDraftDao().clearAll()
    }

    /**
     * Pre-flight duplicate check.
     *
     * Exact-hash duplicates no longer need a lookup: the unique `dedupHash` index rejects them
     * atomically on insert. What remains here is the *fuzzy* safety net for captures that arrive
     * without a stable hash (same amount, same direction, same account, within a few minutes).
     * Including the account stops two unrelated payments of equal value from different wallets
     * from silently swallowing each other.
     */
    private suspend fun isFuzzyDuplicate(
        typeName: String,
        accountId: Long?,
        amountScaled: Long,
        occurredAtMs: Long,
    ): Boolean {
        if (accountId == null) return false
        val windowMs = 3 * 60 * 1000L
        return db.transactionDao().countFuzzyDuplicate(
            type = typeName,
            accountId = accountId,
            amountScaled = amountScaled,
            minMs = occurredAtMs - windowMs,
            maxMs = occurredAtMs + windowMs,
        ) > 0
    }

    private suspend fun commitResolved(
        type: TransactionType,
        amount: Money,
        currencyCode: String,
        occurredAtEpochMs: Long,
        merchant: String,
        note: String,
        accountId: Long,
        categoryId: Long?,
        ledgerId: Long,
        source: TransactionSource,
        dedupHash: String?,
        skipSnapshot: Boolean = false,
    ): Long {
        val account = db.accountDao().getById(accountId)?.toDomain() ?: return -1L
        val fxRates = db.fxRateDao().observeAll().first().map { it.toDomain() }
        val rate = FxConverter.resolveRate(currencyCode, account.currencyCode, fxRates)
        val accountAmount = FxConverter.convert(amount, currencyCode, account.currencyCode, fxRates)

        val storedId = ledgerEngine.saveTransaction(
            Transaction(
                ledgerId = ledgerId,
                type = type,
                accountId = accountId,
                categoryId = categoryId,
                originalAmount = amount,
                originalCurrency = currencyCode.uppercase(),
                exchangeRate = rate.stripTrailingZeros().toPlainString(),
                accountAmount = accountAmount,
                occurredAtEpochMs = occurredAtEpochMs,
                merchant = merchant,
                note = note,
                source = source,
                dedupHash = dedupHash,
            ),
        )
        // Batch paths (bill import, "confirm all drafts") capture one snapshot at the end
        // instead of recomputing net worth for every single row.
        if (!skipSnapshot && storedId != LedgerEngine.DUPLICATE_TRANSACTION_ID) {
            phase2Engine.captureTodayNetWorthSnapshot()
        }
        return storedId
    }

    private data class ResolvedMapping(
        val accountId: Long?,
        val accountName: String,
        val categoryId: Long?,
        val categoryName: String,
        val ledgerId: Long,
    )

    private fun resolveMappings(
        raw: TransactionDraft,
        txType: TransactionType,
        packageName: String,
        defaultLedgerId: Long,
        accounts: List<Account>,
        categories: List<Category>,
        rules: List<AutoCaptureRule>,
    ): ResolvedMapping {
        val flow = if (txType == TransactionType.INCOME) FlowType.INCOME else FlowType.EXPENSE
        val haystack = "${raw.merchant} ${raw.note} ${raw.suggestedCategoryHint} ${raw.suggestedAccountHint}"

        var matchedAccountId: Long? = null
        var matchedCategoryId: Long? = null
        var matchedLedgerId: Long = defaultLedgerId

        // 1. User-configured priority regex rules
        for (rule in rules) {
            if (rule.packageFilter.isNotBlank() && !packageName.equals(rule.packageFilter, ignoreCase = true)) {
                continue
            }
            val regex = runCatching { Regex(rule.keywordRegex, RegexOption.IGNORE_CASE) }.getOrNull() ?: continue
            if (regex.containsMatchIn(haystack)) {
                if (matchedCategoryId == null && rule.targetCategoryId != null) matchedCategoryId = rule.targetCategoryId
                if (matchedAccountId == null && rule.targetAccountId != null) matchedAccountId = rule.targetAccountId
                rule.targetLedgerId?.let { matchedLedgerId = it }
                break
            }
        }

        // 2. Account hint matching
        if (matchedAccountId == null) {
            val globalAccounts = accounts.filter { it.scopeLedgerId == null }
            val hint = "${raw.suggestedAccountHint} $packageName".lowercase()
            matchedAccountId = globalAccounts.firstOrNull { acc ->
                raw.suggestedAccountHint.isNotBlank() && acc.name.contains(raw.suggestedAccountHint, ignoreCase = true)
            }?.id ?: when {
                hint.contains("微信") || hint.contains("零钱") || hint.contains("tencent.mm") ->
                    globalAccounts.firstOrNull { it.name.contains("微信") }?.id
                hint.contains("支付宝") || hint.contains("余额宝") || hint.contains("花呗") || hint.contains("alipay") ->
                    globalAccounts.firstOrNull { it.name.contains("支付宝") }?.id
                hint.contains("信用卡") ->
                    globalAccounts.firstOrNull { it.name.contains("信用卡") }?.id
                hint.contains("招商") || hint.contains("招行") ->
                    globalAccounts.firstOrNull { it.name.contains("招") }?.id
                else -> null
            } ?: globalAccounts.firstOrNull()?.id
        }

        // 3. Category hint + built-in Chinese semantic fallback
        val flowCats = categories.filter { it.flowType == flow }
        if (matchedCategoryId == null && raw.suggestedCategoryHint.isNotBlank()) {
            matchedCategoryId = flowCats.firstOrNull {
                it.name.equals(raw.suggestedCategoryHint, ignoreCase = true) ||
                    it.name.contains(raw.suggestedCategoryHint, ignoreCase = true) ||
                    raw.suggestedCategoryHint.contains(it.name, ignoreCase = true)
            }?.id
        }
        if (matchedCategoryId == null) {
            val semanticRoot = inferSemanticCategoryName(haystack, flow)
            matchedCategoryId = flowCats.firstOrNull { it.name.contains(semanticRoot) }?.id
                ?: flowCats.firstOrNull { it.parentId == null }?.id
        }

        val accObj = accounts.firstOrNull { it.id == matchedAccountId }
        val catObj = categories.firstOrNull { it.id == matchedCategoryId }
        return ResolvedMapping(
            accountId = matchedAccountId,
            accountName = accObj?.name ?: "默认账户",
            categoryId = matchedCategoryId,
            categoryName = catObj?.name ?: "未分类",
            ledgerId = matchedLedgerId,
        )
    }

    companion object {
        fun computeFallbackHash(
            type: String,
            amountScaled: Long,
            occurredAtMs: Long,
            merchant: String,
        ): String {
            val minuteBucket = occurredAtMs / 60_000L
            return CryptoBox.sha256Hex("$type|$amountScaled|$minuteBucket|${merchant.trim().lowercase()}".toByteArray())
        }

        internal fun inferSemanticCategoryName(text: String, flow: FlowType): String {
            val t = text.lowercase()
            if (flow == FlowType.INCOME) {
                return when {
                    listOf("工资", "薪", "薪酬", "奖金", "年终").any { t.contains(it) } -> "工资"
                    listOf("分红", "股息", "理财", "收益", "基金").any { t.contains(it) } -> "投资"
                    listOf("红包", "转账", "礼金").any { t.contains(it) } -> "红包"
                    listOf("报销", "退款").any { t.contains(it) } -> "报销"
                    else -> "其他收入"
                }
            }
            return when {
                listOf("美团", "饿了么", "餐饮", "饭", "面", "咖啡", "星巴克", "瑞幸", "霸王茶姬", "奶茶", "肯德基", "麦当劳", "食堂", "火锅", "烧烤", "水果").any { t.contains(it) } -> "餐饮"
                listOf("滴滴", "高德", "打车", "地铁", "公交", "12306", "铁路", "机票", "航", "加油", "中石化", "中石油", "停车", "高速", "出行").any { t.contains(it) } -> "交通"
                listOf("淘宝", "天猫", "京东", "拼多多", "超市", "盒马", "山姆", "便利店", "7-11", "全家", "罗森", "优衣库", "苹果", "数码").any { t.contains(it) } -> "购物"
                listOf("房租", "房贷", "物业", "电费", "水费", "燃气", "宽带", "话费", "移动", "联通", "电信").any { t.contains(it) } -> "居住"
                listOf("医院", "药房", "药店", "门诊", "体检", "挂号").any { t.contains(it) } -> "医疗"
                listOf("电影", "猫眼", "steam", "游戏", "会员", "爱奇艺", "腾讯视频", "b站", "健身", "酒店", "携程").any { t.contains(it) } -> "娱乐"
                listOf("书", "课程", "得到", "极客", "chatgpt", "claude", "github", "云", "订阅").any { t.contains(it) } -> "学习"
                listOf("红包", "礼金", "转账").any { t.contains(it) } -> "人情"
                else -> "其他支出"
            }
        }
    }
}
