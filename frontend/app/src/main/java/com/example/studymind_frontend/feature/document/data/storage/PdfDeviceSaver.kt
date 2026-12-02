package com.example.studymind_frontend.feature.document.data.storage

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.studymind_frontend.feature.document.domain.model.DownloadedPdfResult
import java.io.File
import java.io.IOException
import java.io.InputStream

/**
 * Abstraction for persisting a streamed PDF download onto the user's device.
 */
interface PdfDeviceSaver {
    fun savePdfStream(fileName: String, inputStream: InputStream): DownloadedPdfResult
}

class AndroidPdfDeviceSaver(
    private val context: Context
) : PdfDeviceSaver {

    override fun savePdfStream(fileName: String, inputStream: InputStream): DownloadedPdfResult {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            saveViaMediaStore(fileName, inputStream)
        } else {
            saveViaAppDownloadsDir(fileName, inputStream)
        }
    }

    private fun saveViaMediaStore(fileName: String, inputStream: InputStream): DownloadedPdfResult {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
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
        val stem = fileName.removeSuffix(".pdf")
        var counter = 1
        while (candidate.exists()) {
            candidate = File(dir, "${stem}_($counter).pdf")
            counter++
        }
        return candidate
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
