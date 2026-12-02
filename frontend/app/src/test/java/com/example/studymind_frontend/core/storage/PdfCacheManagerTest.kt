package com.example.studymind_frontend.core.storage

import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class PdfCacheManagerTest {

    private lateinit var tempDir: File
    private lateinit var cacheManager: DefaultPdfCacheManager

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("studymind_pdf_cache_test").toFile()
        cacheManager = DefaultPdfCacheManager(tempDir)
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    @Test
    fun `sanitizes unsafe path segments and stores inside pdf_cache directory`() {
        val file = cacheManager.targetPdfFile("../../etc/passwd", 1)
        assertTrue(file.canonicalPath.startsWith(tempDir.canonicalPath))
        assertFalse(file.name.contains(".."))
    }

    @Test
    fun `trims oldest files when exceeding max cache size`() {
        val f1 = cacheManager.targetPdfFile("doc-old", 1).apply {
            writeBytes(ByteArray(100))
            setLastModified(1_000L)
        }
        val f2 = cacheManager.targetPdfFile("doc-new", 1).apply {
            writeBytes(ByteArray(100))
            setLastModified(2_000L)
        }

        cacheManager.trimToMaxSize(maxBytes = 120L)

        assertFalse(f1.exists())
        assertTrue(f2.exists())
        assertNotNull(cacheManager.getCachedPdf("doc-new", 1))
        assertNull(cacheManager.getCachedPdf("doc-old", 1))
    }

    @Test
    fun `clearAll removes all cached files`() {
        val f1 = cacheManager.targetPdfFile("doc-1", 1).apply { writeText("content") }
        assertTrue(f1.exists())

        cacheManager.clearAll()

        assertFalse(f1.exists())
    }
}
