package com.studymind.backend.health

import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.boot.health.contributor.Health
import org.springframework.boot.health.contributor.HealthIndicator
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClient

@Component
class QdrantHealthIndicator(
    @Qualifier("qdrantRestClient")
    private val qdrantRestClient: RestClient
) : HealthIndicator {
    override fun health(): Health {
        return try {
            qdrantRestClient.get()
                .uri("/readyz")
                .retrieve()
                .toBodilessEntity()

            Health.up()
                .withDetail("database", "Qdrant")
                .build()

        } catch (e: Exception) {
            Health.down()
                .withDetail("database", "Qdrant")
                .withDetail("error", e.message ?: "Connection failed")
                .build()
        }
    }
}
