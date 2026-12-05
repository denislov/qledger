package com.qmgrjx.ledger.core.database.entity

import androidx.room.Entity
import androidx.room.Fts4

@Fts4(contentEntity = TransactionEntity::class)
@Entity(tableName = "transactions_fts")
data class TransactionFtsEntity(
    val merchant: String,
    val member: String,
    val project: String,
    val note: String,
)
