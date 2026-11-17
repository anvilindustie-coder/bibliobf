package com.example.util

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.Log
import android.util.LruCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Moteur de rendu PDF thread-safe et virtualisé conçu pour un défilement fluide à 60 fps
 * sur de gros documents (100+ pages) sans fuites mémoire, sans lag ni crash "recycled bitmap".
 */
class RobustPdfRenderer(private val pdfFile: File) {

    companion object {
        private const val TAG = "RobustPdfRenderer"
        private const val DEFAULT_A4_ASPECT_RATIO = 595f / 842f // ~0.7066f
    }

    private var fileDescriptor: ParcelFileDescriptor? = null
    private var renderer: PdfRenderer? = null
    private val mutex = Mutex()

    @Volatile
    private var isClosed = false

    var pageCount: Int = 0
        private set

    // Aspect ratios (width / height) par page pour éviter tout saut de mise en page pendant le défilement
    private val pageRatios = ConcurrentHashMap<Int, Float>()
    @Volatile
    var defaultAspectRatio: Float = DEFAULT_A4_ASPECT_RATIO
        private set

    // Cache mémoire borné en Ko (16 à 36 Mo selon la RAM disponible).
    // IMPORTANT : aucun appel manuel à bitmap.recycle() lors de l'éviction afin que Compose/RenderThread
    // ne tente jamais de dessiner un bitmap recyclé pendant un défilement rapide.
    private val bitmapCache: LruCache<Int, Bitmap> = run {
        val maxMemoryKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt()
        val cacheSizeKb = (maxMemoryKb / 6).coerceIn(16 * 1024, 36 * 1024)
        object : LruCache<Int, Bitmap>(cacheSizeKb) {
            override fun sizeOf(key: Int, bitmap: Bitmap): Int {
                return (bitmap.byteCount / 1024).coerceAtLeast(1)
            }
        }
    }

