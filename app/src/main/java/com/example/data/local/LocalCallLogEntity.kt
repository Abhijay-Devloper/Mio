package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * On-device voice/video call history stored locally in Room.
 */
@Entity(
  tableName = "local_call_logs",
  indices = [Index(value = ["ownerUid", "timestampMs"])],
)
data class LocalCallLogEntity(
  @PrimaryKey val id: String,
  val ownerUid: String,
  val chatId: String,
  val peerUid: String,
  val peerName: String,
  val peerUsername: String,
  val peerAvatarUrl: String = "",
  val isOutgoing: Boolean,
  val callType: String,
  val status: String,
  val wasConnected: Boolean,
  val timestampMs: Long,
  val durationSec: Long = 0L,
)
