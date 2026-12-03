package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface LocalMomentDao {
  @Query(
    """
    SELECT * FROM local_moments
    WHERE ownerUid = :ownerUid
    ORDER BY createdAtMs DESC
    """
  )
  fun observeMoments(ownerUid: String): Flow<List<LocalMomentEntity>>

  @Query("SELECT * FROM local_moments WHERE ownerUid = :ownerUid")
  suspend fun getAllForUser(ownerUid: String): List<LocalMomentEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insert(moment: LocalMomentEntity)

  @Query("DELETE FROM local_moments WHERE id = :id AND ownerUid = :ownerUid")
  suspend fun deleteById(id: String, ownerUid: String)

  @Query("DELETE FROM local_moments WHERE ownerUid = :ownerUid")
  suspend fun deleteAllForUser(ownerUid: String)
}
