package com.qmgrjx.ledger.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "account_statement_rules",
    primaryKeys = ["accountId", "startsEpochDay"],
    foreignKeys = [ForeignKey(
        entity = AccountEntity::class, parentColumns = ["id"], childColumns = ["accountId"], onDelete = ForeignKey.CASCADE,
    )],
)
data class AccountStatementRuleEntity(
    val accountId: Long,
    val startsEpochDay: Long,
    val billingDay: Int,
    val repaymentDay: Int,
)

@Entity(
    tableName = "holdings",
    indices = [Index("accountId"), Index("symbol")],
)
data class HoldingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val accountId: Long,
    val marketType: String,
    val symbol: String,
    val name: String,
    val sharesDecimal: String,
    val avgCostDecimal: String,
    val currencyCode: String,
    val latestPriceDecimal: String,
    val totalDividendsScaled: Long,
    val priceUpdatedAtMs: Long,
)

@Entity(
    tableName = "budgets",
    indices = [Index("ledgerId"), Index("categoryId")],
)
data class BudgetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val ledgerId: Long,
    val categoryId: Long?,
    val periodType: String,
    val limitScaled: Long,
    val currencyCode: String,
    val rolloverEnabled: Boolean,
    val startYearMonth: Int,
)

@Entity(
    tableName = "recurring_rules",
    indices = [Index("ledgerId"), Index("nextRunEpochDay")],
)
data class RecurringRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val ledgerId: Long,
    val type: String,
    val accountId: Long,
    val targetAccountId: Long?,
    val categoryId: Long?,
    val amountScaled: Long,
    val currencyCode: String,
    val frequency: String,
    val dayOfMonthOrWeek: Int,
    val nextRunEpochDay: Long,
    val autoPost: Boolean,
    val isEnabled: Boolean,
    val note: String,
)

@Entity(
    tableName = "debt_records",
    indices = [Index("ledgerId"), Index("status")],
)
data class DebtRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val ledgerId: Long,
    val direction: String,
    val counterparty: String,
    val accountId: Long,
    val currencyCode: String,
    val principalScaled: Long,
    val repaidScaled: Long,
    val occurredAtEpochMs: Long,
    val dueEpochDay: Long?,
    val status: String,
    val note: String,
)

@Entity(
    tableName = "installment_plans",
    indices = [Index("ledgerId"), Index("accountId"), Index(value = ["originalTransactionId"], unique = true)],
)
data class InstallmentPlanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val ledgerId: Long,
    val accountId: Long,
    val categoryId: Long?,
    val title: String,
    val currencyCode: String,
    val totalPrincipalScaled: Long,
    val feePerPeriodScaled: Long,
    val totalPeriods: Int,
    val completedPeriods: Int,
    val startEpochDay: Long,
    val nextDueEpochDay: Long,
    val note: String,
    val postedPrincipalScaled: Long? = null,
    val originalTransactionId: Long? = null,
)
