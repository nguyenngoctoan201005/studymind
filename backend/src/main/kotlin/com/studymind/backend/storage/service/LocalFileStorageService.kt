package com.studymind.backend.storage.service

import com.studymind.backend.common.exception.BusinessException
import com.studymind.backend.common.exception.ErrorCode
import com.studymind.backend.common.exception.ResourceNotFoundException
import com.studymind.backend.document.enums.DocumentSourceFormat
import com.studymind.backend.storage.config.StorageProperties
import jakarta.annotation.PostConstruct
import org.apache.pdfbox.Loader
import org.apache.poi.xslf.usermodel.XMLSlideShow
import org.apache.poi.xwpf.usermodel.XWPFDocument
import org.slf4j.LoggerFactory
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.core.io.Resource
import org.springframework.core.io.UrlResource
import org.springframework.stereotype.Service
import org.springframework.web.multipart.MultipartFile
import java.io.IOException
import java.io.InputStream
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.util.Locale
import java.util.UUID

@Service
@EnableConfigurationProperties(StorageProperties::class)
class LocalFileStorageService(
    private val storageProperties: StorageProperties
) : FileStorageService {
    private val log = LoggerFactory.getLogger(LocalFileStorageService::class.java)
    private val rootLocation: Path = storageProperties.rootPath()

    @PostConstruct
    override fun init() {
        try {
            Files.createDirectories(rootLocation)
            if (!Files.isDirectory(rootLocation) || !Files.isWritable(rootLocation)) {
                throw BusinessException(ErrorCode.STORAGE_ERROR, "Storage directory is not writable")
            }
            log.info("Initialized local file storage at {}", rootLocation)
        } catch (ex: BusinessException) {
            throw ex
        } catch (ex: IOException) {
            throw BusinessException(ErrorCode.STORAGE_ERROR, "Failed to initialize storage directory", cause = ex)
        }
    }

    override fun storeDocument(file: MultipartFile, subDirectory: String?): StoredFile {
        if (file.isEmpty || file.size <= 0L) {
            throw BusinessException(ErrorCode.EMPTY_FILE)
        }
        if (file.size > storageProperties.maxFileSizeBytes) {
            throw BusinessException(ErrorCode.FILE_TOO_LARGE)
        }

        val format = DocumentSourceFormat.fromExtensionOrMime(file.originalFilename, file.contentType)
            ?: throw BusinessException(ErrorCode.UNSUPPORTED_FILE_TYPE)

        if (format == DocumentSourceFormat.PDF) {
            return storePdf(file, subDirectory)
        }

        val targetDir = resolveTargetDirectory(subDirectory)
        var tempFile: Path? = null

        return try {
            Files.createDirectories(targetDir)
            assertRealPathInsideRoot(targetDir)
            tempFile = Files.createTempFile(targetDir, ".upload-", ".tmp")

            val actualSize = file.inputStream.use { stream ->
                writeWithSizeLimit(stream, tempFile)
            }
            if (actualSize <= 0L) {
                throw BusinessException(ErrorCode.EMPTY_FILE)
            }

            val pageCount = validateOfficeFile(tempFile, format)

            val storedFileName = "${UUID.randomUUID()}${format.extension}"
            val finalPath = targetDir.resolve(storedFileName).normalize()
            assertInsideRoot(finalPath)

            try {
                Files.move(tempFile, finalPath)
                tempFile = null
            } catch (ex: FileAlreadyExistsException) {
                throw BusinessException(ErrorCode.CONFLICT, "Target storage file already exists", cause = ex)
            }

            val relativePath = rootLocation.relativize(finalPath)
                .toString()
                .replace('\\', '/')

            StoredFile(
                relativePath = relativePath,
                storedFileName = storedFileName,
                fileSize = actualSize,
                contentType = format.mimeType,
                pageCount = pageCount,
                sourceFormat = format
            )
        } catch (ex: BusinessException) {
            throw ex
        } catch (ex: IOException) {
            throw BusinessException(ErrorCode.STORAGE_ERROR, "Failed to store uploaded Office document", cause = ex)
        } finally {
            if (tempFile != null) {
                runCatching { Files.deleteIfExists(tempFile) }
            }
        }
    }

    override fun storePdf(file: MultipartFile, subDirectory: String?): StoredFile {
        if (file.isEmpty || file.size <= 0L) {
            throw BusinessException(ErrorCode.EMPTY_FILE)
        }
        if (file.size > storageProperties.maxFileSizeBytes) {
            throw BusinessException(ErrorCode.FILE_TOO_LARGE)
        }

        validateUploadMetadata(file.originalFilename, file.contentType)

        return try {
            file.inputStream.use { stream ->
                storePdf(stream, file.size, subDirectory)
            }
        } catch (ex: BusinessException) {
            throw ex
        } catch (ex: IOException) {
            throw BusinessException(ErrorCode.STORAGE_ERROR, "Failed to read uploaded file", cause = ex)
        }
    }

    override fun storePdf(inputStream: InputStream, declaredSizeBytes: Long, subDirectory: String?): StoredFile {
        if (declaredSizeBytes <= 0L) {
            throw BusinessException(ErrorCode.EMPTY_FILE)
        }
        if (declaredSizeBytes > storageProperties.maxFileSizeBytes) {
            throw BusinessException(ErrorCode.FILE_TOO_LARGE)
        }

        val targetDir = resolveTargetDirectory(subDirectory)
        var tempFile: Path? = null

        try {
            Files.createDirectories(targetDir)
            assertRealPathInsideRoot(targetDir)
            tempFile = Files.createTempFile(targetDir, ".upload-", ".tmp")

            val actualSize = writeWithSizeLimit(inputStream, tempFile)
            if (actualSize <= 0L) {
                throw BusinessException(ErrorCode.EMPTY_FILE)
            }

            val pageCount = validatePdfFile(tempFile)

            val storedFileName = "${UUID.randomUUID()}.pdf"
            val finalPath = targetDir.resolve(storedFileName).normalize()
            assertInsideRoot(finalPath)

            try {
                Files.move(tempFile, finalPath)
                tempFile = null
            } catch (ex: FileAlreadyExistsException) {
                throw BusinessException(ErrorCode.CONFLICT, "Target storage file already exists", cause = ex)
            }

            val relativePath = rootLocation.relativize(finalPath)
                .toString()
                .replace('\\', '/')

            return StoredFile(
                relativePath = relativePath,
                storedFileName = storedFileName,
                fileSize = actualSize,
                contentType = StoredFile.PDF_CONTENT_TYPE,
                pageCount = pageCount
            )
        } catch (ex: BusinessException) {
            throw ex
        } catch (ex: IOException) {
            throw BusinessException(ErrorCode.STORAGE_ERROR, "Failed to store file", cause = ex)
        } finally {
            if (tempFile != null) {
                runCatching { Files.deleteIfExists(tempFile) }
            }
        }
    }

    override fun loadAsResource(relativePath: String): Resource {
        val resolved = resolveSafeFilePath(relativePath)
        if (!Files.exists(resolved, LinkOption.NOFOLLOW_LINKS) || !Files.isRegularFile(resolved, LinkOption.NOFOLLOW_LINKS)) {
            throw ResourceNotFoundException(ErrorCode.FILE_NOT_FOUND, "Stored file not found")
        }
        assertRealPathInsideRoot(resolved)
        return try {
            val resource = UrlResource(resolved.toUri())
            if (!resource.exists() || !resource.isReadable) {
                throw ResourceNotFoundException(ErrorCode.FILE_NOT_FOUND, "Stored file is not readable")
            }
            resource
        } catch (ex: BusinessException) {
            throw ex
        } catch (ex: IOException) {
            throw BusinessException(ErrorCode.STORAGE_ERROR, "Failed to load stored file", cause = ex)
        }
    }

    override fun loadBytes(relativePath: String): ByteArray {
        val resolved = resolveSafeFilePath(relativePath)
        if (!Files.exists(resolved, LinkOption.NOFOLLOW_LINKS) || !Files.isRegularFile(resolved, LinkOption.NOFOLLOW_LINKS)) {
            throw ResourceNotFoundException(ErrorCode.FILE_NOT_FOUND, "Stored file not found")
        }
        assertRealPathInsideRoot(resolved)
        return try {
            Files.readAllBytes(resolved)
        } catch (ex: IOException) {
            throw BusinessException(ErrorCode.STORAGE_ERROR, "Failed to read stored file", cause = ex)
        }
    }

    override fun exists(relativePath: String): Boolean {
        val resolved = resolveSafeFilePath(relativePath)
        if (!Files.exists(resolved, LinkOption.NOFOLLOW_LINKS) || !Files.isRegularFile(resolved, LinkOption.NOFOLLOW_LINKS)) {
            return false
        }
        assertRealPathInsideRoot(resolved)
        return true
    }

    override fun delete(relativePath: String): Boolean {
        val resolved = resolveSafeFilePath(relativePath)
        if (Files.exists(resolved, LinkOption.NOFOLLOW_LINKS)) {
            if (Files.isDirectory(resolved, LinkOption.NOFOLLOW_LINKS)) {
                throw BusinessException(ErrorCode.INVALID_FILE_PATH, "Refusing to delete a directory")
            }
            assertRealPathInsideRoot(resolved)
        }
        return try {
            Files.deleteIfExists(resolved)
        } catch (ex: IOException) {
            throw BusinessException(ErrorCode.STORAGE_ERROR, "Failed to delete stored file", cause = ex)
        }
    }

    override fun stageForDeletion(relativePath: String): String? {
        val resolved = resolveSafeFilePath(relativePath)
        if (!Files.exists(resolved, LinkOption.NOFOLLOW_LINKS)) {
            return null
        }
        if (!Files.isRegularFile(resolved, LinkOption.NOFOLLOW_LINKS)) {
            throw BusinessException(ErrorCode.INVALID_FILE_PATH, "Refusing to delete a non-regular file")
        }
        assertRealPathInsideRoot(resolved)

        return try {
            val trashDir = rootLocation.resolve(TRASH_DIR_NAME).normalize()
            Files.createDirectories(trashDir)
            assertRealPathInsideRoot(trashDir)

            val stagedName = "${UUID.randomUUID()}.trash"
            val stagedPath = trashDir.resolve(stagedName).normalize()
            assertInsideRoot(stagedPath)

            Files.move(resolved, stagedPath)
            rootLocation.relativize(stagedPath).toString().replace('\\', '/')
        } catch (ex: BusinessException) {
            throw ex
        } catch (ex: IOException) {
            throw BusinessException(ErrorCode.STORAGE_ERROR, "Failed to stage file for deletion", cause = ex)
        }
    }

    override fun restoreStagedFile(stagedRelativePath: String, originalRelativePath: String) {
        val staged = resolveSafeFilePath(stagedRelativePath)
        val original = resolveSafeFilePath(originalRelativePath)
        if (!Files.exists(staged, LinkOption.NOFOLLOW_LINKS)) {
            return
        }
        try {
            original.parent?.let { Files.createDirectories(it) }
            Files.move(staged, original)
        } catch (ex: IOException) {
            log.error("Failed to restore staged file {} back to {}", stagedRelativePath, originalRelativePath, ex)
        }
    }

    override fun purgeStagedFile(stagedRelativePath: String): Boolean {
        val staged = resolveSafeFilePath(stagedRelativePath)
        return try {
            Files.deleteIfExists(staged)
        } catch (ex: IOException) {
            log.error("Failed to purge staged file {} after database commit", stagedRelativePath, ex)
            false
        }
    }

    private fun validateUploadMetadata(originalFilename: String?, contentType: String?) {
        val fileName = originalFilename?.trim().orEmpty()
        if (fileName.isNotEmpty()) {
            val baseName = fileName.substringAfterLast('/').substringAfterLast('\\')
            if (!baseName.lowercase(Locale.ROOT).endsWith(".pdf")) {
                throw BusinessException(ErrorCode.UNSUPPORTED_FILE_TYPE)
            }
        }
        val normalizedType = contentType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT)
        if (!normalizedType.isNullOrEmpty() && normalizedType != StoredFile.PDF_CONTENT_TYPE) {
            throw BusinessException(ErrorCode.UNSUPPORTED_FILE_TYPE)
        }
    }

    private fun writeWithSizeLimit(inputStream: InputStream, destination: Path): Long {
        val buffer = ByteArray(8192)
        var totalBytes = 0L
        Files.newOutputStream(destination, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING).use { out ->
            while (true) {
                val read = inputStream.read(buffer)
                if (read == -1) break
                totalBytes += read
                if (totalBytes > storageProperties.maxFileSizeBytes) {
                    throw BusinessException(ErrorCode.FILE_TOO_LARGE)
                }
                out.write(buffer, 0, read)
            }
        }
        return totalBytes
    }

    private fun validatePdfFile(filePath: Path): Int? {
        val header = ByteArray(PDF_MAGIC_BYTES.size)
        val bytesRead = Files.newInputStream(filePath).use { it.read(header) }
        if (bytesRead < PDF_MAGIC_BYTES.size || !header.contentEquals(PDF_MAGIC_BYTES)) {
            throw BusinessException(ErrorCode.UNSUPPORTED_FILE_TYPE)
        }

        return try {
            Loader.loadPDF(filePath.toFile()).use { document ->
                val pages = document.numberOfPages
                if (pages <= 0) {
                    throw BusinessException(ErrorCode.INVALID_PDF_FILE, "PDF document must contain at least one page")
                }
                pages
            }
        } catch (ex: BusinessException) {
            throw ex
        } catch (ex: Exception) {
            throw BusinessException(ErrorCode.INVALID_PDF_FILE, cause = ex)
        }
    }

    private fun validateOfficeFile(filePath: Path, format: DocumentSourceFormat): Int? {
        val header = ByteArray(ZIP_MAGIC_BYTES.size)
        val bytesRead = Files.newInputStream(filePath).use { it.read(header) }
        if (bytesRead < ZIP_MAGIC_BYTES.size || !header.contentEquals(ZIP_MAGIC_BYTES)) {
            throw BusinessException(ErrorCode.UNSUPPORTED_FILE_TYPE)
        }

        return try {
            Files.newInputStream(filePath).use { input ->
                when (format) {
                    DocumentSourceFormat.PPTX -> XMLSlideShow(input).use { pptx ->
                        val count = pptx.slides.size
                        if (count <= 0) {
                            throw BusinessException(
                                ErrorCode.PDF_EXTRACTION_ERROR,
                                "PPTX presentation must contain at least one slide"
                            )
                        }
                        count
                    }
                    DocumentSourceFormat.DOCX -> XWPFDocument(input).use {
                        // Exact logical page count is determined during text extraction.
                        null
                    }
                    DocumentSourceFormat.PDF -> null
                }
            }
        } catch (ex: BusinessException) {
            throw ex
        } catch (ex: Exception) {
            throw BusinessException(
                errorCode = ErrorCode.INVALID_REQUEST,
                message = "Uploaded file is not a valid ${format.name} document",
                cause = ex
            )
        }
    }

    private fun resolveTargetDirectory(subDirectory: String?): Path {
        if (subDirectory.isNullOrBlank()) {
            return rootLocation
        }
        validatePathSyntax(subDirectory)
        val segments = subDirectory.split("/").filter { it.isNotEmpty() }
        if (segments.any { !SAFE_SEGMENT_REGEX.matches(it) }) {
            throw BusinessException(ErrorCode.INVALID_FILE_PATH, "Subdirectory contains disallowed characters")
        }
        val resolved = rootLocation.resolve(segments.joinToString("/")).normalize()
        assertInsideRoot(resolved)
        return resolved
    }

    private fun resolveSafeFilePath(relativePath: String): Path {
        validatePathSyntax(relativePath)
        val resolved = rootLocation.resolve(relativePath).normalize()
        assertInsideRoot(resolved)
        if (resolved == rootLocation) {
            throw BusinessException(ErrorCode.INVALID_FILE_PATH, "Path cannot reference storage root")
        }
        if (Files.exists(resolved, LinkOption.NOFOLLOW_LINKS) && Files.isSymbolicLink(resolved)) {
            throw BusinessException(ErrorCode.INVALID_FILE_PATH, "Symbolic links are not permitted")
        }
        return resolved
    }

    private fun validatePathSyntax(pathValue: String) {
        if (pathValue.isBlank() ||
            pathValue.contains('\u0000') ||
            pathValue.contains('\\') ||
            pathValue.contains(':') ||
            pathValue.startsWith("/")
        ) {
            throw BusinessException(ErrorCode.INVALID_FILE_PATH)
        }
        val pathObj = try {
            Path.of(pathValue)
        } catch (ex: Exception) {
            throw BusinessException(ErrorCode.INVALID_FILE_PATH, cause = ex)
        }
        if (pathObj.isAbsolute || pathObj.any { it.toString() == ".." }) {
            throw BusinessException(ErrorCode.INVALID_FILE_PATH)
        }
    }

    private fun assertInsideRoot(candidate: Path) {
        if (!candidate.startsWith(rootLocation)) {
            throw BusinessException(ErrorCode.INVALID_FILE_PATH, "Access outside storage directory is forbidden")
        }
    }

    private fun assertRealPathInsideRoot(existingPath: Path) {
        try {
            val realRoot = rootLocation.toRealPath()
            val realPath = existingPath.toRealPath()
            if (!realPath.startsWith(realRoot)) {
                throw BusinessException(ErrorCode.INVALID_FILE_PATH, "Resolved path escapes storage directory")
            }
        } catch (ex: BusinessException) {
            throw ex
        } catch (ex: IOException) {
            throw BusinessException(ErrorCode.STORAGE_ERROR, "Failed to verify storage path", cause = ex)
        }
    }

    companion object {
        private val PDF_MAGIC_BYTES = byteArrayOf(0x25, 0x50, 0x44, 0x46, 0x2D)
        private val ZIP_MAGIC_BYTES = byteArrayOf(0x50, 0x4B, 0x03, 0x04)
        private val SAFE_SEGMENT_REGEX = Regex("^[a-zA-Z0-9_-]{1,64}$")
        private const val TRASH_DIR_NAME = ".trash"
    }
}
