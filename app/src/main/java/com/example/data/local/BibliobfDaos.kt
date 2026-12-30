package com.example.data.local

import androidx.room.*
import com.example.data.model.*
import kotlinx.coroutines.flow.Flow

@Dao
interface UserDao {
    @Query("SELECT * FROM users WHERE id = :userId")
    fun getUserById(userId: String): Flow<UserEntity?>

    @Query("SELECT * FROM users WHERE id = :userId")
    suspend fun getUserDirect(userId: String): UserEntity?

    @Query("SELECT * FROM users WHERE id = :userId")
    fun getUserSync(userId: String): UserEntity?

    @Query("SELECT * FROM users WHERE email = :email LIMIT 1")
    suspend fun getUserByEmail(email: String): UserEntity?

    @Query("SELECT * FROM users WHERE LOWER(fullName) = LOWER(:name) LIMIT 1")
    suspend fun getUserByName(name: String): UserEntity?

    @Query("SELECT * FROM users WHERE LOWER(fullName) = LOWER(:name)")
    suspend fun getUsersByNameDirect(name: String): List<UserEntity>

    @Query("SELECT * FROM users WHERE LOWER(fullName) = LOWER(:name) AND password = :password LIMIT 1")
    suspend fun getUserByNameAndPassword(name: String, password: String): UserEntity?

    @Query("SELECT * FROM users ORDER BY createdAt DESC")
    fun getAllUsers(): Flow<List<UserEntity>>

    @Query("SELECT * FROM users ORDER BY createdAt DESC")
    suspend fun getAllUsersDirect(): List<UserEntity>

    @Query("SELECT * FROM users WHERE gradeLevel = :grade ORDER BY createdAt DESC")
    suspend fun getUsersByGradeDirect(grade: String): List<UserEntity>

