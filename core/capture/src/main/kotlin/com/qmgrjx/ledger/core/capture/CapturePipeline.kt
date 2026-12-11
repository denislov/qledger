package com.qmgrjx.ledger.core.capture

import androidx.room.withTransaction
import com.qmgrjx.ledger.core.database.QLedgerDatabase
import com.qmgrjx.ledger.core.database.entity.PendingDraftEntity
import com.qmgrjx.ledger.core.database.mapper.toDomain
import com.qmgrjx.ledger.core.database.mapper.toEntity
import com.qmgrjx.ledger.core.datastore.UserPreferencesRepository
import com.qmgrjx.ledger.core.domain.FxRateTable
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
import com.qmgrjx.ledger.core.model.UserPreferences
import com.qmgrjx.ledger.core.security.CryptoBox
import kotlinx.coroutines.CancellationException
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

/**
 * Why a row could not be captured. Kept separate from [CaptureResult] so existing call sites
 * that `when` over the four results keep compiling, while batch import can tell the user
 * exactly which rows were left out and why.
 */
enum class CaptureFailureReason {
    /** Amount was zero, negative or unparseable. */
    INVALID_AMOUNT,

    /** The draft names an account that does not exist in this ledger, and no mapping was given. */
    UNKNOWN_SOURCE_ACCOUNT,

    /** A transfer/repayment whose destination account could not be resolved. */
    UNKNOWN_TARGET_ACCOUNT,

    /** Anything thrown by the storage layer for this row. */
    STORAGE_ERROR,
}

data class CaptureFailure(
    val reason: CaptureFailureReason,
    /** The account name as it appeared in the source file, so the UI can say which one is missing. */
    val accountHint: String = "",
    /** Technical detail for the collapsed 详情 block, never shown as the main message. */
    val detail: String = "",
)

/** The outcome of one draft, with the reason attached when it did not make it in. */
data class CaptureAttempt(
    val result: CaptureResult,
    val failure: CaptureFailure? = null,
)

/**
 * Immutable snapshot of everything a single capture needs from storage.
 *
 * Every field used to be re-read inside [CapturePipeline.submitDraft], which made one imported
 * row cost six queries plus two full-table scans. None of it changes while a batch is running,
 * so callers that process many rows build this once and reuse it.
 */
