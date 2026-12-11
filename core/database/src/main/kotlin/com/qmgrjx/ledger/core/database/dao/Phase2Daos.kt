package com.qmgrjx.ledger.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.qmgrjx.ledger.core.database.entity.BudgetEntity
import com.qmgrjx.ledger.core.database.entity.DebtRecordEntity
import com.qmgrjx.ledger.core.database.entity.HoldingEntity
import com.qmgrjx.ledger.core.database.entity.InstallmentPlanEntity
import com.qmgrjx.ledger.core.database.entity.RecurringRuleEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface HoldingDao {
    @Query("SELECT * FROM holdings ORDER BY marketType ASC, id ASC")
    fun observeAll(): Flow<List<HoldingEntity>>

    @Query("SELECT * FROM holdings WHERE id = :id")
    suspend fun getById(id: Long): HoldingEntity?

    @Query("SELECT * FROM holdings WHERE accountId = :accountId AND symbol = :symbol AND marketType = :marketType LIMIT 1")
    suspend fun findByAccountAndSymbol(accountId: Long, symbol: String, marketType: String): HoldingEntity?

    @Query("SELECT * FROM holdings")
    suspend fun getAllOnce(): List<HoldingEntity>

    @Query("DELETE FROM holdings")
    suspend fun deleteAll()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<HoldingEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: HoldingEntity): Long

    @Update
    suspend fun update(entity: HoldingEntity)

    @Query("DELETE FROM holdings WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface BudgetDao {
    @Query("SELECT * FROM budgets WHERE ledgerId = :ledgerId ORDER BY categoryId ASC, id ASC")
    fun observeByLedger(ledgerId: Long): Flow<List<BudgetEntity>>

    @Query("SELECT * FROM budgets")
    suspend fun getAllOnce(): List<BudgetEntity>

    @Query("DELETE FROM budgets")
    suspend fun deleteAll()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<BudgetEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: BudgetEntity): Long

    @Update
    suspend fun update(entity: BudgetEntity)

    @Query("DELETE FROM budgets WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface RecurringRuleDao {
    @Query("SELECT * FROM recurring_rules ORDER BY isEnabled DESC, nextRunEpochDay ASC")
    fun observeAll(): Flow<List<RecurringRuleEntity>>

    @Query("SELECT * FROM recurring_rules")
    suspend fun getAllOnce(): List<RecurringRuleEntity>

    @Query("DELETE FROM recurring_rules")
    suspend fun deleteAll()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<RecurringRuleEntity>)

    @Query("SELECT * FROM recurring_rules WHERE isEnabled = 1 AND autoPost = 1 AND nextRunEpochDay <= :todayEpochDay")
    suspend fun getDueAutoRules(todayEpochDay: Long): List<RecurringRuleEntity>

    @Query("SELECT * FROM recurring_rules WHERE id = :id")
    suspend fun getById(id: Long): RecurringRuleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: RecurringRuleEntity): Long

    @Update
    suspend fun update(entity: RecurringRuleEntity)

    @Query("DELETE FROM recurring_rules WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface DebtRecordDao {
    @Query("SELECT * FROM debt_records ORDER BY status ASC, occurredAtEpochMs DESC")
    fun observeAll(): Flow<List<DebtRecordEntity>>

    @Query("SELECT * FROM debt_records")
    suspend fun getAllOnce(): List<DebtRecordEntity>

    @Query("DELETE FROM debt_records")
    suspend fun deleteAll()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<DebtRecordEntity>)

    @Query("SELECT * FROM debt_records WHERE id = :id")
    suspend fun getById(id: Long): DebtRecordEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: DebtRecordEntity): Long

    @Update
    suspend fun update(entity: DebtRecordEntity)

    @Query("DELETE FROM debt_records WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface InstallmentPlanDao {
    @Query("SELECT * FROM installment_plans ORDER BY (completedPeriods >= totalPeriods) ASC, nextDueEpochDay ASC")
    fun observeAll(): Flow<List<InstallmentPlanEntity>>

    @Query("SELECT * FROM installment_plans")
    suspend fun getAllOnce(): List<InstallmentPlanEntity>

    @Query("DELETE FROM installment_plans")
    suspend fun deleteAll()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<InstallmentPlanEntity>)

    @Query("SELECT * FROM installment_plans WHERE completedPeriods < totalPeriods AND nextDueEpochDay <= :todayEpochDay")
    suspend fun getDuePlans(todayEpochDay: Long): List<InstallmentPlanEntity>

    @Query("SELECT * FROM installment_plans WHERE id = :id")
    suspend fun getById(id: Long): InstallmentPlanEntity?

    @Insert
    suspend fun insert(entity: InstallmentPlanEntity): Long

    @Query("SELECT EXISTS(SELECT 1 FROM installment_plans WHERE originalTransactionId = :transactionId)")
    suspend fun hasOriginalTransaction(transactionId: Long): Boolean

    @Update
    suspend fun update(entity: InstallmentPlanEntity)

    @Query("DELETE FROM installment_plans WHERE id = :id")
    suspend fun deleteById(id: Long)
}
