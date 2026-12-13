package com.qmgrjx.ledger.core.database.mapper

import com.qmgrjx.ledger.core.model.TermDeposit
import com.qmgrjx.ledger.core.database.entity.AccountEntity
import com.qmgrjx.ledger.core.database.entity.AccountLoanTermsEntity
import com.qmgrjx.ledger.core.database.entity.AccountProfileEntity
import com.qmgrjx.ledger.core.database.entity.DepositEntity
import com.qmgrjx.ledger.core.database.entity.AccountStatementRuleEntity
import com.qmgrjx.ledger.core.database.entity.CategoryEntity
import com.qmgrjx.ledger.core.database.entity.FxRateEntity
import com.qmgrjx.ledger.core.database.entity.LedgerEntity
import com.qmgrjx.ledger.core.database.entity.TagEntity
import com.qmgrjx.ledger.core.database.entity.TransactionEntity
import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.AccountLoanTerms
import com.qmgrjx.ledger.core.model.AccountProfile
import com.qmgrjx.ledger.core.model.CreditStatementRule
import com.qmgrjx.ledger.core.model.AccountType
import com.qmgrjx.ledger.core.model.Category
import com.qmgrjx.ledger.core.model.FlowType
import com.qmgrjx.ledger.core.model.FxRate
import com.qmgrjx.ledger.core.model.Ledger
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.ReimbursementStatus
import com.qmgrjx.ledger.core.model.Tag
import com.qmgrjx.ledger.core.model.Transaction
import com.qmgrjx.ledger.core.model.TransactionSource
import com.qmgrjx.ledger.core.model.TransactionType
import java.time.LocalDate

fun LedgerEntity.toDomain() = Ledger(
    id = id,
    name = name,
    icon = icon,
    defaultCurrency = defaultCurrency,
    isIsolatedAssets = isIsolatedAssets,
    isArchived = isArchived,
    sortOrder = sortOrder,
)

fun Ledger.toEntity() = LedgerEntity(
    id = id,
    name = name,
    icon = icon,
    defaultCurrency = defaultCurrency,
    isIsolatedAssets = isIsolatedAssets,
    isArchived = isArchived,
    sortOrder = sortOrder,
)

fun AccountStatementRuleEntity.toDomain() = CreditStatementRule(LocalDate.ofEpochDay(startsEpochDay), billingDay, repaymentDay)

fun CreditStatementRule.toEntity(accountId: Long) = AccountStatementRuleEntity(accountId, startsOn.toEpochDay(), billingDay, repaymentDay)

fun AccountEntity.toDomain() = Account(
    id = id,
    name = name,
    type = runCatching { AccountType.valueOf(type) }.getOrDefault(AccountType.CASH),
    currencyCode = currencyCode,
    balance = Money(balanceScaled),
    creditLimit = Money(creditLimitScaled),
    billingDay = billingDay,
    repaymentDay = repaymentDay,
    scopeLedgerId = scopeLedgerId,
    includeInNetWorth = includeInNetWorth,
    icon = icon,
    colorArgb = colorArgb,
    isArchived = isArchived,
    sortOrder = sortOrder,
    profile = AccountProfile(
        alias = profile.alias,
        note = profile.note,
        displayGroup = profile.displayGroup,
        institution = profile.institution,
        cardLastFour = profile.cardLastFour,
        expiresOn = profile.expirationEpochDay?.let(LocalDate::ofEpochDay),
        acquiredOn = profile.acquisitionEpochDay?.let(LocalDate::ofEpochDay),
        acquisitionCost = profile.acquisitionCostScaled?.let(::Money),
        creditGroup = profile.creditGroup,
        annualFee = profile.annualFeeScaled?.let(::Money),
        annualFeeDay = profile.annualFeeDay,
    ),
    deposit = deposit?.let {
        TermDeposit(Money(it.depositPrincipal), LocalDate.ofEpochDay(it.depositStart), it.depositMonths, it.depositRate)
    },
    loanTerms = AccountLoanTerms(
        principal = Money(loanTerms.loanPrincipalScaled),
        startsOn = loanTerms.loanStartEpochDay?.let(LocalDate::ofEpochDay),
        termMonths = loanTerms.loanTermMonths,
        annualInterestPercent = loanTerms.loanAnnualInterestPercent,
    ),
)

