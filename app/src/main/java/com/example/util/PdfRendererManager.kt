package com.example.util

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.Log
import android.util.LruCache
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

class SafePdfRenderer(
    private val pfd: ParcelFileDescriptor,
    private val renderer: PdfRenderer
) {
    private val mutex = Mutex()
    private val isClosed = AtomicBoolean(false)
    private val prefetchScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    // Cache mémoire de 32 Mo
    private val maxMemory = (Runtime.getRuntime().maxMemory() / 1024).toInt()
    private val cacheSize = (maxMemory / 8).coerceIn(8192, 32 * 1024)

    private val bitmapCache = object : LruCache<Int, Bitmap>(cacheSize) {
        override fun sizeOf(key: Int, bitmap: Bitmap): Int {
            return (bitmap.byteCount / 1024).coerceAtLeast(1)
        }
    }

    val pageCount: Int
        get() = if (isClosed.get()) 0 else {
            try { renderer.pageCount } catch (_: Throwable) { 0 }
        }

    fun getCachedPage(pageIndex: Int): Bitmap? {
        synchronized(bitmapCache) {
            val bmp = bitmapCache.get(pageIndex)
            if (bmp != null && !bmp.isRecycled) return bmp
        }
        return null
    }

    suspend fun renderPage(
        pageIndex: Int,
        targetDensityWidth: Int = 720,
        cacheResult: Boolean = true
    ): Bitmap? = withContext(Dispatchers.IO) {
        if (isClosed.get() || pageIndex < 0 || pageIndex >= pageCount) return@withContext null

        // 1. Retour immédiat si déjà en cache mémoire
        if (cacheResult) {
            getCachedPage(pageIndex)?.let { return@withContext it }
        }

        // 2. Rendu sécurisé sous verrou
        mutex.withLock {
            if (isClosed.get()) return@withContext null
            if (cacheResult) {
                getCachedPage(pageIndex)?.let { return@withContext it }
            }

            var page: PdfRenderer.Page? = null
            try {
                page = renderer.openPage(pageIndex)
                val pWidth = page.width.coerceAtLeast(1)
                val pHeight = page.height.coerceAtLeast(1)

                val targetWidth = targetDensityWidth.coerceIn(360, 1280)
                val rawHeight = ((targetWidth.toFloat() / pWidth.toFloat()) * pHeight).toInt().coerceAtLeast(1)
                val (finalWidth, finalHeight) = if (rawHeight > 1800) {
                    val scale = 1800f / rawHeight.toFloat()
                    ((targetWidth * scale).toInt().coerceAtLeast(1)) to 1800
                } else {
                    targetWidth to rawHeight
                }

                // Android PdfRenderer.Page.render exige Bitmap.Config.ARGB_8888
                val bitmap = Bitmap.createBitmap(finalWidth, finalHeight, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                canvas.drawColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                if (cacheResult && !isClosed.get()) {
                    synchronized(bitmapCache) {
                        bitmapCache.put(pageIndex, bitmap)
                    }
                }
                bitmap
            } catch (t: Throwable) {
                Log.w("SafePdfRenderer", "Page $pageIndex render error: ${t.message}")
                null
            } finally {
                try { page?.close() } catch (_: Throwable) {}
            }
        }
    }

    /**
     * Pré-charge silencieusement les pages adjacentes en arrière-plan sans bloquer l'UI.
     */
    fun prefetchAdjacentPages(currentPage: Int) {
        if (isClosed.get()) return
        prefetchScope.launch {
            val next = currentPage + 1
            val prev = currentPage - 1
            if (next < pageCount && getCachedPage(next) == null) {
                renderPage(next)
            }
            if (prev >= 0 && getCachedPage(prev) == null) {
                renderPage(prev)
            }
        }
    }

    fun close() {
        if (isClosed.compareAndSet(false, true)) {
            prefetchScope.cancel()
            try { synchronized(bitmapCache) { bitmapCache.evictAll() } } catch (_: Throwable) {}
            try { renderer.close() } catch (_: Throwable) {}
            try { pfd.close() } catch (_: Throwable) {}
        }
    }

    companion object {
        fun open(file: File): SafePdfRenderer? {
            return try {
                if (!file.exists() || file.length() < 10) return null
                val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                val renderer = PdfRenderer(pfd)
                SafePdfRenderer(pfd, renderer)
            } catch (t: Throwable) {
                null
            }
        }
    }
}
