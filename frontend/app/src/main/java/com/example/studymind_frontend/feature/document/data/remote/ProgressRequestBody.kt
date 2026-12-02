package com.example.studymind_frontend.feature.document.data.remote

import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okio.BufferedSink
import java.io.IOException
import java.io.InputStream

/**
 * Streams a PDF from an [InputStream] supplier directly to the OkHttp network sink
 * in fixed chunks (avoiding loading up to 20 MB into heap) while reporting real byte progress.
 */
class ProgressRequestBody(
    private val contentLengthBytes: Long,
    private val mediaType: MediaType = PDF_MEDIA_TYPE,
    private val openStream: () -> InputStream?,
    private val onProgress: (bytesWritten: Long, totalBytes: Long) -> Unit
) : RequestBody() {

    override fun contentType(): MediaType = mediaType

    override fun contentLength(): Long = if (contentLengthBytes > 0L) contentLengthBytes else -1L

    override fun writeTo(sink: BufferedSink) {
        val stream = openStream()
            ?: throw IOException("Không thể mở luồng đọc tệp PDF đã chọn.")

        stream.use { input ->
            val buffer = ByteArray(BUFFER_SIZE)
            var totalWritten = 0L
            var lastReportedBytes = 0L

            onProgress(0L, contentLengthBytes)

            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                sink.write(buffer, 0, read)
                totalWritten += read

                if (totalWritten - lastReportedBytes >= PROGRESS_STEP_BYTES ||
                    (contentLengthBytes > 0L && totalWritten >= contentLengthBytes)
                ) {
                    lastReportedBytes = totalWritten
                    onProgress(totalWritten, contentLengthBytes)
                }
            }
            sink.flush()
            onProgress(totalWritten, contentLengthBytes.coerceAtLeast(totalWritten))
        }
    }

    companion object {
        val PDF_MEDIA_TYPE: MediaType = "application/pdf".toMediaType()
        private const val BUFFER_SIZE = 16 * 1024
        private const val PROGRESS_STEP_BYTES = 32 * 1024L
    }
}
