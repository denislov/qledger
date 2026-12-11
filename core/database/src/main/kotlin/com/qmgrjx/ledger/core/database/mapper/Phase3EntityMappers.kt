package com.qmgrjx.ledger.core.database.mapper

import com.qmgrjx.ledger.core.database.entity.AutoCaptureRuleEntity
import com.qmgrjx.ledger.core.database.entity.PendingDraftEntity
import com.qmgrjx.ledger.core.model.AutoCaptureRule
import com.qmgrjx.ledger.core.model.FlowType
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.PendingDraft
import com.qmgrjx.ledger.core.model.TransactionSource
import com.qmgrjx.ledger.core.model.TransactionType

fun AutoCaptureRuleEntity.toDomain() = AutoCaptureRule(
    id = id,
    name = name,
    packageFilter = packageFilter,
    keywordRegex = keywordRegex,
    targetFlowType = runCatching { FlowType.valueOf(targetFlowType) }.getOrDefault(FlowType.EXPENSE),
    targetCategoryId = targetCategoryId,
    targetAccountId = targetAccountId,
    targetLedgerId = targetLedgerId,
    priority = priority,
    isEnabled = isEnabled,
)

fun AutoCaptureRule.toEntity() = AutoCaptureRuleEntity(
    id = id,
    name = name,
    packageFilter = packageFilter,
    keywordRegex = keywordRegex,
    targetFlowType = targetFlowType.name,
    targetCategoryId = targetCategoryId,
    targetAccountId = targetAccountId,
    targetLedgerId = targetLedgerId,
    priority = priority,
    isEnabled = isEnabled,
)

fun PendingDraftEntity.toDomain() = PendingDraft(
    id = id,
    type = runCatching { TransactionType.valueOf(type) }.getOrDefault(TransactionType.EXPENSE),
    amount = Money(amountScaled),
    currencyCode = currencyCode,
    occurredAtEpochMs = occurredAtEpochMs,
    merchant = merchant,
    note = note,
    suggestedAccountId = suggestedAccountId,
    suggestedAccountName = suggestedAccountName,
    suggestedCategoryId = suggestedCategoryId,
    suggestedCategoryName = suggestedCategoryName,
    suggestedLedgerId = suggestedLedgerId,
    source = runCatching { TransactionSource.valueOf(source) }.getOrDefault(TransactionSource.MANUAL),
    dedupHash = dedupHash,
    confidence = confidence,
    createdAtMs = createdAtMs,
    suggestedTargetAccountId = suggestedTargetAccountId,
    suggestedTargetAccountName = suggestedTargetAccountName,
    fee = Money(feeScaled),
)

fun PendingDraft.toEntity() = PendingDraftEntity(
    id = id,
    type = type.name,
    amountScaled = amount.scaled,
    currencyCode = currencyCode,
    occurredAtEpochMs = occurredAtEpochMs,
    merchant = merchant,
    note = note,
    suggestedAccountId = suggestedAccountId,
    suggestedAccountName = suggestedAccountName,
    suggestedCategoryId = suggestedCategoryId,
    suggestedCategoryName = suggestedCategoryName,
    suggestedLedgerId = suggestedLedgerId,
    source = source.name,
    dedupHash = dedupHash,
    confidence = confidence,
    createdAtMs = createdAtMs,
    suggestedTargetAccountId = suggestedTargetAccountId,
    suggestedTargetAccountName = suggestedTargetAccountName,
    feeScaled = fee.scaled,
)
