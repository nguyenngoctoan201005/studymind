package com.example.studymind_frontend.feature.document.presentation.detail

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import kotlin.math.roundToInt

/**
 * Thread-safe, memory-bounded wrapper around Android [PdfRenderer].
 * - Serializes page access via [Mutex] (PdfRenderer only permits 1 open page at a time).
 * - Renders pages on-demand into a bounded [LruCache] (<= 24 MB or 1/8 heap) to prevent OOM on 100+ page PDFs.
 * - Paints an explicit white canvas behind each page so PDFs remain legible in Dark Mode.
 */
class PdfPageRenderer private constructor(
    private val descriptor: ParcelFileDescriptor,
    private val renderer: PdfRenderer
) : Closeable {

    val pageCount: Int = renderer.pageCount

    private val renderMutex = Mutex()
    private val nativeLock = Any()

    @Volatile
    private var closed = false

    private val bitmapCache: LruCache<String, Bitmap> = object : LruCache<String, Bitmap>(computeCacheLimitKb()) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }

    suspend fun getPageAspectRatio(pageIndex: Int): Float = withContext(Dispatchers.IO) {
        if (closed || pageIndex !in 0 until pageCount) return@withContext DEFAULT_A4_RATIO
        renderMutex.withLock {
            synchronized(nativeLock) {
                if (closed) return@synchronized DEFAULT_A4_RATIO
                runCatching {
                    renderer.openPage(pageIndex).use { page ->
                        if (page.width > 0 && page.height > 0) {
                            page.width.toFloat() / page.height.toFloat()
                        } else {
                            DEFAULT_A4_RATIO
                        }
                    }
                }.getOrDefault(DEFAULT_A4_RATIO)
            }
        }
    }

    suspend fun renderPage(pageIndex: Int, targetWidthPx: Int): Bitmap? = withContext(Dispatchers.IO) {
        if (closed || pageIndex !in 0 until pageCount) return@withContext null
        val boundedWidth = targetWidthPx.coerceIn(MIN_RENDER_WIDTH_PX, MAX_RENDER_WIDTH_PX)
        val cacheKey = "${pageIndex}_$boundedWidth"

        synchronized(bitmapCache) {
            bitmapCache.get(cacheKey)?.takeIf { !it.isRecycled }?.let { return@withContext it }
        }

        renderMutex.withLock {
            if (closed) return@withLock null
            synchronized(bitmapCache) {
                bitmapCache.get(cacheKey)?.takeIf { !it.isRecycled }?.let { return@withLock it }
            }

            synchronized(nativeLock) {
                if (closed) return@synchronized null
                runCatching {
                    renderer.openPage(pageIndex).use { page ->
                        val ratio = if (page.width > 0) page.height.toFloat() / page.width.toFloat() else 1.414f
                        val bitmapHeight = (boundedWidth * ratio).roundToInt().coerceIn(MIN_RENDER_WIDTH_PX, MAX_RENDER_HEIGHT_PX)
                        val bitmap = Bitmap.createBitmap(boundedWidth, bitmapHeight, Bitmap.Config.ARGB_8888)
                        Canvas(bitmap).drawColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        synchronized(bitmapCache) {
                            if (!closed) {
                                bitmapCache.put(cacheKey, bitmap)
                            }
                        }
                        bitmap
                    }
                }.getOrNull()
            }
        }
    }

    override fun close() {
        synchronized(nativeLock) {
            if (closed) return
            closed = true
            synchronized(bitmapCache) {
                bitmapCache.evictAll()
            }
            runCatching { renderer.close() }
            runCatching { descriptor.close() }
        }
    }

    companion object {
        private const val DEFAULT_A4_RATIO = 0.707f
        private const val MIN_RENDER_WIDTH_PX = 360
        private const val MAX_RENDER_WIDTH_PX = 1800
        private const val MAX_RENDER_HEIGHT_PX = 2800
        private const val MAX_CACHE_KB = 24 * 1024

        fun open(file: File): Result<PdfPageRenderer> = runCatching {
            val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            try {
                val pdfRenderer = PdfRenderer(pfd)
                PdfPageRenderer(pfd, pdfRenderer)
            } catch (t: Throwable) {
                runCatching { pfd.close() }
                throw t
            }
        }

        private fun computeCacheLimitKb(): Int {
            val eighthHeapKb = (Runtime.getRuntime().maxMemory() / 1024L / 8L).toInt()
            return eighthHeapKb.coerceIn(4 * 1024, MAX_CACHE_KB)
        }
    }
}
