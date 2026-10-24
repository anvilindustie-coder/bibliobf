package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Index

@Entity(tableName = "users")
data class UserEntity(
    @PrimaryKey val id: String,
    val email: String = "",
    val fullName: String,
    val password: String = "",
    val gradeLevel: String = "3e", // 6e, 5e, 4e, 3e, 2nde, 1ère, Terminale, CAP, BEP, BAC, etc.
    val schoolName: String = "", // Lycée Philippe Zinda Kaboré, Lycée Bogodogo, etc.
    val city: String = "Ouagadougou", // Ouagadougou, Bobo-Dioulasso, Koudougou, etc.
    val seriesOrOption: String = "Enseignement Général", // Série A, Série D, Série C, Enseignement Général, etc.
    val preferredSubjects: String = "",
    val profilePhotoUri: String? = null,
    val role: String = "USER", // "USER", "ADMIN"
    val isVerified: Boolean = true,
    val isProfileCompleted: Boolean = true, // true once user filled their school profile
    val readingGoalPagesPerWeek: Int = 30,
    val createdAt: Long = System.currentTimeMillis()
) {
    val firstName: String
        get() {
            val trimmed = fullName.trim()
            if (trimmed.isEmpty()) return "Élève"
            val firstWord = trimmed.split(Regex("\\s+")).firstOrNull() ?: "Élève"
            return firstWord.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        }
}

@Entity(
    tableName = "documents",
    indices = [
        Index(value = ["gradeLevel"]),
        Index(value = ["subject"]),
        Index(value = ["docType"]),
        Index(value = ["category"])
    ]
)
data class DocumentEntity(
    @PrimaryKey val id: String,
    val title: String,
    val description: String,
    val subject: String, // Mathématiques, Français, SVT, Physique-Chimie, Histoire-Géo, Anglais, Philosophie, etc.
    val gradeLevel: String, // 6e, 5e, 4e, 3e, 2nde, 1ère, Terminale, CAP, BEP, BAC, BTS, etc.
    val docType: String, // Sujet, Corrigé, Cours, Exercices, Devoir, Fiche, Examen Blanc, Livre
    val category: String = "Général", // BEPC, BAC, Composition, Concours, National
    val year: Int = 2025,
    val sessionTour: String = "1er Tour", // 1er Tour, 2ème Tour, Unique, Blanc
    val authorName: String = "Éducation Nationale BF",
    val authorId: String = "admin_bf_1",
    val downloadCount: Int = 0,
    val readCount: Int = 0,
    val rating: Float = 0.0f,
    val pageCount: Int = 12,
    val durationOrCoeff: String = "Durée: 2h00 • Coeff: 3",
    val fileSizeFormatted: String = "1.8 Mo",
    val isVerifiedByAdmin: Boolean = true,
    val isHidden: Boolean = false,
    val isUncertainClassification: Boolean = false,
    val reportCount: Int = 0,
    val publicationDateMillis: Long = System.currentTimeMillis(),
    val contentKeywords: String = "",
    val pdfSamplePagesJson: String = "", // Multi-page educational content formatted as JSON for the integrated PDF reader
    val pdfUrl: String? = null,
    val coverUrl: String? = null, // URL publique de la couverture WebP (Page 1)
    val imageUrisJson: String? = null // JSON list of image file paths or URLs for multi-page photo document
)

@Entity(
    tableName = "reading_progress",
    indices = [Index(value = ["userId", "docId"], unique = true)]
)
data class ReadingProgressEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val docId: String,
    val lastPageRead: Int = 1,
    val totalPages: Int = 1,
    val isCompleted: Boolean = false,
    val lastReadTimestamp: Long = System.currentTimeMillis(),
    val readingTimeSeconds: Int = 0
)

@Entity(
    tableName = "bookmarks",
    indices = [Index(value = ["userId", "docId", "pageNumber"], unique = true)]
)
data class BookmarkEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val docId: String,
    val pageNumber: Int,
    val title: String,
    val note: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "highlights")
data class HighlightEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val docId: String,
    val pageNumber: Int,
    val selectedText: String,
    val colorHex: String = "#FFEB3B", // Yellow highlight default
    val note: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "favorites",
    indices = [Index(value = ["userId", "docId"], unique = true)]
)
data class FavoriteEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val docId: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "downloads",
    indices = [Index(value = ["userId", "docId"], unique = true)]
)
data class DownloadEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val docId: String,
    val localFilePath: String,
    val fileSizeFormatted: String,
    val downloadedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "reports")
data class ReportEntity(
    @PrimaryKey val id: String,
    val docId: String,
    val docTitle: String,
    val reporterUserId: String,
    val reporterUserName: String = "",
    val publisherId: String = "",
    val publisherName: String = "",
    val reason: String, // mauvais niveau, mauvaise catégorie, document incomplet, erreur, doublon, contenu inapproprié, autre
    val details: String = "",
    val timestamp: Long = System.currentTimeMillis(),
    val status: String = "PENDING" // PENDING, RESOLVED, DISMISSED
)

@Entity(tableName = "badges")
data class BadgeEntity(
    @PrimaryKey val id: String,
    val code: String, // FIRST_READ, READ_10, READ_50, STREAK_7, PAGES_100, FIRST_UPLOAD
    val title: String,
    val description: String,
    val iconName: String,
    val isUnlocked: Boolean = false,
    val unlockedAt: Long? = null,
    val targetThreshold: Int = 1,
    val currentProgress: Int = 0
)

