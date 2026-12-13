package com.qmgrjx.ledger.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Junction
import androidx.room.PrimaryKey
import androidx.room.Relation

@Entity(tableName = "ledgers")
data class LedgerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val icon: String,
    val defaultCurrency: String,
    val isIsolatedAssets: Boolean,
    val isArchived: Boolean,
    val sortOrder: Int,
)

@Entity(
    tableName = "accounts",
    indices = [Index("scopeLedgerId")],
)
data class AccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val type: String,
    val currencyCode: String,
    val balanceScaled: Long,
    val creditLimitScaled: Long,
    val billingDay: Int?,
    val repaymentDay: Int?,
    val scopeLedgerId: Long?,
    val includeInNetWorth: Boolean,
    val icon: String,
    val colorArgb: Long,
    val isArchived: Boolean,
    val sortOrder: Int,
    @Embedded val profile: AccountProfileEntity = AccountProfileEntity(),
    @Embedded val loanTerms: AccountLoanTermsEntity = AccountLoanTermsEntity(),
    @Embedded val deposit: DepositEntity? = null,
)

data class DepositEntity(
    val depositPrincipal: Long,
    val depositStart: Long,
    val depositMonths: Int,
    val depositRate: String,
)

data class AccountProfileEntity(
    @ColumnInfo(defaultValue = "''") val alias: String = "",
    @ColumnInfo(defaultValue = "''") val note: String = "",
    @ColumnInfo(defaultValue = "''") val displayGroup: String = "",
    @ColumnInfo(defaultValue = "''") val institution: String = "",
    @ColumnInfo(defaultValue = "''") val cardLastFour: String = "",
    val expirationEpochDay: Long? = null,
    val acquisitionEpochDay: Long? = null,
    val acquisitionCostScaled: Long? = null,
    @ColumnInfo(defaultValue = "''") val creditGroup: String = "",
    val annualFeeScaled: Long? = null,
    @ColumnInfo(defaultValue = "''") val annualFeeDay: String = "",
)

data class AccountLoanTermsEntity(
    @ColumnInfo(defaultValue = "0") val loanPrincipalScaled: Long = 0L,
    val loanStartEpochDay: Long? = null,
    val loanTermMonths: Int? = null,
    val loanAnnualInterestPercent: String? = null,
)

@Entity(
    tableName = "categories",
    indices = [Index("parentId"), Index("flowType")],
)
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val parentId: Long?,
    val name: String,
    val flowType: String,
    val icon: String,
    val colorArgb: Long,
    val sortOrder: Int,
    val isArchived: Boolean,
)

@Entity(
    tableName = "tags",
    indices = [Index(value = ["name"], unique = true)],
)
data class TagEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val colorArgb: Long,
)

@Entity(
    tableName = "transactions",
    indices = [
        Index("ledgerId"),
        Index("accountId"),
        Index("targetAccountId"),
        Index("categoryId"),
        Index("occurredAtEpochMs"),
        Index(value = ["dedupHash"], unique = true),
        Index(value = ["ledgerId", "occurredAtEpochMs"]),
        Index(value = ["accountId", "occurredAtEpochMs"]),
    ],
)
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val ledgerId: Long,
    val type: String,
    val accountId: Long,
    val targetAccountId: Long?,
    val categoryId: Long?,
    val originalAmountScaled: Long,
    val originalCurrency: String,
    val exchangeRate: String,
    val accountAmountScaled: Long,
    val targetAmountScaled: Long?,
    val feeAmountScaled: Long,
    val occurredAtEpochMs: Long,
    val linkedTransactionId: Long?,
    val reimbursementStatus: String,
    val merchant: String,
    val member: String,
    val project: String,
    val note: String,
    val receiptUri: String?,
    val source: String,
    val dedupHash: String?,
)

@Entity(
    tableName = "transaction_tag_xref",
    primaryKeys = ["transactionId", "tagId"],
    foreignKeys = [
        ForeignKey(
            entity = TransactionEntity::class,
            parentColumns = ["id"],
            childColumns = ["transactionId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = TagEntity::class,
            parentColumns = ["id"],
            childColumns = ["tagId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("tagId")],
)
data class TransactionTagCrossRef(
    val transactionId: Long,
    val tagId: Long,
)

data class TransactionWithTags(
    @Embedded val transaction: TransactionEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "id",
        associateBy = Junction(
            value = TransactionTagCrossRef::class,
            parentColumn = "transactionId",
            entityColumn = "tagId",
        ),
    )
    val tags: List<TagEntity>,
)

@Entity(
    tableName = "fx_rates",
    primaryKeys = ["baseCurrency", "quoteCurrency"],
)
data class FxRateEntity(
    val baseCurrency: String,
    val quoteCurrency: String,
    val rateDecimal: String,
    val updatedAtMs: Long,
)

@Entity(tableName = "net_worth_snapshots")
data class NetWorthSnapshotEntity(
    @PrimaryKey val dateEpochDay: Long,
    val totalAssetsScaled: Long,
    val totalLiabilitiesScaled: Long,
    val netWorthScaled: Long,
    val currencyCode: String,
)
