package com.studymind.backend.config

import com.studymind.backend.document.config.DocumentProcessingProperties
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.annotation.EnableAsync
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import java.util.concurrent.ThreadPoolExecutor

@Configuration
@EnableAsync
@EnableConfigurationProperties(DocumentProcessingProperties::class)
class AsyncConfig(
    private val processingProperties: DocumentProcessingProperties
) {
    @Bean(name = ["documentProcessingExecutor"])
    fun documentProcessingExecutor(): ThreadPoolTaskExecutor = ThreadPoolTaskExecutor().apply {
        corePoolSize = processingProperties.workerCorePoolSize
        maxPoolSize = processingProperties.workerMaxPoolSize
        queueCapacity = processingProperties.workerQueueCapacity
        setThreadNamePrefix("studymind-doc-worker-")
        setRejectedExecutionHandler(ThreadPoolExecutor.AbortPolicy())
        setWaitForTasksToCompleteOnShutdown(true)
        setAwaitTerminationSeconds(30)
        initialize()
    }
}
