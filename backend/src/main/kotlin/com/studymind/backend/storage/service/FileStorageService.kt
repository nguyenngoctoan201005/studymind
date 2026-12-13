package com.studymind.backend.storage.service

import com.studymind.backend.document.enums.DocumentSourceFormat
import org.springframework.core.io.Resource
import org.springframework.web.multipart.MultipartFile
import java.io.InputStream

data class StoredFile(
    val relativePath: String,
    val storedFileName: String,
    val fileSize: Long,
    val contentType: String = PDF_CONTENT_TYPE,
    val pageCount: Int? = null,
    val sourceFormat: DocumentSourceFormat = DocumentSourceFormat.PDF
) {
    companion object {
        const val PDF_CONTENT_TYPE = "application/pdf"
    }
}

interface FileStorageService {
    fun init()

    fun storeDocument(file: MultipartFile, subDirectory: String? = null): StoredFile =
        storePdf(file, subDirectory)

    fun storePdf(file: MultipartFile, subDirectory: String? = null): StoredFile

    fun storePdf(inputStream: InputStream, declaredSizeBytes: Long, subDirectory: String? = null): StoredFile

    fun loadAsResource(relativePath: String): Resource

    fun loadBytes(relativePath: String): ByteArray

    fun exists(relativePath: String): Boolean

    fun delete(relativePath: String): Boolean

    fun stageForDeletion(relativePath: String): String?

    fun restoreStagedFile(stagedRelativePath: String, originalRelativePath: String)

    fun purgeStagedFile(stagedRelativePath: String): Boolean
}
