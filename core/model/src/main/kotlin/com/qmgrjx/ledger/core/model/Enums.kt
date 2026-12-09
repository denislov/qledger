package com.qmgrjx.ledger.core.model

enum class AccountType(
    val displayNameZh: String,
    val groupNameZh: String,
    val isLiability: Boolean,
) {
    CASH("现金", "流动资金", false),
    BANK("储蓄卡", "流动资金", false),
    E_WALLET("电子钱包", "流动资金", false),
    PREPAID("储值卡", "流动资金", false),
    CREDIT_CARD("信用卡", "信用账户", true),
    CREDIT_PAY("信用支付", "信用账户", true),
    LOAN("网贷", "信用账户", true),
    MORTGAGE("房贷车贷", "债权债务", true),
    INVESTMENT("投资账户", "投资理财", false),
    RECEIVABLE("应收债权", "债权债务", false),
    PAYABLE("应付债务", "债权债务", true),
    FIXED_ASSET("固定资产", "其他资产", false),
    VALUABLE("二手货物", "其他资产", false),
}

/**
 * Accounts whose spending gets billed on a cycle: they have a 账单日 and a 还款日, so a statement
 * can be calculated for them. Deliberately a derived property rather than a second enum: adding a
 * borrowing type must not mean remembering to edit the four places that ask "is this a card?".
 *
 * "Has a statement cycle" and "has a credit limit" are two different things, and this is only the
 * first one. A [LOAN] or a [MORTGAGE] has a 账单日 but nothing to spend against; the editor still
 * offers them a total-amount field, labelled 借款总额 / 贷款总额, which is why they belong here.
 *
 * [PAYABLE] is excluded on purpose: an IOU kept by hand has no statement cycle, so it must never
 * turn up in a repayment picker or grow a bill card.
 */
val AccountType.hasStatementCycle: Boolean
    get() = this in STATEMENT_CYCLE_TYPES

private val STATEMENT_CYCLE_TYPES: Set<AccountType> = setOf(
    // The one list. Nothing outside this file may keep its own copy: a set that drifts from this
    // one makes a day editable in the form but invisible to the calculator, which is exactly the
    // bug that took a release round to find.
    AccountType.CREDIT_CARD,
    AccountType.CREDIT_PAY,
    AccountType.LOAN,
    AccountType.MORTGAGE,
)

/**
 * What to call the statement block on a screen. A 花呗 bill is not a 信用卡 bill, and calling it
 * one is wrong enough to confuse a reader who never had a card. Lives next to [hasStatementCycle]
 * so the wording travels with the rule that produces it, instead of being re-guessed in the UI.
 */
val AccountType.billTitleZh: String
    get() = when (this) {
        AccountType.CREDIT_CARD -> "信用卡账单"
        AccountType.CREDIT_PAY -> "本期账单"
        AccountType.LOAN -> "本期应还"
        AccountType.MORTGAGE -> "本期应还"
        else -> "本期账单"
    }

/**
 * Everything that talks about a statement day has to land on the same numbers, so they live here
 * rather than as literals in the screen, the calculator and the detail header.
 *
 * [DEFAULT_BILLING_DAY] is what a card with no day stored is actually settled on. [SUGGESTED_*] is
 * only what the form offers into an empty box when the user just chose a type with a statement
 * cycle — it must never be written to the database on its own, because then a card that was never
 * given a day would start moving to that day the first time somebody edits its icon.
 */
const val DEFAULT_BILLING_DAY: Int = 1
const val DEFAULT_REPAYMENT_DAY: Int = 20

const val SUGGESTED_BILLING_DAY: Int = 5
const val SUGGESTED_REPAYMENT_DAY: Int = 20

/**
 * The day of the month to offer once a type with a statement cycle is chosen. Null for the other
 * types: they have no statement, so the form must leave the fields alone instead of guessing.
 */
val AccountType.suggestedBillingDay: Int?
    get() = if (hasStatementCycle) SUGGESTED_BILLING_DAY else null

val AccountType.suggestedRepaymentDay: Int?
    get() = if (hasStatementCycle) SUGGESTED_REPAYMENT_DAY else null

