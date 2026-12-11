package com.qmgrjx.ledger.core.capture

import com.qmgrjx.ledger.core.model.AccountType
import com.qmgrjx.ledger.core.model.FlowType
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.Transaction
import com.qmgrjx.ledger.core.model.TransactionDraft
import com.qmgrjx.ledger.core.model.TransactionSource
import com.qmgrjx.ledger.core.model.TransactionType

/**
 * Which accounts and category one draft resolved to.
 *
 * [accountId] and [targetAccountId] are nullable on purpose: "no account matched" is a real
 * outcome the caller has to report, not something to paper over with a default.
 */
internal data class ResolvedMapping(
    val accountId: Long?,
    val accountName: String,
    val targetAccountId: Long?,
    val targetAccountName: String,
    val categoryId: Long?,
    val categoryName: String,
    val ledgerId: Long,
)

/** Hint terms that name a wallet or card kind rather than a specific account name. */
private val walletKeywords = listOf("微信", "零钱", "tencent.mm", "支付宝", "余额宝", "花呗", "alipay", "信用卡", "招商", "招行")

/**
 * Which kind of account a name from a migrated file probably is.
 *
 * Only ever used to *create* an account the user asked for by pressing a button, and only for that
 * one decision: the grouping and the icon on the assets screen. No balance arithmetic looks at the
 * type, so a wrong guess here reorders a row and does nothing else. That is why this may guess at
 * all, and why it does not need to be clever.
 *
 * Order matters: `微信钱包-零钱` names a wallet, not a bank, `分期乐` is a lender rather than a
 * wallet, and `花呗` is credit-pay rather than a card — that last one decides which group it shows
 * up in and whether it grows a bill card.
 */
fun guessAccountTypeForImportedName(name: String): AccountType {
    val n = name.lowercase()
    return when {
        n.contains("信用卡") -> AccountType.CREDIT_CARD
        listOf("花呗", "白条", "分付", "放心借", "信用付", "京东").any { n.contains(it) } ->
            AccountType.CREDIT_PAY
        listOf("分期", "贷款", "借款", "网贷").any { n.contains(it) } -> AccountType.LOAN
        listOf("余额宝", "理财", "基金", "股票").any { n.contains(it) } -> AccountType.INVESTMENT
        listOf("银行", "储蓄", "一卡通").any { n.contains(it) } -> AccountType.BANK
        else -> AccountType.E_WALLET
    }
}

/**
 * Resolves one account hint to an id, or null when nothing genuinely matches.
 *
 * Order: explicit user mapping, exact name, unique exact alias, contained name, then wallet keywords
 * (WeChat / Alipay / credit card / bank).
 *
 * The keyword step is a guess, and [allowKeywordFallback] is what tells it apart from a match. It
 * exists for the accessibility path, where the text on screen says "微信支付" and carries no
 * account name at all — picking the closest wallet is a reasonable degradation there. A bill
 * import is the opposite situation: its hint is a whole account name copied out of a file, so it
 * either matches or the account is genuinely missing. Left to guess, `微信钱包-零钱` lands on a
 * seeded `微信零钱`, `花呗` on `支付宝`, and the import reports success while 682 rows of a real
 * ledger sit in the wrong accounts.
 *
 * There is deliberately no "fall back to the first account": that turned every account a
 * migrated file mentions but this ledger lacks into a silent entry on account #1. With a few
 * thousand rows that is indistinguishable from success and impossible to unpick afterwards.
 */
internal fun resolveAccountId(
    hint: String,
    packageName: String,
    ctx: CaptureContext,
    allowKeywordFallback: Boolean = true,
): Long? {
    val trimmed = hint.trim()
    ctx.mappedAccountId(trimmed)?.let { return it }

    val globalAccounts = ctx.accounts.filter { it.scopeLedgerId == null }
    if (trimmed.isNotEmpty()) {
        globalAccounts.firstOrNull { it.name.equals(trimmed, ignoreCase = true) }?.let { return it.id }
        val aliases = globalAccounts.filter { it.profile.alias.equals(trimmed, ignoreCase = true) }
        if (aliases.isNotEmpty()) return aliases.singleOrNull()?.id
        globalAccounts.firstOrNull { it.name.contains(trimmed, ignoreCase = true) }?.let { return it.id }
    }

    if (!allowKeywordFallback) return null

    val haystack = "$trimmed $packageName".lowercase()
    return when {
        haystack.contains("微信") || haystack.contains("零钱") || haystack.contains("tencent.mm") ->
            globalAccounts.firstOrNull { it.name.contains("微信") }?.id
        haystack.contains("支付宝") || haystack.contains("余额宝") || haystack.contains("花呗") || haystack.contains("alipay") ->
            globalAccounts.firstOrNull { it.name.contains("支付宝") }?.id
        haystack.contains("信用卡") ->
            globalAccounts.firstOrNull { it.name.contains("信用卡") }?.id
        haystack.contains("招商") || haystack.contains("招行") ->
            globalAccounts.firstOrNull { it.name.contains("招") }?.id
        else -> null
    }
}

