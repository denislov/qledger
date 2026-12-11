package com.qmgrjx.ledger.core.model

import kotlinx.serialization.Serializable

data class AutoCaptureRule(
    val id: Long = 0L,
    val name: String,
    val packageFilter: String = "", // empty = any app/source
    val keywordRegex: String,
    val targetFlowType: FlowType = FlowType.EXPENSE,
    val targetCategoryId: Long? = null,
    val targetAccountId: Long? = null,
    val targetLedgerId: Long? = null,
    val priority: Int = 10,
    val isEnabled: Boolean = true,
)

data class PendingDraft(
    val id: Long = 0L,
    val type: TransactionType,
    val amount: Money,
    val currencyCode: String = "CNY",
    val occurredAtEpochMs: Long,
    val merchant: String = "",
    val note: String = "",
    val suggestedAccountId: Long? = null,
    val suggestedAccountName: String = "",
    val suggestedCategoryId: Long? = null,
    val suggestedCategoryName: String = "",
    val suggestedLedgerId: Long = 1L,
    val source: TransactionSource,
    val dedupHash: String? = null,
    val confidence: Float = 1.0f,
    val createdAtMs: Long = System.currentTimeMillis(),
    val suggestedTargetAccountId: Long? = null,
    val suggestedTargetAccountName: String = "",
    val fee: Money = Money.ZERO,
)

data class AiConfig(
    val baseUrl: String = "https://api.openai.com/v1",
    val apiKey: String = "",
    val model: String = "gpt-4o-mini",
) {
    val isConfigured: Boolean get() = baseUrl.isNotBlank() && apiKey.isNotBlank() && model.isNotBlank()
}

data class WebDavConfig(
    val serverUrl: String = "",
    val username: String = "",
    val password: String = "",
    val encryptionPassphrase: String = "",
    val remoteFolder: String = "QLedger",
) {
    val isConfigured: Boolean
        get() = serverUrl.isNotBlank() && username.isNotBlank() && password.isNotBlank() && encryptionPassphrase.length >= 6
}

data class SecuritySettings(
    val appLockEnabled: Boolean = false,
    val biometricEnabled: Boolean = true,
    val pinHash: String = "",
    val pinSalt: String = "",
) {
    val hasPin: Boolean get() = pinHash.isNotBlank() && pinSalt.isNotBlank()
}

@Serializable
data class BackupManifest(
    val formatVersion: Int = 1,
    val schemaVersion: Int = 3,
    val deviceName: String,
    val createdAtEpochMs: Long,
    val transactionCount: Int,
    val accountCount: Int,
    val holdingCount: Int,
    val payloadSha256: String,
)
