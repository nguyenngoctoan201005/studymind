package com.studymind.backend.config

import com.studymind.backend.ai.config.RagProperties
import com.studymind.backend.ai.config.SummaryProperties
import jakarta.annotation.PostConstruct
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Profile
import org.springframework.core.env.Environment
import java.time.Duration

@ConfigurationProperties(prefix = "app.ai.openrouter")
class OpenRouterProperties(
    val baseUrl: String = "https://openrouter.ai/api/v1",
    val apiKey: String = "",
    val model: String = "",
    val timeout: Duration = Duration.ofSeconds(90),
    val maxTokens: Int = 2048,
    val temperature: Double = 0.2,
    val reasoningEffort: String = "",
    val maxRetries: Int = 2,
    val retryDelayMs: Long = 500,
    val appName: String = "StudyMind",
    val siteUrl: String = ""
) {
    init {
        require(baseUrl.isNotBlank()) { "app.ai.openrouter.base-url must not be blank" }
        require(!baseUrl.trimEnd('/').endsWith("/chat/completions")) {
            "app.ai.openrouter.base-url must be the API base URL (e.g. https://openrouter.ai/api/v1) without /chat/completions"
        }
        require(!timeout.isZero && !timeout.isNegative) {
            "app.ai.openrouter.timeout must be positive"
        }
        require(maxTokens in 64..16_384) { "app.ai.openrouter.max-tokens must be between 64 and 16384" }
        require(temperature in 0.0..2.0) { "app.ai.openrouter.temperature must be between 0.0 and 2.0" }
        require(reasoningEffort.trim().lowercase() in setOf("", "none", "minimal", "low", "medium", "high")) {
            "app.ai.openrouter.reasoning-effort must be one of: '', 'none', 'minimal', 'low', 'medium', 'high'"
        }
        require(maxRetries in 0..5) { "app.ai.openrouter.max-retries must be between 0 and 5" }
        require(retryDelayMs >= 0) { "app.ai.openrouter.retry-delay-ms must be >= 0" }
    }
}

@Configuration
@EnableConfigurationProperties(OpenRouterProperties::class, RagProperties::class, SummaryProperties::class)
class AiConfig

@Configuration
@Profile("prod")
class ProductionConfigValidator(
    private val environment: Environment
) {
    @PostConstruct
    fun validateProductionConfiguration() {
        val ddlAuto = environment.getProperty("spring.jpa.hibernate.ddl-auto").orEmpty()
        require(ddlAuto.equals("validate", ignoreCase = true) || ddlAuto.equals("none", ignoreCase = true)) {
            "Production profile requires spring.jpa.hibernate.ddl-auto to be 'validate' or 'none', got '$ddlAuto'"
        }

        val dbPassword = environment.getProperty("spring.datasource.password").orEmpty()
        require(
            dbPassword.isNotBlank() &&
                dbPassword != "studymind123" &&
                dbPassword != "change_me_strong_db_password"
        ) {
            "Production profile requires a non-default DB_PASSWORD environment variable"
        }

        val chatProvider = environment.getProperty("spring.ai.model.chat").orEmpty()
        val apiKey = if (chatProvider.equals("openai", ignoreCase = true)) {
            environment.getProperty("spring.ai.openai.api-key").orEmpty()
        } else {
            environment.getProperty("app.ai.openrouter.api-key").orEmpty()
        }
        val model = if (chatProvider.equals("openai", ignoreCase = true)) {
            environment.getProperty("spring.ai.openai.chat.model").orEmpty()
        } else {
            environment.getProperty("app.ai.openrouter.model").orEmpty()
        }
        require(apiKey.isNotBlank() && apiKey != "replace_with_openrouter_api_key") {
            "Production profile requires a valid OPENROUTER_API_KEY environment variable"
        }
        require(model.isNotBlank()) {
            "Production profile requires a non-blank OPENROUTER_MODEL environment variable"
        }
    }
}
