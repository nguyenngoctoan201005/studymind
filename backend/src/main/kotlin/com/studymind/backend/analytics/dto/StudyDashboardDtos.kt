package com.studymind.backend.analytics.dto

import java.time.Instant
import java.time.LocalDate
import java.util.UUID

data class DailyStudyPointResponse(
    val date: LocalDate,
    val dayLabel: String,
    val minutes: Int,
    val flashcardsReviewed: Int,
    val quizzesCompleted: Int,
    val readingUpdates: Int,
    val active: Boolean
)

data class ContinueReadingItemResponse(
    val documentId: UUID,
    val title: String,
    val subjectId: UUID?,
    val subjectName: String?,
    val lastReadPage: Int,
    val totalPages: Int?,
    val readingProgressPercent: Int,
    val lastOpenedAt: Instant
)

data class UpcomingExamResponse(
    val subjectId: UUID,
    val subjectName: String,
    val examDate: LocalDate,
    val daysUntilExam: Long,
    val documentCount: Int,
    val avgReadingPercent: Int,
    val avgQuizScore: Double?,
    val masteredCards: Long,
    val totalCards: Long
)

data class SubjectProgressResponse(
    val subjectId: UUID,
    val subjectName: String,
    val examDate: LocalDate?,
    val daysUntilExam: Long?,
    val targetWeeklyMinutes: Int,
    val documentCount: Int,
    val avgReadingPercent: Int,
    val completedQuizAttempts: Long,
    val avgQuizScore: Double?,
    val totalCards: Long,
    val dueCards: Long,
    val masteredCards: Long
)

data class StudyDashboardResponse(
    val streakDays: Int,
    val longestStreakDays: Int,
    val todayMinutes: Int,
    val weeklyMinutes: Int,
    val weeklyTargetMinutes: Int,
    val todayFlashcardsReviewed: Int,
    val todayQuizzesCompleted: Int,
    val dueFlashcardsCount: Long,
    val wrongQuestionsCount: Int,
    val last7Days: List<DailyStudyPointResponse>,
    val continueReading: List<ContinueReadingItemResponse>,
    val upcomingExams: List<UpcomingExamResponse>,
    val subjectProgress: List<SubjectProgressResponse>
)
