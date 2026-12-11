package com.qmgrjx.ledger.core.database.entity

import androidx.room.Entity
import androidx.room.ColumnInfo
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "auto_capture_rules",
    indices = [Index("priority")],
)
data class AutoCaptureRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val packageFilter: String,
    val keywordRegex: String,
    val targetFlowType: String,
    val targetCategoryId: Long?,
    val targetAccountId: Long?,
    val targetLedgerId: Long?,
    val priority: Int,
    val isEnabled: Boolean,
)

@Entity(
    tableName = "pending_drafts",
    indices = [Index(value = ["dedupHash"], unique = true), Index("createdAtMs")],
)
data class PendingDraftEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val type: String,
    val amountScaled: Long,
    val currencyCode: String,
    val occurredAtEpochMs: Long,
    val merchant: String,
    val note: String,
    val suggestedAccountId: Long?,
    val suggestedAccountName: String,
    val suggestedCategoryId: Long?,
    val suggestedCategoryName: String,
    val suggestedLedgerId: Long,
    val source: String,
    val dedupHash: String?,
    val confidence: Float,
    val createdAtMs: Long,
    val suggestedTargetAccountId: Long? = null,
    @ColumnInfo(defaultValue = "''") val suggestedTargetAccountName: String = "",
    @ColumnInfo(defaultValue = "0") val feeScaled: Long = 0L,
)