data class CaptureContext(
    val prefs: UserPreferences,
    val accounts: List<Account>,
    val categories: List<Category>,
    val rules: List<AutoCaptureRule>,
    val fxRates: FxRateTable,
    /** `UserPreferencesRepository.autoCaptureSilent`, read once together with the rest. */
    val autoCaptureSilent: Boolean = false,
    /**
     * Explicit "name in the source file -> account id here" overrides, keyed case-insensitively.
     * Import uses this to point an account it could not match at a real one instead of letting
     * the user create a duplicate.
     */
    val accountMapping: Map<String, Long> = emptyMap(),
) {
    private val accountsById: Map<Long, Account> = accounts.associateBy { it.id }
    private val mappingByNormalizedHint: Map<String, Long> =
        accountMapping.entries.associate { (key, value) -> key.trim().lowercase() to value }

    fun account(id: Long?): Account? = id?.let { accountsById[it] }

    /**
     * The account the user pointed this hint at, if any.
     *
     * A blank hint is mappable too, and has to be: a migrated file can leave the account column
     * empty on rows that are otherwise perfectly good spending, and "the source app wrote nothing"
     * is a hint value like any other. Without this it would be impossible to say where those rows
     * belong, and they would either fail forever or get parked on the first account.
     */
    fun mappedAccountId(hint: String): Long? {
        val normalized = hint.trim().lowercase()
        return if (normalized.isEmpty()) mappingByNormalizedHint[""] else mappingByNormalizedHint[normalized]
    }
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
     * Reads every piece of metadata a capture needs, once.
     *
     * Single-row callers use this implicitly through [submitDraft]; batch callers (bill import)
     * call it once and pass the result to [submitDraft] for every row.
     */
    suspend fun buildContext(accountMapping: Map<String, Long> = emptyMap()): CaptureContext =
        CaptureContext(
            prefs = prefsRepo.preferences.first(),
            accounts = db.accountDao().observeActive().first().map { it.toDomain() },
            categories = db.categoryDao().observeActive().first().map { it.toDomain() },
            rules = db.autoCaptureRuleDao().getEnabledOnce().map { it.toDomain() },
            fxRates = FxRateTable.of(db.fxRateDao().getAllOnce().map { it.toDomain() }),
            autoCaptureSilent = prefsRepo.autoCaptureSilent.first(),
            accountMapping = accountMapping,
        )

    /**
     * Unified entry point for AccessibilityService, Bill Import, AI BYOK, and future Shizuku/Root.
     *
     * Reads the metadata itself; when processing many rows call [buildContext] once and use the
     * [CaptureContext] overload instead.
     */
    suspend fun submitDraft(
        raw: TransactionDraft,
        packageName: String = "",
        forceAutoCommit: Boolean = false,
        skipSnapshot: Boolean = false,
    ): CaptureResult = submitDraft(
        raw = raw,
        ctx = buildContext(),
        packageName = packageName,
        forceAutoCommit = forceAutoCommit,
        skipSnapshot = skipSnapshot,
    )

    /**
     * Same pipeline as the single-row entry point, with the metadata supplied by the caller.
     *
     * Both paths run through [submitDraftDetailed], so the mapping, the dedup rules and the
     * stored shape can never drift apart between "imported from a bill" and "pushed by the
     * accessibility service".
     */
    suspend fun submitDraft(
        raw: TransactionDraft,
        ctx: CaptureContext,
        packageName: String = "",
        forceAutoCommit: Boolean = false,
        skipSnapshot: Boolean = false,
    ): CaptureResult = submitDraftDetailed(
        raw = raw,
        ctx = ctx,
        packageName = packageName,
        forceAutoCommit = forceAutoCommit,
        skipSnapshot = skipSnapshot,
    ).result

    /** [submitDraft] plus the reason, for callers that have to report skipped rows to a user. */
    suspend fun submitDraftDetailed(
        raw: TransactionDraft,
        ctx: CaptureContext,
        packageName: String = "",
        forceAutoCommit: Boolean = false,
        skipSnapshot: Boolean = false,
        allowKeywordFallback: Boolean = true,
    ): CaptureAttempt {
        val txType = runCatching { TransactionType.valueOf(raw.typeName) }
            .getOrDefault(TransactionType.EXPENSE)
        val source = runCatching { TransactionSource.valueOf(raw.sourceName) }
            .getOrDefault(TransactionSource.MANUAL)

        /*
         * A balance correction is signed: +40,000 means the account really holds 40,000 more
         * than the ledger thought, −40,000 means it holds 40,000 less. That sign *is* the
         * direction of the money, and BalanceDeltaCalculator relies on it. Every other type
         * carries direction in the type, so its amount is a magnitude and zero or negative is
         * meaningless.
         *
         * Rejecting negatives here unconditionally is what would have silently dropped the 12
         * negative corrections: 一木 writes them as ordinary expense rows with a negative
         * amount, so they arrive as −40,000 and would be counted as "invalid amount".
         */
        val amountIsValid = if (txType == TransactionType.BALANCE_ADJUSTMENT) {
            !Money(raw.amountScaled).isZero
        } else {
            Money(raw.amountScaled).isPositive
        }
        if (!amountIsValid) {
            return CaptureAttempt(CaptureResult.INVALID, CaptureFailure(CaptureFailureReason.INVALID_AMOUNT))
        }
        val amount = Money(raw.amountScaled)
        val dedupHash = raw.dedupHash?.takeIf { it.isNotBlank() } ?: computeFallbackHash(
            type = txType.name,
            amountScaled = amount.scaled,
            occurredAtMs = raw.occurredAtEpochMs,
            merchant = raw.merchant,
        )

        // 1. Enrich via custom regex rules + built-in Chinese semantic matcher
        //
        //    Keyword guessing is off for bulk import, where the hint is a whole account name copied
        //    out of a file: there, a guess is not a near-match, it is a wrong account. This one
        //    flag is the difference between reporting 17 missing accounts and quietly moving 682
        //    rows of someone's ledger into the three seeded ones. Every other caller keeps it on,
        //    because on-screen text really does only say "微信支付".
        val enriched = resolveMappings(
            raw = raw,
            txType = txType,
            packageName = packageName,
            defaultLedgerId = ctx.prefs.activeLedgerId,
            ctx = ctx,
            allowKeywordFallback = allowKeywordFallback,
        )

        // A row that cannot be attributed to a real account is never silently parked on some
        // other account: importing a few thousand rows into account #1 would look like success
        // and be impossible to untangle afterwards.
        if (enriched.accountId == null && forceAutoCommit) {
            return CaptureAttempt(
                CaptureResult.INVALID,
                CaptureFailure(
                    reason = CaptureFailureReason.UNKNOWN_SOURCE_ACCOUNT,
                    accountHint = raw.suggestedAccountHint.trim(),
                ),
            )
        }
        if (forceAutoCommit && txType.isTwoSided() &&
            (enriched.targetAccountId == null || enriched.targetAccountId == enriched.accountId)
        ) {
            return CaptureAttempt(
                CaptureResult.INVALID,
                CaptureFailure(
                    reason = CaptureFailureReason.UNKNOWN_TARGET_ACCOUNT,
                    accountHint = raw.targetAccountHint.trim(),
                ),
            )
        }

        // 2. Fuzzy deduplication (same type, amount and account, within 3 minutes).
        //    Runs after enrichment because the account is what makes the check meaningful.
        //    Exact-hash duplicates are rejected later by the unique index, atomically.
        //
        //    Only for callers that arrive without a stable identity. A row that carries its own
        //    dedupHash has already said exactly which row it is, and the unique index enforces
        //    that: running the heuristic on top of it overrides the better answer with a worse one.
        //    一木's export is full of the exact shape the heuristic misfires on — several equal
        //    installments repaid in the same minute, or one bill split into two payments — and
        //    each misfire is reported to the user as "已跳过重复", which looks like the dedupe
        //    working. On the reference export this swallowed 19 of 81 repayment rows and 8 of 788
        //    bill rows, hiding 1,617.53 of fee and 13,642.78 of principal on rows that never
        //    reached the ledger.
        if (shouldConsultFuzzyDedupe(raw.dedupHash) &&
            enriched.accountId != null &&
            isFuzzyDuplicate(txType.name, enriched.accountId, amount.scaled, raw.occurredAtEpochMs)
        ) {
            return CaptureAttempt(CaptureResult.SKIPPED_DUPLICATE)
        }

        val ready = !txType.isTwoSided() || enriched.targetAccountId != null && enriched.targetAccountId != enriched.accountId
        val silentAuto = ready && (forceAutoCommit || (ctx.autoCaptureSilent && raw.confidence >= 0.85f))
        val accountId = enriched.accountId

        return if (silentAuto && accountId != null) {
            val storedId = try {
                commitResolved(
                    type = txType,
                    amount = amount,
                    currencyCode = raw.currencyCode,
                    occurredAtEpochMs = raw.occurredAtEpochMs,
                    merchant = raw.merchant,
                    note = raw.note,
                    accountId = accountId,
                    targetAccountId = enriched.targetAccountId,
                    // 一木 exports a negative repayment fee when it represents a discount.
                    feeAmount = Money(raw.feeScaled),
                    categoryId = enriched.categoryId,
                    ledgerId = enriched.ledgerId,
                    source = source,
                    dedupHash = dedupHash,
                    ctx = ctx,
                    skipSnapshot = skipSnapshot,
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                return CaptureAttempt(
                    CaptureResult.INVALID,
                    CaptureFailure(CaptureFailureReason.STORAGE_ERROR, detail = error.message.orEmpty()),
                )
            }
            if (storedId == LedgerEngine.DUPLICATE_TRANSACTION_ID) {
                CaptureAttempt(CaptureResult.SKIPPED_DUPLICATE)
            } else {
                CaptureAttempt(CaptureResult.COMMITTED_AUTO)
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
                    suggestedAccountId = accountId,
                    suggestedAccountName = enriched.accountName,
                    suggestedCategoryId = enriched.categoryId,
                    suggestedCategoryName = enriched.categoryName,
                    suggestedLedgerId = enriched.ledgerId,
                    source = source.name,
                    dedupHash = dedupHash,
                    confidence = raw.confidence,
                    createdAtMs = System.currentTimeMillis(),
                    suggestedTargetAccountId = enriched.targetAccountId,
                    suggestedTargetAccountName = enriched.targetAccountName.ifBlank { raw.targetAccountHint.trim() },
                    feeScaled = raw.feeScaled,
                ),
            )
            if (draftId <= 0L) CaptureAttempt(CaptureResult.SKIPPED_DUPLICATE) else CaptureAttempt(CaptureResult.SAVED_AS_DRAFT)
        }
    }

    suspend fun confirmDraft(
        draftId: Long,
        overrideAccountId: Long? = null,
        overrideCategoryId: Long? = null,
        skipSnapshot: Boolean = false,
        overrideTargetAccountId: Long? = null,
    ): Boolean {
        val ctx = buildContext()
        val confirmed = try {
            db.withTransaction {
                val draft = db.pendingDraftDao().getById(draftId)?.toDomain() ?: return@withTransaction false
                val twoSided = draft.type.isTwoSided()
                val accountId = overrideAccountId ?: draft.suggestedAccountId
                    ?: ctx.accounts.firstOrNull()?.id?.takeUnless { twoSided } ?: return@withTransaction false
                val target = overrideTargetAccountId ?: draft.suggestedTargetAccountId
                if (twoSided && (target == null || target == accountId)) return@withTransaction false
                commitResolved(
                    type = draft.type,
                    amount = draft.amount,
                    currencyCode = draft.currencyCode,
                    occurredAtEpochMs = draft.occurredAtEpochMs,
                    merchant = draft.merchant,
                    note = draft.note,
                    accountId = accountId,
                    targetAccountId = target,
                    feeAmount = draft.fee,
                    categoryId = overrideCategoryId ?: draft.suggestedCategoryId,
                    ledgerId = draft.suggestedLedgerId,
                    source = draft.source,
                    dedupHash = draft.dedupHash,
                    ctx = ctx,
                    skipSnapshot = true,
                )
                db.pendingDraftDao().deleteById(draftId)
                true
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            false
        }
        if (confirmed && !skipSnapshot) phase2Engine.captureTodayNetWorthSnapshot()
        return confirmed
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
     * without a stable hash (same amount, same direction, same account, within a few minutes) — the
     * accessibility and notification paths, whose hash is derived from `type|amount|minute|merchant`
     * and therefore cannot tell two equal payments apart on its own.
     *
     * Callers must only reach this when the draft has no hash: a row that named itself has a better
     * answer available than a four-field heuristic, and the heuristic misfires precisely on the
     * shapes a real ledger produces (several equal installments in one minute, one bill split into
     * two). See the call site for the measured cost of getting that wrong.
     *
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
        targetAccountId: Long?,
        feeAmount: Money,
        categoryId: Long?,
        ledgerId: Long,
        source: TransactionSource,
        dedupHash: String?,
        ctx: CaptureContext,
        skipSnapshot: Boolean = false,
    ): Long {
        val account = checkNotNull(ctx.account(accountId) ?: db.accountDao().getById(accountId)?.toDomain()) {
            "交易使用的账户已不存在"
        }

        val storedId = ledgerEngine.saveTransaction(
            buildTransaction(
                type = type,
                amount = amount,
                currencyCode = currencyCode,
                occurredAtEpochMs = occurredAtEpochMs,
                merchant = merchant,
                note = note,
                accountId = accountId,
                accountCurrencyCode = account.currencyCode,
                targetAccountId = targetAccountId,
                feeAmount = feeAmount,
                categoryId = categoryId,
                ledgerId = ledgerId,
                source = source,
                dedupHash = dedupHash,
                ctx = ctx,
            ),
        )
        // Batch paths (bill import, "confirm all drafts") capture one snapshot at the end
        // instead of recomputing net worth for every single row.
        if (!skipSnapshot && storedId != LedgerEngine.DUPLICATE_TRANSACTION_ID) {
            phase2Engine.captureTodayNetWorthSnapshot()
        }
        return storedId
    }

    companion object {
        /**
         * Whether the fuzzy heuristic is even allowed to look at this draft.
         *
         * The heuristic compares four fields — type, account, amount, and a three-minute window —
         * which is exactly the shape a real ledger repeats: several equal installments repaid in
         * one minute, or one bill split into two payments. It exists for the accessibility and
         * notification paths, whose hash is `type|amount|minute|merchant` and therefore cannot tell
         * two equal payments apart by itself.
         *
         * A caller that supplies its own hash has already answered the question better, and the
         * unique index enforces that answer. Letting the heuristic overrule it produced
         * "已跳过重复" over rows that were never imported, which reads as the dedupe working.
         * Named so the rule can be asserted directly, with no database in the way.
         */
        internal fun shouldConsultFuzzyDedupe(inheritedHash: String?): Boolean =
            inheritedHash.isNullOrBlank()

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

/**
 * Types whose balance impact is inherently two-sided: money leaves one account and arrives in
 * another. Storing one of these without a destination silently unbalances the ledger, which is
 * exactly what a migrated 转账/还款 row would do.
 */
fun TransactionType.isTwoSided(): Boolean = when (this) {
    TransactionType.TRANSFER,
    TransactionType.REPAYMENT,
    TransactionType.LOAN_OUT,
    TransactionType.LOAN_IN,
    TransactionType.INSTALLMENT_PAY,
    TransactionType.INVESTMENT_BUY,
    TransactionType.INVESTMENT_SELL,
    -> true

    else -> false
}