    @Query("SELECT * FROM users WHERE gradeLevel = :grade ORDER BY createdAt DESC")
    fun getUsersByGrade(grade: String): Flow<List<UserEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertUser(user: UserEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertUsers(users: List<UserEntity>)

    @Update
    suspend fun updateUser(user: UserEntity)

    @Query("DELETE FROM users WHERE id = :userId")
    suspend fun deleteUserById(userId: String)

    @Query("UPDATE users SET role = :newRole WHERE id = :userId")
    suspend fun updateUserRole(userId: String, newRole: String)

    @Query("UPDATE users SET gradeLevel = :newGrade WHERE id = :userId")
    suspend fun updateGradeLevel(userId: String, newGrade: String)

    @Query("UPDATE users SET gradeLevel = :newGrade, seriesOrOption = :newSeries WHERE id = :userId")
    suspend fun updateGradeAndSeries(userId: String, newGrade: String, newSeries: String)

    @Query("UPDATE users SET profilePhotoUri = :photoUri WHERE id = :userId")
    suspend fun updateProfilePhoto(userId: String, photoUri: String?)

    @Query("UPDATE users SET fullName = :name WHERE id = :userId")
    suspend fun updateFullName(userId: String, name: String)

    @Query("UPDATE users SET preferredSubjects = :preferredSubjects, readingGoalPagesPerWeek = :goal WHERE id = :userId")
    suspend fun updateStudyGoals(userId: String, preferredSubjects: String, goal: Int)

    @Query("UPDATE users SET password = :passwordHash WHERE id = :userId")
    suspend fun updatePassword(userId: String, passwordHash: String)

    @Query("UPDATE users SET secretQuestion = :secretQuestion, secretAnswerHash = :secretAnswerHash WHERE id = :userId")
    suspend fun updateSecretRecovery(userId: String, secretQuestion: String, secretAnswerHash: String)

    @Query("UPDATE users SET fullName = :name, gradeLevel = :grade, schoolName = :school, city = :city, seriesOrOption = :series, preferredSubjects = :preferredSubjects, isProfileCompleted = 1 WHERE id = :userId")
    suspend fun updateFullProfile(
        userId: String,
        name: String,
        grade: String,
        school: String,
        city: String,
        series: String,
        preferredSubjects: String
    )

    @Query("UPDATE users SET isProfileCompleted = :completed WHERE id = :userId")
    suspend fun setProfileCompleted(userId: String, completed: Boolean)

    @Query("SELECT COUNT(*) FROM users")
    fun getUserCount(): Flow<Int>
}

@Dao
interface DocumentDao {
    @Query("SELECT * FROM documents WHERE isHidden = 0 ORDER BY publicationDateMillis DESC")
    fun getAllVisibleDocuments(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE id = :docId")
    fun getDocumentById(docId: String): Flow<DocumentEntity?>

    @Query("SELECT * FROM documents WHERE id = :docId")
    suspend fun getDocumentByIdDirect(docId: String): DocumentEntity?

    // Recommendations tailored by user's grade level (supports multi-class tags like "Terminale C • Terminale D")
    @Query("SELECT * FROM documents WHERE (gradeLevel = :gradeLevel OR gradeLevel LIKE '%' || :gradeLevel || '%') AND isHidden = 0 ORDER BY downloadCount DESC, publicationDateMillis DESC LIMIT :limit")
    fun getRecommendedForGrade(gradeLevel: String, limit: Int = 10): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE (gradeLevel = :gradeLevel OR gradeLevel LIKE '%' || :gradeLevel || '%') AND isHidden = 0 ORDER BY publicationDateMillis DESC")
    suspend fun getVerifiedDocumentsForGradeDirect(gradeLevel: String): List<DocumentEntity>

    @Query("SELECT * FROM documents WHERE isHidden = 0 AND publicationDateMillis > :sinceMillis ORDER BY publicationDateMillis DESC")
    suspend fun getDocumentsPublishedSinceDirect(sinceMillis: Long): List<DocumentEntity>

    @Query("SELECT * FROM documents WHERE isHidden = 0 ORDER BY publicationDateMillis DESC")
    suspend fun getAllVisibleDocumentsDirect(): List<DocumentEntity>

    // Recent documents across all levels
    @Query("SELECT * FROM documents WHERE isHidden = 0 ORDER BY publicationDateMillis DESC LIMIT :limit")
    fun getRecentDocuments(limit: Int = 10): Flow<List<DocumentEntity>>

    // Popular exams / categories
    @Query("SELECT * FROM documents WHERE category = :category AND isHidden = 0 ORDER BY downloadCount DESC")
    fun getDocumentsByCategory(category: String): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE isHidden = 0 ORDER BY downloadCount DESC, rating DESC LIMIT :limit")
    fun getPopularDocuments(limit: Int = 10): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE isHidden = 0 ORDER BY rating DESC, downloadCount DESC LIMIT :limit")
    fun getTopRatedDocuments(limit: Int = 10): Flow<List<DocumentEntity>>

    // Recent scanned documents & exam homework
    @Query("""
        SELECT * FROM documents 
        WHERE isHidden = 0 
        AND (imageUrisJson IS NOT NULL OR docType IN ('Devoir', 'Composition', 'Examen Blanc', 'Sujet') OR category IN ('BEPC', 'BAC', 'Composition', 'Concours')) 
        ORDER BY publicationDateMillis DESC 
        LIMIT :limit
    """)
    fun getRecentScannedAndExamDocuments(limit: Int = 20): Flow<List<DocumentEntity>>

    // Search query with filters and fast multi-criteria matching
    @Query("""
        SELECT * FROM documents 
        WHERE isHidden = 0
        AND (:gradeLevel IS NULL OR gradeLevel = :gradeLevel)
        AND (:subject IS NULL OR subject = :subject)
        AND (:docType IS NULL OR docType = :docType)
        AND (:category IS NULL OR category = :category)
        AND (
            title LIKE '%' || :query || '%' 
            OR subject LIKE '%' || :query || '%' 
            OR description LIKE '%' || :query || '%'
            OR contentKeywords LIKE '%' || :query || '%'
            OR authorName LIKE '%' || :query || '%'
            OR category LIKE '%' || :query || '%'
        )
        ORDER BY 
            CASE WHEN :sortBy = 'RECENT' THEN publicationDateMillis END DESC,
            CASE WHEN :sortBy = 'POPULAR' THEN downloadCount END DESC,
            CASE WHEN :sortBy = 'TOP_RATED' THEN rating END DESC,
            publicationDateMillis DESC
    """)
    fun searchDocuments(
        query: String,
        gradeLevel: String?,
        subject: String?,
        docType: String?,
        category: String?,
        sortBy: String
    ): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE authorId = :authorId OR (authorName IS NOT NULL AND LOWER(authorName) = LOWER(:authorName)) ORDER BY publicationDateMillis DESC")
    fun getDocumentsByAuthorOrName(authorId: String, authorName: String): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE authorId = :authorId ORDER BY publicationDateMillis DESC")
    fun getDocumentsByAuthor(authorId: String): Flow<List<DocumentEntity>>

    @Query("SELECT id FROM documents")
    suspend fun getAllDocumentIds(): List<String>

    // Admin Queries
    @Query("SELECT * FROM documents ORDER BY publicationDateMillis DESC")
    fun getAdminAllDocuments(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE isUncertainClassification = 1 ORDER BY publicationDateMillis DESC")
    fun getAdminDocumentsToVerify(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE reportCount > 0 ORDER BY reportCount DESC")
    fun getAdminReportedDocuments(): Flow<List<DocumentEntity>>

    @Query("SELECT COUNT(*) FROM documents WHERE isHidden = 0")
    fun getTotalVisibleDocumentsCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM documents WHERE isHidden = 1")
    fun getHiddenDocumentsCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM documents")
    fun getTotalDocumentsCount(): Flow<Int>

    @Query("SELECT SUM(downloadCount) FROM documents")
    fun getTotalDownloadsCount(): Flow<Int?>

    @Query("SELECT SUM(readCount) FROM documents")
    fun getTotalReadsCount(): Flow<Int?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDocument(document: DocumentEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDocuments(documents: List<DocumentEntity>)

    @Update
    suspend fun updateDocument(document: DocumentEntity)

    @Query("UPDATE documents SET isHidden = :hidden WHERE id = :docId")
    suspend fun toggleHideDocument(docId: String, hidden: Boolean)

    @Query("UPDATE documents SET isUncertainClassification = 0, isVerifiedByAdmin = 1, gradeLevel = :grade, subject = :subject, docType = :docType, title = :title WHERE id = :docId")
    suspend fun verifyAndReclassifyDocument(docId: String, grade: String, subject: String, docType: String, title: String)

    @Query("UPDATE documents SET downloadCount = downloadCount + 1 WHERE id = :docId")
    suspend fun incrementDownloadCount(docId: String)

    @Query("UPDATE documents SET readCount = readCount + 1 WHERE id = :docId")
    suspend fun incrementReadCount(docId: String)

    @Query("UPDATE documents SET reportCount = reportCount + 1 WHERE id = :docId")
    suspend fun incrementReportCount(docId: String)

    @Query("UPDATE documents SET rating = :newRating WHERE id = :docId")
    suspend fun updateRating(docId: String, newRating: Float)

    @Query("UPDATE documents SET coverUrl = :coverUrl WHERE id = :docId")
    suspend fun updateDocumentCoverUrl(docId: String, coverUrl: String)

    @Query("SELECT * FROM documents ORDER BY publicationDateMillis DESC")
    suspend fun getAllDocumentsDirect(): List<DocumentEntity>

    @Delete
    suspend fun deleteDocument(document: DocumentEntity)

    @Query("DELETE FROM documents WHERE id = :docId")
    suspend fun deleteDocumentById(docId: String)

    @Query("""
        DELETE FROM documents 
        WHERE title LIKE '%Test Document%' 
           OR title LIKE 'BiblioBF Test%' 
           OR LOWER(title) LIKE '%sentinelle%'
           OR LOWER(description) LIKE '%sentinelle%'
           OR LOWER(contentKeywords) LIKE '%sentinelle%'
           OR LOWER(title) LIKE '%grand inventeur%'
           OR LOWER(description) LIKE '%grand inventeur%'
           OR title LIKE 'Doc Admin%'
           OR title LIKE 'Doc 178%' 
           OR title LIKE 'Doc 179%'
           OR title LIKE 'Doc 17%'
           OR title LIKE 'Doc 18%'
           OR title LIKE 'Doc 19%'
           OR title = 'Test'
           OR title = 'Untitled'
           OR title GLOB 'Doc [0-9]*'
    """)
    suspend fun deleteTestAndJunkDocuments()

    @Query("DELETE FROM documents WHERE id LIKE 'starter_%'")
    suspend fun deleteStarterPlaceholderDocuments()

    @Query("SELECT * FROM documents WHERE LOWER(title) = LOWER(:title) LIMIT 1")
    suspend fun findDuplicateByTitle(title: String): DocumentEntity?
}

@Dao
interface ReadingDao {
    @Query("SELECT * FROM reading_progress WHERE userId = :userId ORDER BY lastReadTimestamp DESC")
    fun getUserReadingHistory(userId: String): Flow<List<ReadingProgressEntity>>

    @Query("SELECT * FROM reading_progress WHERE userId = :userId ORDER BY lastReadTimestamp DESC")
    suspend fun getUserReadingHistoryDirect(userId: String): List<ReadingProgressEntity>

    @Query("SELECT * FROM reading_progress WHERE userId = :userId AND docId = :docId LIMIT 1")
    fun getProgressForDocument(userId: String, docId: String): Flow<ReadingProgressEntity?>

    @Query("SELECT * FROM reading_progress WHERE userId = :userId AND docId = :docId LIMIT 1")
    suspend fun getProgressDirect(userId: String, docId: String): ReadingProgressEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveReadingProgress(progress: ReadingProgressEntity)

    @Query("SELECT COUNT(*) FROM reading_progress WHERE userId = :userId AND docId NOT LIKE 'app_study_session_%'")
    fun getReadDocumentsCount(userId: String): Flow<Int>

    @Query("SELECT SUM(lastPageRead) FROM reading_progress WHERE userId = :userId")
    fun getTotalPagesRead(userId: String): Flow<Int?>

    @Query("SELECT SUM(readingTimeSeconds) FROM reading_progress WHERE userId = :userId")
    fun getTotalReadingTime(userId: String): Flow<Int?>

    @Query("SELECT COALESCE(SUM(readingTimeSeconds), 0) FROM reading_progress")
    fun getTotalReadingTimeAllUsers(): Flow<Long>

    @Query("SELECT COUNT(*) FROM reading_progress WHERE docId NOT LIKE 'app_study_session_%'")
    fun getTotalReadCountAllUsers(): Flow<Int>

    @Query("SELECT COUNT(DISTINCT userId) FROM reading_progress")
    fun getActiveReadersCount(): Flow<Int>

    @Query("SELECT COALESCE(SUM(readingTimeSeconds), 0) FROM reading_progress WHERE userId = :userId")
    suspend fun getUserReadingTimeDirect(userId: String): Int

    @Query("SELECT COUNT(*) FROM reading_progress WHERE userId = :userId AND docId NOT LIKE 'app_study_session_%'")
    suspend fun getUserReadCountDirect(userId: String): Int

    @Query("SELECT MAX(lastReadTimestamp) FROM reading_progress WHERE userId = :userId")
    suspend fun getUserLastReadTimestamp(userId: String): Long?

    @Query("SELECT * FROM reading_progress")
    fun getAllReadingProgress(): Flow<List<ReadingProgressEntity>>
}

@Dao
interface InteractionDao {
    // Bookmarks
    @Query("SELECT * FROM bookmarks WHERE userId = :userId AND docId = :docId ORDER BY pageNumber ASC")
    fun getBookmarksForDoc(userId: String, docId: String): Flow<List<BookmarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookmark(bookmark: BookmarkEntity)

    @Query("DELETE FROM bookmarks WHERE userId = :userId AND docId = :docId AND pageNumber = :pageNumber")
    suspend fun deleteBookmark(userId: String, docId: String, pageNumber: Int)

    // Highlights
    @Query("SELECT * FROM highlights WHERE userId = :userId AND docId = :docId ORDER BY pageNumber ASC, timestamp DESC")
    fun getHighlightsForDoc(userId: String, docId: String): Flow<List<HighlightEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHighlight(highlight: HighlightEntity)

    @Delete
    suspend fun deleteHighlight(highlight: HighlightEntity)

    // Favorites
    @Query("SELECT docId FROM favorites WHERE userId = :userId")
    fun getUserFavoriteDocIds(userId: String): Flow<List<String>>

    @Query("SELECT docId FROM favorites WHERE userId = :userId")
    suspend fun getUserFavoriteDocIdsDirect(userId: String): List<String>

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE userId = :userId AND docId = :docId)")
    fun isFavorite(userId: String, docId: String): Flow<Boolean>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addFavorite(favorite: FavoriteEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFavorites(favorites: List<FavoriteEntity>)

    @Query("DELETE FROM favorites WHERE userId = :userId AND docId = :docId")
    suspend fun removeFavorite(userId: String, docId: String)

    @Query("SELECT COUNT(*) FROM favorites WHERE userId = :userId")
    fun getFavoriteCount(userId: String): Flow<Int>

    // Downloads
    @Query("SELECT * FROM downloads WHERE userId = :userId OR userId = 'default_student' OR :userId = '' ORDER BY downloadedAt DESC")
    fun getUserDownloads(userId: String): Flow<List<DownloadEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM downloads WHERE docId = :docId AND (:userId IS NOT NULL OR 1=1))")
    fun isDownloaded(userId: String, docId: String): Flow<Boolean>

    @Query("SELECT EXISTS(SELECT 1 FROM downloads WHERE docId = :docId)")
    fun isDocDownloaded(docId: String): Flow<Boolean>

    @Query("SELECT EXISTS(SELECT 1 FROM downloads WHERE docId = :docId)")
    suspend fun isDocDownloadedDirect(docId: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun recordDownload(download: DownloadEntity)

    @Query("DELETE FROM downloads WHERE userId = :userId AND docId = :docId")
    suspend fun deleteDownload(userId: String, docId: String)

    @Query("SELECT COUNT(*) FROM downloads WHERE userId = :userId")
    fun getDownloadCount(userId: String): Flow<Int>

    @Query("SELECT COUNT(*) FROM downloads WHERE docId = :docId")
    fun getDownloadsCountForDoc(docId: String): Flow<Int>

    @Query("SELECT COUNT(*) FROM downloads WHERE docId = :docId")
    suspend fun getDownloadsCountForDocDirect(docId: String): Int

    @Query("SELECT COUNT(*) FROM document_ratings WHERE userId = :userId")
    fun getUserRatingsCount(userId: String): Flow<Int>

    @Query("SELECT COUNT(*) FROM downloads")
    fun getTotalDownloadsCountAllUsers(): Flow<Int>

    @Query("SELECT COUNT(*) FROM downloads WHERE userId = :userId")
    suspend fun getUserDownloadsCountDirect(userId: String): Int

    @Query("SELECT * FROM downloads")
    fun getAllDownloads(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads")
    suspend fun getAllDownloadsDirect(): List<DownloadEntity>

    // Reports
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReport(report: ReportEntity)

    @Query("SELECT * FROM reports ORDER BY timestamp DESC")
    fun getAllReports(): Flow<List<ReportEntity>>

    @Query("UPDATE reports SET status = :status WHERE id = :reportId")
    suspend fun updateReportStatus(reportId: String, status: String)

    @Query("SELECT COUNT(*) FROM reports WHERE status = 'PENDING'")
    fun getPendingReportsCount(): Flow<Int>

    // Ratings
    @Query("SELECT rating FROM document_ratings WHERE userId = :userId AND docId = :docId LIMIT 1")
    fun getUserRating(userId: String, docId: String): Flow<Int?>

    @Query("SELECT rating FROM document_ratings WHERE userId = :userId AND docId = :docId LIMIT 1")
    suspend fun getUserRatingDirect(userId: String, docId: String): Int?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRating(rating: DocumentRatingEntity)

    @Query("SELECT AVG(rating) FROM document_ratings WHERE docId = :docId")
    suspend fun getAverageRating(docId: String): Double?

    @Query("SELECT COUNT(*) FROM document_ratings WHERE docId = :docId")
    suspend fun getRatingsCount(docId: String): Int
}

@Dao
interface BadgeDao {
    @Query("SELECT * FROM badges ORDER BY isUnlocked DESC, currentProgress DESC")
    fun getAllBadges(): Flow<List<BadgeEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBadges(badges: List<BadgeEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertBadgesIgnore(badges: List<BadgeEntity>)

    @Query("SELECT COUNT(*) FROM badges")
    suspend fun getBadgesCount(): Int

    @Update
    suspend fun updateBadge(badge: BadgeEntity)

    @Query("UPDATE badges SET currentProgress = :progress, isUnlocked = CASE WHEN :progress >= targetThreshold THEN 1 ELSE isUnlocked END, unlockedAt = CASE WHEN :progress >= targetThreshold AND isUnlocked = 0 THEN :now ELSE unlockedAt END WHERE code = :code")
    suspend fun updateBadgeProgress(code: String, progress: Int, now: Long = System.currentTimeMillis())

    @Query("UPDATE badges SET targetThreshold = :threshold, title = :title, description = :description WHERE code = :code")
    suspend fun updateBadgeDefinition(code: String, threshold: Int, title: String, description: String)

    @Query("SELECT * FROM badges")
    suspend fun getAllBadgesDirect(): List<BadgeEntity>

    @Query("DELETE FROM badges WHERE code = 'WELCOME_BF' OR id = 'badge_welcome'")
    suspend fun deleteWelcomeBadge()

    @Query("SELECT * FROM badges WHERE code = :code LIMIT 1")
    suspend fun getBadgeByCode(code: String): BadgeEntity?

    @Query("UPDATE badges SET isUnlocked = 1, currentProgress = targetThreshold, unlockedAt = :now WHERE code = :code")
    suspend fun forceUnlockBadge(code: String, now: Long = System.currentTimeMillis())
}

@Dao
interface NotificationDao {
    @Query("SELECT * FROM notifications WHERE userId = :userId ORDER BY timestamp DESC")
    fun getNotificationsForUser(userId: String): Flow<List<NotificationEntity>>

    @Query("SELECT * FROM notifications ORDER BY timestamp DESC")
    fun getAllNotifications(): Flow<List<NotificationEntity>>

    @Query("SELECT * FROM notifications WHERE userId = :userId AND id = :id LIMIT 1")
    suspend fun getNotificationById(userId: String, id: String): NotificationEntity?

    @Query("SELECT COUNT(*) FROM notifications WHERE userId = :userId AND isRead = 0")
    fun getUnreadCount(userId: String): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNotification(notification: NotificationEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNotifications(notifications: List<NotificationEntity>)

    @Query("UPDATE notifications SET isRead = 1 WHERE id = :notificationId")
    suspend fun markAsRead(notificationId: String)

    @Query("UPDATE notifications SET isRead = 1 WHERE userId = :userId")
    suspend fun markAllAsRead(userId: String)

    @Query("DELETE FROM notifications WHERE id = :notificationId")
    suspend fun deleteNotification(notificationId: String)

    @Query("DELETE FROM notifications WHERE userId = :userId")
    suspend fun deleteAllNotificationsForUser(userId: String)
}

@Dao
interface ChatMessageDao {
    // Sessions
    @Query("SELECT * FROM chat_sessions WHERE userId = :userId ORDER BY updatedAt DESC")
    fun getSessionsForUser(userId: String): Flow<List<ChatSessionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(session: ChatSessionEntity)

    @Update
    suspend fun updateSession(session: ChatSessionEntity)

    @Query("DELETE FROM chat_sessions WHERE id = :sessionId")
    suspend fun deleteSession(sessionId: String)

    @Query("DELETE FROM chat_sessions WHERE userId = :userId")
    suspend fun clearSessionsForUser(userId: String)

    // Messages per Session
    @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId ORDER BY timestamp ASC")
    fun getMessagesForSession(sessionId: String): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId ORDER BY timestamp ASC")
    suspend fun getMessagesForSessionDirect(sessionId: String): List<ChatMessageEntity>

    @Query("DELETE FROM chat_messages WHERE sessionId = :sessionId")
    suspend fun deleteMessagesForSession(sessionId: String)

    // General user queries (backward compatibility)
    @Query("SELECT * FROM chat_messages WHERE userId = :userId ORDER BY timestamp ASC")
    fun getMessagesForUser(userId: String): Flow<List<ChatMessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: ChatMessageEntity)

    @Query("UPDATE chat_messages SET text = :newText WHERE id = :messageId")
    suspend fun updateMessageText(messageId: String, newText: String)

    @Query("DELETE FROM chat_messages WHERE userId = :userId")
    suspend fun clearHistoryForUser(userId: String)
}

@Dao
interface UserSettingsDao {
    @Query("SELECT * FROM user_settings WHERE userId = :userId LIMIT 1")
    fun getUserSettings(userId: String): Flow<UserSettingsEntity?>

    @Query("SELECT * FROM user_settings WHERE userId = :userId LIMIT 1")
    suspend fun getUserSettingsDirect(userId: String): UserSettingsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveUserSettings(settings: UserSettingsEntity)

    @Query("UPDATE user_settings SET notificationsEnabled = :enabled WHERE userId = :userId")
    suspend fun setNotificationsEnabled(userId: String, enabled: Boolean)

    @Query("UPDATE user_settings SET textSize = :size WHERE userId = :userId")
    suspend fun setTextSize(userId: String, size: String)

    @Query("UPDATE user_settings SET highContrast = :enabled WHERE userId = :userId")
    suspend fun setHighContrast(userId: String, enabled: Boolean)

    @Query("UPDATE user_settings SET reduceAnimations = :enabled WHERE userId = :userId")
    suspend fun setReduceAnimations(userId: String, enabled: Boolean)

    @Query("UPDATE user_settings SET themeMode = :mode WHERE userId = :userId")
    suspend fun setThemeMode(userId: String, mode: String)

    @Query("UPDATE user_settings SET language = :language WHERE userId = :userId")
    suspend fun setLanguage(userId: String, language: String)
}

@Dao
interface SentNotificationLogDao {
    @Query("SELECT * FROM sent_notification_logs WHERE userId = :userId ORDER BY sentAt DESC LIMIT :limit")
    fun getRecentLogs(userId: String, limit: Int = 30): Flow<List<SentNotificationLogEntity>>

    @Query("SELECT * FROM sent_notification_logs WHERE userId = :userId ORDER BY sentAt DESC LIMIT 1")
    suspend fun getLastSentLog(userId: String): SentNotificationLogEntity?

    @Query("SELECT COUNT(*) FROM sent_notification_logs WHERE userId = :userId AND sentAt >= :sinceTimestamp")
    suspend fun countSentSince(userId: String, sinceTimestamp: Long): Int

    @Query("SELECT * FROM sent_notification_logs WHERE userId = :userId AND category = :category ORDER BY sentAt DESC LIMIT 1")
    suspend fun getLastSentForCategory(userId: String, category: String): SentNotificationLogEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLog(log: SentNotificationLogEntity)

    @Query("UPDATE sent_notification_logs SET wasOpened = 1 WHERE id = :logId")
    suspend fun markLogAsOpened(logId: String)
}

@Dao
interface SubjectDao {
    @Query("SELECT * FROM subjects ORDER BY isTechnical ASC, name ASC")
    fun getAllSubjects(): Flow<List<SubjectEntity>>

    @Query("SELECT * FROM subjects ORDER BY isTechnical ASC, name ASC")
    suspend fun getAllSubjectsDirect(): List<SubjectEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSubject(subject: SubjectEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSubjectsIgnore(subjects: List<SubjectEntity>)

    @Update
    suspend fun updateSubject(subject: SubjectEntity)

    @Query("DELETE FROM subjects WHERE id = :subjectId")
    suspend fun deleteSubjectById(subjectId: String)

    @Query("SELECT COUNT(*) FROM subjects")
    suspend fun getSubjectCount(): Int
}

data class TopSearchStat(
    val queryTitle: String,
    val requestCount: Int
)

@Dao
interface DocumentRequestDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRequest(request: DocumentRequestEntity)

    @Query("SELECT * FROM document_requests ORDER BY requestedAt DESC")
    fun getAllRequests(): Flow<List<DocumentRequestEntity>>

    @Query("SELECT * FROM document_requests ORDER BY requestedAt DESC")
    suspend fun getAllRequestsDirect(): List<DocumentRequestEntity>

    @Query("SELECT * FROM document_requests WHERE status = 'PENDING' ORDER BY requestedAt DESC")
    fun getPendingRequests(): Flow<List<DocumentRequestEntity>>

    @Query("SELECT * FROM document_requests WHERE studentId = :studentId ORDER BY requestedAt DESC")
    fun getRequestsForStudent(studentId: String): Flow<List<DocumentRequestEntity>>

    @Query("SELECT * FROM document_requests WHERE studentId = :studentId ORDER BY requestedAt DESC")
    suspend fun getRequestsForStudentDirect(studentId: String): List<DocumentRequestEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRequests(requests: List<DocumentRequestEntity>)

    @Query("SELECT * FROM document_requests WHERE studentId = :studentId AND status = 'FULFILLED' AND isNotified = 0")
    suspend fun getUnnotifiedFulfilledRequests(studentId: String): List<DocumentRequestEntity>

    @Query("UPDATE document_requests SET isNotified = 1 WHERE id = :requestId")
    suspend fun markRequestNotified(requestId: String)

    @Query("UPDATE document_requests SET status = 'FULFILLED', fulfilledDocId = :docId, fulfilledDocTitle = :docTitle WHERE id = :requestId")
    suspend fun markRequestFulfilled(requestId: String, docId: String, docTitle: String)

    @Query("SELECT queryTitle, COUNT(*) as requestCount FROM document_requests GROUP BY LOWER(TRIM(queryTitle)) ORDER BY requestCount DESC LIMIT :limit")
    fun getTopRequestedQueries(limit: Int = 5): Flow<List<TopSearchStat>>

    @Query("SELECT COUNT(*) FROM document_requests WHERE status = 'PENDING'")
    fun getPendingCount(): Flow<Int>

    @Query("DELETE FROM document_requests WHERE id = :requestId")
    suspend fun deleteRequestById(requestId: String)
}

@Dao
interface DocumentCommentDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertComment(comment: DocumentCommentEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertComments(comments: List<DocumentCommentEntity>)

    @Query("SELECT * FROM document_comments WHERE docId = :docId ORDER BY createdAtMillis ASC")
    fun getCommentsForDocument(docId: String): Flow<List<DocumentCommentEntity>>

    @Query("SELECT * FROM document_comments WHERE docId = :docId ORDER BY createdAtMillis ASC")
    suspend fun getCommentsForDocumentDirect(docId: String): List<DocumentCommentEntity>

    @Query("SELECT COUNT(*) FROM document_comments WHERE docId = :docId")
    fun getCommentCountForDocument(docId: String): Flow<Int>

    @Query("DELETE FROM document_comments WHERE id = :commentId OR parentId = :commentId")
    suspend fun deleteComment(commentId: String)
}

@Dao
interface EducationalVideoDao {
    @Query("SELECT * FROM educational_videos ORDER BY createdAt DESC")
    fun getAllVideos(): Flow<List<EducationalVideoEntity>>

    @Query("SELECT * FROM educational_videos ORDER BY createdAt DESC")
    suspend fun getAllVideosDirect(): List<EducationalVideoEntity>

    @Query("SELECT * FROM educational_videos WHERE gradeLevel = :grade ORDER BY createdAt DESC")
    fun getVideosByGrade(grade: String): Flow<List<EducationalVideoEntity>>

    @Query("SELECT * FROM educational_videos WHERE subject = :subject ORDER BY createdAt DESC")
    fun getVideosBySubject(subject: String): Flow<List<EducationalVideoEntity>>

    @Query("SELECT * FROM educational_videos WHERE gradeLevel = :grade AND subject = :subject ORDER BY createdAt DESC")
    fun getVideosByGradeAndSubject(grade: String, subject: String): Flow<List<EducationalVideoEntity>>

    @Query("SELECT * FROM educational_videos WHERE LOWER(title) LIKE '%' || LOWER(:query) || '%' OR LOWER(subject) LIKE '%' || LOWER(:query) || '%' OR LOWER(summaryText) LIKE '%' || LOWER(:query) || '%' ORDER BY createdAt DESC")
    fun searchVideos(query: String): Flow<List<EducationalVideoEntity>>

    @Query("SELECT * FROM educational_videos WHERE LOWER(title) LIKE '%' || LOWER(:query) || '%' OR LOWER(subject) LIKE '%' || LOWER(:query) || '%' LIMIT :limit")
    suspend fun searchVideosDirect(query: String, limit: Int = 10): List<EducationalVideoEntity>

    @Query("SELECT * FROM educational_videos WHERE id = :id LIMIT 1")
    fun getVideoById(id: String): Flow<EducationalVideoEntity?>

    @Query("SELECT * FROM educational_videos WHERE id = :id LIMIT 1")
    suspend fun getVideoByIdDirect(id: String): EducationalVideoEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVideos(videos: List<EducationalVideoEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVideo(video: EducationalVideoEntity)

    @Query("UPDATE educational_videos SET viewCount = viewCount + 1 WHERE id = :id")
    suspend fun incrementViewCount(id: String)

    @Query("SELECT COUNT(*) FROM educational_videos")
    suspend fun getVideoCount(): Int
}

@Dao
interface QuizDao {
    @Query("SELECT * FROM quizzes ORDER BY createdAt DESC")
    fun getAllQuizzes(): Flow<List<QuizEntity>>

    @Query("SELECT * FROM quizzes WHERE gradeLevel = :grade ORDER BY createdAt DESC")
    fun getQuizzesByGrade(grade: String): Flow<List<QuizEntity>>

    @Query("SELECT * FROM quizzes WHERE sourceId = :sourceId ORDER BY createdAt DESC")
    fun getQuizzesBySource(sourceId: String): Flow<List<QuizEntity>>

    @Query("SELECT * FROM quizzes WHERE id = :id LIMIT 1")
    fun getQuizById(id: String): Flow<QuizEntity?>

    @Query("SELECT * FROM quizzes WHERE id = :id LIMIT 1")
    suspend fun getQuizByIdDirect(id: String): QuizEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertQuiz(quiz: QuizEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertQuestions(questions: List<QuizQuestionEntity>)

    @Query("SELECT * FROM quiz_questions WHERE quizId = :quizId")
    fun getQuestionsForQuiz(quizId: String): Flow<List<QuizQuestionEntity>>

    @Query("SELECT * FROM quiz_questions WHERE quizId = :quizId")
    suspend fun getQuestionsForQuizDirect(quizId: String): List<QuizQuestionEntity>

    @Query("UPDATE quizzes SET bestScore = CASE WHEN :newScore > bestScore THEN :newScore ELSE bestScore END, timesTaken = timesTaken + 1 WHERE id = :quizId")
    suspend fun recordQuizAttempt(quizId: String, newScore: Int)

    @Query("SELECT COUNT(*) FROM quizzes")
    suspend fun getQuizCount(): Int

    @Query("DELETE FROM quizzes WHERE id = :quizId")
    suspend fun deleteQuizById(quizId: String)

    @Query("DELETE FROM quiz_questions WHERE quizId = :quizId")
    suspend fun deleteQuestionsForQuiz(quizId: String)
}

@Dao
interface FlashcardDao {
    @Query("SELECT * FROM flashcard_decks ORDER BY createdAt DESC")
    fun getAllDecks(): Flow<List<FlashcardDeckEntity>>

    @Query("SELECT * FROM flashcard_decks WHERE gradeLevel = :grade ORDER BY createdAt DESC")
    fun getDecksByGrade(grade: String): Flow<List<FlashcardDeckEntity>>

    @Query("SELECT * FROM flashcard_decks WHERE sourceId = :sourceId ORDER BY createdAt DESC")
    fun getDecksBySource(sourceId: String): Flow<List<FlashcardDeckEntity>>

    @Query("SELECT * FROM flashcard_decks WHERE id = :id LIMIT 1")
    fun getDeckById(id: String): Flow<FlashcardDeckEntity?>

    @Query("SELECT * FROM flashcard_decks WHERE id = :id LIMIT 1")
    suspend fun getDeckByIdDirect(id: String): FlashcardDeckEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDeck(deck: FlashcardDeckEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItems(items: List<FlashcardItemEntity>)

    @Query("SELECT * FROM flashcard_items WHERE deckId = :deckId")
    fun getItemsForDeck(deckId: String): Flow<List<FlashcardItemEntity>>

    @Query("SELECT * FROM flashcard_items WHERE deckId = :deckId")
    suspend fun getItemsForDeckDirect(deckId: String): List<FlashcardItemEntity>

    @Query("UPDATE flashcard_items SET isMastered = :isMastered WHERE id = :itemId")
    suspend fun updateItemMastery(itemId: String, isMastered: Boolean)

    @Query("UPDATE flashcard_decks SET cardCount = :cardCount, masteredCount = :masteredCount WHERE id = :deckId")
    suspend fun updateDeckCounts(deckId: String, cardCount: Int, masteredCount: Int)

    @Query("SELECT COUNT(*) FROM flashcard_decks")
    suspend fun getDeckCount(): Int

    @Query("DELETE FROM flashcard_decks WHERE id = :deckId")
    suspend fun deleteDeckById(deckId: String)

    @Query("DELETE FROM flashcard_items WHERE deckId = :deckId")
    suspend fun deleteItemsForDeck(deckId: String)
}

@Dao
interface StudyStatsDao {
    @Query("SELECT * FROM study_stats WHERE userId = :userId LIMIT 1")
    fun getStatsForUser(userId: String): Flow<StudyStatsEntity?>

    @Query("SELECT * FROM study_stats WHERE userId = :userId LIMIT 1")
    suspend fun getStatsForUserDirect(userId: String): StudyStatsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdateStats(stats: StudyStatsEntity)

    @Query("UPDATE study_stats SET quizzesCompleted = quizzesCompleted + 1, totalQuestionsAnswered = totalQuestionsAnswered + :questionsAnswered, correctAnswersCount = correctAnswersCount + :correctAnswers, lastStudyDateMillis = :now WHERE userId = :userId")
    suspend fun recordQuizCompleted(userId: String, questionsAnswered: Int, correctAnswers: Int, now: Long = System.currentTimeMillis())

    @Query("UPDATE study_stats SET flashcardsMastered = MAX(0, flashcardsMastered + :delta), lastStudyDateMillis = :now WHERE userId = :userId")
    suspend fun updateMasteredCards(userId: String, delta: Int, now: Long = System.currentTimeMillis())
}

@Dao
interface AstuceDao {
    @Query("SELECT * FROM astuces ORDER BY createdAt DESC")
    fun getAllAstuces(): Flow<List<AstuceEntity>>

    @Query("SELECT * FROM astuces ORDER BY createdAt DESC")
    suspend fun getAllAstucesDirect(): List<AstuceEntity>

    @Query("SELECT * FROM astuces WHERE category = :category ORDER BY createdAt DESC")
    fun getAstucesByCategory(category: String): Flow<List<AstuceEntity>>

    @Query("SELECT * FROM astuces WHERE id = :id")
    fun getAstuceById(id: String): Flow<AstuceEntity?>

    @Query("SELECT * FROM astuces WHERE id = :id")
    suspend fun getAstuceByIdDirect(id: String): AstuceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAstuce(astuce: AstuceEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAstuces(astuces: List<AstuceEntity>)

    @Delete
    suspend fun deleteAstuce(astuce: AstuceEntity)

    @Query("DELETE FROM astuces WHERE id = :id")
    suspend fun deleteAstuceById(id: String)

    @Query("UPDATE astuces SET isFavorite = :isFavorite WHERE id = :id")
    suspend fun updateFavorite(id: String, isFavorite: Boolean)

    @Query("SELECT COUNT(*) FROM astuces")
    suspend fun getAstucesCount(): Int
}

@Dao
interface DailyActivityDao {
    @Query("SELECT * FROM daily_activity WHERE userId = :userId AND dayKey >= :minDayKey ORDER BY dayKey ASC")
    fun observeActivitySince(userId: String, minDayKey: String): Flow<List<DailyActivityEntity>>

    @Query("SELECT * FROM daily_activity WHERE userId = :userId ORDER BY dayKey ASC")
    fun observeAllActivityForUser(userId: String): Flow<List<DailyActivityEntity>>

    @Query("SELECT * FROM daily_activity WHERE userId = :userId ORDER BY dayKey ASC")
    suspend fun getAllActivityForUserDirect(userId: String): List<DailyActivityEntity>

    @Query("SELECT * FROM daily_activity WHERE userId = :userId AND dayKey = :dayKey LIMIT 1")
    suspend fun getActivityForDay(userId: String, dayKey: String): DailyActivityEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(activity: DailyActivityEntity)
}