    init {
        try {
            if (pdfFile.exists() && pdfFile.length() > 0) {
                val pfd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
                val pdfRenderer = PdfRenderer(pfd)
                fileDescriptor = pfd
                renderer = pdfRenderer
                pageCount = pdfRenderer.pageCount

                // Lire rapidement les dimensions (sans rendu bitmap) des 20 premières pages pour un dimensionnement instantané
                val sampleCount = pageCount.coerceAtMost(20)
                for (i in 0 until sampleCount) {
                    try {
                        pdfRenderer.openPage(i).use { page ->
                            val ratio = (page.width.toFloat() / page.height.toFloat().coerceAtLeast(1f))
                                .coerceIn(0.35f, 2.5f)
                            pageRatios[i] = ratio
                            if (i == 0) {
                                defaultAspectRatio = ratio
                            }
                        }
                    } catch (_: Exception) {}
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Erreur à l'ouverture du PDF (${pdfFile.name}): ${e.message}")
            pageCount = 0
            closeImmediatelyUnsafe()
        }
    }

    fun getCachedBitmap(pageIndex: Int): Bitmap? {
        if (isClosed) return null
        return bitmapCache.get(pageIndex)?.takeIf { !it.isRecycled }
    }

    fun getPageAspectRatio(pageIndex: Int): Float {
        return pageRatios[pageIndex] ?: defaultAspectRatio
    }

    /**
     * Pré-charge les ratios de pages supplémentaires si nécessaire sans allouer de bitmaps.
     */
    suspend fun ensurePageRatio(pageIndex: Int): Float = withContext(Dispatchers.IO) {
        pageRatios[pageIndex]?.let { return@withContext it }
        if (isClosed || pageIndex < 0 || pageIndex >= pageCount) return@withContext defaultAspectRatio

        mutex.withLock {
            if (isClosed) return@withLock defaultAspectRatio
            pageRatios[pageIndex]?.let { return@withLock it }
            val activeRenderer = renderer ?: return@withLock defaultAspectRatio
            try {
                activeRenderer.openPage(pageIndex).use { page ->
                    val ratio = (page.width.toFloat() / page.height.toFloat().coerceAtLeast(1f))
                        .coerceIn(0.35f, 2.5f)
                    pageRatios[pageIndex] = ratio
                    ratio
                }
            } catch (_: Exception) {
                defaultAspectRatio
            }
        }
    }

    /**
     * Rend une page PDF de manière thread-safe et annulable.
     * Vérifie l'état actif de la coroutine avant d'acquérir le verrou natif pour que les défilements
     * rapides ne saturent jamais la file de rendu.
     */
    suspend fun renderPage(pageIndex: Int, targetWidth: Int = 960): Bitmap? = withContext(Dispatchers.IO) {
        if (isClosed || pageIndex < 0 || pageIndex >= pageCount) return@withContext null

        bitmapCache.get(pageIndex)?.takeIf { !it.isRecycled }?.let { cached ->
            return@withContext cached
        }

        // Si la coroutine a déjà été annulée pendant le défilement, abandonner avant d'attendre le verrou
        yield()
        if (!currentCoroutineContext().isActive || isClosed) return@withContext null

        mutex.withLock {
            if (isClosed || !currentCoroutineContext().isActive) return@withLock null
            val activeRenderer = renderer ?: return@withLock null

            bitmapCache.get(pageIndex)?.takeIf { !it.isRecycled }?.let { cached ->
                return@withLock cached
            }

            try {
                activeRenderer.openPage(pageIndex).use { page ->
                    if (isClosed || !currentCoroutineContext().isActive) return@withLock null

                    val pageWidth = page.width.coerceAtLeast(1)
                    val pageHeight = page.height.coerceAtLeast(1)
                    val ratio = (pageWidth.toFloat() / pageHeight.toFloat()).coerceIn(0.35f, 2.5f)
                    pageRatios[pageIndex] = ratio

                    val clampedTargetWidth = targetWidth.coerceIn(480, 1280)
                    val scale = (clampedTargetWidth.toFloat() / pageWidth.toFloat()).coerceIn(0.5f, 2.5f)
                    var outWidth = (pageWidth * scale).toInt().coerceAtLeast(1)
                    var outHeight = (pageHeight * scale).toInt().coerceAtLeast(1)

                    // Plafonner la hauteur maximale pour éviter tout pic mémoire sur pages très allongées
                    val maxPixelHeight = 2200
                    if (outHeight > maxPixelHeight) {
                        val heightFactor = maxPixelHeight.toFloat() / outHeight.toFloat()
                        outHeight = maxPixelHeight
                        outWidth = (outWidth * heightFactor).toInt().coerceAtLeast(1)
                    }

                    // PdfRenderer Android exige Bitmap.Config.ARGB_8888
                    val bitmap = Bitmap.createBitmap(outWidth, outHeight, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                    if (!isClosed) {
                        bitmapCache.put(pageIndex, bitmap)
                    }
                    bitmap
                }
            } catch (oom: OutOfMemoryError) {
                Log.w(TAG, "Mémoire faible pendant le rendu page $pageIndex, nettoyage du cache")
                bitmapCache.trimToSize(bitmapCache.maxSize() / 3)
                null
            } catch (e: Exception) {
                Log.w(TAG, "Échec du rendu de la page $pageIndex: ${e.message}")
                null
            }
        }
    }

    private fun closeImmediatelyUnsafe() {
        try {
            renderer?.close()
        } catch (_: Exception) {}
        renderer = null
        try {
            fileDescriptor?.close()
        } catch (_: Exception) {}
        fileDescriptor = null
    }

    /**
     * Ferme le moteur PDF de manière sûre sans jamais bloquer le thread principal ni entrer en conflit
     * avec un rendu de page en cours en arrière-plan.
     */
    fun close() {
        if (isClosed) return
        isClosed = true
        CoroutineScope(Dispatchers.IO).launch {
            mutex.withLock {
                try {
                    bitmapCache.evictAll()
                } catch (_: Exception) {}
                closeImmediatelyUnsafe()
            }
        }
    }
}
