package com.studymind.backend.config

import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.client.SimpleClientHttpRequestFactory
import org.springframework.web.client.RestClient

@Configuration
class QdrantConfig {
    @Bean
    fun qdrantRestClient(
        @Value("\${qdrant.url}") qdrantUrl: String
    ): RestClient {
        val requestFactory = SimpleClientHttpRequestFactory().apply {
            setConnectTimeout(3000)
            setReadTimeout(3000)
        }

        return RestClient.builder()
            .baseUrl(qdrantUrl)
            .requestFactory(requestFactory)
            .build()
    }
}
