package com.studymind.backend.ai.llm

import com.studymind.backend.common.exception.BusinessException
import com.studymind.backend.common.exception.ErrorCode
import com.studymind.backend.config.OpenRouterProperties
import org.slf4j.LoggerFactory
import org.springframework.ai.chat.messages.AssistantMessage
import org.springframework.ai.chat.messages.Message
import org.springframework.ai.chat.messages.SystemMessage
import org.springframework.ai.chat.messages.UserMessage
import org.springframework.ai.chat.model.ChatModel
import org.springframework.ai.chat.prompt.Prompt
import org.springframework.ai.openai.OpenAiChatOptions
import org.springframework.beans.factory.ObjectProvider
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.http.client.SimpleClientHttpRequestFactory
import org.springframework.stereotype.Service
import org.springframework.web.client.HttpClientErrorException
import org.springframework.web.client.RestClient
import tools.jackson.databind.ObjectMapper
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

enum class LlmMessageRole {
    SYSTEM,
    USER,
    ASSISTANT
}

data class LlmMessage(
    val role: LlmMessageRole,
    val content: String
)

data class LlmResult(
    val content: String,
    val modelName: String
)

data class LlmGenerationOptions(
    val maxTokens: Int? = null,
    val temperature: Double? = null,
    val reasoningEffort: String? = null,
    val jsonMode: Boolean = false
)

interface LlmService {
    fun generate(messages: List<LlmMessage>): LlmResult

    fun generate(messages: List<LlmMessage>, options: LlmGenerationOptions): LlmResult =
        generate(messages)

    fun streamGenerate(
        messages: List<LlmMessage>,
        options: LlmGenerationOptions = LlmGenerationOptions(),
        onDelta: (String) -> Unit
    ): LlmResult {
        val result = generate(messages, options)
        if (result.content.isNotEmpty()) {
            onDelta(result.content)
        }
        return result
    }
}

