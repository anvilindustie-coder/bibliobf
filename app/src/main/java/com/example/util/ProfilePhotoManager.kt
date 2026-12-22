package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import android.net.Uri
import android.util.Base64
import android.util.Log
import com.example.data.firebase.FirebaseService
import com.example.data.local.BibliobfDatabase
import com.example.data.model.UserEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.concurrent.TimeUnit
import kotlin.math.max

/**
 * Gestionnaire ultra-optimisé et résilient de la photo de profil pour Biblio BF.
 * - Compresse les photos en miniatures ultra-légères (~15-25 Ko, 220x220 px max)
 *   pour ne jamais saturer le stockage et assurer un chargement instantané.
 * - Persiste la photo localement dans les fichiers internes privés de l'application
 *   (accessible hors-ligne, persiste même après fermeture ou redémarrage du téléphone).
 * - Synchronise automatiquement avec Firebase Storage et Cloud Firestore dès que la connexion est disponible.
 * - Permet aux administrateurs de voir les photos réelles directement en base de données.
 * - Permet la restauration immédiate de la photo lors de la connexion sur un autre téléphone.
 */
object ProfilePhotoManager {
    private const val TAG = "ProfilePhotoManager"
    private const val TARGET_MAX_DIMENSION = 220 // Miniature compacte 220x220 max
    private const val JPEG_QUALITY = 78

