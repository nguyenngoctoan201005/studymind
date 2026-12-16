package com.example.studymind_frontend.feature.document.data.storage

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.studymind_frontend.feature.document.domain.model.DocumentSourceFormat
import com.example.studymind_frontend.feature.document.domain.model.DownloadedPdfResult
import java.io.File
import java.io.IOException
import java.io.InputStream

/**
 * Abstraction for persisting a streamed document download (PDF, PPTX, DOCX) onto the user's device.
 */
interface PdfDeviceSaver {
    fun savePdfStream(
        fileName: String,
        inputStream: InputStream,
        mimeType: String = DocumentSourceFormat.PDF.mimeType
    ): DownloadedPdfResult
}

class AndroidPdfDeviceSaver(
    private val context: Context
) : PdfDeviceSaver {

    override fun savePdfStream(
        fileName: String,
        inputStream: InputStream,
        mimeType: String
    ): DownloadedPdfResult {
        val resolvedMime = resolveMimeType(fileName, mimeType)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            saveViaMediaStore(fileName, inputStream, resolvedMime)
        } else {
            saveViaAppDownloadsDir(fileName, inputStream)
        }
    }

    private fun saveViaMediaStore(
        fileName: String,
        inputStream: InputStream,
        mimeType: String
    ): DownloadedPdfResult {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, mimeType)
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/StudyMind")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }

        val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(collection, values)
            ?: throw IOException("Không thể tạo tệp trong thư mục Downloads.")

        var written = 0L
        try {
            val out = resolver.openOutputStream(uri)
                ?: throw IOException("Không thể mở luồng ghi tệp tải xuống.")
            out.use { output ->
                written = copyStream(inputStream, output)
            }

            val publishValues = ContentValues().apply {
                put(MediaStore.Downloads.IS_PENDING, 0)
            }
            resolver.update(uri, publishValues, null, null)
            return DownloadedPdfResult(
                fileName = fileName,
                savedLocationDescription = "Downloads/StudyMind/$fileName",
                bytesWritten = written
            )
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw t
        }
    }

    private fun saveViaAppDownloadsDir(fileName: String, inputStream: InputStream): DownloadedPdfResult {
        val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        val targetDir = File(baseDir, "StudyMind").apply { if (!exists()) mkdirs() }
        val targetFile = resolveUniqueFile(targetDir, fileName)
        var written = 0L
        try {
            targetFile.outputStream().use { output ->
                written = copyStream(inputStream, output)
            }
            return DownloadedPdfResult(
                fileName = targetFile.name,
                savedLocationDescription = "Downloads/StudyMind/${targetFile.name}",
                bytesWritten = written
            )
        } catch (t: Throwable) {
            targetFile.delete()
            throw t
        }
    }

    private fun resolveUniqueFile(dir: File, fileName: String): File {
        var candidate = File(dir, fileName)
        if (!candidate.exists()) return candidate
        val dotIndex = fileName.lastIndexOf('.')
        val (stem, ext) = if (dotIndex > 0 && dotIndex < fileName.lastIndex) {
            fileName.substring(0, dotIndex) to fileName.substring(dotIndex)
        } else {
            fileName to ""
        }
        var counter = 1
        while (candidate.exists()) {
            candidate = File(dir, "${stem}_($counter)$ext")
            counter++
        }
        return candidate
    }

    private fun resolveMimeType(fileName: String, candidateMime: String?): String {
        DocumentSourceFormat.fromMimeType(candidateMime)?.let { return it.mimeType }
        DocumentSourceFormat.fromFileName(fileName)?.let { return it.mimeType }
        val normalized = candidateMime?.substringBefore(';')?.trim()?.lowercase().orEmpty()
        return normalized.ifEmpty { DocumentSourceFormat.PDF.mimeType }
    }

    private fun copyStream(input: InputStream, output: java.io.OutputStream): Long {
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            output.write(buffer, 0, read)
            total += read
        }
        output.flush()
        return total
    }
}