/**
 * Maps a draft onto real accounts, categories and a ledger using a pre-fetched context.
 *
 * Pure: no storage access, so the same function serves the accessibility capture path, the AI
 * path and bulk import, and can be exercised directly by unit tests.
 */
internal fun resolveMappings(
    raw: TransactionDraft,
    txType: TransactionType,
    packageName: String,
    defaultLedgerId: Long,
    ctx: CaptureContext,
    allowKeywordFallback: Boolean = true,
): ResolvedMapping {
    val flow = if (txType == TransactionType.INCOME) FlowType.INCOME else FlowType.EXPENSE
    val haystack = "${raw.merchant} ${raw.note} ${raw.suggestedCategoryHint} ${raw.suggestedAccountHint}"

    var matchedAccountId: Long? = null
    var matchedCategoryId: Long? = null
    var matchedLedgerId: Long = defaultLedgerId

    // 1. User-configured priority regex rules
    for (rule in ctx.rules) {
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

    // 2. Account hint, then the other side of a two-sided movement.
    if (matchedAccountId == null) {
        matchedAccountId = resolveAccountId(
            hint = raw.suggestedAccountHint,
            packageName = packageName,
            ctx = ctx,
            allowKeywordFallback = allowKeywordFallback,
        )
    }
    val targetAccountId = if (txType.isTwoSided()) {
        resolveAccountId(
            hint = raw.targetAccountHint,
            packageName = "",
            ctx = ctx,
            allowKeywordFallback = allowKeywordFallback,
        )
            ?.takeIf { it != matchedAccountId }
    } else {
        null
    }

    // 3. Category hint + built-in Chinese semantic fallback
    val flowCats = ctx.categories.filter { it.flowType == flow }
    if (matchedCategoryId == null && raw.suggestedCategoryHint.isNotBlank()) {
        matchedCategoryId = flowCats.firstOrNull {
            it.name.equals(raw.suggestedCategoryHint, ignoreCase = true) ||
                it.name.contains(raw.suggestedCategoryHint, ignoreCase = true) ||
                raw.suggestedCategoryHint.contains(it.name, ignoreCase = true)
        }?.id
    }
    if (matchedCategoryId == null) {
        val semanticRoot = CapturePipeline.inferSemanticCategoryName(haystack, flow)
        matchedCategoryId = flowCats.firstOrNull { it.name.contains(semanticRoot) }?.id
            ?: flowCats.firstOrNull { it.parentId == null }?.id
    }

    return ResolvedMapping(
        accountId = matchedAccountId,
        accountName = ctx.account(matchedAccountId)?.name ?: "默认账户",
        targetAccountId = targetAccountId,
        targetAccountName = ctx.account(targetAccountId)?.name ?: "",
        categoryId = matchedCategoryId,
        categoryName = ctx.categories.firstOrNull { it.id == matchedCategoryId }?.name ?: "未分类",
        ledgerId = matchedLedgerId,
    )
}

/**
 * Assembles the row that is actually stored.
 *
 * This is the single place where a draft's fields become a [Transaction], which is what stops
 * the import path and the accessibility path from disagreeing about, say, whether a transfer
 * carries its destination account.
 */
internal fun buildTransaction(
    type: TransactionType,
    amount: Money,
    currencyCode: String,
    occurredAtEpochMs: Long,
    merchant: String,
    note: String,
    accountId: Long,
    accountCurrencyCode: String,
    targetAccountId: Long?,
    feeAmount: Money,
    categoryId: Long?,
    ledgerId: Long,
    source: TransactionSource,
    dedupHash: String?,
    ctx: CaptureContext,
): Transaction {
    val rate = ctx.fxRates.resolve(currencyCode, accountCurrencyCode)
    val accountAmount = ctx.fxRates.convert(amount, currencyCode, accountCurrencyCode)

    return Transaction(
        ledgerId = ledgerId,
        type = type,
        accountId = accountId,
        targetAccountId = targetAccountId,
        categoryId = categoryId,
        originalAmount = amount,
        originalCurrency = currencyCode.uppercase(),
        exchangeRate = rate.stripTrailingZeros().toPlainString(),
        accountAmount = accountAmount,
        feeAmount = feeAmount,
        occurredAtEpochMs = occurredAtEpochMs,
        merchant = merchant,
        note = note,
        source = source,
        dedupHash = dedupHash,
    )
}

/** True when [hint] names a wallet/card kind rather than an exact account name. */
internal fun isWalletKeywordHint(hint: String): Boolean {
    val lowered = hint.lowercase()
    return walletKeywords.any { lowered.contains(it) }
}