    private val httpClient = OkHttpClient.Builder()
        .dns(NetworkHelper.ipv4FirstDns)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    /**
     * Reçoit un Uri (provenant du sélecteur de photos système) et compresse l'image
     * en une miniature ultra-légère dans le dossier privé de l'app.
     * @return Le fichier local persistant.
     */
    suspend fun saveAndCompressProfilePhoto(
        context: Context,
        userId: String,
        sourceUri: Uri
    ): File? = withContext(Dispatchers.IO) {
        try {
            val avatarsDir = File(context.filesDir, "avatars").apply {
                if (!exists()) mkdirs()
            }
            val cleanUserId = sanitizeUserId(userId)
            val destinationFile = File(avatarsDir, "avatar_${cleanUserId}.jpg")

            // 1. Lire les dimensions originales sans charger toute l'image en mémoire
            var inputStream: InputStream? = context.contentResolver.openInputStream(sourceUri)
            val options = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            BitmapFactory.decodeStream(inputStream, null, options)
            inputStream?.close()

            if (options.outWidth <= 0 || options.outHeight <= 0) {
                Log.e(TAG, "Impossible de décoder les dimensions de l'image source : $sourceUri")
                return@withContext null
            }

            // 2. Calculer le sampleSize pour réduire la consommation RAM
            val maxOriginal = max(options.outWidth, options.outHeight)
            var sampleSize = 1
            while (maxOriginal / (sampleSize * 2) >= TARGET_MAX_DIMENSION) {
                sampleSize *= 2
            }

            // 3. Charger le bitmap réduit
            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.RGB_565 // Économie de mémoire supplémentaire
            }
            inputStream = context.contentResolver.openInputStream(sourceUri)
            val loadedBitmap = BitmapFactory.decodeStream(inputStream, null, decodeOptions)
            inputStream?.close()

            if (loadedBitmap == null) {
                Log.e(TAG, "BitmapFactory a renvoyé null pour $sourceUri")
                return@withContext null
            }

            var currentBitmap: Bitmap = loadedBitmap

            // 4. Correction de l'orientation EXIF si nécessaire
            try {
                context.contentResolver.openInputStream(sourceUri)?.use { exifStream ->
                    val exif = ExifInterface(exifStream)
                    val orientation = exif.getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                    val matrix = Matrix()
                    when (orientation) {
                        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                    }
                    if (!matrix.isIdentity) {
                        val rotated = Bitmap.createBitmap(currentBitmap, 0, 0, currentBitmap.width, currentBitmap.height, matrix, true)
                        if (rotated != currentBitmap) {
                            currentBitmap.recycle()
                            currentBitmap = rotated
                        }
                    }
                }
            } catch (_: Throwable) {}

            // 5. Redimensionner exactement à la taille cible (carré centré)
            val dimension = TARGET_MAX_DIMENSION
            val minSide = kotlin.math.min(currentBitmap.width, currentBitmap.height)
            val cropX = (currentBitmap.width - minSide) / 2
            val cropY = (currentBitmap.height - minSide) / 2
            val squared = Bitmap.createBitmap(currentBitmap, cropX, cropY, minSide, minSide)
            if (squared != currentBitmap) {
                currentBitmap.recycle()
            }

            val finalScaled = Bitmap.createScaledBitmap(squared, dimension, dimension, true)
            if (finalScaled != squared) {
                squared.recycle()
            }

            // 6. Sauvegarder dans le fichier interne en JPEG compact
            FileOutputStream(destinationFile).use { out ->
                finalScaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                out.flush()
            }
            finalScaled.recycle()

            Log.d(TAG, "Photo de profil compressée et stockée : ${destinationFile.absolutePath} (${destinationFile.length() / 1024} Ko)")
            destinationFile
        } catch (e: Exception) {
            Log.e(TAG, "Erreur compression photo de profil : ${e.message}", e)
            null
        }
    }

    /**
     * Envoie la miniature compressée vers Firebase Storage et Cloud Firestore.
     * Enregistre l'URL de téléchargement Firebase ou la chaîne Base64 dans `bibliobf_users.photoUrl`
     * de sorte que l'administrateur puisse voir la photo directement dans la base de données.
     */
    suspend fun syncAvatarToCloud(
        context: Context,
        user: UserEntity,
        avatarFile: File
    ): String? = withContext(Dispatchers.IO) {
        if (!avatarFile.exists() || avatarFile.length() == 0L) return@withContext null

        try {
            val bytes = avatarFile.readBytes()
            val base64Thumbnail = "data:image/jpeg;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)

            val firebase = FirebaseService(context)
            var publicUrl: String? = null

            // 1. Tenter un téléversement direct vers Firebase Storage
            try {
                publicUrl = firebase.uploadAvatarImage(user.id, bytes).getOrNull()
            } catch (e: Exception) {
                Log.d(TAG, "Firebase Storage upload non disponible, fallback vers Data URI : ${e.message}")
            }

            // Si le storage est accessible, utiliser l'URL Firebase, sinon utiliser la chaîne Base64 compacte (~18 Ko)
            val avatarPayload = publicUrl ?: base64Thumbnail

            // 2. Mettre à jour Cloudflare D1 (source principale) puis Firestore (best-effort)
            val updatedWithAvatar = user.copy(profilePhotoUri = avatarPayload)
            try {
                com.example.data.remote.CloudflareD1AuthClient.syncUserProfile(context, updatedWithAvatar)
            } catch (e: Exception) {
                Log.w(TAG, "Erreur sync D1 avatar : ${e.message}")
            }
            try {
                firebase.syncUserToFirestore(updatedWithAvatar)
            } catch (e: Exception) {
                Log.w(TAG, "Erreur sync Firebase avatar : ${e.message}")
            }

            // 3. Mettre à jour la base locale Room en conservant le chemin de fichier local ultra-rapide
            val db = BibliobfDatabase.getInstance(context)
            db.userDao().updateProfilePhoto(user.id, avatarFile.absolutePath)

            Log.d(TAG, "Avatar synchronisé sur le cloud avec succès pour ${user.fullName}")
            avatarPayload
        } catch (e: Exception) {
            Log.e(TAG, "Erreur syncAvatarToCloud : ${e.message}", e)
            null
        }
    }

    /**
     * Télécharge ou décode un avatar distant (provenant de Firebase Storage / Firestore)
     * et l'enregistre sur le disque local de l'appareil pour un affichage hors-ligne.
     */
    suspend fun restoreAvatarFromRemote(
        context: Context,
        userId: String,
        remoteAvatar: String?
    ): File? = withContext(Dispatchers.IO) {
        if (remoteAvatar.isNullOrBlank()) return@withContext null

        try {
            val avatarsDir = File(context.filesDir, "avatars").apply {
                if (!exists()) mkdirs()
            }
            val cleanId = sanitizeUserId(userId)
            val destinationFile = File(avatarsDir, "avatar_${cleanId}.jpg")

            if (remoteAvatar.startsWith("data:image")) {
                // Décodage Base64
                val base64Data = remoteAvatar.substringAfter("base64,")
                val decodedBytes = Base64.decode(base64Data, Base64.DEFAULT)
                destinationFile.writeBytes(decodedBytes)
                Log.d(TAG, "Avatar restauré depuis Base64 (${decodedBytes.size / 1024} Ko)")
                return@withContext destinationFile
            } else if (remoteAvatar.startsWith(FirebaseService.FIRESTORE_FILE_PREFIX, ignoreCase = true)) {
                val bytes = FirebaseService(context).downloadStorageBytes(remoteAvatar)
                if (bytes != null && bytes.isNotEmpty()) {
                    destinationFile.writeBytes(bytes)
                    Log.d(TAG, "Avatar restauré depuis Firestore chunks (${bytes.size / 1024} Ko)")
                    return@withContext destinationFile
                }
            } else if (remoteAvatar.startsWith("http://") || remoteAvatar.startsWith("https://")) {
                // Téléchargement distant
                val request = Request.Builder().url(remoteAvatar).build()
                httpClient.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val bytes = response.body?.bytes()
                        if (bytes != null && bytes.isNotEmpty()) {
                            destinationFile.writeBytes(bytes)
                            Log.d(TAG, "Avatar téléchargé depuis URL (${bytes.size / 1024} Ko)")
                            return@withContext destinationFile
                        }
                    }
                }
            } else if (remoteAvatar.startsWith("/")) {
                val existingFile = File(remoteAvatar)
                if (existingFile.exists() && existingFile.length() > 0) {
                    return@withContext existingFile
                }
            }
            null
        } catch (e: Exception) {
            Log.e(TAG, "Erreur restauration avatar distant : ${e.message}")
            null
        }
    }

    /**
     * Renvoie le fichier local existant pour un utilisateur s'il existe.
     */
    fun getLocalAvatarFile(context: Context, userId: String): File? {
        val cleanId = sanitizeUserId(userId)
        val file = File(File(context.filesDir, "avatars"), "avatar_${cleanId}.jpg")
        return if (file.exists() && file.length() > 0) file else null
    }

    private fun sanitizeUserId(userId: String): String {
        return userId.replace("[^a-zA-Z0-9_-]".toRegex(), "_")
    }
}
