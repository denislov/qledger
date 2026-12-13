package com.qmgrjx.ledger.core.model

import kotlinx.serialization.Serializable

data class Ledger(
    val id: Long = 0L,
    val name: String,
    val icon: String = "book",
    val defaultCurrency: String = "CNY",
    val isIsolatedAssets: Boolean = false,
    val isArchived: Boolean = false,
    val sortOrder: Int = 0,
)

data class Account(
    val id: Long = 0L,
    val name: String,
    val type: AccountType,
    val currencyCode: String = "CNY",
    val balance: Money = Money.ZERO,
    val creditLimit: Money = Money.ZERO,
    val billingDay: Int? = null,
    val repaymentDay: Int? = null,
    val scopeLedgerId: Long? = null,
    val includeInNetWorth: Boolean = true,
    val icon: String = "wallet",
    val colorArgb: Long = 0xFF0E7C66L,
    val isArchived: Boolean = false,
    val sortOrder: Int = 0,
    val profile: AccountProfile = AccountProfile(),
    val loanTerms: AccountLoanTerms = AccountLoanTerms(),
    val deposit: TermDeposit? = null,
) {
    val displayGroup: String get() = profile.displayGroup.ifBlank { type.groupNameZh }
    val principalOrLimit: Money get() = if (type.editingFields.loan) loanTerms.principal else creditLimit
}

data class Category(
    val id: Long = 0L,
    val parentId: Long? = null,
    val name: String,
    val flowType: FlowType,
    val icon: String,
    val colorArgb: Long,
    val sortOrder: Int = 0,
    val isArchived: Boolean = false,
)

data class Tag(
    val id: Long = 0L,
    val name: String,
    val colorArgb: Long = 0xFF4F6D7AL,
)

data class Transaction(
    val id: Long = 0L,
    val ledgerId: Long,
    val type: TransactionType,
    val accountId: Long,
    val targetAccountId: Long? = null,
    val categoryId: Long? = null,
    val originalAmount: Money,
    val originalCurrency: String,
    val exchangeRate: String = "1.0000",
    val accountAmount: Money,
    val targetAmount: Money? = null,
    val feeAmount: Money = Money.ZERO,
    val occurredAtEpochMs: Long,
    val linkedTransactionId: Long? = null,
    val reimbursementStatus: ReimbursementStatus = ReimbursementStatus.NONE,
    val merchant: String = "",
    val member: String = "",
    val project: String = "",
    val note: String = "",
    val receiptUri: String? = null,
    val source: TransactionSource = TransactionSource.MANUAL,
    val dedupHash: String? = null,
)

data class TransactionDetail(
    val transaction: Transaction,
    val ledger: Ledger?,
    val account: Account?,
    val targetAccount: Account?,
    val category: Category?,
    val parentCategory: Category?,
    val tags: List<Tag> = emptyList(),
)

data class FxRate(
    val baseCurrency: String,
    val quoteCurrency: String,
    val rateDecimal: String,
    val updatedAtMs: Long,
)

data class UserPreferences(
    val activeLedgerId: Long = 1L,
    val baseCurrency: String = "CNY",
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val themePalette: ThemePalette = ThemePalette.EMERALD,
    val hideAmounts: Boolean = false,
)

data class PeriodSummary(
    val currencyCode: String,
    val totalIncome: Money,
    val totalExpense: Money,
    val netFlow: Money = totalIncome - totalExpense,
)

data class CategoryStat(
    val categoryId: Long,
    val categoryName: String,
    val categoryIcon: String,
    val colorArgb: Long,
    val amount: Money,
    val ratio: Float,
    val count: Int,
)

data class DailyStat(
    val dayOfMonth: Int,
    val expense: Money,
    val income: Money,
)

data class AssetOverview(
    val baseCurrency: String,
    val totalAssets: Money,
    val totalLiabilities: Money,
    val netWorth: Money = totalAssets - totalLiabilities,
    val groupedAccounts: Map<String, List<Account>>,
)

/**
 * Unified draft contract for Phase 3/4 pluggable auto-capture sources
 * (AccessibilityService, Bill CSV/XLSX Import, AI Voice/OCR, Shizuku/Root).
 */
@Serializable
data class TransactionDraft(
    val typeName: String,
    val amountScaled: Long,
    val currencyCode: String = "CNY",
    val occurredAtEpochMs: Long,
    val merchant: String = "",
    val note: String = "",
    val suggestedAccountHint: String = "",
    val suggestedCategoryHint: String = "",
    val sourceName: String = TransactionSource.MANUAL.name,
    val dedupHash: String? = null,
    val confidence: Float = 1.0f,
    /**
     * The *other* account of a two-sided movement (transfer / repayment / installment payment).
     *
     * Without this a 转账 or 还款 row can only ever be stored as a one-sided flow: the source
     * account loses the money and the destination account never receives it. Migrating a real
     * ledger from another app is exactly where that silently destroys the balances, so the hint
     * travels with the draft and is resolved next to [suggestedAccountHint].
     */
    val targetAccountHint: String = "",
    /** Fee charged on top of a transfer/repayment, in the same fixed-point scale as [amountScaled]. */
    val feeScaled: Long = 0L,
    /**
     * False when the source file had no paying account for this row at all.
     *
     * Not the same as [suggestedAccountHint] being empty. 一木 writes the literal `无账户` for
     * "the user never recorded which account paid", which is neither an account name nor an
     * absence — and to anything that only looks at the hint string it is indistinguishable from an
     * account that happens to be called that.
     *
     * The parser knows which of the two it saw, so it records the answer here and nothing
     * downstream ever has to compare the text. That matters because the two cases need opposite
     * offers: "nobody recorded it" wants a stand-in payer, "we do not have this account" wants one
     * created under that exact name. Reading one as the other on a fresh install put all 869 rows
     * of the reference export onto a single placeholder and reported success.
     */
    val payingAccountRecorded: Boolean = true,
)
