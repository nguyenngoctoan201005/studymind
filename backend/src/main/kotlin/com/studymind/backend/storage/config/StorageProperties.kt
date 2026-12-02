package com.studymind.backend.storage.config

import org.springframework.boot.context.properties.ConfigurationProperties
import java.nio.file.Path

@ConfigurationProperties(prefix = "app.storage")
class StorageProperties(
    val uploadDir: String = "./uploads",
    val maxFileSizeBytes: Long = DEFAULT_MAX_FILE_SIZE_BYTES
) {
    init {
        require(uploadDir.isNotBlank()) { "app.storage.upload-dir must not be blank" }
        require(maxFileSizeBytes > 0) { "app.storage.max-file-size-bytes must be positive" }
    }

    fun rootPath(): Path = Path.of(uploadDir).toAbsolutePath().normalize()

    companion object {
        const val DEFAULT_MAX_FILE_SIZE_BYTES: Long = 20L * 1024 * 1024
    }
}
