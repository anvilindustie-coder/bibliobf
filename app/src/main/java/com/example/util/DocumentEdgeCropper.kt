package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.Rect
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import kotlin.math.max
import kotlin.math.min

/**
 * Utilitaire pour détecter automatiquement les contours d'une feuille de document
 * (page de cours, épreuve d'examen, exercice) et recadrer l'image pour ne garder
 * que le document, en éliminant les bordures de table ou l'arrière-plan.
 */
object DocumentEdgeCropper {

    /**
     * Détecte les bordures du document et le recadre automatiquement.
     * Si le document occupe déjà tout le cadre ou si les bords ne sont pas certains,
     * l'image d'origine est conservée.
     */
    suspend fun autoDetectAndCrop(context: Context, inputUri: Uri): Uri = withContext(Dispatchers.IO) {
        try {
            val bitmap = loadOrientedBitmap(context, inputUri) ?: return@withContext inputUri
            val cropRect = detectDocumentBounds(bitmap) ?: return@withContext inputUri

            // Vérifier que le recadrage apporte un gain significatif (entre 30% et 97% de l'image originale)
            val origArea = bitmap.width * bitmap.height
            val cropArea = cropRect.width() * cropRect.height()
            val ratio = cropArea.toFloat() / origArea.toFloat()

            if (ratio in 0.25f..0.97f && cropRect.width() > 100 && cropRect.height() > 100) {
                val croppedBitmap = Bitmap.createBitmap(
                    bitmap,
                    cropRect.left,
                    cropRect.top,
                    cropRect.width(),
                    cropRect.height()
                )

                val outputFile = File(context.cacheDir, "cropped_doc_${System.currentTimeMillis()}.jpg")
                FileOutputStream(outputFile).use { out ->
                    croppedBitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
                }

                if (croppedBitmap != bitmap) {
                    croppedBitmap.recycle()
                }
                bitmap.recycle()

                FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    outputFile
                )
            } else {
                bitmap.recycle()
                inputUri
            }
        } catch (_: Exception) {
            inputUri
        }
    }

    /**
     * Recadre manuellement un document selon les pourcentages de marge spécifiés.
     */
    suspend fun cropWithPercentages(
        context: Context,
        inputUri: Uri,
        leftPct: Float,
        topPct: Float,
        rightPct: Float,
        bottomPct: Float
    ): Uri = withContext(Dispatchers.IO) {
        try {
            val bitmap = loadOrientedBitmap(context, inputUri) ?: return@withContext inputUri
            val w = bitmap.width
            val h = bitmap.height

            val left = (w * leftPct.coerceIn(0f, 0.45f)).toInt()
            val top = (h * topPct.coerceIn(0f, 0.45f)).toInt()
            val right = (w * (1f - rightPct.coerceIn(0f, 0.45f))).toInt()
            val bottom = (h * (1f - bottomPct.coerceIn(0f, 0.45f))).toInt()

            val cropW = (right - left).coerceAtLeast(100)
            val cropH = (bottom - top).coerceAtLeast(100)

            val croppedBitmap = Bitmap.createBitmap(bitmap, left, top, cropW, cropH)
            val outputFile = File(context.cacheDir, "manual_crop_${System.currentTimeMillis()}.jpg")
            FileOutputStream(outputFile).use { out ->
                croppedBitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
            }

            if (croppedBitmap != bitmap) croppedBitmap.recycle()
            bitmap.recycle()

            FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                outputFile
            )
        } catch (_: Exception) {
            inputUri
        }
    }

    /**
     * Analyse de l'image pour déterminer les bordures d'une page blanche / claire
     * posée sur un arrière-plan (table en bois, surface sombre, nappe, sol, etc.).
     */
    private fun detectDocumentBounds(src: Bitmap): Rect? {
        val sampleW = 240
        val sampleH = (src.height * (sampleW.toFloat() / src.width)).toInt().coerceAtLeast(100)
        val sampled = Bitmap.createScaledBitmap(src, sampleW, sampleH, false)

        val pixels = IntArray(sampleW * sampleH)
        sampled.getPixels(pixels, 0, sampleW, 0, 0, sampleW, sampleH)

        // Calcul de la luminance de chaque pixel
        val lum = FloatArray(sampleW * sampleH)
        for (i in pixels.indices) {
            val p = pixels[i]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            lum[i] = 0.299f * r + 0.587f * g + 0.114f * b
        }

        // Moyenne centrale (le document est presque toujours sous la mire centrale)
        val centerXStart = (sampleW * 0.35f).toInt()
        val centerXEnd = (sampleW * 0.65f).toInt()
        val centerYStart = (sampleH * 0.35f).toInt()
        val centerYEnd = (sampleH * 0.65f).toInt()

        var centerSum = 0f
        var centerCount = 0
        for (y in centerYStart..centerYEnd) {
            for (x in centerXStart..centerXEnd) {
                centerSum += lum[y * sampleW + x]
                centerCount++
            }
        }
        val centerLum = if (centerCount > 0) centerSum / centerCount else 200f

        // Seuil adaptatif : une feuille est plus claire que la surface alentour
        val threshold = max(110f, centerLum * 0.72f)

        // Détection des limites horizontales et verticales
        var minX = sampleW
        var maxX = 0
        var minY = sampleH
        var maxY = 0

        var detectedPoints = 0
        for (y in 0 until sampleH) {
            for (x in 0 until sampleW) {
                if (lum[y * sampleW + x] >= threshold) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                    detectedPoints++
                }
            }
        }

        sampled.recycle()

        // S'il n'y a pas assez de contraste ou si la page couvre déjà tout
        if (detectedPoints < (sampleW * sampleH * 0.2f)) return null
        if (minX >= maxX || minY >= maxY) return null

        // Petite marge de sécurité (padding) de 2% pour éviter de couper le texte près des bords
        val padX = (sampleW * 0.015f).toInt()
        val padY = (sampleH * 0.015f).toInt()

        val safeMinX = max(0, minX - padX)
        val safeMaxX = min(sampleW, maxX + padX)
        val safeMinY = max(0, minY - padY)
        val safeMaxY = min(sampleH, maxY + padY)

        // Projection vers les coordonnées de l'image haute résolution
        val scaleX = src.width.toFloat() / sampleW.toFloat()
        val scaleY = src.height.toFloat() / sampleH.toFloat()

        val origLeft = (safeMinX * scaleX).toInt().coerceIn(0, src.width - 1)
        val origTop = (safeMinY * scaleY).toInt().coerceIn(0, src.height - 1)
        val origRight = (safeMaxX * scaleX).toInt().coerceIn(origLeft + 10, src.width)
        val origBottom = (safeMaxY * scaleY).toInt().coerceIn(origTop + 10, src.height)

        return Rect(origLeft, origTop, origRight, origBottom)
    }

    private fun loadOrientedBitmap(context: Context, uri: Uri): Bitmap? {
        val inputStream: InputStream = context.contentResolver.openInputStream(uri) ?: return null
        val bitmap = BitmapFactory.decodeStream(inputStream)
        inputStream.close()
        if (bitmap == null) return null

        return try {
            val exifStream = context.contentResolver.openInputStream(uri) ?: return bitmap
            val exif = ExifInterface(exifStream)
            val orientation = exif.getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
            exifStream.close()

            val rotationDegrees = when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }

            if (rotationDegrees != 0f) {
                val matrix = Matrix().apply { postRotate(rotationDegrees) }
                val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
                if (rotated != bitmap) bitmap.recycle()
                rotated
            } else {
                bitmap
            }
        } catch (_: Exception) {
            bitmap
        }
    }
}