@Entity(tableName = "notifications")
data class NotificationEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val title: String,
    val message: String,
    val type: String, // RECOMMENDATION, LEVEL_UPDATE, STREAK, SYSTEM, EXAM_ALERT
    val timestamp: Long = System.currentTimeMillis(),
    val isRead: Boolean = false,
    val targetDocId: String? = null
)

@Entity(tableName = "chat_sessions")
data class ChatSessionEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val title: String,
    val previewText: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val messageCount: Int = 0
)

@Entity(tableName = "chat_messages",
    indices = [Index(value = ["sessionId"]), Index(value = ["userId"])]
)
data class ChatMessageEntity(
    @PrimaryKey val id: String,
    val sessionId: String = "default",
    val userId: String,
    val text: String,
    val isUser: Boolean,
    val timestamp: Long = System.currentTimeMillis(),
    val imageUri: String? = null,
    val imageBase64: String? = null
)

@Entity(tableName = "user_settings")
data class UserSettingsEntity(
    @PrimaryKey val userId: String,
    val notificationsEnabled: Boolean = true,
    val studyRemindersEnabled: Boolean = true,
    val motivationEnabled: Boolean = true,
    val recommendationsEnabled: Boolean = true,
    val communityEnabled: Boolean = true,
    val goalsEnabled: Boolean = true,
    val importantEnabled: Boolean = true,
    val frequencyMode: String = "NORMAL", // MINIMAL, LOW, NORMAL, FREQUENT, CUSTOM
    val maxNotificationsPerDay: Int = 3,
    val minIntervalHours: Int = 4,
    val allowedDays: String = "1,2,3,4,5,6,7", // 1=Mon, 2=Tue, 3=Wed, 4=Thu, 5=Fri, 6=Sat, 7=Sun
    val morningEnabled: Boolean = true,
    val morningStart: String = "06:00",
    val morningEnd: String = "09:00",
    val afternoonEnabled: Boolean = true,
    val afternoonStart: String = "13:00",
    val afternoonEnd: String = "16:00",
    val eveningEnabled: Boolean = true,
    val eveningStart: String = "18:00",
    val eveningEnd: String = "21:30",
    val quietHoursEnabled: Boolean = true,
    val quietStart: String = "22:00",
    val quietEnd: String = "06:00",
    val messageTone: String = "AUTO", // ENCOURAGING, SIMPLE, MOTIVATING, MINIMAL, AUTO
    val textSize: String = "NORMAL", // SMALL, NORMAL, LARGE, EXTRA_LARGE
    val language: String = "fr", // fr, en, moore, dioula
    val highContrast: Boolean = false,
    val reduceAnimations: Boolean = false,
    val largeTouchTargets: Boolean = false,
    val screenReaderSupport: Boolean = true,
    val ttsVoiceSpeed: Float = 1.0f,
    val themeMode: String = "SYSTEM", // SYSTEM, LIGHT, DARK
    val autoDownloadOffline: Boolean = false,
    val wifiOnlyDownload: Boolean = true,
    val dataSavingsMode: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "sent_notification_logs",
    indices = [Index(value = ["userId"]), Index(value = ["sentAt"])]
)
data class SentNotificationLogEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val category: String, // STUDY_REMINDER, MOTIVATION, RECOMMENDATION, COMMUNITY, GOAL, IMPORTANT, SYSTEM
    val title: String,
    val message: String,
    val targetDocId: String? = null,
    val sentAt: Long = System.currentTimeMillis(),
    val wasOpened: Boolean = false
)

@Entity(
    tableName = "document_ratings",
    indices = [Index(value = ["userId", "docId"], unique = true)]
)
data class DocumentRatingEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val docId: String,
    val rating: Int, // 1 to 5
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "subjects",
    indices = [Index(value = ["name"], unique = true)]
)
data class SubjectEntity(
    @PrimaryKey val id: String,
    val name: String,
    val code: String = "",
    val isTechnical: Boolean = false,
    val targetGrades: String = "Toutes les classes", // Comma-separated list of target classes
    val iconName: String = "School",
    val colorHex: String = "#3B82F6",
    val description: String = "",
    val isDefault: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "document_requests",
    indices = [Index(value = ["requestedAt"]), Index(value = ["queryTitle"])]
)
data class DocumentRequestEntity(
    @PrimaryKey val id: String = java.util.UUID.randomUUID().toString(),
    val queryTitle: String,
    val studentId: String,
    val studentName: String,
    val studentGrade: String,
    val requestedAt: Long = System.currentTimeMillis(),
    val status: String = "PENDING", // PENDING, FULFILLED, REJECTED
    val fulfilledDocId: String? = null,
    val fulfilledDocTitle: String? = null,
    val isNotified: Boolean = false
)

@Entity(
    tableName = "document_comments",
    indices = [Index(value = ["docId"]), Index(value = ["parentId"]), Index(value = ["createdAtMillis"])]
)
data class DocumentCommentEntity(
    @PrimaryKey val id: String = java.util.UUID.randomUUID().toString(),
    val docId: String,
    val userId: String,
    val userName: String,
    val userGrade: String = "",
    val text: String,
    val parentId: String? = null,
    val replyToUserName: String? = null,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val likesCount: Int = 0
)

