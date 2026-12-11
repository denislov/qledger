package com.qmgrjx.ledger.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.qmgrjx.ledger.core.database.entity.LoanPlanAllocationEntity
import com.qmgrjx.ledger.core.database.entity.LoanPlanPeriodEntity
import com.qmgrjx.ledger.core.database.entity.LoanPlanRevisionEntity

@Dao
interface LoanPlanDao {
    @Query("SELECT * FROM loan_plan_revisions WHERE accountId = :accountId ORDER BY id")
    suspend fun revisions(accountId: Long): List<LoanPlanRevisionEntity>

    @Query("SELECT p.* FROM loan_plan_periods p JOIN loan_plan_revisions r ON p.revisionId = r.id WHERE r.accountId = :accountId ORDER BY p.revisionId, p.number")
    suspend fun periods(accountId: Long): List<LoanPlanPeriodEntity>

    @Query("SELECT a.* FROM loan_plan_allocations a JOIN loan_plan_revisions r ON a.revisionId = r.id WHERE r.accountId = :accountId ORDER BY a.postedEpochDay, a.transactionId")
    suspend fun allocations(accountId: Long): List<LoanPlanAllocationEntity>

    @Query("SELECT * FROM loan_plan_revisions ORDER BY id")
    suspend fun allRevisions(): List<LoanPlanRevisionEntity>

    @Query("SELECT * FROM loan_plan_periods ORDER BY revisionId, number")
    suspend fun allPeriods(): List<LoanPlanPeriodEntity>

    @Query("SELECT * FROM loan_plan_allocations ORDER BY transactionId, revisionId, periodNumber")
    suspend fun allAllocations(): List<LoanPlanAllocationEntity>

    @Insert
    suspend fun insertRevision(revision: LoanPlanRevisionEntity): Long

    @Insert
    suspend fun insertRevisions(revisions: List<LoanPlanRevisionEntity>)

    @Insert
    suspend fun insertPeriods(periods: List<LoanPlanPeriodEntity>)

    @Insert
    suspend fun insertAllocations(allocations: List<LoanPlanAllocationEntity>)
}