/**
 * Accounts whose amount is a limit you spend down and top back up: a card, or a wallet that lends
 * you a balance (花呗 / 白条 / 分付).
 *
 * This is not the same question as [hasStatementCycle]. A loan and a mortgage have a statement and
 * an amount, but they are drawn down once and repaid on a schedule — nothing tops them back up, so
 * "how much of the limit is left to spend" has no meaning for them. Kept apart because one set
 * answering both questions is how a 网贷 came to tell its owner they had ¥50,000 available.
 *
 * [PAYABLE] is not here: an IOU you keep by hand has no limit at all.
 */
val AccountType.hasRevolvingLimit: Boolean
    get() = this in REVOLVING_LIMIT_TYPES

/** The types [hasRevolvingLimit] is built from. Single source: do not copy this list elsewhere. */
private val REVOLVING_LIMIT_TYPES: Set<AccountType> = setOf(
    AccountType.CREDIT_CARD,
    AccountType.CREDIT_PAY,
)

/**
 * The numbers under an account that has an amount worth drawing a bar for.
 *
 * [spent] and [total] are built from the same two stored values for every type, but they say
 * opposite things: on a card [spent] is 已用 and a fuller bar is worse; on a loan it is 已还 and a
 * fuller bar means nearly done.
 */
data class LimitUsage(
    val spent: Money,
    val total: Money,
    val isRevolving: Boolean,
) {
    /** 0..1. A card may be over its limit and a loan may owe more than it borrowed; neither may
     * draw a bar past its end, and neither may draw a negative one. */
    val ratio: Float
        get() = if (total.isPositive) {
            (spent.scaled.toFloat() / total.scaled.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }

    /** Only a card has this. A loan's remainder is 还欠, which the row already shows as its balance. */
    val leftToSpend: Money?
        get() = if (!isRevolving) null else (total - spent).let { if (it.isNegative) Money.ZERO else it }
}

/**
 * Null when there is no bar to draw: not a type with a bill, or no amount stored.
 *
 * For a loan, [LimitUsage.spent] is borrowed minus still-owed, i.e. how much has been repaid. A
 * 网贷 entered on the day the money arrived has repaid 0 of 50,000 — it has not gained 50,000 of
 * spending room, which is what the row used to say.
 */
fun AccountType.limitUsage(balance: Money, limit: Money): LimitUsage? {
    if (!hasStatementCycle || !limit.isPositive) return null
    val owed = if (balance.isNegative) balance.abs() else Money.ZERO
    return if (hasRevolvingLimit) {
        LimitUsage(spent = owed, total = limit, isRevolving = true)
    } else {
        val repaid = (limit - owed).let { if (it.isNegative) Money.ZERO else it }
        LimitUsage(spent = repaid, total = limit, isRevolving = false)
    }
}

enum class TransactionType(val displayNameZh: String) {
    EXPENSE("支出"),
    INCOME("收入"),
    TRANSFER("转账"),
    REPAYMENT("信用卡还款"),
    REIMBURSE_EXPENSE("垫付报销"),
    REIMBURSE_SETTLE("报销到账"),
    REFUND("退款"),
    LOAN_OUT("借出"),
    LOAN_IN("借入"),
    LOAN_COLLECT("收回借款"),
    LOAN_REPAY("归还借款"),
    INSTALLMENT_BUY("分期消费"),
    INSTALLMENT_PAY("分期还款"),
    INVESTMENT_BUY("投资买入"),
    INVESTMENT_SELL("投资卖出"),
    INVESTMENT_DIVIDEND("投资分红"),
    BALANCE_ADJUSTMENT("余额校准"),
}

enum class FlowType(val displayNameZh: String) {
    EXPENSE("支出"),
    INCOME("收入"),
}

enum class ReimbursementStatus {
    NONE,
    PENDING,
    PARTIAL,
    SETTLED,
}

enum class TransactionSource {
    MANUAL,
    ACCESSIBILITY,
    BILL_IMPORT,
    AI_VOICE,
    AI_OCR,
    RECURRING,
    SHIZUKU_ROOT,
}

enum class ThemeMode(val displayNameZh: String) {
    SYSTEM("跟随系统"),
    LIGHT("浅色模式"),
    DARK("深色模式"),
    OLED_DARK("纯黑 OLED"),
}

enum class ThemePalette(val displayNameZh: String) {
    EMERALD("青松财经"),
    SAPPHIRE("深海靛蓝"),
    AMBER("暖金琥珀"),
    ROSE("绯红珊瑚"),
}
