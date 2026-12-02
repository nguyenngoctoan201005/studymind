package com.example.studymind_frontend.core.storage

import com.example.studymind_frontend.core.config.AppConfig
import java.io.File

/**
 * Manages temporary cached PDF files inside the app's private cacheDir.
 * Ensures sanitized filenames, optional account-scoped directories, bounded disk usage (LRU eviction),
 * and complete cleanup whenever the user logs out or switches accounts.
 */
interface PdfCacheManager {
    fun getCachedPdf(documentId: String, processingVersion: Int, userId: String? = null): File?
    fun targetPdfFile(documentId: String, processingVersion: Int, userId: String? = null): File
    fun evictDocument(documentId: String, userId: String? = null)
    fun trimToMaxSize(maxBytes: Long = AppConfig.MAX_PDF_CACHE_BYTES)
    fun clearAll()
}

class DefaultPdfCacheManager(
    cacheRootDir: File
) : PdfCacheManager {

    private val pdfCacheDir = File(cacheRootDir, CACHE_SUBDIR)
    private val lock = Any()

    override fun getCachedPdf(
        documentId: String,
        processingVersion: Int,
        userId: String?
    ): File? = synchronized(lock) {
        val file = targetPdfFile(documentId, processingVersion, userId)
        if (file.exists() && file.isFile && file.length() > 0L) {
            file.setLastModified(System.currentTimeMillis())
            file
        } else {
            null
        }
    }

    override fun targetPdfFile(
        documentId: String,
        processingVersion: Int,
        userId: String?
    ): File {
        val dir = scopeDirectory(userId)
        val safeDocId = sanitizeSegment(documentId)
        val safeVersion = processingVersion.coerceAtLeast(0)
        return File(dir, "doc_${safeDocId}_v${safeVersion}.pdf")
    }

    override fun evictDocument(documentId: String, userId: String?) = synchronized(lock) {
        val prefix = "doc_${sanitizeSegment(documentId)}_"
        val targets = if (userId != null) {
            listOf(scopeDirectory(userId), pdfCacheDir)
        } else {
            buildList {
                add(pdfCacheDir)
                pdfCacheDir.listFiles()?.filter { it.isDirectory }?.let(::addAll)
            }
        }
        targets.forEach { dir ->
            dir.listFiles()
                ?.filter { it.isFile && it.name.startsWith(prefix) }
                ?.forEach { it.delete() }
        }
    }

    override fun trimToMaxSize(maxBytes: Long) = synchronized(lock) {
        if (!pdfCacheDir.exists()) return
        val files = pdfCacheDir.walkTopDown().filter { it.isFile }.toList()
        var totalSize = files.sumOf { it.length() }
        if (totalSize <= maxBytes) return

        val sortedOldestFirst = files.sortedBy { it.lastModified() }
        for (file in sortedOldestFirst) {
            if (totalSize <= maxBytes) break
            val length = file.length()
            if (file.delete()) {
                totalSize -= length
            }
        }
    }

    override fun clearAll() = synchronized(lock) {
        if (pdfCacheDir.exists()) {
            pdfCacheDir.deleteRecursively()
        }
        Unit
    }

    private fun scopeDirectory(userId: String?): File {
        val dir = if (!userId.isNullOrBlank()) {
            File(pdfCacheDir, "u_${sanitizeSegment(userId)}")
        } else {
            pdfCacheDir
        }
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    private fun sanitizeSegment(input: String): String {
        val sanitized = input.replace(SAFE_NAME_REGEX, "_")
        require(sanitized.isNotBlank()) { "Identifier must not be blank" }
        return sanitized
    }

    companion object {
        private const val CACHE_SUBDIR = "pdf_cache"
        private val SAFE_NAME_REGEX = Regex("[^a-zA-Z0-9_-]")
    }
}
