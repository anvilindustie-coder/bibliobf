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

        private fun addColumnIfMissing(
            db: SupportSQLiteDatabase,
            tableName: String,
            columnName: String,
            columnDefinition: String
        ) {
            var exists = false
            db.query("PRAGMA table_info(`$tableName`)").use { cursor ->
                val nameIdx = cursor.getColumnIndex("name")
                while (cursor.moveToNext()) {
                    if (nameIdx >= 0 && cursor.getString(nameIdx) == columnName) {
                        exists = true
                        break
                    }
                }
            }
            if (!exists) {
                db.execSQL("ALTER TABLE `$tableName` ADD COLUMN `$columnName` $columnDefinition")
            }
        }

        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                addColumnIfMissing(db, "users", "readingGoalPagesPerWeek", "INTEGER NOT NULL DEFAULT 30")
                addColumnIfMissing(db, "documents", "isUncertainClassification", "INTEGER NOT NULL DEFAULT 0")
                addColumnIfMissing(db, "documents", "reportCount", "INTEGER NOT NULL DEFAULT 0")
                addColumnIfMissing(db, "documents", "coverUrl", "TEXT DEFAULT NULL")
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `educational_videos` (
                        `id` TEXT NOT NULL PRIMARY KEY,
                        `youtubeVideoId` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `channelTitle` TEXT NOT NULL DEFAULT 'Écoles au Burkina',
                        `playlistId` TEXT DEFAULT NULL,
                        `gradeLevel` TEXT NOT NULL,
                        `subject` TEXT NOT NULL,
                        `durationText` TEXT NOT NULL DEFAULT '15 min',
                        `thumbnailUrl` TEXT NOT NULL,
                        `summaryText` TEXT NOT NULL DEFAULT '',
                        `viewCount` INTEGER NOT NULL DEFAULT 0,
                        `createdAt` INTEGER NOT NULL
                    )
                """)
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_educational_videos_gradeLevel` ON `educational_videos` (`gradeLevel`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_educational_videos_subject` ON `educational_videos` (`subject`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_educational_videos_youtubeVideoId` ON `educational_videos` (`youtubeVideoId`)")
            }
        }

        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `quizzes` (
                        `id` TEXT NOT NULL PRIMARY KEY,
                        `sourceId` TEXT DEFAULT NULL,
                        `sourceType` TEXT NOT NULL DEFAULT 'PDF',
                        `title` TEXT NOT NULL,
                        `gradeLevel` TEXT NOT NULL,
                        `subject` TEXT NOT NULL,
                        `bestScore` INTEGER NOT NULL DEFAULT 0,
                        `totalQuestions` INTEGER NOT NULL DEFAULT 5,
                        `timesTaken` INTEGER NOT NULL DEFAULT 0,
                        `createdAt` INTEGER NOT NULL
                    )
                """)
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_quizzes_sourceId` ON `quizzes` (`sourceId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_quizzes_gradeLevel` ON `quizzes` (`gradeLevel`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_quizzes_subject` ON `quizzes` (`subject`)")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `quiz_questions` (
                        `id` TEXT NOT NULL PRIMARY KEY,
                        `quizId` TEXT NOT NULL,
                        `questionText` TEXT NOT NULL,
                        `optionA` TEXT NOT NULL,
                        `optionB` TEXT NOT NULL,
                        `optionC` TEXT NOT NULL,
                        `optionD` TEXT NOT NULL,
                        `correctOptionIndex` INTEGER NOT NULL,
                        `explanation` TEXT NOT NULL
                    )
                """)
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_quiz_questions_quizId` ON `quiz_questions` (`quizId`)")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `flashcard_decks` (
                        `id` TEXT NOT NULL PRIMARY KEY,
                        `sourceId` TEXT DEFAULT NULL,
                        `title` TEXT NOT NULL,
                        `gradeLevel` TEXT NOT NULL,
                        `subject` TEXT NOT NULL,
                        `cardCount` INTEGER NOT NULL DEFAULT 0,
                        `masteredCount` INTEGER NOT NULL DEFAULT 0,
                        `createdAt` INTEGER NOT NULL
                    )
                """)
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_flashcard_decks_sourceId` ON `flashcard_decks` (`sourceId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_flashcard_decks_gradeLevel` ON `flashcard_decks` (`gradeLevel`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_flashcard_decks_subject` ON `flashcard_decks` (`subject`)")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `flashcard_items` (
                        `id` TEXT NOT NULL PRIMARY KEY,
                        `deckId` TEXT NOT NULL,
                        `question` TEXT NOT NULL,
                        `answer` TEXT NOT NULL,
                        `isMastered` INTEGER NOT NULL DEFAULT 0
                    )
                """)
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_flashcard_items_deckId` ON `flashcard_items` (`deckId`)")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `study_stats` (
                        `userId` TEXT NOT NULL PRIMARY KEY,
                        `flashcardsMastered` INTEGER NOT NULL DEFAULT 0,
                        `quizzesCompleted` INTEGER NOT NULL DEFAULT 0,
                        `totalQuestionsAnswered` INTEGER NOT NULL DEFAULT 0,
                        `correctAnswersCount` INTEGER NOT NULL DEFAULT 0,
                        `studyStreakDays` INTEGER NOT NULL DEFAULT 1,
                        `lastStudyDateMillis` INTEGER NOT NULL
                    )
                """)

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `astuces` (
                        `id` TEXT NOT NULL PRIMARY KEY,
                        `title` TEXT NOT NULL,
                        `subtitle` TEXT NOT NULL DEFAULT '',
                        `category` TEXT NOT NULL DEFAULT 'Révision',
                        `gradeLevel` TEXT NOT NULL DEFAULT 'Tous',
                        `readingTimeMinutes` INTEGER NOT NULL DEFAULT 3,
                        `difficultyLevel` TEXT NOT NULL DEFAULT 'Facile',
                        `thumbnailUri` TEXT DEFAULT NULL,
                        `pdfUri` TEXT DEFAULT NULL,
                        `contentSummary` TEXT NOT NULL DEFAULT '',
                        `keyPointsJson` TEXT NOT NULL DEFAULT '[]',
                        `stepsJson` TEXT NOT NULL DEFAULT '[]',
                        `bonusTip` TEXT NOT NULL DEFAULT '',
                        `isFavorite` INTEGER NOT NULL DEFAULT 0,
                        `createdAt` INTEGER NOT NULL
                    )
                """)
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_astuces_category` ON `astuces` (`category`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_astuces_gradeLevel` ON `astuces` (`gradeLevel`)")
            }
        }

        val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                addColumnIfMissing(db, "users", "secretQuestion", "TEXT NOT NULL DEFAULT ''")
                addColumnIfMissing(db, "users", "secretAnswerHash", "TEXT NOT NULL DEFAULT ''")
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
                addColumnIfMissing(db, "documents", "correctionsJson", "TEXT DEFAULT NULL")
            }
        }

        fun getInstance(context: Context): BibliobfDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    BibliobfDatabase::class.java,
                    "bibliobf_database.db"
                )
                .addMigrations(
                    MIGRATION_6_7,
                    MIGRATION_7_8,
                    MIGRATION_8_9,
                    MIGRATION_9_10,
                    MIGRATION_10_11,
                    MIGRATION_11_12,
                    MIGRATION_12_13,
                    MIGRATION_13_14,
                    MIGRATION_14_15,
                    MIGRATION_15_16
                )
                .fallbackToDestructiveMigration()
                .allowMainThreadQueries()
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
