package com.studymind.backend.note.repository

import com.studymind.backend.note.entity.StudyNote
import com.studymind.backend.note.enums.NoteColorTag
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.util.UUID

interface StudyNoteRepository : JpaRepository<StudyNote, UUID> {
    @Query(
        """
        SELECT n
        FROM StudyNote n
        LEFT JOIN FETCH n.document
        LEFT JOIN FETCH n.subject
        WHERE n.id = :id
          AND n.user.id = :userId
        """
    )
    fun findDetailByIdAndUserId(
        @Param("id") id: UUID,
        @Param("userId") userId: UUID
    ): StudyNote?

    @Query(
        value = """
        SELECT n
        FROM StudyNote n
        LEFT JOIN FETCH n.document
        LEFT JOIN FETCH n.subject
        WHERE n.user.id = :userId
          AND (:documentId IS NULL OR n.document.id = :documentId)
          AND (:subjectId IS NULL OR n.subject.id = :subjectId)
          AND (:colorTag IS NULL OR n.colorTag = :colorTag)
          AND (
              :escapedKeyword IS NULL
              OR LOWER(n.title) LIKE :escapedKeyword ESCAPE '\'
              OR LOWER(n.content) LIKE :escapedKeyword ESCAPE '\'
          )
        """,
        countQuery = """
        SELECT COUNT(n)
        FROM StudyNote n
        WHERE n.user.id = :userId
          AND (:documentId IS NULL OR n.document.id = :documentId)
          AND (:subjectId IS NULL OR n.subject.id = :subjectId)
          AND (:colorTag IS NULL OR n.colorTag = :colorTag)
          AND (
              :escapedKeyword IS NULL
              OR LOWER(n.title) LIKE :escapedKeyword ESCAPE '\'
              OR LOWER(n.content) LIKE :escapedKeyword ESCAPE '\'
          )
        """
    )
    fun searchUserNotes(
        @Param("userId") userId: UUID,
        @Param("documentId") documentId: UUID?,
        @Param("subjectId") subjectId: UUID?,
        @Param("colorTag") colorTag: NoteColorTag?,
        @Param("escapedKeyword") escapedKeyword: String?,
        pageable: Pageable
    ): Page<StudyNote>
}
