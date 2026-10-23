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

    // Recommendations tailored by user's grade level
    @Query("SELECT * FROM documents WHERE gradeLevel = :gradeLevel AND isHidden = 0 ORDER BY downloadCount DESC, publicationDateMillis DESC LIMIT :limit")
    fun getRecommendedForGrade(gradeLevel: String, limit: Int = 10): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE gradeLevel = :gradeLevel AND isHidden = 0 ORDER BY publicationDateMillis DESC")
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

    @Delete
    suspend fun deleteDocument(document: DocumentEntity)

    @Query("DELETE FROM documents WHERE id = :docId")
    suspend fun deleteDocumentById(docId: String)

    @Query("""
        DELETE FROM documents 
        WHERE title LIKE '%Test Document%' 
           OR title LIKE 'BiblioBF Test%' 
           OR title LIKE 'Doc 178%' 
           OR title LIKE 'Doc 179%'
           OR title LIKE 'Doc 17%'
           OR title LIKE 'Doc 18%'
           OR title LIKE 'Doc 19%'
           OR title = 'Test'
           OR title = 'Untitled'
           OR (title LIKE 'Doc %' AND LENGTH(title) > 15)
    """)
    suspend fun deleteTestAndJunkDocuments()

    @Query("SELECT * FROM documents WHERE LOWER(title) = LOWER(:title) LIMIT 1")
    suspend fun findDuplicateByTitle(title: String): DocumentEntity?
}

@Dao
interface ReadingDao {
    @Query("SELECT * FROM reading_progress WHERE userId = :userId ORDER BY lastReadTimestamp DESC")
    fun getUserReadingHistory(userId: String): Flow<List<ReadingProgressEntity>>

    @Query("SELECT * FROM reading_progress WHERE userId = :userId AND docId = :docId LIMIT 1")
    fun getProgressForDocument(userId: String, docId: String): Flow<ReadingProgressEntity?>

    @Query("SELECT * FROM reading_progress WHERE userId = :userId AND docId = :docId LIMIT 1")
    suspend fun getProgressDirect(userId: String, docId: String): ReadingProgressEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveReadingProgress(progress: ReadingProgressEntity)

    @Query("SELECT COUNT(*) FROM reading_progress WHERE userId = :userId")
    fun getReadDocumentsCount(userId: String): Flow<Int>

    @Query("SELECT SUM(lastPageRead) FROM reading_progress WHERE userId = :userId")
    fun getTotalPagesRead(userId: String): Flow<Int?>

    @Query("SELECT SUM(readingTimeSeconds) FROM reading_progress WHERE userId = :userId")
    fun getTotalReadingTime(userId: String): Flow<Int?>

    @Query("SELECT COALESCE(SUM(readingTimeSeconds), 0) FROM reading_progress")
    fun getTotalReadingTimeAllUsers(): Flow<Long>

    @Query("SELECT COUNT(*) FROM reading_progress")
    fun getTotalReadCountAllUsers(): Flow<Int>

    @Query("SELECT COUNT(DISTINCT userId) FROM reading_progress")
    fun getActiveReadersCount(): Flow<Int>

    @Query("SELECT COALESCE(SUM(readingTimeSeconds), 0) FROM reading_progress WHERE userId = :userId")
    suspend fun getUserReadingTimeDirect(userId: String): Int

    @Query("SELECT COUNT(*) FROM reading_progress WHERE userId = :userId")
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

    @Query("UPDATE notifications SET isRead = 1 WHERE userId = :userId")
    suspend fun markAllAsRead(userId: String)

    @Query("DELETE FROM notifications WHERE id = :notificationId")
    suspend fun deleteNotification(notificationId: String)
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

