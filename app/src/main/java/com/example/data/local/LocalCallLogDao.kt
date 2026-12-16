package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface LocalCallLogDao {
  @Query(
    """
    SELECT * FROM local_call_logs
    WHERE ownerUid = :ownerUid
    ORDER BY timestampMs DESC
    LIMIT 100
    """
  )
  fun observeCallLogs(ownerUid: String): Flow<List<LocalCallLogEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(entry: LocalCallLogEntity)

  @Query(
    """
    UPDATE local_call_logs
    SET status = :status,
        wasConnected = :wasConnected,
        durationSec = :durationSec
    WHERE id = :id AND ownerUid = :ownerUid
    """
  )
  suspend fun updateOutcome(
    id: String,
    ownerUid: String,
    status: String,
    wasConnected: Boolean,
    durationSec: Long,
  )

  @Query("DELETE FROM local_call_logs WHERE id IN (:ids) AND ownerUid = :ownerUid")
  suspend fun deleteByIds(ids: List<String>, ownerUid: String)

  @Query("DELETE FROM local_call_logs WHERE ownerUid = :ownerUid")
  suspend fun deleteAllForUser(ownerUid: String)
}
