package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
  entities = [LocalMessageEntity::class, LocalMomentEntity::class],
  version = 3,
  exportSchema = false,
)
abstract class MioDatabase : RoomDatabase() {
  abstract fun localMessageDao(): LocalMessageDao
  abstract fun localMomentDao(): LocalMomentDao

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

    fun getInstance(context: Context): MioDatabase {
      return instance ?: synchronized(this) {
        instance ?: Room.databaseBuilder(
          context.applicationContext,
          MioDatabase::class.java,
          "mio_local_history.db",
        )
          .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
          .fallbackToDestructiveMigration(dropAllTables = true)
          .build()
          .also { instance = it }
      }
    }
  }
}
