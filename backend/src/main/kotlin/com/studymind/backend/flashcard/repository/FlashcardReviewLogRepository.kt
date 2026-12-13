package com.studymind.backend.flashcard.repository

import com.studymind.backend.flashcard.entity.FlashcardReviewLog
import org.springframework.data.jpa.repository.JpaRepository
import java.util.UUID

interface FlashcardReviewLogRepository : JpaRepository<FlashcardReviewLog, UUID>
