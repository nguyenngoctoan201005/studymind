package com.studymind.backend.subject.service

import com.studymind.backend.common.exception.BusinessException
import com.studymind.backend.common.exception.ErrorCode
import com.studymind.backend.common.response.PageResponse
import com.studymind.backend.document.repository.DocumentRepository
import com.studymind.backend.subject.dto.CreateSubjectRequest
import com.studymind.backend.subject.dto.SubjectResponse
import com.studymind.backend.subject.dto.UpdateSubjectRequest
import com.studymind.backend.subject.entity.Subject
import com.studymind.backend.subject.mapper.SubjectMapper
import com.studymind.backend.subject.repository.SubjectRepository
import com.studymind.backend.user.repository.UserRepository
import org.slf4j.LoggerFactory
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class SubjectService(
    private val subjectRepository: SubjectRepository,
    private val documentRepository: DocumentRepository,
    private val userRepository: UserRepository,
    private val subjectMapper: SubjectMapper
) {
    private val log = LoggerFactory.getLogger(SubjectService::class.java)

    @Transactional
    fun createSubject(
        userId: UUID,
        request: CreateSubjectRequest
    ): SubjectResponse {
        val normalizedName = normalizeAndValidateName(request.name)
        val normalizedDescription = normalizeDescription(request.description)

        if (subjectRepository.existsByUser_IdAndNameIgnoreCase(userId, normalizedName)) {
            throw BusinessException(
                errorCode = ErrorCode.SUBJECT_ALREADY_EXISTS,
                message = "Subject '$normalizedName' already exists"
            )
        }

        val saved = try {
            subjectRepository.saveAndFlush(
                Subject(
                    user = userRepository.getReferenceById(userId),
                    name = normalizedName,
                    description = normalizedDescription,
                    examDate = request.examDate,
                    targetWeeklyMinutes = normalizeTargetWeeklyMinutes(request.targetWeeklyMinutes) ?: 180
                )
            )
        } catch (ex: DataIntegrityViolationException) {
            throw BusinessException(
                errorCode = ErrorCode.SUBJECT_ALREADY_EXISTS,
                message = "Subject '$normalizedName' already exists",
                cause = ex
            )
        }

        log.info("Created subject id={} userId={}", saved.id, userId)
        return subjectMapper.toResponse(saved, documentCount = 0L)
    }

    @Transactional(readOnly = true)
    fun listSubjects(
        userId: UUID,
        page: Int = DEFAULT_PAGE,
        size: Int = DEFAULT_SIZE,
        keyword: String? = null,
        sortRaw: String? = null
    ): PageResponse<SubjectResponse> {
        validatePagination(page, size)
        val sort = parseSort(sortRaw)
        val escapedKeyword = buildLikePattern(keyword)

        val pageable = PageRequest.of(page, size, sort)
        val subjectPage = subjectRepository.searchUserSubjects(
            userId = userId,
            escapedKeyword = escapedKeyword,
            pageable = pageable
        )

        val subjectIds = subjectPage.content.mapNotNull { it.id }
        if (subjectIds.isEmpty()) {
            return PageResponse.from(subjectPage.map { subjectMapper.toResponse(it, 0L) })
        }

        val countBySubjectId = documentRepository
            .countByUserIdAndSubjectIdIn(userId, subjectIds)
            .associate { it.getSubjectId() to it.getDocumentCount() }

        val mapped = subjectPage.map { subject ->
            subjectMapper.toResponse(
                subject = subject,
                documentCount = countBySubjectId[subject.id!!] ?: 0L
            )
        }

        return PageResponse.from(mapped)
    }

    @Transactional(readOnly = true)
    fun getSubjectDetail(
        userId: UUID,
        subjectId: UUID
    ): SubjectResponse {
        val subject = subjectRepository.findByIdAndUser_Id(subjectId, userId)
            ?: throw BusinessException(ErrorCode.SUBJECT_NOT_FOUND)

        val documentCount = documentRepository.countByUser_IdAndSubject_Id(userId, subjectId)
        return subjectMapper.toResponse(subject, documentCount)
    }

    @Transactional
    fun updateSubject(
        userId: UUID,
        subjectId: UUID,
        request: UpdateSubjectRequest
    ): SubjectResponse {
        val subject = subjectRepository.findByIdAndUser_Id(subjectId, userId)
            ?: throw BusinessException(ErrorCode.SUBJECT_NOT_FOUND)

        if (request.name != null) {
            val normalizedName = normalizeAndValidateName(request.name)
            if (subjectRepository.existsByUser_IdAndNameIgnoreCaseAndIdNot(userId, normalizedName, subjectId)) {
                throw BusinessException(
                    errorCode = ErrorCode.SUBJECT_ALREADY_EXISTS,
                    message = "Subject '$normalizedName' already exists"
                )
            }
            subject.name = normalizedName
        }

        if (request.description != null) {
            subject.description = normalizeDescription(request.description)
        }

        if (request.clearExamDate) {
            subject.examDate = null
        } else if (request.examDate != null) {
            subject.examDate = request.examDate
        }

        if (request.targetWeeklyMinutes != null) {
            subject.targetWeeklyMinutes = normalizeTargetWeeklyMinutes(request.targetWeeklyMinutes)!!
        }

        val saved = try {
            subjectRepository.saveAndFlush(subject)
        } catch (ex: DataIntegrityViolationException) {
            throw BusinessException(
                errorCode = ErrorCode.SUBJECT_ALREADY_EXISTS,
                message = "Subject '${subject.name}' already exists",
                cause = ex
            )
        }

        val documentCount = documentRepository.countByUser_IdAndSubject_Id(userId, subjectId)
        return subjectMapper.toResponse(saved, documentCount)
    }

    @Transactional
    fun deleteSubject(
        userId: UUID,
        subjectId: UUID
    ) {
        val subject = subjectRepository.findByIdAndUser_Id(subjectId, userId)
            ?: throw BusinessException(ErrorCode.SUBJECT_NOT_FOUND)

        subjectRepository.delete(subject)
        subjectRepository.flush()

        log.info("Deleted subject id={} userId={}", subjectId, userId)
    }

    private fun normalizeAndValidateName(raw: String?): String {
        val cleaned = raw.orEmpty()
            .filter { ch -> ch >= ' ' && ch != '\u007F' }
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()

        if (cleaned.isEmpty()) {
            throw BusinessException(
                errorCode = ErrorCode.VALIDATION_ERROR,
                message = "Validation failed",
                fieldErrors = mapOf("name" to "Subject name must not be blank")
            )
        }
        if (cleaned.length > MAX_NAME_LENGTH) {
            throw BusinessException(
                errorCode = ErrorCode.VALIDATION_ERROR,
                message = "Validation failed",
                fieldErrors = mapOf("name" to "Subject name must not exceed $MAX_NAME_LENGTH characters")
            )
        }
        return cleaned
    }

    private fun normalizeDescription(raw: String?): String? {
        if (raw == null) return null
        val cleaned = raw
            .filter { ch -> ch == '\n' || ch == '\t' || (ch >= ' ' && ch != '\u007F') }
            .trim()
        if (cleaned.length > MAX_DESCRIPTION_LENGTH) {
            throw BusinessException(
                errorCode = ErrorCode.VALIDATION_ERROR,
                message = "Validation failed",
                fieldErrors = mapOf("description" to "Description must not exceed $MAX_DESCRIPTION_LENGTH characters")
            )
        }
        return cleaned.ifEmpty { null }
    }

    private fun normalizeTargetWeeklyMinutes(raw: Int?): Int? {
        if (raw == null) return null
        if (raw !in 15..10080) {
            throw BusinessException(
                errorCode = ErrorCode.VALIDATION_ERROR,
                message = "Validation failed",
                fieldErrors = mapOf("targetWeeklyMinutes" to "targetWeeklyMinutes must be between 15 and 10080")
            )
        }
        return raw
    }

    private fun validatePagination(page: Int, size: Int) {
        if (page < 0 || size !in 1..MAX_PAGE_SIZE) {
            throw BusinessException(
                errorCode = ErrorCode.INVALID_PAGINATION,
                message = "Invalid pagination parameters: page must be >= 0 and size must be between 1 and $MAX_PAGE_SIZE"
            )
        }
    }

    private fun parseSort(sortRaw: String?): Sort {
        val effective = sortRaw?.trim().takeUnless { it.isNullOrEmpty() } ?: DEFAULT_SORT
        val parts = effective.split(",")
        if (parts.size > 2) {
            throw BusinessException(
                errorCode = ErrorCode.INVALID_SORT_FIELD,
                message = "Invalid sort parameter '$effective'. Expected format: field,(asc|desc)"
            )
        }

        val field = parts[0].trim()
        if (field !in ALLOWED_SORT_FIELDS) {
            throw BusinessException(
                errorCode = ErrorCode.INVALID_SORT_FIELD,
                message = "Invalid sort field '$field'. Allowed fields: ${ALLOWED_SORT_FIELDS.joinToString(", ")}"
            )
        }

        val direction = if (parts.size == 2) {
            when (parts[1].trim().lowercase()) {
                "asc" -> Sort.Direction.ASC
                "desc" -> Sort.Direction.DESC
                else -> throw BusinessException(
                    errorCode = ErrorCode.INVALID_SORT_FIELD,
                    message = "Invalid sort direction '${parts[1].trim()}'. Allowed values: asc, desc"
                )
            }
        } else {
            Sort.Direction.ASC
        }

        return Sort.by(
            Sort.Order(direction, field),
            Sort.Order(direction, "id")
        )
    }

    private fun buildLikePattern(keyword: String?): String? {
        val trimmed = keyword?.trim()
        if (trimmed.isNullOrEmpty()) return null
        val escaped = trimmed
            .lowercase()
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_")
        return "%$escaped%"
    }

    companion object {
        const val DEFAULT_PAGE = 0
        const val DEFAULT_SIZE = 20
        const val MAX_PAGE_SIZE = 100
        const val DEFAULT_SORT = "name,asc"
        const val MAX_NAME_LENGTH = 150
        const val MAX_DESCRIPTION_LENGTH = 2_000

        private val ALLOWED_SORT_FIELDS = setOf("name", "createdAt", "updatedAt")
        private val MULTI_SPACE_REGEX = Regex("\\s+")
    }
}
