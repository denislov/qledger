package com.qmgrjx.ledger.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "loan_plan_revisions",
    foreignKeys = [ForeignKey(entity = AccountEntity::class, parentColumns = ["id"], childColumns = ["accountId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("accountId")],
)
data class LoanPlanRevisionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val accountId: Long,
    val effectiveEpochDay: Long,
    val change: String,
    val method: String,
    val openingPrincipalScaled: Long,
    val firstDueEpochDay: Long,
    val paymentDay: Int,
    val periodCount: Int,
    val annualRatePercent: String,
    val recurringFeeScaled: Long,
)

@Entity(
    tableName = "loan_plan_periods",
    primaryKeys = ["revisionId", "number"],
    foreignKeys = [ForeignKey(entity = LoanPlanRevisionEntity::class, parentColumns = ["id"], childColumns = ["revisionId"], onDelete = ForeignKey.CASCADE)],
)
data class LoanPlanPeriodEntity(
    val revisionId: Long,
    val number: Int,
    val dueEpochDay: Long,
    val principalScaled: Long,
    val interestScaled: Long,
    val feeScaled: Long,
    val interestCreditScaled: Long,
    val feeCreditScaled: Long,
)

@Entity(
    tableName = "loan_plan_allocations",
    primaryKeys = ["transactionId", "revisionId", "periodNumber"],
    foreignKeys = [
        ForeignKey(entity = TransactionEntity::class, parentColumns = ["id"], childColumns = ["transactionId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = LoanPlanRevisionEntity::class, parentColumns = ["id"], childColumns = ["revisionId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("revisionId")],
)
data class LoanPlanAllocationEntity(
    val transactionId: Long,
    val revisionId: Long,
    /** Zero represents a prepayment or a cost that was not assigned to a scheduled period. */
    val periodNumber: Int,
    val postedEpochDay: Long,
    val principalScaled: Long,
    val interestScaled: Long,
    val feeScaled: Long,
)
