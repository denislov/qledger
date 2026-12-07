package com.qmgrjx.ledger.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.qmgrjx.ledger.core.database.entity.AutoCaptureRuleEntity
import com.qmgrjx.ledger.core.database.entity.PendingDraftEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AutoCaptureRuleDao {
    @Query("SELECT * FROM auto_capture_rules ORDER BY priority DESC, id ASC")
    fun observeAll(): Flow<List<AutoCaptureRuleEntity>>

    @Query("SELECT * FROM auto_capture_rules WHERE isEnabled = 1 ORDER BY priority DESC, id ASC")
    suspend fun getEnabledOnce(): List<AutoCaptureRuleEntity>

    @Query("SELECT * FROM auto_capture_rules")
    suspend fun getAllOnce(): List<AutoCaptureRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: AutoCaptureRuleEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<AutoCaptureRuleEntity>)

    @Update
    suspend fun update(entity: AutoCaptureRuleEntity)

    @Query("DELETE FROM auto_capture_rules WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM auto_capture_rules")
    suspend fun deleteAll()
}

@Dao
interface PendingDraftDao {
    @Query("SELECT * FROM pending_drafts ORDER BY createdAtMs DESC, id DESC")
    fun observeAll(): Flow<List<PendingDraftEntity>>

    @Query("SELECT COUNT(*) FROM pending_drafts")
    fun observeCount(): Flow<Int>

    @Query("SELECT * FROM pending_drafts WHERE id = :id")
    suspend fun getById(id: Long): PendingDraftEntity?

    @Query("SELECT COUNT(*) FROM pending_drafts WHERE dedupHash = :hash")
    suspend fun countByDedupHash(hash: String): Int

    /** Returns -1 when the unique dedup index rejected the draft as a duplicate. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entity: PendingDraftEntity): Long

    @Query("DELETE FROM pending_drafts WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM pending_drafts")
    suspend fun clearAll()
}
