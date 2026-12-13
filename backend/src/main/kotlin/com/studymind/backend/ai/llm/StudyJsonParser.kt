package com.studymind.backend.ai.llm

import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper

/**
 * Extracts and parses JSON payloads from LLM responses that may include
 * markdown code fences or brief surrounding prose.
 */
object StudyJsonParser {

    private val CODE_FENCE_REGEX = Regex("```(?:json)?\\s*([\\s\\S]*?)```", RegexOption.IGNORE_CASE)

    fun extractJsonString(raw: String): String {
        val trimmed = raw.trim()
        val fenced = CODE_FENCE_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.trim()
        val candidate = if (!fenced.isNullOrEmpty()) fenced else trimmed

        val objStart = candidate.indexOf('{')
        val objEnd = candidate.lastIndexOf('}')
        val arrStart = candidate.indexOf('[')
        val arrEnd = candidate.lastIndexOf(']')

        return when {
            objStart >= 0 && objEnd > objStart && (arrStart < 0 || objStart < arrStart) ->
                candidate.substring(objStart, objEnd + 1)
            arrStart >= 0 && arrEnd > arrStart ->
                candidate.substring(arrStart, arrEnd + 1)
            else -> candidate
        }
    }

    fun parseTree(objectMapper: ObjectMapper, raw: String): JsonNode =
        objectMapper.readTree(extractJsonString(raw))
}