fun Account.toEntity() = AccountEntity(
    id = id,
    name = name,
    type = type.name,
    currencyCode = currencyCode,
    balanceScaled = balance.scaled,
    creditLimitScaled = creditLimit.scaled,
    billingDay = billingDay,
    repaymentDay = repaymentDay,
    scopeLedgerId = scopeLedgerId,
    includeInNetWorth = includeInNetWorth,
    icon = icon,
    colorArgb = colorArgb,
    isArchived = isArchived,
    sortOrder = sortOrder,
    profile = AccountProfileEntity(
        alias = profile.alias,
        note = profile.note,
        displayGroup = profile.displayGroup,
        institution = profile.institution,
        cardLastFour = profile.cardLastFour,
        expirationEpochDay = profile.expiresOn?.toEpochDay(),
        acquisitionEpochDay = profile.acquiredOn?.toEpochDay(),
        acquisitionCostScaled = profile.acquisitionCost?.scaled,
        creditGroup = profile.creditGroup,
        annualFeeScaled = profile.annualFee?.scaled,
        annualFeeDay = profile.annualFeeDay,
    ),
    deposit = deposit?.let { DepositEntity(it.principal.scaled, it.start.toEpochDay(), it.months, it.rate) },
    loanTerms = AccountLoanTermsEntity(
        loanPrincipalScaled = loanTerms.principal.scaled,
        loanStartEpochDay = loanTerms.startsOn?.toEpochDay(),
        loanTermMonths = loanTerms.termMonths,
        loanAnnualInterestPercent = loanTerms.annualInterestPercent,
    ),
)

fun CategoryEntity.toDomain() = Category(
    id = id,
    parentId = parentId,
    name = name,
    flowType = runCatching { FlowType.valueOf(flowType) }.getOrDefault(FlowType.EXPENSE),
    icon = icon,
    colorArgb = colorArgb,
    sortOrder = sortOrder,
    isArchived = isArchived,
)

fun Category.toEntity() = CategoryEntity(
    id = id,
    parentId = parentId,
    name = name,
    flowType = flowType.name,
    icon = icon,
    colorArgb = colorArgb,
    sortOrder = sortOrder,
    isArchived = isArchived,
)

fun TagEntity.toDomain() = Tag(id = id, name = name, colorArgb = colorArgb)

fun Tag.toEntity() = TagEntity(id = id, name = name, colorArgb = colorArgb)

fun TransactionEntity.toDomain() = Transaction(
    id = id,
    ledgerId = ledgerId,
    type = runCatching { TransactionType.valueOf(type) }.getOrDefault(TransactionType.EXPENSE),
    accountId = accountId,
    targetAccountId = targetAccountId,
    categoryId = categoryId,
    originalAmount = Money(originalAmountScaled),
    originalCurrency = originalCurrency,
    exchangeRate = exchangeRate,
    accountAmount = Money(accountAmountScaled),
    targetAmount = targetAmountScaled?.let(::Money),
    feeAmount = Money(feeAmountScaled),
    occurredAtEpochMs = occurredAtEpochMs,
    linkedTransactionId = linkedTransactionId,
    reimbursementStatus = runCatching { ReimbursementStatus.valueOf(reimbursementStatus) }
        .getOrDefault(ReimbursementStatus.NONE),
    merchant = merchant,
    member = member,
    project = project,
    note = note,
    receiptUri = receiptUri,
    source = runCatching { TransactionSource.valueOf(source) }.getOrDefault(TransactionSource.MANUAL),
    dedupHash = dedupHash,
)

fun Transaction.toEntity() = TransactionEntity(
    id = id,
    ledgerId = ledgerId,
    type = type.name,
    accountId = accountId,
    targetAccountId = targetAccountId,
    categoryId = categoryId,
    originalAmountScaled = originalAmount.scaled,
    originalCurrency = originalCurrency,
    exchangeRate = exchangeRate,
    accountAmountScaled = accountAmount.scaled,
    targetAmountScaled = targetAmount?.scaled,
    feeAmountScaled = feeAmount.scaled,
    occurredAtEpochMs = occurredAtEpochMs,
    linkedTransactionId = linkedTransactionId,
    reimbursementStatus = reimbursementStatus.name,
    merchant = merchant,
    member = member,
    project = project,
    note = note,
    receiptUri = receiptUri,
    source = source.name,
    dedupHash = dedupHash,
)

fun FxRateEntity.toDomain() = FxRate(
    baseCurrency = baseCurrency,
    quoteCurrency = quoteCurrency,
    rateDecimal = rateDecimal,
    updatedAtMs = updatedAtMs,
)

fun FxRate.toEntity() = FxRateEntity(
    baseCurrency = baseCurrency,
    quoteCurrency = quoteCurrency,
    rateDecimal = rateDecimal,
    updatedAtMs = updatedAtMs,
)
