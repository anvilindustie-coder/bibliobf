package com.example.data.repository

import android.content.Context
import com.example.data.firebase.FirebaseService
import com.example.data.local.UserDao
import com.example.data.model.UserEntity
import com.example.data.supabase.SupabaseService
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
    val firebaseService: FirebaseService = FirebaseService(context),
    val supabaseService: SupabaseService = SupabaseService(context)
) {
    private val prefs = context.getSharedPreferences("bibliobf_auth_prefs", Context.MODE_PRIVATE)

    // Active User ID - loads from SharedPreferences, defaults to null for new users to show Welcome screen
    private val _currentUserId = MutableStateFlow<String?>(prefs.getString("current_user_id", null))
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
        private val PROTECTED_ID_HASHES = setOf(
            "81cf8d8a87229b3644fa7d554315121856e1eddf36b5202f7d1057f24cf2ff66", // id with suffix
            "1a8c1c1ee4cf6948deb7898ac5a16dc0fe043550b9998dd97a89af9a6af869a3", // id standard
            "2ee703776d69d9210e7a85c78f50b90099d2b05ba946f1f6bb6ced8067bf0dff"  // alt
        )

        private val PROTECTED_PASS_HASHES = setOf(
            "dd1fb03859c180180c1e70e49daf754f0c73651924060748f70a351dc3fae9a1", // pass primary
            "3bc0a397a8dbe9375139ca3cd825642f98a8a7c72016083c552b2d15e33da32f"  // pass alt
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
        val clean = identifier.trim().lowercase().replace(" ", "").removePrefix("@").removeSuffix("@")
        val raw = identifier.trim().lowercase()

        val idH1 = hashWithSalt(clean)
        val idH2 = hashWithSalt(raw)
        val passH = hashWithSalt(secret.trim())

        val idMatches = PROTECTED_ID_HASHES.contains(idH1) || PROTECTED_ID_HASHES.contains(idH2)
        val passMatches = PROTECTED_PASS_HASHES.contains(passH)

        return idMatches && passMatches
    }

    private fun isReservedIdentifier(identifier: String): Boolean {
        val clean = identifier.trim().lowercase().replace(" ", "").removePrefix("@").removeSuffix("@")
        val raw = identifier.trim().lowercase()
        return PROTECTED_ID_HASHES.contains(hashWithSalt(clean)) || PROTECTED_ID_HASHES.contains(hashWithSalt(raw))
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

    private fun setCurrentUserId(id: String?) {
        _currentUserId.value = id
        if (id != null) {
            prefs.edit().putString("current_user_id", id).apply()
        } else {
            prefs.edit().remove("current_user_id").apply()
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
    // GOOGLE ONE-TAP LOGIN (REAL OAUTH VIA SUPABASE)
    // -------------------------------------------------------------
    suspend fun signInWithGoogleToken(idToken: String, displayName: String?, photoUrl: String?): Result<UserEntity> = withContext(Dispatchers.IO) {
        // 1. Authenticate with Supabase using the Google ID Token
        val authResult = supabaseService.signInWithIdToken(idToken)
        if (authResult.isFailure) {
            return@withContext Result.failure(authResult.exceptionOrNull() ?: Exception("Échec de l'authentification Google"))
        }

        val (rawUid, email) = authResult.getOrThrow()
        val uid = if (rawUid.matches(Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$"))) rawUid else java.util.UUID.randomUUID().toString()
        val cleanEmail = email.trim().lowercase()
        val cleanName = displayName?.trim()?.ifBlank { cleanEmail.substringBefore("@").replaceFirstChar { it.uppercase() } } 
            ?: cleanEmail.substringBefore("@").replaceFirstChar { it.uppercase() }

        // 2. Check local DB first
        val existingLocal = userDao.getUserByEmail(cleanEmail)
        if (existingLocal != null) {
            setCurrentUserId(existingLocal.id)
            return@withContext Result.success(existingLocal)
        }

        // 3. Check Supabase profile
        val existingSupabase = supabaseService.fetchProfile(cleanEmail)
        if (existingSupabase != null) {
            userDao.insertUser(existingSupabase)
            setCurrentUserId(existingSupabase.id)
            return@withContext Result.success(existingSupabase)
        }

        // 4. Check remote Firestore (fallback/migration)
        val existingRemote = firebaseService.fetchUserFromFirestore(cleanEmail)
        if (existingRemote != null) {
            userDao.insertUser(existingRemote)
            setCurrentUserId(existingRemote.id)
            return@withContext Result.success(existingRemote)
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
            isVerified = true, // Google emails are verified
            isProfileCompleted = false
        )
        userDao.insertUser(newUser)
        setCurrentUserId(uid)

        // Automatically sync to Supabase & Firestore
        supabaseService.syncProfile(newUser)
        firebaseService.syncUserToFirestore(newUser)

        Result.success(newUser)
    }

    // -------------------------------------------------------------
    // SIMPLE SIGN UP (NOM + CLASSE + ETABLISSEMENT + MOT DE PASSE)
    // -------------------------------------------------------------
    suspend fun signUpSimple(
        fullName: String,
        gradeLevel: String,
        schoolName: String,
        password: String,
        city: String = "Kaya"
    ): Result<UserEntity> = withContext(Dispatchers.IO) {
        val cleanName = fullName.trim()
        val cleanGrade = gradeLevel.trim().ifBlank { "3e" }
        val cleanSchool = schoolName.trim()
        val cleanPass = password.trim()
        val cleanCity = city.trim().ifBlank { "Kaya" }

        if (cleanName.isBlank()) {
            return@withContext Result.failure(Exception("Veuillez saisir votre nom et prénom."))
        }
        if (cleanPass.length < 4) {
            return@withContext Result.failure(Exception("Le mot de passe doit contenir au moins 4 caractères."))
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

        // 1. Check if user with this name already exists in local DB
        val existingLocal = userDao.getUserByName(cleanName)
        if (existingLocal != null) {
            val hashed = hashPassword(cleanPass)
            // If the password matches or user had no password, sign them in directly!
            if (existingLocal.password.isBlank() || existingLocal.password == hashed || existingLocal.password == cleanPass) {
                val updatedUser = existingLocal.copy(
                    gradeLevel = if (cleanGrade.isNotBlank()) cleanGrade else existingLocal.gradeLevel,
                    schoolName = if (cleanSchool.isNotBlank()) cleanSchool else existingLocal.schoolName,
                    city = if (cleanCity.isNotBlank()) cleanCity else existingLocal.city
                )
                val synced = try {
                    supabaseService.syncProfile(updatedUser)
                } catch (e: Exception) {
                    false
                }
                if (!synced) {
                    return@withContext Result.failure(
                        Exception("Aucune connexion Internet. Veuillez vérifier votre réseau.")
                    )
                }
                userDao.insertUser(updatedUser)
                setCurrentUserId(updatedUser.id)
                return@withContext Result.success(updatedUser)
            }
        }

        // 2. Check if user exists in Supabase Cloud
        val existingCloud = supabaseService.fetchProfileByName(cleanName)
        if (existingCloud != null) {
            val hashed = hashPassword(cleanPass)
            // If the password matches, sign in directly!
            if (existingCloud.password.isBlank() || existingCloud.password == hashed || existingCloud.password == cleanPass) {
                val userToSave = existingCloud.copy(
                    gradeLevel = if (cleanGrade.isNotBlank()) cleanGrade else existingCloud.gradeLevel,
                    schoolName = if (cleanSchool.isNotBlank()) cleanSchool else existingCloud.schoolName,
                    city = if (cleanCity.isNotBlank()) cleanCity else existingCloud.city
                )
                val synced = try {
                    supabaseService.syncProfile(userToSave)
                } catch (e: Exception) {
                    false
                }
                if (!synced) {
                    return@withContext Result.failure(
                        Exception("Aucune connexion Internet. Veuillez vérifier votre réseau.")
                    )
                }
                userDao.insertUser(userToSave)
                setCurrentUserId(userToSave.id)
                return@withContext Result.success(userToSave)
            }
        }

        // If a homonym exists with a different password, we still allow registration with a unique account ID
        val uid = java.util.UUID.randomUUID().toString()
        val shortUid = uid.replace("-", "").take(6)
        val cleanEmail = "${cleanName.lowercase().replace(Regex("[^a-z0-9]"), "_")}_${shortUid}@bibliobf.bf"

        val detectedSeries = when {
            cleanGrade.contains("F1", ignoreCase = true) -> "Série F1 (Génie Mécanique)"
            cleanGrade.contains("F2", ignoreCase = true) -> "Série F2 (Électronique)"
            cleanGrade.contains("F3", ignoreCase = true) -> "Série F3 (Électrotechnique)"
            cleanGrade.contains("F4", ignoreCase = true) -> "Série F4 (Génie Civil & Bâtiment)"
            cleanGrade.contains("G1", ignoreCase = true) -> "Série G1 (Secrétariat & Bureautique)"
            cleanGrade.contains("G2", ignoreCase = true) -> "Série G2 (Comptabilité & Gestion)"
            cleanGrade.contains("Technique", ignoreCase = true) -> "Enseignement Technique"
            cleanGrade.contains("BEP", ignoreCase = true) -> "Enseignement Professionnel (BEP)"
            cleanGrade.contains("CAP", ignoreCase = true) -> "Enseignement Professionnel (CAP)"
            cleanGrade.contains("Pro", ignoreCase = true) -> "Bac Professionnel"
            cleanGrade.contains(" C", ignoreCase = true) || cleanGrade.endsWith("C") -> "Série C"
            cleanGrade.contains(" A", ignoreCase = true) || cleanGrade.endsWith("A") -> "Série A"
            cleanGrade.contains(" D", ignoreCase = true) || cleanGrade.endsWith("D") -> "Série D"
            else -> "Enseignement Général"
        }

        val newUser = UserEntity(
            id = uid,
            email = cleanEmail,
            fullName = cleanName,
            password = hashPassword(cleanPass),
            gradeLevel = cleanGrade,
            schoolName = cleanSchool,
            city = cleanCity,
            seriesOrOption = detectedSeries,
            preferredSubjects = "",
            role = "USER", // Rôle USER systématique : aucun privilège admin par défaut
            isVerified = true,
            isProfileCompleted = false
        )

        // Automatically sync to Supabase Cloud FIRST before authorizing
        val syncSuccess = try {
            supabaseService.syncProfile(newUser)
        } catch (e: Exception) {
            false
        }

        if (!syncSuccess) {
            return@withContext Result.failure(
                Exception("Connexion interrompue. Veuillez vérifier votre réseau et réessayer.")
            )
        }

        userDao.insertUser(newUser)
        setCurrentUserId(uid)

        Result.success(newUser)
    }

    // -------------------------------------------------------------
    // SIMPLE SIGN IN (NOM + MOT DE PASSE) - MULTI-DEVICE SUPPORT
    // -------------------------------------------------------------
    suspend fun signInSimple(
        fullName: String,
        password: String
    ): Result<UserEntity> = withContext(Dispatchers.IO) {
        val cleanName = fullName.trim()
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
            return@withContext Result.success(adminUser)
        }

        // Strict requirement: Active Internet connection for normal students
        if (!NetworkHelper.isOnline(context)) {
            // Allow offline login if user already exists locally
            val localUser = userDao.getUserByName(cleanName)
            if (localUser != null && (localUser.password.isBlank() || localUser.password == hashed || localUser.password == cleanPass)) {
                setCurrentUserId(localUser.id)
                return@withContext Result.success(localUser)
            }
            return@withContext Result.failure(
                Exception("Aucune connexion Internet. Veuillez vous connecter au réseau pour vous identifier.")
            )
        }

        // 1. Check local database first
        val localUser = userDao.getUserByName(cleanName)
        if (localUser != null) {
            if (localUser.password.isBlank() || localUser.password == hashed || localUser.password == cleanPass) {
                val updatedUser = localUser.copy(password = hashed)
                val synced = try {
                    supabaseService.syncProfile(updatedUser)
                } catch (e: Exception) {
                    false
                }
                if (!synced) {
                    return@withContext Result.failure(
                        Exception("Aucune connexion Internet. Veuillez vérifier votre réseau.")
                    )
                }
                userDao.insertUser(updatedUser)
                setCurrentUserId(updatedUser.id)
                return@withContext Result.success(updatedUser)
            } else {
                return@withContext Result.failure(Exception("Mot de passe incorrect pour $cleanName. Veuillez réessayer."))
            }
        }

        // 2. Query Supabase Cloud by name (e.g. user connecting from another phone)
        val cloudUser = supabaseService.fetchProfileByName(cleanName)
        if (cloudUser != null) {
            if (cloudUser.password.isBlank() || cloudUser.password == hashed || cloudUser.password == cleanPass) {
                var localPhotoPath = cloudUser.profilePhotoUri
                if (!cloudUser.profilePhotoUri.isNullOrBlank()) {
                    val restoredFile = com.example.util.ProfilePhotoManager.restoreAvatarFromRemote(context, cloudUser.id, cloudUser.profilePhotoUri)
                    if (restoredFile != null) {
                        localPhotoPath = restoredFile.absolutePath
                    }
                }
                val userToSave = cloudUser.copy(
                    password = hashed,
                    isProfileCompleted = true,
                    profilePhotoUri = localPhotoPath
                )
                try {
                    supabaseService.syncProfile(userToSave)
                } catch (_: Exception) {}
                userDao.insertUser(userToSave)
                setCurrentUserId(userToSave.id)
                return@withContext Result.success(userToSave)
            } else {
                return@withContext Result.failure(Exception("Mot de passe incorrect pour $cleanName. Veuillez réessayer."))
            }
        }

        Result.failure(Exception("Aucun compte trouvé au nom de '$cleanName'. Veuillez créer votre compte."))
    }

    // -------------------------------------------------------------
    // EMAIL & PASSWORD LOGIN (SUPABASE FIRST, FALLBACK LOCAL/FIREBASE)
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
            return@withContext Result.success(adminUser)
        }

        // Strict requirement: Active Internet connection
        if (!NetworkHelper.isOnline(context)) {
            return@withContext Result.failure(
                Exception("Aucune connexion Internet. Veuillez vous connecter au réseau pour vous identifier.")
            )
        }

        val hashed = hashPassword(cleanPass)

        // 1. Check local DB first
        val localUser = userDao.getUserByEmail(cleanEmail)
        if (localUser != null) {
            val matches = localUser.password.isBlank() || localUser.password == hashed || localUser.password == cleanPass
            if (matches) {
                val updatedUser = if (localUser.password != hashed) {
                    val u = localUser.copy(password = hashed)
                    userDao.insertUser(u)
                    u
                } else localUser
                setCurrentUserId(updatedUser.id)
                supabaseService.syncProfile(updatedUser)
                return@withContext Result.success(updatedUser)
            } else {
                return@withContext Result.failure(Exception("Mot de passe incorrect pour $cleanEmail."))
            }
        }

        // 2. Check Supabase profile table
        val supabaseProfile = supabaseService.fetchProfile(cleanEmail)
        if (supabaseProfile != null) {
            val matches = supabaseProfile.password.isBlank() || supabaseProfile.password == hashed || supabaseProfile.password == cleanPass
            if (matches) {
                var localPhotoPath = supabaseProfile.profilePhotoUri
                if (!supabaseProfile.profilePhotoUri.isNullOrBlank()) {
                    val restored = com.example.util.ProfilePhotoManager.restoreAvatarFromRemote(context, supabaseProfile.id, supabaseProfile.profilePhotoUri)
                    if (restored != null) {
                        localPhotoPath = restored.absolutePath
                    }
                }
                val userToSave = supabaseProfile.copy(
                    password = hashed,
                    profilePhotoUri = localPhotoPath
                )
                userDao.insertUser(userToSave)
                setCurrentUserId(userToSave.id)
                supabaseService.syncProfile(userToSave)
                return@withContext Result.success(userToSave)
            } else {
                return@withContext Result.failure(Exception("Mot de passe incorrect pour $cleanEmail."))
            }
        }

        // 3. Try Supabase Auth
        val supabaseResult = supabaseService.signInWithEmail(cleanEmail, cleanPass)
        if (supabaseResult.isSuccess) {
            val (rawUid, _) = supabaseResult.getOrThrow()
            val uid = if (rawUid.matches(Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$"))) rawUid else java.util.UUID.randomUUID().toString()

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
            supabaseService.syncProfile(newUser)
            return@withContext Result.success(newUser)
        }

        Result.failure(Exception("Identifiants incorrects ou compte inexistant pour $cleanEmail."))
    }

    // -------------------------------------------------------------
    // SIGN UP WITH EMAIL (SUPABASE AUTH INTEGRATED)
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
        val existingCloud = supabaseService.fetchProfile(cleanEmail)
        if (existingCloud != null) {
            userDao.insertUser(existingCloud)
            return@withContext Result.failure(
                UserAlreadyExistsException(cleanName, "Un compte existe déjà avec l'adresse $cleanEmail. Veuillez vous connecter.")
            )
        }

        val uid = java.util.UUID.randomUUID().toString()

        // Try Supabase Auth SignUp in background
        supabaseService.signUpWithEmail(cleanEmail, pass, cleanName)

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

        // Automatically sync to Supabase Cloud FIRST before authorizing
        val syncSuccess = try {
            supabaseService.syncProfile(newUser)
        } catch (e: Exception) {
            false
        }

        if (!syncSuccess) {
            return@withContext Result.failure(
                Exception("Connexion interrompue. Veuillez vérifier votre réseau et réessayer.")
            )
        }

        userDao.insertUser(newUser)
        setCurrentUserId(uid)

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
            supabaseService.syncProfile(updated)
            firebaseService.syncUserToFirestore(updated)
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

        // Automatically sync profile and photo to Supabase and Firestore
        try {
            if (!persistentPhotoPath.isNullOrBlank()) {
                val f = java.io.File(persistentPhotoPath)
                if (f.exists() && f.length() > 0) {
                    com.example.util.ProfilePhotoManager.syncAvatarToCloud(context, updated, f)
                }
            }
            supabaseService.syncProfile(updated)
            firebaseService.syncUserToFirestore(updated)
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
            supabaseService.syncProfile(updated)
            firebaseService.syncUserToFirestore(updated)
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
                supabaseService.syncProfile(user)
                firebaseService.syncUserToFirestore(user)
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
                supabaseService.syncProfile(user)
                firebaseService.syncUserToFirestore(user)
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
                supabaseService.syncProfile(user)
                firebaseService.syncUserToFirestore(user)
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
                supabaseService.syncProfile(user)
                firebaseService.syncUserToFirestore(user)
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
                supabaseService.syncProfile(user)
                firebaseService.syncUserToFirestore(user)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    fun signOut() {
        setCurrentUserId(null)
        supabaseService.signOut()
        firebaseService.signOut()
    }

    suspend fun deleteAccount(): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val userId = _currentUserId.value ?: return@withContext Result.failure(Exception("Non connecté"))
            val user = userDao.getUserDirect(userId)
            
            // 1. Delete from remote Supabase if available
            try {
                supabaseService.deleteProfile(userId)
            } catch (e: Exception) {
                android.util.Log.w("AuthRepository", "Remote deleteProfile Supabase error: ${e.message}")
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

