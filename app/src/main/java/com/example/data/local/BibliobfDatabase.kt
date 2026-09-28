package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.model.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
    entities = [
        UserEntity::class,
        DocumentEntity::class,
        ReadingProgressEntity::class,
        BookmarkEntity::class,
        HighlightEntity::class,
        FavoriteEntity::class,
        DownloadEntity::class,
        ReportEntity::class,
        BadgeEntity::class,
        NotificationEntity::class,
        ChatMessageEntity::class,
        ChatSessionEntity::class,
        UserSettingsEntity::class,
        SentNotificationLogEntity::class,
        DocumentRatingEntity::class
    ],
    version = 8,
    exportSchema = false
)
abstract class BibliobfDatabase : RoomDatabase() {
    abstract fun userDao(): UserDao
    abstract fun documentDao(): DocumentDao
    abstract fun readingDao(): ReadingDao
    abstract fun interactionDao(): InteractionDao
    abstract fun badgeDao(): BadgeDao
    abstract fun notificationDao(): NotificationDao
    abstract fun chatMessageDao(): ChatMessageDao
    abstract fun userSettingsDao(): UserSettingsDao
    abstract fun sentNotificationLogDao(): SentNotificationLogDao

    companion object {
        @Volatile
        private var INSTANCE: BibliobfDatabase? = null

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `document_ratings` (
                        `id` TEXT NOT NULL PRIMARY KEY,
                        `userId` TEXT NOT NULL,
                        `docId` TEXT NOT NULL,
                        `rating` INTEGER NOT NULL,
                        `timestamp` INTEGER NOT NULL
                    )
                """)
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_document_ratings_userId_docId` ON `document_ratings` (`userId`, `docId`)")
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `documents` ADD COLUMN `imageUrisJson` TEXT DEFAULT NULL")
            }
        }

        fun getInstance(context: Context): BibliobfDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    BibliobfDatabase::class.java,
                    "bibliobf_database.db"
                )
                .addMigrations(MIGRATION_6_7, MIGRATION_7_8)
                .fallbackToDestructiveMigration()
                .allowMainThreadQueries()
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
