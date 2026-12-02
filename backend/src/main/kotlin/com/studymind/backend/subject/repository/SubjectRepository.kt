
package com.studymind.backend.subject.repository

import com.studymind.backend.subject.entity.Subject
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.util.UUID

interface SubjectRepository :
    JpaRepository<Subject, UUID> {
    fun findAllByUser_IdOrderByNameAsc(
        userId: UUID
    ): List<Subject>

    fun findByIdAndUser_Id(
        id: UUID,
        userId: UUID
    ): Subject?

    fun existsByIdAndUser_Id(
        id: UUID,
        userId: UUID
    ): Boolean

    fun existsByUser_IdAndName(
        userId: UUID,
        name: String
    ): Boolean

    fun existsByUser_IdAndNameAndIdNot(
        userId: UUID,
        name: String,
        id: UUID
    ): Boolean

    fun existsByUser_IdAndNameIgnoreCase(
        userId: UUID,
        name: String
    ): Boolean

    fun existsByUser_IdAndNameIgnoreCaseAndIdNot(
        userId: UUID,
        name: String,
        id: UUID
    ): Boolean

    @Query(
        value = """
        SELECT s
        FROM Subject s
        WHERE s.user.id = :userId
          AND (
              :escapedKeyword IS NULL
              OR LOWER(s.name) LIKE :escapedKeyword ESCAPE '\'
              OR (s.description IS NOT NULL AND LOWER(s.description) LIKE :escapedKeyword ESCAPE '\')
          )
        """,
        countQuery = """
        SELECT COUNT(s)
        FROM Subject s
        WHERE s.user.id = :userId
          AND (
              :escapedKeyword IS NULL
              OR LOWER(s.name) LIKE :escapedKeyword ESCAPE '\'
              OR (s.description IS NOT NULL AND LOWER(s.description) LIKE :escapedKeyword ESCAPE '\')
          )
        """
    )
    fun searchUserSubjects(
        @Param("userId") userId: UUID,
        @Param("escapedKeyword") escapedKeyword: String?,
        pageable: Pageable
    ): Page<Subject>

}
