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
        DocumentRatingEntity::class,
        SubjectEntity::class,
        DocumentRequestEntity::class,
        DocumentCommentEntity::class,
        EducationalVideoEntity::class,
        QuizEntity::class,
        QuizQuestionEntity::class,
        FlashcardDeckEntity::class,
        FlashcardItemEntity::class,
        StudyStatsEntity::class,
        AstuceEntity::class,
        DailyActivityEntity::class
    ],
    version = 16,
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
    abstract fun subjectDao(): SubjectDao
    abstract fun documentRequestDao(): DocumentRequestDao
    abstract fun documentCommentDao(): DocumentCommentDao
    abstract fun educationalVideoDao(): EducationalVideoDao
    abstract fun quizDao(): QuizDao
    abstract fun flashcardDao(): FlashcardDao
    abstract fun studyStatsDao(): StudyStatsDao
    abstract fun astuceDao(): AstuceDao
    abstract fun dailyActivityDao(): DailyActivityDao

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

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `subjects` (
                        `id` TEXT NOT NULL PRIMARY KEY,
                        `name` TEXT NOT NULL,
                        `code` TEXT NOT NULL,
                        `isTechnical` INTEGER NOT NULL,
                        `targetGrades` TEXT NOT NULL,
                        `iconName` TEXT NOT NULL,
                        `colorHex` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `isDefault` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                """)
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_subjects_name` ON `subjects` (`name`)")
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `reports` ADD COLUMN `reporterUserName` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `reports` ADD COLUMN `publisherId` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `reports` ADD COLUMN `publisherName` TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `document_requests` (
                        `id` TEXT NOT NULL PRIMARY KEY,
                        `queryTitle` TEXT NOT NULL,
                        `studentId` TEXT NOT NULL,
                        `studentName` TEXT NOT NULL,
                        `studentGrade` TEXT NOT NULL,
                        `requestedAt` INTEGER NOT NULL,
                        `status` TEXT NOT NULL,
                        `fulfilledDocId` TEXT DEFAULT NULL,
                        `fulfilledDocTitle` TEXT DEFAULT NULL,
                        `isNotified` INTEGER NOT NULL
                    )
                """)
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_document_requests_requestedAt` ON `document_requests` (`requestedAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_document_requests_queryTitle` ON `document_requests` (`queryTitle`)")
            }
        }

        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `document_comments` (
                        `id` TEXT NOT NULL PRIMARY KEY,
                        `docId` TEXT NOT NULL,
                        `userId` TEXT NOT NULL,
                        `userName` TEXT NOT NULL,
                        `userGrade` TEXT NOT NULL,
                        `text` TEXT NOT NULL,
                        `parentId` TEXT DEFAULT NULL,
                        `replyToUserName` TEXT DEFAULT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        `likesCount` INTEGER NOT NULL
                    )
                """)
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_document_comments_docId` ON `document_comments` (`docId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_document_comments_parentId` ON `document_comments` (`parentId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_document_comments_createdAtMillis` ON `document_comments` (`createdAtMillis`)")
            }
        }

        val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `users` ADD COLUMN `secretQuestion` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `users` ADD COLUMN `secretAnswerHash` TEXT NOT NULL DEFAULT ''")
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `daily_activity` (
                        `id` TEXT NOT NULL PRIMARY KEY,
                        `userId` TEXT NOT NULL,
                        `dayKey` TEXT NOT NULL,
                        `minutesSpent` INTEGER NOT NULL DEFAULT 0,
                        `docsReadCount` INTEGER NOT NULL DEFAULT 0,
                        `quizzesCompleted` INTEGER NOT NULL DEFAULT 0,
                        `flashcardsReviewed` INTEGER NOT NULL DEFAULT 0,
                        `updatedAt` INTEGER NOT NULL DEFAULT 0
                    )
                """)
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_daily_activity_userId_dayKey` ON `daily_activity` (`userId`, `dayKey`)")
            }
        }

        val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `documents` ADD COLUMN `correctionsJson` TEXT DEFAULT NULL")
            }
        }

        fun getInstance(context: Context): BibliobfDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    BibliobfDatabase::class.java,
                    "bibliobf_database.db"
                )
                .addMigrations(MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_14_15, MIGRATION_15_16)
                .fallbackToDestructiveMigration()
                .allowMainThreadQueries()
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
