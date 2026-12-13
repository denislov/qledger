package com.qmgrjx.ledger.core.model

import java.time.LocalDate

data class AccountProfile(
    val alias: String = "",
    val note: String = "",
    val displayGroup: String = "",
    val institution: String = "",
    val cardLastFour: String = "",
    val expiresOn: LocalDate? = null,
    val acquiredOn: LocalDate? = null,
    val acquisitionCost: Money? = null,
    val creditGroup: String = "",
    val annualFee: Money? = null,
    val annualFeeDay: String = "",
)

data class AccountLoanTerms(
    val principal: Money = Money.ZERO,
    val startsOn: LocalDate? = null,
    val termMonths: Int? = null,
    /** Decimal percent rather than a fraction. For example, "3.85" means 3.85%. */
    val annualInterestPercent: String? = null,
)

data class AccountEditingFields(
    val institutionLabel: String? = null,
    val cardLastFour: Boolean = false,
    val expiration: Boolean = false,
    val acquisition: Boolean = false,
    val loan: Boolean = false,
    val revolvingCredit: Boolean = false,
)

val AccountType.editingFields: AccountEditingFields
    get() = when (this) {
        AccountType.CASH, AccountType.RECEIVABLE, AccountType.PAYABLE -> AccountEditingFields()
        AccountType.BANK -> AccountEditingFields("开户银行", cardLastFour = true)
        AccountType.E_WALLET -> AccountEditingFields("支付平台")
        AccountType.PREPAID -> AccountEditingFields("商户或发卡方", expiration = true)
        AccountType.CREDIT_CARD -> AccountEditingFields("发卡银行", cardLastFour = true, revolvingCredit = hasRevolvingLimit)
        AccountType.CREDIT_PAY -> AccountEditingFields("信贷平台", revolvingCredit = hasRevolvingLimit)
        AccountType.LOAN, AccountType.MORTGAGE -> AccountEditingFields("贷款机构", loan = true)
        AccountType.INVESTMENT -> AccountEditingFields("券商或理财平台")
        AccountType.FIXED_ASSET, AccountType.VALUABLE -> AccountEditingFields(acquisition = true)
    }

data class AccountIdentityImpact(val transactions: Int, val otherReferences: Int, val hasBalance: Boolean) {
    val canChange: Boolean get() = transactions == 0 && otherReferences == 0 && !hasBalance
}
