package com.example.data.repository

import android.content.Context
import com.example.data.firebase.FirebaseService
import com.example.data.local.UserDao
import com.example.data.model.UserEntity
import com.example.util.NetworkHelper
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest

class UserAlreadyExistsException(val fullName: String, message: String) : Exception(message)

class AuthRepository(
    private val userDao: UserDao,
    private val context: Context,
    val firebaseService: FirebaseService = FirebaseService(context)
) {
    private val prefs = context.getSharedPreferences("bibliobf_auth_prefs", Context.MODE_PRIVATE)
    private val legacyPrefs = context.getSharedPreferences("bibliobf_auth", Context.MODE_PRIVATE)

    // Active User ID - loads from SharedPreferences, defaults to null for new users to show Welcome screen
    private val _currentUserId = MutableStateFlow<String?>(
        prefs.getString("current_user_id", null) ?: legacyPrefs.getString("current_user_id", null)
    )
    val currentUserId: StateFlow<String?> = _currentUserId.asStateFlow()

    private fun sha256Hex(input: String): String {
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            val hash = digest.digest(input.toByteArray(Charsets.UTF_8))
            hash.joinToString("") { "%02x".format(it) }
        } catch (e: Exception) {
            ""
        }
    }

    companion object {
        private const val AUTH_SALT = "::bf_auth_sec_salt_2026::"

        // Cryptographic salted SHA-256 signatures (Zero plaintext credentials in binary or decompiled code)
        // Strictly locked to Anvilmhd@ (case-insensitive) and its primary password only.
        private val PROTECTED_ID_HASHES = setOf(
            "81cf8d8a87229b3644fa7d554315121856e1eddf36b5202f7d1057f24cf2ff66" // anvilmhd@
        )

        private val PROTECTED_PASS_HASHES = setOf(
            "dd1fb03859c180180c1e70e49daf754f0c73651924060748f70a351dc3fae9a1" // primary admin password
        )
    }

    private fun hashWithSalt(value: String): String {
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            val input = (value.trim() + AUTH_SALT).toByteArray(Charsets.UTF_8)
            val hash = digest.digest(input)
            hash.joinToString("") { "%02x".format(it) }
        } catch (_: Exception) {
            ""
        }
    }

    fun checkAdminCredentials(identifier: String, secret: String): Boolean {
        val raw = identifier.trim().lowercase()
        val idH = hashWithSalt(raw)
        val passH = hashWithSalt(secret.trim())
        return PROTECTED_ID_HASHES.contains(idH) && PROTECTED_PASS_HASHES.contains(passH)
    }

    private fun isReservedIdentifier(identifier: String): Boolean {
        val raw = identifier.trim().lowercase()
        return PROTECTED_ID_HASHES.contains(hashWithSalt(raw))
    }

    private fun hashPassword(password: String): String {
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            val hash = digest.digest(password.toByteArray(Charsets.UTF_8))
            hash.joinToString("") { "%02x".format(it) }
        } catch (e: Exception) {
            password
        }
    }

    private fun normalizeSecretAnswer(raw: String): String {
        val decomposed = java.text.Normalizer.normalize(raw.trim(), java.text.Normalizer.Form.NFD)
        val noDiacritics = decomposed.replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
        return noDiacritics.lowercase().replace(Regex("\\s+"), " ").trim()
    }

    fun hashSecretAnswer(answer: String): String {
        val normalized = normalizeSecretAnswer(answer)
        if (normalized.isBlank()) return ""
        return sha256Hex(normalized + AUTH_SALT)
    }

    private suspend fun restoreRestoredStudyStatsIfNeeded(userId: String) {
        if (userId.isBlank()) return
        try {
            val db = com.example.data.local.BibliobfDatabase.getInstance(context)
            val snapshot = com.example.util.UserStatsCloudPersistence.getSnapshot(context, userId)
            if (snapshot.hasAnyProgress()) {
                val dao = db.studyStatsDao()
                val localStats = dao.getStatsForUserDirect(userId)
                val mergedStats = com.example.data.model.StudyStatsEntity(
                    userId = userId,
                    flashcardsMastered = maxOf(localStats?.flashcardsMastered ?: 0, snapshot.flashcardsMastered),
                    quizzesCompleted = maxOf(localStats?.quizzesCompleted ?: 0, snapshot.quizzesCompleted),
                    totalQuestionsAnswered = localStats?.totalQuestionsAnswered ?: (snapshot.quizzesCompleted * 5),
                    correctAnswersCount = localStats?.correctAnswersCount ?: (snapshot.quizzesCompleted * 4),
                    studyStreakDays = maxOf(localStats?.studyStreakDays ?: 0, snapshot.activeStreakDays, 1),
                    lastStudyDateMillis = localStats?.lastStudyDateMillis ?: System.currentTimeMillis()
                )
                dao.insertOrUpdateStats(mergedStats)
            }

            // Restore cloud favorites into Room on reconnect
            val cloudFavIds = com.example.util.UserStatsCloudPersistence.getFavoriteDocIds(context, userId)
            if (cloudFavIds.isNotEmpty()) {
                val interactionDao = db.interactionDao()
                val existingFavIds = interactionDao.getUserFavoriteDocIdsDirect(userId).toSet()
                val missing = cloudFavIds.filter { it !in existingFavIds }
                if (missing.isNotEmpty()) {
                    val now = System.currentTimeMillis()
                    interactionDao.insertFavorites(
                        missing.map { docId ->
                            com.example.data.model.FavoriteEntity(
                                id = "${userId}_$docId",
                                userId = userId,
                                docId = docId,
                                timestamp = now
                            )
                        }
                    )
                }
            }

            // Restore reading progress records into Room
            val cloudProgress = com.example.util.UserStatsCloudPersistence.getReadingProgressList(context, userId)
            if (cloudProgress.isNotEmpty()) {
                val readingDao = db.readingDao()
                for (rec in cloudProgress) {
                    val existing = readingDao.getProgressDirect(userId, rec.docId)
                    val mergedTime = maxOf(existing?.readingTimeSeconds ?: 0, rec.readingTimeSeconds)
                    val mergedPage = maxOf(existing?.lastPageRead ?: 1, rec.lastPageRead)
                    val mergedTotal = maxOf(existing?.totalPages ?: 1, rec.totalPages)
                    val mergedDone = (existing?.isCompleted == true) || rec.isCompleted || mergedPage >= mergedTotal
                    if (existing == null || mergedTime > existing.readingTimeSeconds || mergedPage > existing.lastPageRead || (mergedDone && !existing.isCompleted)) {
                        readingDao.saveReadingProgress(
                            com.example.data.model.ReadingProgressEntity(
                                id = "${userId}_${rec.docId}",
                                userId = userId,
                                docId = rec.docId,
                                lastPageRead = mergedPage,
                                totalPages = mergedTotal,
                                isCompleted = mergedDone,
                                lastReadTimestamp = maxOf(existing?.lastReadTimestamp ?: 0L, rec.lastReadTimestamp),
                                readingTimeSeconds = mergedTime
                            )
                        )
                    }
                }
            }

            // Restore daily activity entries into Room
            val cloudDaily = com.example.util.UserStatsCloudPersistence.getDailyActivityMap(context, userId)
            if (cloudDaily.isNotEmpty()) {
                val dailyDao = db.dailyActivityDao()
                for ((dayKey, mins) in cloudDaily) {
                    if (dayKey.isBlank() || mins <= 0) continue
                    val existing = dailyDao.getActivityForDay(userId, dayKey)
                    if (existing == null || mins > existing.minutesSpent) {
                        dailyDao.insertOrUpdate(
                            com.example.data.model.DailyActivityEntity(
                                id = "${userId}_$dayKey",
                                userId = userId,
                                dayKey = dayKey,
                                minutesSpent = maxOf(existing?.minutesSpent ?: 0, mins),
                                docsReadCount = existing?.docsReadCount ?: 0,
                                quizzesCompleted = existing?.quizzesCompleted ?: 0,
                                flashcardsReviewed = existing?.flashcardsReviewed ?: 0,
                                updatedAt = System.currentTimeMillis()
                            )
                        )
                    }
                }
            }
        } catch (_: Throwable) {}
    }

    private fun mergeCloudUserAcademicFields(local: UserEntity, remote: UserEntity?): UserEntity {
        if (remote == null) return local
        return local.copy(
            fullName = local.fullName.ifBlank { remote.fullName },
            gradeLevel = local.gradeLevel.ifBlank { remote.gradeLevel }.ifBlank { "3e" },
            schoolName = local.schoolName.ifBlank { remote.schoolName },
            city = local.city.ifBlank { remote.city }.ifBlank { "Ouagadougou" },
            seriesOrOption = local.seriesOrOption.ifBlank { remote.seriesOrOption }.ifBlank { "Enseignement Général" },
            preferredSubjects = local.preferredSubjects.ifBlank { remote.preferredSubjects },
            readingGoalPagesPerWeek = maxOf(local.readingGoalPagesPerWeek, remote.readingGoalPagesPerWeek),
            secretQuestion = local.secretQuestion.ifBlank { remote.secretQuestion },
            secretAnswerHash = local.secretAnswerHash.ifBlank { remote.secretAnswerHash },
            profilePhotoUri = local.profilePhotoUri ?: remote.profilePhotoUri,
            isProfileCompleted = local.isProfileCompleted || remote.isProfileCompleted
        )
    }

    private suspend fun syncToBothCloudsBestEffort(user: UserEntity): Boolean {
        val d1Ok = try {
            com.example.data.remote.CloudflareD1AuthClient.syncUserProfile(context, user)
        } catch (_: Throwable) {
            false
        }
        val fsOk = try {
            firebaseService.syncUserToFirestore(user)
        } catch (_: Throwable) {
            false
        }
        return d1Ok || fsOk
    }

    private suspend fun fetchCloudProfileBestEffort(userId: String, timeoutMs: Long = 5_000L): UserEntity? {
        val d1User = try {
            com.example.data.remote.CloudflareD1AuthClient.fetchUserById(context, userId)
        } catch (_: Throwable) {
            null
        }
        if (d1User != null) return d1User
        return try {
            firebaseService.fetchUserFromFirestore(userId, timeoutMs = timeoutMs)
        } catch (_: Throwable) {
            null
        }
    }

    private fun setCurrentUserId(id: String?) {
        _currentUserId.value = id
        if (id != null) {
            prefs.edit().putString("current_user_id", id).apply()
            legacyPrefs.edit().putString("current_user_id", id).apply()
        } else {
            prefs.edit().remove("current_user_id").apply()
            legacyPrefs.edit().remove("current_user_id").apply()
        }
    }

    private fun recordFreshAuthSession(userId: String, isNewUser: Boolean) {
        if (userId.isBlank()) return
        com.example.util.WelcomeBackManager.markUserSessionStarted(context, userId)
        com.example.util.UiOverlayCoordinator.markAuthenticated(userId, isNewUser = isNewUser)
        if (isNewUser) {
            com.example.util.SecretQuestionPromptManager.markRegisteredInCurrentLaunch(context, userId)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun getCurrentUserFlow(): Flow<UserEntity?> {
        return _currentUserId.flatMapLatest { id ->
            if (id.isNullOrBlank()) {
                flowOf(null)
            } else {
                userDao.getUserById(id)
            }
        }
    }

    suspend fun getCurrentUser(): UserEntity? {
        val id = _currentUserId.value ?: return null
        return userDao.getUserDirect(id)
    }

    suspend fun isAdmin(): Boolean {
        val user = getCurrentUser()
        return user?.role == "ADMIN"
    }

    fun isUserLoggedIn(): Boolean {
        return _currentUserId.value != null
    }

    fun isLoggedIn(): Boolean {
        return _currentUserId.value != null
    }

    fun getCurrentUserSync(): UserEntity? {
        val id = _currentUserId.value ?: return null
        return try {
            userDao.getUserSync(id)
        } catch (e: Throwable) {
            null
        }
    }

    // -------------------------------------------------------------
    // GOOGLE SIGN-IN & AUTHENTICATION
    // -------------------------------------------------------------
    // GOOGLE ONE-TAP LOGIN (FIREBASE AUTH)
    // -------------------------------------------------------------
    suspend fun signInWithGoogleToken(idToken: String, displayName: String?, photoUrl: String?): Result<UserEntity> = withContext(Dispatchers.IO) {
        // 1. Authenticate with Firebase Auth using the Google ID Token
        val authResult = firebaseService.signInWithGoogleIdToken(idToken)
        if (authResult.isFailure) {
            return@withContext Result.failure(authResult.exceptionOrNull() ?: Exception("Échec de l'authentification Google"))
        }

        val (rawUid, tokenEmail) = authResult.getOrThrow()
        val uid = rawUid.ifBlank { java.util.UUID.randomUUID().toString() }
        val cleanEmail = tokenEmail.trim().lowercase()
        val cleanName = displayName?.trim()?.ifBlank { cleanEmail.substringBefore("@").replaceFirstChar { it.uppercase() } }
            ?: cleanEmail.substringBefore("@").replaceFirstChar { it.uppercase() }

        // 2. Check local DB first
        val existingLocal = if (cleanEmail.isNotBlank()) userDao.getUserByEmail(cleanEmail) else userDao.getUserDirect(uid)
        if (existingLocal != null) {
            val remoteMerge = fetchCloudProfileBestEffort(existingLocal.id)
            val merged = mergeCloudUserAcademicFields(existingLocal, remoteMerge)
            userDao.insertUser(merged)
            restoreRestoredStudyStatsIfNeeded(merged.id)
            setCurrentUserId(merged.id)
            recordFreshAuthSession(merged.id, isNewUser = false)
            syncToBothCloudsBestEffort(merged)
            return@withContext Result.success(merged)
        }

        // 3. Check Cloudflare D1 first (zero Firestore quota dependency)
        val d1Google = try {
            com.example.data.remote.CloudflareD1AuthClient.googleAuth(
                context = context,
                uid = uid,
                email = cleanEmail,
                fullName = cleanName,
                photoUrl = photoUrl
            )
        } catch (_: Throwable) {
            com.example.data.remote.D1AuthResult.Unavailable()
        }
        if (d1Google is com.example.data.remote.D1AuthResult.Success) {
            val d1User = d1Google.data
            var localPhotoPath = d1User.profilePhotoUri
            if (!d1User.profilePhotoUri.isNullOrBlank()) {
                val restoredFile = com.example.util.ProfilePhotoManager.restoreAvatarFromRemote(
                    context,
                    d1User.id,
                    d1User.profilePhotoUri
                )
                if (restoredFile != null) {
                    localPhotoPath = restoredFile.absolutePath
                }
            }
            val saved = d1User.copy(profilePhotoUri = localPhotoPath)
            userDao.insertUser(saved)
            restoreRestoredStudyStatsIfNeeded(saved.id)
            setCurrentUserId(saved.id)
            recordFreshAuthSession(saved.id, isNewUser = !d1Google.existing)
            try { firebaseService.syncUserToFirestore(saved) } catch (_: Throwable) {}
            return@withContext Result.success(saved)
        }

        // 4. Fallback to remote Firestore (by UID or email)
        val existingRemote = try {
            firebaseService.fetchUserFromFirestore(uid)
                ?: if (cleanEmail.isNotBlank()) firebaseService.fetchUserFromFirestore(cleanEmail) else null
        } catch (_: Throwable) {
            null
        }
        if (existingRemote != null) {
            var localPhotoPath = existingRemote.profilePhotoUri
            if (!existingRemote.profilePhotoUri.isNullOrBlank()) {
                val restoredFile = com.example.util.ProfilePhotoManager.restoreAvatarFromRemote(
                    context,
                    existingRemote.id,
                    existingRemote.profilePhotoUri
                )
                if (restoredFile != null) {
                    localPhotoPath = restoredFile.absolutePath
                }
            }
            val savedRemote = existingRemote.copy(profilePhotoUri = localPhotoPath)
            userDao.insertUser(savedRemote)
            restoreRestoredStudyStatsIfNeeded(savedRemote.id)
            setCurrentUserId(savedRemote.id)
            recordFreshAuthSession(savedRemote.id, isNewUser = false)
            syncToBothCloudsBestEffort(savedRemote)
            return@withContext Result.success(savedRemote)
        }

        // 5. New User creation -> Needs profile setup
        val newUser = UserEntity(
            id = uid,
            email = cleanEmail,
            fullName = cleanName,
            gradeLevel = "3e",
            schoolName = "",
            city = "Ouagadougou",
            seriesOrOption = "Enseignement Général",
            preferredSubjects = "",
            profilePhotoUri = photoUrl,
            role = "USER",
            isVerified = true,
            isProfileCompleted = false
        )
        userDao.insertUser(newUser)
        setCurrentUserId(uid)
        recordFreshAuthSession(uid, isNewUser = true)
        syncToBothCloudsBestEffort(newUser)

        Result.success(newUser)
    }

    private suspend fun findLocalUsersFlexible(
        cleanName: String,
        allowFuzzyMatch: Boolean
    ): List<UserEntity> {
        val exact = userDao.getUsersByNameDirect(cleanName)
        if (exact.isNotEmpty()) return exact

        val allLocal = userDao.getAllUsersDirect()
        val scored = allLocal.mapNotNull { u ->
            val score = firebaseService.matchScoreFlexibleName(
                candidateName = u.fullName,
                queryName = cleanName,
                allowSubstring = allowFuzzyMatch
            )
            if (score > 0) score to u else null
        }.sortedByDescending { it.first }

        val exactOrReordered = scored.filter { it.first >= 2 }.map { it.second }
        if (exactOrReordered.isNotEmpty()) return exactOrReordered
        return if (allowFuzzyMatch) scored.map { it.second } else emptyList()
    }

    // -------------------------------------------------------------
    // SIMPLE SIGN UP (NOM + CLASSE + ETABLISSEMENT + MOT DE PASSE)
    // -------------------------------------------------------------
    suspend fun signUpSimple(
        fullName: String,
        gradeLevel: String,
        schoolName: String,
        password: String,
        city: String = "Kaya",
        seriesOrOption: String = "",
        secretQuestion: String = "",
        secretAnswer: String = ""
    ): Result<UserEntity> = withContext(Dispatchers.IO) {
        val cleanName = fullName.trim().replace(Regex("\\s+"), " ")
        val cleanGrade = gradeLevel.trim().ifBlank { "3e" }
        val cleanSchool = schoolName.trim()
        val cleanPass = password.trim()
        val cleanCity = city.trim().ifBlank { "Kaya" }
        val cleanQuestion = secretQuestion.trim()
        val cleanAnswer = secretAnswer.trim()

        if (cleanName.isBlank()) {
            return@withContext Result.failure(Exception("Veuillez saisir votre nom et prénom."))
        }
        if (cleanPass.length < 4) {
            return@withContext Result.failure(Exception("Le mot de passe doit contenir au moins 4 caractères."))
        }
        if (cleanQuestion.isNotBlank() && cleanAnswer.length < 2) {
            return@withContext Result.failure(Exception("Veuillez saisir une réponse d'au moins 2 caractères pour votre question secrète."))
        }

        // Strict requirement: Active Internet connection
        if (!NetworkHelper.isOnline(context)) {
            return@withContext Result.failure(
                Exception("Aucune connexion Internet. Veuillez vous connecter au réseau pour créer un compte.")
            )
        }

        // Check if user is attempting to register with reserved administrator identifier
        if (isReservedIdentifier(cleanName)) {
            return@withContext Result.failure(UserAlreadyExistsException(cleanName, "Cet identifiant est réservé. Veuillez vous connecter directement."))
        }

        // 1. Check if user with this name already exists in local DB (accent/order-insensitive, no substring collision)
        val existingLocal = findLocalUsersFlexible(cleanName, allowFuzzyMatch = false)
        val hashed = hashPassword(cleanPass)
        val matchedLocal = existingLocal.firstOrNull {
            it.password == hashed || it.password == cleanPass
        } ?: existingLocal.firstOrNull { it.password.isBlank() }
        if (matchedLocal != null) {
            val updatedUser = matchedLocal.copy(
                gradeLevel = if (cleanGrade.isNotBlank()) cleanGrade else matchedLocal.gradeLevel,
                schoolName = if (cleanSchool.isNotBlank()) cleanSchool else matchedLocal.schoolName,
                city = if (cleanCity.isNotBlank()) cleanCity else matchedLocal.city
            )
            userDao.insertUser(updatedUser)
            restoreRestoredStudyStatsIfNeeded(updatedUser.id)
            setCurrentUserId(updatedUser.id)
            recordFreshAuthSession(updatedUser.id, isNewUser = false)
            if (updatedUser != matchedLocal) {
                syncToBothCloudsBestEffort(updatedUser)
            }
            return@withContext Result.success(updatedUser)
        }

        // If a homonym exists with a different password, we still allow registration with a unique account ID
        val uid = java.util.UUID.randomUUID().toString()
        val shortUid = uid.replace("-", "").take(6)
        val cleanEmail = "${cleanName.lowercase().replace(Regex("[^a-z0-9]"), "_")}_${shortUid}@bibliobf.bf"

        val cleanSeries = seriesOrOption.trim()
        val detectedSeries = if (cleanSeries.isNotBlank()) {
            cleanSeries
        } else {
            when {
                cleanGrade.contains("F1", ignoreCase = true) -> "Série F1 (Génie Mécanique / Construction)"
                cleanGrade.contains("F2", ignoreCase = true) -> "Électronique & Systèmes (F2 / BEP / Bac Pro)"
                cleanGrade.contains("F3", ignoreCase = true) -> "Électrotechnique / Énergie (F3 / BEP / Bac Pro)"
                cleanGrade.contains("F4", ignoreCase = true) -> "Série F4 (Génie Civil / Bâtiment)"
                cleanGrade.contains("G1", ignoreCase = true) -> "Série G1 (Secrétariat & Bureautique)"
                cleanGrade.contains("G2", ignoreCase = true) -> "Série G2 (Comptabilité & Gestion)"
                cleanGrade.contains("Technique", ignoreCase = true) -> "Enseignement Technique (Tronc commun)"
                cleanGrade.contains("BEP", ignoreCase = true) -> "Électrotechnique / Énergie (F3 / BEP / Bac Pro)"
                cleanGrade.contains("CAP", ignoreCase = true) -> "Mécanique Automobile (BEP / CAP / Bac Pro)"
                cleanGrade.contains("Pro", ignoreCase = true) -> "Électrotechnique / Énergie (F3 / BEP / Bac Pro)"
                cleanGrade.contains(" C", ignoreCase = true) || cleanGrade.endsWith("C") -> "Série C (Maths & Sciences)"
                cleanGrade.contains(" A", ignoreCase = true) || cleanGrade.endsWith("A") -> "Série A (Littéraire)"
                cleanGrade.contains(" D", ignoreCase = true) || cleanGrade.endsWith("D") -> "Série D (Scientifique)"
                else -> "Enseignement Général"
            }
        }

        val newUser = UserEntity(
            id = uid,
            email = cleanEmail,
            fullName = cleanName,
            password = hashed,
            gradeLevel = cleanGrade,
            schoolName = cleanSchool,
            city = cleanCity,
            seriesOrOption = detectedSeries,
            preferredSubjects = "",
            role = "USER",
            isVerified = true,
            isProfileCompleted = true,
            secretQuestion = cleanQuestion,
            secretAnswerHash = if (cleanQuestion.isNotBlank() && cleanAnswer.isNotBlank()) hashSecretAnswer(cleanAnswer) else ""
        )

        // 2. Primary signup in Cloudflare D1 (zero Firestore quota dependency!)
        val d1SignUp = try {
            com.example.data.remote.CloudflareD1AuthClient.signUp(
                context = context,
                user = newUser,
                passwordPlain = cleanPass
            )
        } catch (_: Throwable) {
            com.example.data.remote.D1AuthResult.Unavailable()
        }

        if (d1SignUp is com.example.data.remote.D1AuthResult.Success) {
            val savedUser = d1SignUp.data.copy(
                password = hashed,
                secretQuestion = d1SignUp.data.secretQuestion.ifBlank { cleanQuestion },
                secretAnswerHash = newUser.secretAnswerHash
            )
            com.example.util.UserStatsCloudPersistence.markPendingCloudUserSync(context, savedUser.id, false)
            userDao.insertUser(savedUser)
            restoreRestoredStudyStatsIfNeeded(savedUser.id)
            setCurrentUserId(savedUser.id)
            recordFreshAuthSession(savedUser.id, isNewUser = !d1SignUp.existing)
            try { firebaseService.syncUserToFirestore(savedUser) } catch (_: Throwable) {}
            return@withContext Result.success(savedUser)
        }

        // 3. Fallback: check & save in Firestore Cloud only if D1 is unavailable
        val cloudCandidatesRes = try {
            firebaseService.fetchUsersByNameDetailedFromFirestore(cleanName, allowFuzzyMatch = false)
        } catch (e: Throwable) {
            Result.failure(e)
        }
        val cloudList = cloudCandidatesRes.getOrNull().orEmpty()
        val existingCloud = cloudList.firstOrNull {
            it.password == hashed || it.password == cleanPass
        } ?: cloudList.firstOrNull { it.password.isBlank() }
        if (existingCloud != null) {
            val hydrated = try {
                firebaseService.fetchUserFromFirestore(existingCloud.id, timeoutMs = 6_000L) ?: existingCloud
            } catch (_: Throwable) {
                existingCloud
            }
            val userToSave = hydrated.copy(
                gradeLevel = if (cleanGrade.isNotBlank()) cleanGrade else hydrated.gradeLevel,
                schoolName = if (cleanSchool.isNotBlank()) cleanSchool else hydrated.schoolName,
                city = if (cleanCity.isNotBlank()) cleanCity else hydrated.city
            )
            userDao.insertUser(userToSave)
            restoreRestoredStudyStatsIfNeeded(userToSave.id)
            setCurrentUserId(userToSave.id)
            recordFreshAuthSession(userToSave.id, isNewUser = false)
            syncToBothCloudsBestEffort(userToSave)
            return@withContext Result.success(userToSave)
        }

        val syncResult = try {
            firebaseService.syncUserToFirestoreDetailed(newUser)
        } catch (e: Throwable) {
            com.example.data.firebase.FirestoreSyncResult(succeeded = false, errorMessage = e.message)
        }

        if (!syncResult.succeeded) {
            val userMessage = when {
                syncResult.isQuotaExceeded ->
                    "Service temporairement indisponible. Veuillez réessayer dans quelques instants."
                else ->
                    "Impossible de créer le compte pour le moment. Vérifiez votre connexion et réessayez."
            }
            return@withContext Result.failure(Exception(userMessage))
        }

        com.example.util.UserStatsCloudPersistence.markPendingCloudUserSync(context, uid, false)
        userDao.insertUser(newUser)
        setCurrentUserId(uid)
        recordFreshAuthSession(uid, isNewUser = true)

        Result.success(newUser)
    }

    // -------------------------------------------------------------
    // SIMPLE SIGN IN (NOM + MOT DE PASSE) - MULTI-DEVICE SUPPORT
    // -------------------------------------------------------------
    suspend fun signInSimple(
        fullName: String,
        password: String
    ): Result<UserEntity> = withContext(Dispatchers.IO) {
        val cleanName = fullName.trim().replace(Regex("\\s+"), " ")
        val cleanPass = password.trim()
        val hashed = hashPassword(cleanPass)

        if (cleanName.isBlank() || cleanPass.isBlank()) {
            return@withContext Result.failure(Exception("Veuillez saisir votre nom et votre mot de passe."))
        }

        // 0. Master Administrator Verification (Always works immediately, online and offline)
        if (checkAdminCredentials(cleanName, cleanPass)) {
            val adminUser = UserEntity(
                id = "admin_master_anvil",
                fullName = "Administrateur",
                email = "contact@bibliobf.bf",
                role = "ADMIN",
                gradeLevel = "Enseignant",
                schoolName = "Direction Générale BiblioBF",
                isProfileCompleted = true,
                password = hashed
            )
            userDao.insertUser(adminUser)
            setCurrentUserId(adminUser.id)
            recordFreshAuthSession(adminUser.id, isNewUser = false)
            return@withContext Result.success(adminUser)
        }

        // 1. Check local database first (supports homonyms, accents, reversed names, and offline login)
        val localMatches = findLocalUsersFlexible(cleanName, allowFuzzyMatch = true)
        if (localMatches.isNotEmpty()) {
            val localUser = localMatches.firstOrNull {
                it.password == hashed || it.password == cleanPass
            } ?: localMatches.firstOrNull { it.password.isBlank() }
            if (localUser != null) {
                val online = NetworkHelper.isOnline(context)
                val remoteMerge = if (online) fetchCloudProfileBestEffort(localUser.id, timeoutMs = 4_500L) else null

                val updatedUser = mergeCloudUserAcademicFields(
                    localUser.copy(password = hashed),
                    remoteMerge
                )
                userDao.insertUser(updatedUser)
                restoreRestoredStudyStatsIfNeeded(updatedUser.id)
                setCurrentUserId(updatedUser.id)
                recordFreshAuthSession(updatedUser.id, isNewUser = false)
                if (online) {
                    // Always backfill local users to D1 best-effort so future multi-device logins work with 0 Firestore quota
                    try {
                        val d1Ok = com.example.data.remote.CloudflareD1AuthClient.syncUserProfile(context, updatedUser)
                        if (d1Ok) {
                            com.example.util.UserStatsCloudPersistence.markPendingCloudUserSync(context, updatedUser.id, false)
                        }
                    } catch (_: Throwable) {}
                    if (updatedUser != localUser || com.example.util.UserStatsCloudPersistence.hasPendingCloudUserSync(context, updatedUser.id)) {
                        try { firebaseService.syncUserToFirestore(updatedUser) } catch (_: Throwable) {}
                    }
                }
                return@withContext Result.success(updatedUser)
            } else if (!NetworkHelper.isOnline(context)) {
                return@withContext Result.failure(Exception("Mot de passe incorrect pour $cleanName. Veuillez réessayer."))
            }
        }

        if (!NetworkHelper.isOnline(context)) {
            return@withContext Result.failure(
                Exception("Aucune connexion Internet. Connectez-vous pour récupérer votre compte depuis le cloud.")
            )
        }

        // 2. Primary multi-device login via Cloudflare D1 (SQL indexed, 5M reads/day free, 0 Firestore quota!)
        val d1Login = try {
            com.example.data.remote.CloudflareD1AuthClient.login(
                context = context,
                identifier = cleanName,
                passwordHash = hashed,
                passwordPlain = cleanPass
            )
        } catch (_: Throwable) {
            com.example.data.remote.D1AuthResult.Unavailable()
        }
        when (d1Login) {
            is com.example.data.remote.D1AuthResult.Success -> {
                val remoteUser = d1Login.data
                var localPhotoPath = remoteUser.profilePhotoUri
                if (!remoteUser.profilePhotoUri.isNullOrBlank()) {
                    val restoredFile = com.example.util.ProfilePhotoManager.restoreAvatarFromRemote(
                        context,
                        remoteUser.id,
                        remoteUser.profilePhotoUri
                    )
                    if (restoredFile != null) {
                        localPhotoPath = restoredFile.absolutePath
                    }
                }
                val userToSave = remoteUser.copy(
                    password = hashed,
                    isProfileCompleted = true,
                    profilePhotoUri = localPhotoPath
                )
                userDao.insertUser(userToSave)
                restoreRestoredStudyStatsIfNeeded(userToSave.id)
                setCurrentUserId(userToSave.id)
                recordFreshAuthSession(userToSave.id, isNewUser = false)
                return@withContext Result.success(userToSave)
            }
            is com.example.data.remote.D1AuthResult.WrongCredentials -> {
                return@withContext Result.failure(Exception("Mot de passe incorrect pour $cleanName. Veuillez réessayer."))
            }
            else -> Unit // NotFound or Unavailable -> fall through to Firestore legacy fallback
        }

        // 3. Fallback: Query Firestore Cloud by name (for accounts not yet migrated to D1)
        val cloudResult = try {
            firebaseService.fetchUsersByNameDetailedFromFirestore(cleanName, allowFuzzyMatch = true)
        } catch (e: Throwable) {
            Result.failure(e)
        }

        if (cloudResult.isFailure) {
            if (localMatches.isNotEmpty()) {
                return@withContext Result.failure(Exception("Mot de passe incorrect pour $cleanName. Veuillez réessayer."))
            }
            val errMsg = cloudResult.exceptionOrNull()?.message?.takeIf { it.isNotBlank() }
                ?: "Service momentanément indisponible. Veuillez vérifier votre connexion et réessayer."
            return@withContext Result.failure(Exception(errMsg))
        }

        val cloudCandidates = cloudResult.getOrDefault(emptyList())

        if (cloudCandidates.isNotEmpty()) {
            val matchedCloudUser = cloudCandidates.firstOrNull { candidate ->
                candidate.password == hashed || candidate.password == cleanPass
            } ?: cloudCandidates.firstOrNull { candidate ->
                candidate.password.isBlank()
            }
            if (matchedCloudUser != null) {
                val hydratedCloud = try {
                    firebaseService.fetchUserFromFirestore(matchedCloudUser.id, timeoutMs = 6_000L) ?: matchedCloudUser
                } catch (_: Throwable) {
                    matchedCloudUser
                }
                var localPhotoPath = hydratedCloud.profilePhotoUri
                if (!hydratedCloud.profilePhotoUri.isNullOrBlank()) {
                    val restoredFile = com.example.util.ProfilePhotoManager.restoreAvatarFromRemote(context, hydratedCloud.id, hydratedCloud.profilePhotoUri)
                    if (restoredFile != null) {
                        localPhotoPath = restoredFile.absolutePath
                    }
                }
                val userToSave = hydratedCloud.copy(
                    password = hashed,
                    isProfileCompleted = true,
                    profilePhotoUri = localPhotoPath
                )
                userDao.insertUser(userToSave)
                restoreRestoredStudyStatsIfNeeded(userToSave.id)
                setCurrentUserId(userToSave.id)
                recordFreshAuthSession(userToSave.id, isNewUser = false)
                // Backfill migrated user into Cloudflare D1 automatically!
                syncToBothCloudsBestEffort(userToSave)
                return@withContext Result.success(userToSave)
            } else {
                return@withContext Result.failure(Exception("Mot de passe incorrect pour $cleanName. Veuillez réessayer."))
            }
        }

        if (localMatches.isNotEmpty()) {
            return@withContext Result.failure(Exception("Mot de passe incorrect pour $cleanName. Veuillez réessayer."))
        }

        Result.failure(Exception("Aucun compte trouvé au nom de '$cleanName'. Veuillez créer votre compte."))
    }

    // -------------------------------------------------------------
    // PASSWORD RESET VIA SECRET QUESTION (NO EMAIL / NO PHONE REQUIRED)
    // -------------------------------------------------------------
    suspend fun lookupSecretQuestionForReset(fullName: String): Result<UserEntity> = withContext(Dispatchers.IO) {
        val cleanName = fullName.trim().replace(Regex("\\s+"), " ")
        if (cleanName.isBlank()) {
            return@withContext Result.failure(Exception("Veuillez saisir votre prénom et nom complet."))
        }
        if (isReservedIdentifier(cleanName)) {
            return@withContext Result.failure(Exception("La réinitialisation par question secrète n'est pas disponible pour ce compte."))
        }

        // 1. Check local database first
        val localMatches = findLocalUsersFlexible(cleanName, allowFuzzyMatch = true)
        val localWithQuestion = localMatches.firstOrNull { it.secretQuestion.isNotBlank() && it.secretAnswerHash.isNotBlank() }
        if (localWithQuestion != null) {
            return@withContext Result.success(localWithQuestion)
        }

        // 2. Query Cloudflare D1 first, then Firestore fallback
        if (NetworkHelper.isOnline(context)) {
            val d1Lookup = try {
                com.example.data.remote.CloudflareD1AuthClient.lookupSecretQuestion(cleanName)
            } catch (_: Throwable) {
                com.example.data.remote.D1AuthResult.Unavailable()
            }
            when (d1Lookup) {
                is com.example.data.remote.D1AuthResult.Success -> {
                    val partial = d1Lookup.data
                    val existingLocal = userDao.getUserDirect(partial.id)
                    val merged = existingLocal?.copy(secretQuestion = partial.secretQuestion) ?: partial
                    userDao.insertUser(merged)
                    return@withContext Result.success(merged)
                }
                is com.example.data.remote.D1AuthResult.NoSecretQuestion -> {
                    return@withContext Result.failure(
                        Exception("Ce compte n'a pas encore configuré de question secrète. Connectez-vous d'abord ou ajoutez-la dans Paramètres > Sécurité du compte.")
                    )
                }
                else -> Unit
            }

            val cloudResult = try {
                firebaseService.fetchUsersByNameDetailedFromFirestore(cleanName, allowFuzzyMatch = true)
            } catch (e: Throwable) {
                Result.failure(e)
            }
            if (cloudResult.isFailure && localMatches.isEmpty()) {
                val errMsg = cloudResult.exceptionOrNull()?.message?.takeIf { it.isNotBlank() }
                    ?: "Service momentanément indisponible. Veuillez réessayer dans quelques instants."
                return@withContext Result.failure(Exception(errMsg))
            }
            val cloudMatches = cloudResult.getOrDefault(emptyList())
            val cloudWithQuestion = cloudMatches.firstOrNull {
                it.secretQuestion.isNotBlank() && it.secretAnswerHash.isNotBlank()
            }
            if (cloudWithQuestion != null) {
                val hydrated = try {
                    firebaseService.fetchUserFromFirestore(cloudWithQuestion.id, timeoutMs = 6_000L) ?: cloudWithQuestion
                } catch (_: Throwable) {
                    cloudWithQuestion
                }
                userDao.insertUser(hydrated)
                syncToBothCloudsBestEffort(hydrated)
                return@withContext Result.success(hydrated)
            }
            if (cloudMatches.isNotEmpty()) {
                return@withContext Result.failure(
                    Exception("Ce compte n'a pas encore configuré de question secrète. Connectez-vous d'abord ou ajoutez-la dans Paramètres > Sécurité du compte (ou demandez une réinitialisation à l'administrateur).")
                )
            }
        } else if (localMatches.isNotEmpty()) {
            return@withContext Result.failure(
                Exception("Aucune question secrète configurée sur ce compte. Ajoutez-en une dans les Paramètres après connexion.")
            )
        }

        if (localMatches.isNotEmpty()) {
            return@withContext Result.failure(
                Exception("Ce compte n'a pas encore de question secrète enregistrée.")
            )
        }

        Result.failure(
            Exception(
                if (NetworkHelper.isOnline(context))
                    "Aucun compte trouvé au nom de « $cleanName »."
                else
                    "Compte introuvable hors-ligne. Vérifiez votre connexion Internet."
            )
        )
    }

    suspend fun resetPasswordWithSecretAnswer(
        userId: String,
        secretAnswer: String,
        newPassword: String
    ): Result<UserEntity> = withContext(Dispatchers.IO) {
        val cleanAnswer = secretAnswer.trim()
        val cleanNewPass = newPassword.trim()
        if (cleanAnswer.isBlank()) {
            return@withContext Result.failure(Exception("Veuillez saisir votre réponse secrète."))
        }
        if (cleanNewPass.length < 4) {
            return@withContext Result.failure(Exception("Le nouveau mot de passe doit contenir au moins 4 caractères."))
        }

        val user = userDao.getUserDirect(userId)
            ?: return@withContext Result.failure(Exception("Compte introuvable."))

        val providedHash = hashSecretAnswer(cleanAnswer)
        val newPassHash = hashPassword(cleanNewPass)

        // Verify server-side in Cloudflare D1 first (supports multi-device reset without exposing answer hash!)
        if (NetworkHelper.isOnline(context)) {
            val d1Reset = try {
                com.example.data.remote.CloudflareD1AuthClient.resetPasswordWithSecretAnswer(
                    context = context,
                    userId = userId,
                    secretAnswerHash = providedHash,
                    newPasswordHash = newPassHash
                )
            } catch (_: Throwable) {
                com.example.data.remote.D1AuthResult.Unavailable()
            }
            when (d1Reset) {
                is com.example.data.remote.D1AuthResult.Success -> {
                    val savedUser = d1Reset.data.copy(
                        password = newPassHash,
                        secretAnswerHash = user.secretAnswerHash.ifBlank { providedHash }
                    )
                    userDao.insertUser(savedUser)
                    restoreRestoredStudyStatsIfNeeded(savedUser.id)
                    setCurrentUserId(savedUser.id)
                    try { firebaseService.syncUserToFirestore(savedUser) } catch (_: Throwable) {}
                    com.example.util.UserStatsCloudPersistence.markPendingCloudUserSync(context, savedUser.id, false)
                    return@withContext Result.success(savedUser)
                }
                is com.example.data.remote.D1AuthResult.WrongCredentials -> {
                    return@withContext Result.failure(Exception("Réponse secrète incorrecte. Veuillez réessayer."))
                }
                else -> Unit
            }
        }

        if (user.secretAnswerHash.isBlank()) {
            return@withContext Result.failure(Exception("Aucune question secrète n'est configurée pour ce compte."))
        }
        if (providedHash != user.secretAnswerHash) {
            return@withContext Result.failure(Exception("Réponse secrète incorrecte. Veuillez réessayer."))
        }

        val updatedUser = user.copy(password = newPassHash)

        userDao.updatePassword(updatedUser.id, newPassHash)
        userDao.insertUser(updatedUser)
        setCurrentUserId(updatedUser.id)

        val synced = if (NetworkHelper.isOnline(context)) {
            syncToBothCloudsBestEffort(updatedUser)
        } else {
            false
        }
        com.example.util.UserStatsCloudPersistence.markPendingCloudUserSync(context, updatedUser.id, !synced)

        Result.success(updatedUser)
    }

    suspend fun updateSecretRecovery(
        secretQuestion: String,
        secretAnswer: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val userId = _currentUserId.value ?: return@withContext Result.failure(Exception("Session non active."))
        val cleanQ = secretQuestion.trim()
        val cleanA = secretAnswer.trim()
        if (cleanQ.length < 5) {
            return@withContext Result.failure(Exception("Veuillez choisir ou saisir une question secrète valide."))
        }
        if (cleanA.length < 2) {
            return@withContext Result.failure(Exception("La réponse secrète doit contenir au moins 2 caractères."))
        }

        val answerHash = hashSecretAnswer(cleanA)
        userDao.updateSecretRecovery(userId, cleanQ, answerHash)
        val updated = userDao.getUserDirect(userId)
        val d1Synced = if (NetworkHelper.isOnline(context)) {
            try {
                com.example.data.remote.CloudflareD1AuthClient.updateSecretRecovery(userId, cleanQ, answerHash)
            } catch (_: Throwable) { false }
        } else false
        val fsSynced = if (updated != null && NetworkHelper.isOnline(context)) {
            try { firebaseService.syncUserToFirestore(updated) } catch (_: Throwable) { false }
        } else false
        com.example.util.UserStatsCloudPersistence.markPendingCloudUserSync(context, userId, !(d1Synced || fsSynced))
        Result.success(Unit)
    }

    suspend fun changePassword(
        currentPassword: String,
        newPassword: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val userId = _currentUserId.value
            ?: return@withContext Result.failure(Exception("Session non active."))
        val user = userDao.getUserDirect(userId)
            ?: return@withContext Result.failure(Exception("Compte introuvable."))

        if (user.id == "admin_master_anvil") {
            return@withContext Result.failure(
                Exception("Le mot de passe du compte administrateur principal est géré par le système.")
            )
        }

        val cleanCurrent = currentPassword.trim()
        val cleanNew = newPassword.trim()

        if (user.password.isNotBlank()) {
            if (cleanCurrent.isBlank()) {
                return@withContext Result.failure(Exception("Veuillez saisir votre mot de passe actuel."))
            }
            val currentHash = hashPassword(cleanCurrent)
            val matches = user.password == currentHash || user.password == cleanCurrent
            if (!matches) {
                return@withContext Result.failure(Exception("Le mot de passe actuel est incorrect."))
            }
        }

        if (cleanNew.length < 4) {
            return@withContext Result.failure(
                Exception("Le nouveau mot de passe doit contenir au moins 4 caractères.")
            )
        }

        if (cleanCurrent.isNotBlank() && cleanNew == cleanCurrent) {
            return@withContext Result.failure(
                Exception("Le nouveau mot de passe doit être différent de l'ancien.")
            )
        }

        val newPassHash = hashPassword(cleanNew)
        val updatedUser = user.copy(password = newPassHash)

        userDao.updatePassword(updatedUser.id, newPassHash)
        userDao.insertUser(updatedUser)

        val d1Synced = if (NetworkHelper.isOnline(context)) {
            val d1Res = try {
                com.example.data.remote.CloudflareD1AuthClient.changePassword(
                    userId = updatedUser.id,
                    currentPasswordHash = user.password,
                    currentPasswordPlain = cleanCurrent,
                    newPasswordHash = newPassHash
                )
            } catch (_: Throwable) {
                com.example.data.remote.D1AuthResult.Unavailable()
            }
            if (d1Res is com.example.data.remote.D1AuthResult.Success) true
            else try { com.example.data.remote.CloudflareD1AuthClient.syncUserProfile(context, updatedUser) } catch (_: Throwable) { false }
        } else false
        val fsSynced = if (NetworkHelper.isOnline(context)) {
            try { firebaseService.syncUserToFirestore(updatedUser) } catch (_: Throwable) { false }
        } else false
        com.example.util.UserStatsCloudPersistence.markPendingCloudUserSync(context, updatedUser.id, !(d1Synced || fsSynced))

        Result.success(Unit)
    }

    // -------------------------------------------------------------
    // EMAIL & PASSWORD LOGIN (LOCAL CACHE + FIREBASE CLOUD)
    // -------------------------------------------------------------
    suspend fun signIn(email: String, pass: String): Result<UserEntity> = withContext(Dispatchers.IO) {
        val cleanEmail = email.trim().lowercase()
        val cleanPass = pass.trim()

        if (cleanEmail.isBlank() || cleanPass.isBlank()) {
            return@withContext Result.failure(Exception("Veuillez saisir votre adresse e-mail et mot de passe."))
        }

        // Master Administrator Verification (Secured via exclusive administrator credentials)
        if (checkAdminCredentials(cleanEmail, cleanPass)) {
            val adminUser = UserEntity(
                id = "admin_master_anvil",
                fullName = "Administrateur",
                email = "contact@bibliobf.bf",
                role = "ADMIN",
                gradeLevel = "Enseignant",
                schoolName = "Direction Générale BiblioBF",
                isProfileCompleted = true,
                password = hashPassword(cleanPass)
            )
            userDao.insertUser(adminUser)
            setCurrentUserId(adminUser.id)
            recordFreshAuthSession(adminUser.id, isNewUser = false)
            return@withContext Result.success(adminUser)
        }

        val hashed = hashPassword(cleanPass)

        // 1. Check local DB first (works even offline or on weak 2G/3G networks!)
        val localUser = userDao.getUserByEmail(cleanEmail)
        if (localUser != null) {
            val matches = localUser.password.isBlank() || localUser.password == hashed || localUser.password == cleanPass
            if (matches) {
                val online = NetworkHelper.isOnline(context)
                if (online) {
                    try {
                        firebaseService.ensureFirebaseAuthSession(cleanEmail, cleanPass)
                    } catch (_: Throwable) {}
                }
                val remoteFire = if (online) try { firebaseService.fetchUserFromFirestore(localUser.id) } catch (_: Throwable) { null } else null
                val updatedUser = mergeCloudUserAcademicFields(
                    localUser.copy(password = hashed),
                    remoteFire
                )
                userDao.insertUser(updatedUser)
                restoreRestoredStudyStatsIfNeeded(updatedUser.id)
                setCurrentUserId(updatedUser.id)
                recordFreshAuthSession(updatedUser.id, isNewUser = false)
                if (online) syncToBothCloudsBestEffort(updatedUser)
                return@withContext Result.success(updatedUser)
            } else {
                return@withContext Result.failure(Exception("Mot de passe incorrect pour $cleanEmail."))
            }
        }

        if (!NetworkHelper.isOnline(context)) {
            return@withContext Result.failure(
                Exception("Aucune connexion Internet. Veuillez vous connecter au réseau pour récupérer votre compte.")
            )
        }

        // 2. Check Firestore profile
        val cloudProfile = try { firebaseService.fetchUserFromFirestore(cleanEmail) } catch (_: Throwable) { null }

        if (cloudProfile != null) {
            val matches = cloudProfile.password.isBlank() || cloudProfile.password == hashed || cloudProfile.password == cleanPass
            if (matches) {
                try {
                    firebaseService.ensureFirebaseAuthSession(cleanEmail, cleanPass)
                } catch (_: Throwable) {}
                var localPhotoPath = cloudProfile.profilePhotoUri
                if (!cloudProfile.profilePhotoUri.isNullOrBlank()) {
                    val restored = com.example.util.ProfilePhotoManager.restoreAvatarFromRemote(context, cloudProfile.id, cloudProfile.profilePhotoUri)
                    if (restored != null) {
                        localPhotoPath = restored.absolutePath
                    }
                }
                val userToSave = cloudProfile.copy(
                    password = hashed,
                    profilePhotoUri = localPhotoPath
                )
                userDao.insertUser(userToSave)
                restoreRestoredStudyStatsIfNeeded(userToSave.id)
                setCurrentUserId(userToSave.id)
                recordFreshAuthSession(userToSave.id, isNewUser = false)
                syncToBothCloudsBestEffort(userToSave)
                return@withContext Result.success(userToSave)
            } else {
                return@withContext Result.failure(Exception("Mot de passe incorrect pour $cleanEmail."))
            }
        }

        // 3. Try Firebase Auth directly
        val firebaseResult = firebaseService.signInWithEmail(cleanEmail, cleanPass)
        if (firebaseResult.isSuccess) {
            val fbUser = firebaseResult.getOrNull()
            val uid = fbUser?.uid?.takeIf { it.isNotBlank() } ?: java.util.UUID.randomUUID().toString()

            val newUser = UserEntity(
                id = uid,
                email = cleanEmail,
                fullName = cleanEmail.substringBefore("@").replaceFirstChar { it.uppercase() },
                password = hashed,
                gradeLevel = "3e",
                schoolName = "",
                city = "Ouagadougou",
                seriesOrOption = "Enseignement Général",
                role = "USER",
                isVerified = true,
                isProfileCompleted = false
            )
            userDao.insertUser(newUser)
            setCurrentUserId(uid)
            recordFreshAuthSession(uid, isNewUser = false)
            syncToBothCloudsBestEffort(newUser)
            return@withContext Result.success(newUser)
        }

        Result.failure(Exception("Identifiants incorrects ou compte inexistant pour $cleanEmail."))
    }

    // -------------------------------------------------------------
    // SIGN UP WITH EMAIL (FIREBASE AUTH + FIRESTORE)
    // -------------------------------------------------------------
    suspend fun signUp(
        fullName: String,
        email: String,
        pass: String = "123456"
    ): Result<UserEntity> = withContext(Dispatchers.IO) {
        val cleanEmail = email.trim().lowercase()
        val cleanName = fullName.trim().ifBlank { cleanEmail.substringBefore("@").replaceFirstChar { it.uppercase() } }

        if (!cleanEmail.contains("@")) {
            return@withContext Result.failure(Exception("Veuillez saisir une adresse e-mail valide."))
        }

        // Strict requirement: Active Internet connection
        if (!NetworkHelper.isOnline(context)) {
            return@withContext Result.failure(
                Exception("Aucune connexion Internet. Veuillez vous connecter au réseau pour créer un compte.")
            )
        }

        // Check if exists
        val existingLocal = userDao.getUserByEmail(cleanEmail)
        if (existingLocal != null) {
            return@withContext Result.failure(
                UserAlreadyExistsException(cleanName, "Un compte existe déjà avec l'adresse $cleanEmail. Veuillez vous connecter.")
            )
        }
        val existingCloud = try {
            firebaseService.fetchUserFromFirestore(cleanEmail)
        } catch (_: Throwable) { null }
        if (existingCloud != null) {
            userDao.insertUser(existingCloud)
            return@withContext Result.failure(
                UserAlreadyExistsException(cleanName, "Un compte existe déjà avec l'adresse $cleanEmail. Veuillez vous connecter.")
            )
        }

        // Try Firebase Auth SignUp
        val fbSignUp = firebaseService.signUpWithEmail(cleanEmail, pass)
        val uid = fbSignUp.getOrNull()?.uid?.takeIf { it.isNotBlank() } ?: java.util.UUID.randomUUID().toString()

        val newUser = UserEntity(
            id = uid,
            email = cleanEmail,
            fullName = cleanName,
            password = hashPassword(pass),
            gradeLevel = "3e",
            schoolName = "",
            city = "Ouagadougou",
            seriesOrOption = "Enseignement Général",
            preferredSubjects = "",
            role = "USER",
            isVerified = true,
            isProfileCompleted = false
        )

        // Automatically sync to Firestore Cloud
        val syncSuccess = syncToBothCloudsBestEffort(newUser)
        if (!syncSuccess) {
            return@withContext Result.failure(
                Exception("Aucune connexion Internet. Veuillez vérifier votre connexion réseau et réessayer.")
            )
        }

        userDao.insertUser(newUser)
        setCurrentUserId(uid)
        recordFreshAuthSession(uid, isNewUser = true)

        Result.success(newUser)
    }

    // -------------------------------------------------------------
    // ONBOARDING PROFILE SETUP & USER EDITING
    // -------------------------------------------------------------
    suspend fun skipProfileSetup(): Result<UserEntity> = withContext(Dispatchers.IO) {
        val current = getCurrentUser() ?: return@withContext Result.failure(Exception("Session non active."))
        val updated = current.copy(isProfileCompleted = true)
        userDao.insertUser(updated)
        try {
            syncToBothCloudsBestEffort(updated)
        } catch (e: Exception) {
            e.printStackTrace()
        }
        Result.success(updated)
    }

    suspend fun completeProfile(
        fullName: String,
        gradeLevel: String,
        schoolName: String,
        city: String,
        seriesOrOption: String,
        preferredSubjects: String,
        profilePhotoUri: String? = null
    ): Result<UserEntity> = withContext(Dispatchers.IO) {
        val current = getCurrentUser() ?: return@withContext Result.failure(Exception("Session non active."))

        var persistentPhotoPath = profilePhotoUri ?: current.profilePhotoUri
        if (!profilePhotoUri.isNullOrBlank() && (profilePhotoUri.startsWith("content://") || profilePhotoUri.startsWith("file://"))) {
            try {
                val uri = android.net.Uri.parse(profilePhotoUri)
                val compressedFile = com.example.util.ProfilePhotoManager.saveAndCompressProfilePhoto(context, current.id, uri)
                if (compressedFile != null) {
                    persistentPhotoPath = compressedFile.absolutePath
                }
            } catch (_: Exception) {}
        }

        val updated = current.copy(
            fullName = fullName.trim().ifBlank { current.fullName },
            gradeLevel = gradeLevel,
            schoolName = schoolName.trim(),
            city = city.trim().ifBlank { "Ouagadougou" },
            seriesOrOption = seriesOrOption.trim(),
            preferredSubjects = preferredSubjects.trim(),
            profilePhotoUri = persistentPhotoPath,
            isProfileCompleted = true
        )

        userDao.insertUser(updated)

        // Automatically sync profile and photo to Firestore Cloud
        try {
            if (!persistentPhotoPath.isNullOrBlank()) {
                val f = java.io.File(persistentPhotoPath)
                if (f.exists() && f.length() > 0) {
                    com.example.util.ProfilePhotoManager.syncAvatarToCloud(context, updated, f)
                }
            }
            syncToBothCloudsBestEffort(updated)
        } catch (e: Exception) {
            e.printStackTrace()
        }

        Result.success(updated)
    }

    suspend fun updateProfile(
        fullName: String? = null,
        gradeLevel: String? = null,
        schoolName: String? = null,
        city: String? = null,
        seriesOrOption: String? = null,
        preferredSubjects: String? = null,
        profilePhotoUri: String? = null
    ): Result<UserEntity> = withContext(Dispatchers.IO) {
        val user = getCurrentUser() ?: return@withContext Result.failure(Exception("Non connecté"))

        var persistentPhotoPath = profilePhotoUri ?: user.profilePhotoUri
        if (!profilePhotoUri.isNullOrBlank() && (profilePhotoUri.startsWith("content://") || profilePhotoUri.startsWith("file://"))) {
            try {
                val uri = android.net.Uri.parse(profilePhotoUri)
                val compressedFile = com.example.util.ProfilePhotoManager.saveAndCompressProfilePhoto(context, user.id, uri)
                if (compressedFile != null) {
                    persistentPhotoPath = compressedFile.absolutePath
                }
            } catch (_: Exception) {}
        }

        val updated = user.copy(
            fullName = fullName?.trim() ?: user.fullName,
            gradeLevel = gradeLevel ?: user.gradeLevel,
            schoolName = schoolName?.trim() ?: user.schoolName,
            city = city?.trim() ?: user.city,
            seriesOrOption = seriesOrOption?.trim() ?: user.seriesOrOption,
            preferredSubjects = preferredSubjects?.trim() ?: user.preferredSubjects,
            profilePhotoUri = persistentPhotoPath,
            isProfileCompleted = true
        )
        userDao.insertUser(updated)
        try {
            if (!persistentPhotoPath.isNullOrBlank()) {
                val f = java.io.File(persistentPhotoPath)
                if (f.exists() && f.length() > 0) {
                    com.example.util.ProfilePhotoManager.syncAvatarToCloud(context, updated, f)
                }
            }
            syncToBothCloudsBestEffort(updated)
        } catch (e: Exception) {
            e.printStackTrace()
        }
        Result.success(updated)
    }

    suspend fun updateStudyGoals(goalPagesPerWeek: Int, subjects: String) = withContext(Dispatchers.IO) {
        val id = _currentUserId.value ?: return@withContext
        userDao.updateStudyGoals(id, subjects, goalPagesPerWeek)
        val user = userDao.getUserDirect(id)
        if (user != null) {
            try {
                syncToBothCloudsBestEffort(user)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    suspend fun updateFullProfile(
        fullName: String,
        gradeLevel: String,
        schoolName: String,
        city: String,
        seriesOrOption: String,
        preferredSubjects: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val userId = _currentUserId.value ?: return@withContext Result.failure(Exception("Non connecté"))
        userDao.updateFullProfile(
            userId = userId,
            name = fullName.trim(),
            grade = gradeLevel,
            school = schoolName.trim(),
            city = city.trim(),
            series = seriesOrOption.trim(),
            preferredSubjects = preferredSubjects.trim()
        )
        val user = userDao.getUserDirect(userId)
        if (user != null) {
            try {
                syncToBothCloudsBestEffort(user)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        Result.success(Unit)
    }

    suspend fun updateGradeLevel(newGrade: String, explicitSeries: String? = null) {
        val id = _currentUserId.value ?: return
        val detectedSeries = explicitSeries ?: when {
            newGrade.contains("F1", ignoreCase = true) -> "Série F1 (Génie Mécanique / Construction)"
            newGrade.contains("F2", ignoreCase = true) -> "Série F2 (Électronique)"
            newGrade.contains("F3", ignoreCase = true) -> "Série F3 (Électrotechnique / Énergie)"
            newGrade.contains("F4", ignoreCase = true) -> "Série F4 (Génie Civil / Bâtiment)"
            newGrade.contains("G1", ignoreCase = true) -> "Série G1 (Secrétariat & Bureautique)"
            newGrade.contains("G2", ignoreCase = true) -> "Série G2 (Comptabilité & Gestion)"
            newGrade.contains("Technique", ignoreCase = true) -> "Enseignement Technique"
            newGrade.contains("Pro", ignoreCase = true) -> "Enseignement Professionnel"
            newGrade.contains("BEP", ignoreCase = true) -> "BEP"
            newGrade.contains("CAP", ignoreCase = true) -> "CAP"
            newGrade.endsWith("A", ignoreCase = true) || newGrade.contains("Série A", ignoreCase = true) -> "Série A (Littéraire)"
            newGrade.endsWith("D", ignoreCase = true) || newGrade.contains("Série D", ignoreCase = true) -> "Série D (Scientifique)"
            newGrade.endsWith("C", ignoreCase = true) || newGrade.contains("Série C", ignoreCase = true) -> "Série C (Maths/Physique)"
            newGrade in listOf("6e", "5e", "4e", "3e") -> "Enseignement Général"
            else -> "Enseignement Général"
        }
        userDao.updateGradeAndSeries(id, newGrade, detectedSeries)
        val user = userDao.getUserDirect(id)
        if (user != null) {
            try {
                syncToBothCloudsBestEffort(user)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    suspend fun updateProfilePhoto(photoUriOrPath: String?) = withContext(Dispatchers.IO) {
        val id = _currentUserId.value ?: return@withContext
        val currentUser = userDao.getUserDirect(id) ?: return@withContext

        var persistentPath = photoUriOrPath
        if (!photoUriOrPath.isNullOrBlank()) {
            if (photoUriOrPath.startsWith("content://") || photoUriOrPath.startsWith("file://")) {
                try {
                    val uri = android.net.Uri.parse(photoUriOrPath)
                    val compressedFile = com.example.util.ProfilePhotoManager.saveAndCompressProfilePhoto(context, id, uri)
                    if (compressedFile != null) {
                        persistentPath = compressedFile.absolutePath
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }

        userDao.updateProfilePhoto(id, persistentPath)
        val user = userDao.getUserDirect(id)
        if (user != null) {
            if (!persistentPath.isNullOrBlank()) {
                val f = java.io.File(persistentPath)
                if (f.exists() && f.length() > 0) {
                    com.example.util.ProfilePhotoManager.syncAvatarToCloud(context, user, f)
                }
            }
            try {
                if (persistentPath.isNullOrBlank()) {
                    com.example.data.remote.CloudflareD1AuthClient.syncUserProfile(
                        context = context,
                        user = user,
                        clearPhoto = true
                    )
                    firebaseService.syncUserToFirestore(user)
                } else {
                    syncToBothCloudsBestEffort(user)
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    suspend fun syncOfflineProfilePhoto() = withContext(Dispatchers.IO) {
        val id = _currentUserId.value ?: return@withContext
        val user = userDao.getUserDirect(id) ?: return@withContext
        val photo = user.profilePhotoUri
        if (!photo.isNullOrBlank()) {
            val f = java.io.File(photo)
            if (f.exists() && f.length() > 0) {
                com.example.util.ProfilePhotoManager.syncAvatarToCloud(context, user, f)
            }
        }
    }

    suspend fun updateFullName(name: String) {
        val id = _currentUserId.value ?: return
        userDao.updateFullName(id, name)
        val user = userDao.getUserDirect(id)
        if (user != null) {
            try {
                syncToBothCloudsBestEffort(user)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    fun signOut() {
        com.example.util.NotificationManagerHelper.clearAdminNotifications(context)
        setCurrentUserId(null)
        firebaseService.signOut()
    }

    suspend fun deleteAccount(): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val userId = _currentUserId.value ?: return@withContext Result.failure(Exception("Non connecté"))
            val user = userDao.getUserDirect(userId)

            // 1. Delete from Cloudflare D1, Firestore & Firebase Auth
            try {
                com.example.data.remote.CloudflareD1AuthClient.deleteUser(userId)
            } catch (_: Throwable) {}
            try {
                firebaseService.deleteUserFromFirestore(userId)
            } catch (e: Exception) {
                android.util.Log.w("AuthRepository", "Remote deleteUser Firestore error: ${e.message}")
            }
            try {
                firebaseService.deleteCurrentAuthUser()
            } catch (e: Exception) {
                android.util.Log.w("AuthRepository", "Remote deleteCurrentAuthUser error: ${e.message}")
            }

            // 2. Delete local user database entry
            userDao.deleteUserById(userId)

            // 3. Clear profile photo file if any
            if (user != null && !user.profilePhotoUri.isNullOrBlank()) {
                try {
                    val file = java.io.File(user.profilePhotoUri)
                    if (file.exists()) file.delete()
                } catch (_: Exception) {}
            }

            // 4. Reset prefs and sign out
            signOut()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