@Service
class OpenRouterLlmService(
    private val chatModelProvider: ObjectProvider<ChatModel>,
    private val openRouterProperties: OpenRouterProperties,
    private val objectMapper: ObjectMapper
) : LlmService {
    private val log = LoggerFactory.getLogger(OpenRouterLlmService::class.java)
    private val timeoutExecutor = Executors.newVirtualThreadPerTaskExecutor()
    private val streamingHttpClient: HttpClient by lazy {
        HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .build()
    }

    override fun generate(messages: List<LlmMessage>): LlmResult =
        generate(messages, LlmGenerationOptions())

    override fun streamGenerate(
        messages: List<LlmMessage>,
        options: LlmGenerationOptions,
        onDelta: (String) -> Unit
    ): LlmResult {
        require(messages.isNotEmpty()) { "LLM prompt messages must not be empty" }

        val configuredModel = openRouterProperties.model.trim()
        val effectiveMaxTokens = (options.maxTokens ?: openRouterProperties.maxTokens).coerceIn(64, 16_384)
        val effectiveTemperature = (options.temperature ?: openRouterProperties.temperature).coerceIn(0.0, 2.0)
        val effectiveReasoningEffort = (options.reasoningEffort ?: openRouterProperties.reasoningEffort)
            .trim()
            .lowercase()
            .takeIf { it.isNotEmpty() }

        if (openRouterProperties.apiKey.isBlank() || configuredModel.isBlank()) {
            val result = generate(messages, options)
            if (result.content.isNotEmpty()) {
                onDelta(result.content)
            }
            return result
        }

        val payload = LinkedHashMap<String, Any>(8).apply {
            put("model", configuredModel)
            put("messages", messages.map { mapOf("role" to it.role.name.lowercase(), "content" to it.content) })
            put("max_tokens", effectiveMaxTokens)
            put("temperature", effectiveTemperature)
            put("stream", true)
            if (!effectiveReasoningEffort.isNullOrBlank()) {
                put("reasoning", mapOf("effort" to effectiveReasoningEffort))
            }
            if (options.jsonMode) {
                put("response_format", mapOf("type" to "json_object"))
            }
        }

        val uri = URI.create("${openRouterProperties.baseUrl.trimEnd('/')}/chat/completions")
        val reqBuilder = HttpRequest.newBuilder(uri)
            .timeout(openRouterProperties.timeout)
            .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
            .header(HttpHeaders.ACCEPT, MediaType.TEXT_EVENT_STREAM_VALUE)
            .header(HttpHeaders.AUTHORIZATION, "Bearer ${openRouterProperties.apiKey.trim()}")
            .header("X-Title", openRouterProperties.appName)
            .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload), StandardCharsets.UTF_8))

        if (openRouterProperties.siteUrl.isNotBlank()) {
            reqBuilder.header("HTTP-Referer", openRouterProperties.siteUrl.trim())
        }

        val response = try {
            streamingHttpClient.send(reqBuilder.build(), HttpResponse.BodyHandlers.ofInputStream())
        } catch (ex: InterruptedException) {
            Thread.currentThread().interrupt()
            throw BusinessException(ErrorCode.LLM_SERVICE_ERROR, "AI response streaming was interrupted", cause = ex)
        } catch (ex: Exception) {
            log.warn("OpenRouter SSE stream connection failed ({}); falling back to non-streaming call", ex.javaClass.simpleName)
            val fallback = generate(messages, options)
            if (fallback.content.isNotEmpty()) {
                onDelta(fallback.content)
            }
            return fallback
        }

        if (response.statusCode() !in 200..299) {
            val errSnippet = runCatching {
                response.body().use { it.readNBytes(512).toString(StandardCharsets.UTF_8) }
            }.getOrDefault("")
            log.error("OpenRouter SSE returned HTTP {}: {}", response.statusCode(), errSnippet)
            throw BusinessException(
                errorCode = ErrorCode.LLM_SERVICE_ERROR,
                message = "Failed to stream AI response from OpenRouter service (HTTP ${response.statusCode()})"
            )
        }

        val contentBuilder = StringBuilder()
        var returnedModel = configuredModel

        response.body().use { bodyStream ->
            BufferedReader(InputStreamReader(bodyStream, StandardCharsets.UTF_8)).use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    val trimmed = line.trim()
                    if (trimmed.isEmpty() || trimmed.startsWith(":")) continue
                    if (!trimmed.startsWith("data:")) continue

                    val data = trimmed.removePrefix("data:").trim()
                    if (data == "[DONE]") break
                    if (data.isEmpty()) continue

                    val root = runCatching { objectMapper.readTree(data) }.getOrNull() ?: continue
                    val chunkModel = root.path("model").asString("").trim()
                    if (chunkModel.isNotEmpty()) {
                        returnedModel = chunkModel
                    }
                    val deltaText = root.path("choices").path(0).path("delta").path("content").asString("")
                    if (deltaText.isNotEmpty()) {
                        contentBuilder.append(deltaText)
                        onDelta(deltaText)
                    }
                }
            }
        }

        val finalAnswer = contentBuilder.toString().trim()
        if (finalAnswer.isEmpty()) {
            throw BusinessException(ErrorCode.LLM_SERVICE_ERROR, "AI model returned an empty streamed response")
        }

        return LlmResult(content = finalAnswer, modelName = returnedModel)
    }

    override fun generate(messages: List<LlmMessage>, options: LlmGenerationOptions): LlmResult {
        require(messages.isNotEmpty()) { "LLM prompt messages must not be empty" }

        val configuredModel = openRouterProperties.model.trim()
        val effectiveMaxTokens = (options.maxTokens ?: openRouterProperties.maxTokens).coerceIn(64, 16_384)
        val effectiveTemperature = (options.temperature ?: openRouterProperties.temperature).coerceIn(0.0, 2.0)
        val effectiveReasoningEffort = (options.reasoningEffort ?: openRouterProperties.reasoningEffort)
            .trim()
            .lowercase()
            .takeIf { it.isNotEmpty() }
        val springChatModel = chatModelProvider.ifAvailable

        // When explicit OpenRouter reasoning effort or strict JSON mode is requested, use the direct OpenRouter REST
        // endpoint so native fields (`reasoning.effort`, `response_format`) are preserved cleanly.
        if ((effectiveReasoningEffort != null || options.jsonMode) &&
            openRouterProperties.apiKey.isNotBlank() &&
            configuredModel.isNotBlank()
        ) {
            return invokeWithRetry(
                "OpenRouter REST Chat Completions (reasoning=${effectiveReasoningEffort ?: "default"}, jsonMode=${options.jsonMode})"
            ) {
                invokeOpenRouterRest(
                    messages = messages,
                    model = configuredModel,
                    maxTokens = effectiveMaxTokens,
                    temperature = effectiveTemperature,
                    reasoningEffort = effectiveReasoningEffort,
                    jsonMode = options.jsonMode
                )
            }
        }

        if (springChatModel != null) {
            return invokeWithRetry("Spring AI OpenRouter ChatModel") {
                invokeSpringAiChatModel(
                    chatModel = springChatModel,
                    messages = messages,
                    configuredModel = configuredModel,
                    maxTokens = effectiveMaxTokens,
                    temperature = effectiveTemperature
                )
            }
        }

        if (openRouterProperties.apiKey.isNotBlank() && configuredModel.isNotBlank()) {
            return invokeWithRetry("OpenRouter REST Chat Completions") {
                invokeOpenRouterRest(
                    messages = messages,
                    model = configuredModel,
                    maxTokens = effectiveMaxTokens,
                    temperature = effectiveTemperature,
                    reasoningEffort = effectiveReasoningEffort,
                    jsonMode = options.jsonMode
                )
            }
        }

        throw BusinessException(
            errorCode = ErrorCode.LLM_SERVICE_ERROR,
            message = "AI chat model is not configured (OPENROUTER_API_KEY and OPENROUTER_MODEL are required)"
        )
    }

    private fun invokeSpringAiChatModel(
        chatModel: ChatModel,
        messages: List<LlmMessage>,
        configuredModel: String,
        maxTokens: Int,
        temperature: Double
    ): LlmResult {
        val springMessages: List<Message> = messages.map { msg ->
            when (msg.role) {
                LlmMessageRole.SYSTEM -> SystemMessage(msg.content)
                LlmMessageRole.USER -> UserMessage(msg.content)
                LlmMessageRole.ASSISTANT -> AssistantMessage(msg.content)
            }
        }

        val optionsBuilder = OpenAiChatOptions.builder()
            .maxTokens(maxTokens)
            .temperature(temperature)
        if (configuredModel.isNotBlank()) {
            optionsBuilder.model(configuredModel)
        }

        val response = chatModel.call(Prompt(springMessages, optionsBuilder.build()))
        val finishReason = response.result?.metadata?.finishReason
        if (finishReason.equals("length", ignoreCase = true)) {
            log.warn(
                "LLM response via Spring AI was truncated by maxTokens={} (model={})",
                maxTokens,
                configuredModel
            )
        }
        val text = response.result?.output?.text?.trim()
        if (text.isNullOrEmpty()) {
            throw BusinessException(ErrorCode.LLM_SERVICE_ERROR, "AI model returned an empty response")
        }

        val effectiveModel = response.metadata.model.takeIf { it.isNotBlank() }
            ?: configuredModel.ifBlank { DEFAULT_MODEL_LABEL }

        return LlmResult(content = text, modelName = effectiveModel)
    }

    private fun invokeOpenRouterRest(
        messages: List<LlmMessage>,
        model: String,
        maxTokens: Int,
        temperature: Double,
        reasoningEffort: String? = null,
        jsonMode: Boolean = false
    ): LlmResult {
        val timeoutMs = openRouterProperties.timeout.toMillis().toInt()
        val factory = SimpleClientHttpRequestFactory().apply {
            setConnectTimeout(minOf(timeoutMs, 15_000))
            setReadTimeout(timeoutMs)
        }

        val restClient = RestClient.builder()
            .baseUrl(openRouterProperties.baseUrl.trimEnd('/'))
            .requestFactory(factory)
            .build()

        val payload = LinkedHashMap<String, Any>(7).apply {
            put("model", model)
            put("messages", messages.map { mapOf("role" to it.role.name.lowercase(), "content" to it.content) })
            put("max_tokens", maxTokens)
            put("temperature", temperature)
            if (!reasoningEffort.isNullOrBlank()) {
                put("reasoning", mapOf("effort" to reasoningEffort))
            }
            if (jsonMode) {
                put("response_format", mapOf("type" to "json_object"))
            }
        }

        val requestSpec = restClient.post()
            .uri("/chat/completions")
            .contentType(MediaType.APPLICATION_JSON)
            .header(HttpHeaders.AUTHORIZATION, "Bearer ${openRouterProperties.apiKey.trim()}")
            .header("X-Title", openRouterProperties.appName)

        if (openRouterProperties.siteUrl.isNotBlank()) {
            requestSpec.header("HTTP-Referer", openRouterProperties.siteUrl.trim())
        }

        val rawBody = requestSpec
            .body(payload)
            .retrieve()
            .body(String::class.java)
            ?: throw BusinessException(ErrorCode.LLM_SERVICE_ERROR, "Empty response body from OpenRouter")

        val root = objectMapper.readTree(rawBody)
        val firstChoice = root.path("choices").path(0)
        val finishReason = firstChoice.path("finish_reason").asString("")
        if (finishReason.equals("length", ignoreCase = true)) {
            log.warn(
                "LLM response via OpenRouter REST was truncated by maxTokens={} (model={}, reasoningEffort={})",
                maxTokens,
                model,
                reasoningEffort ?: "default"
            )
        }
        val answerText = firstChoice.path("message").path("content").asString("").trim()
        if (answerText.isEmpty()) {
            throw BusinessException(ErrorCode.LLM_SERVICE_ERROR, "AI model returned an empty response")
        }

        val returnedModel = root.path("model").asString("").trim().ifEmpty { model }
        return LlmResult(content = answerText, modelName = returnedModel)
    }

    private fun invokeWithRetry(
        channelName: String,
        action: () -> LlmResult
    ): LlmResult {
        val maxRetries = openRouterProperties.maxRetries
        val timeoutMs = openRouterProperties.timeout.toMillis()
        var lastError: Throwable? = null

        for (attempt in 0..maxRetries) {
            try {
                val future = CompletableFuture.supplyAsync(action, timeoutExecutor)
                return try {
                    future.get(timeoutMs, TimeUnit.MILLISECONDS)
                } catch (ex: TimeoutException) {
                    future.cancel(true)
                    throw ex
                } catch (ex: ExecutionException) {
                    throw ex.cause ?: ex
                }
            } catch (ex: InterruptedException) {
                Thread.currentThread().interrupt()
                throw BusinessException(ErrorCode.LLM_SERVICE_ERROR, "AI response generation was interrupted", cause = ex)
            } catch (ex: BusinessException) {
                throw ex
            } catch (ex: Throwable) {
                lastError = ex
                if (!isRetryable(ex) || attempt >= maxRetries) {
                    break
                }
                val delayMs = openRouterProperties.retryDelayMs * (attempt + 1)
                log.warn(
                    "Transient LLM error via {} (attempt {}/{}), retrying in {}ms: {}",
                    channelName,
                    attempt + 1,
                    maxRetries + 1,
                    delayMs,
                    ex.javaClass.simpleName
                )
                if (delayMs > 0) {
                    try {
                        Thread.sleep(delayMs)
                    } catch (ie: InterruptedException) {
                        Thread.currentThread().interrupt()
                        throw BusinessException(ErrorCode.LLM_SERVICE_ERROR, "AI retry was interrupted", cause = ie)
                    }
                }
            }
        }

        log.error("LLM call via {} failed after {} attempt(s): {}", channelName, maxRetries + 1, lastError?.javaClass?.simpleName)
        throw BusinessException(
            errorCode = ErrorCode.LLM_SERVICE_ERROR,
            message = "Failed to generate AI response from OpenRouter service",
            cause = lastError
        )
    }

    private fun isRetryable(ex: Throwable): Boolean {
        if (ex is HttpClientErrorException) {
            return ex.statusCode.value() == 429 || ex.statusCode.value() == 408
        }
        if (ex is IllegalArgumentException) return false
        return true
    }

    companion object {
        private const val DEFAULT_MODEL_LABEL = "openrouter-configured-model"
    }
}
