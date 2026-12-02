package com.studymind.backend.config

import io.swagger.v3.oas.models.Components
import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.info.Info
import io.swagger.v3.oas.models.security.SecurityRequirement
import io.swagger.v3.oas.models.security.SecurityScheme
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
@ConditionalOnProperty(prefix = "springdoc.api-docs", name = ["enabled"], havingValue = "true")
class OpenApiConfig {
    @Bean
    fun studyMindOpenApi(): OpenAPI = OpenAPI()
        .info(
            Info()
                .title("StudyMind API")
                .version("v1")
                .description("StudyMind Backend REST API")
        )
        .addSecurityItem(SecurityRequirement().addList(BEARER_SCHEME_NAME))
        .components(
            Components().addSecuritySchemes(
                BEARER_SCHEME_NAME,
                SecurityScheme()
                    .name(BEARER_SCHEME_NAME)
                    .type(SecurityScheme.Type.HTTP)
                    .scheme("bearer")
                    .bearerFormat("JWT")
            )
        )

    companion object {
        const val BEARER_SCHEME_NAME = "bearerAuth"
    }
}
