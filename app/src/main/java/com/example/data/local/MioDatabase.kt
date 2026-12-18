package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
  entities = [LocalMessageEntity::class, LocalMomentEntity::class, LocalCallLogEntity::class],
  version = 6,
  exportSchema = false,
)
abstract class MioDatabase : RoomDatabase() {
  abstract fun localMessageDao(): LocalMessageDao
  abstract fun localMomentDao(): LocalMomentDao
  abstract fun localCallLogDao(): LocalCallLogDao

  companion object {
    @Volatile
    private var instance: MioDatabase? = null

    val MIGRATION_1_2 = object : Migration(1, 2) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `local_moments` (
            `id` TEXT NOT NULL,
            `ownerUid` TEXT NOT NULL,
            `imagePath` TEXT NOT NULL,
            `caption` TEXT NOT NULL,
            `createdAtMs` INTEGER NOT NULL,
            PRIMARY KEY(`id`)
          )
          """.trimIndent()
        )
        db.execSQL(
          """
          CREATE INDEX IF NOT EXISTS `index_local_moments_ownerUid_createdAtMs`
          ON `local_moments` (`ownerUid`, `createdAtMs`)
          """.trimIndent()
        )
      }
    }

    val MIGRATION_2_3 = object : Migration(2, 3) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `local_messages` ADD COLUMN `replyStoryId` TEXT")
        db.execSQL("ALTER TABLE `local_messages` ADD COLUMN `replyStoryImageUrl` TEXT")
      }
    }

    val MIGRATION_3_4 = object : Migration(3, 4) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `local_messages` ADD COLUMN `audioFilePath` TEXT")
        db.execSQL("ALTER TABLE `local_messages` ADD COLUMN `audioDurationMs` INTEGER NOT NULL DEFAULT 0")
      }
    }

    val MIGRATION_4_5 = object : Migration(4, 5) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `local_call_logs` (
            `id` TEXT NOT NULL,
            `ownerUid` TEXT NOT NULL,
            `chatId` TEXT NOT NULL,
            `peerUid` TEXT NOT NULL,
            `peerName` TEXT NOT NULL,
            `peerUsername` TEXT NOT NULL,
            `peerAvatarUrl` TEXT NOT NULL DEFAULT '',
            `isOutgoing` INTEGER NOT NULL,
            `callType` TEXT NOT NULL,
            `status` TEXT NOT NULL,
            `wasConnected` INTEGER NOT NULL,
            `timestampMs` INTEGER NOT NULL,
            `durationSec` INTEGER NOT NULL DEFAULT 0,
            PRIMARY KEY(`id`)
          )
          """.trimIndent()
        )
        db.execSQL(
          """
          CREATE INDEX IF NOT EXISTS `index_local_call_logs_ownerUid_timestampMs`
          ON `local_call_logs` (`ownerUid`, `timestampMs`)
          """.trimIndent()
        )
      }
    }

    val MIGRATION_5_6 = object : Migration(5, 6) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `local_messages` ADD COLUMN `editedAtMs` INTEGER NOT NULL DEFAULT 0")
      }
    }

    fun getInstance(context: Context): MioDatabase {
      return instance ?: synchronized(this) {
        instance ?: Room.databaseBuilder(
          context.applicationContext,
          MioDatabase::class.java,
          "mio_local_history.db",
        )
          .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
          .fallbackToDestructiveMigration(dropAllTables = true)
          .build()
          .also { instance = it }
      }
    }
  }
}
