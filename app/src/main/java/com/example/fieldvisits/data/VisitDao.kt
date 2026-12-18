package com.example.fieldvisits.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface VisitDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(visit: Visit)

    @Query("SELECT * FROM visits WHERE createdAt >= :startInclusive AND createdAt < :endExclusive ORDER BY createdAt DESC")
    fun observeVisitsForDay(startInclusive: Long, endExclusive: Long): Flow<List<Visit>>

    @Query("SELECT * FROM visits WHERE status != 'SYNCED' ORDER BY createdAt ASC")
    suspend fun getAllNotSynced(): List<Visit>

    @Query("UPDATE visits SET status = :status, attempts = :attempts, lastError = :lastError WHERE id = :id")
    suspend fun updateSyncState(id: String, status: SyncStatus, attempts: Int, lastError: String?)
}
