package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * On-device personal moments stored locally in Room with image files in app internal storage.
 */
@Entity(
  tableName = "local_moments",
  indices = [Index(value = ["ownerUid", "createdAtMs"])],
)
data class LocalMomentEntity(
  @PrimaryKey val id: String,
  val ownerUid: String,
  val imagePath: String,
  val caption: String,
  val createdAtMs: Long,
)
