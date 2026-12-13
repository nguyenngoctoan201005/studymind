package com.example.studymind_frontend.feature.study.data.remote

import com.example.studymind_frontend.feature.study.domain.model.*
import kotlinx.serialization.Serializable

@Serializable
data class DailyStudyPointDto(
    val date: String,
    val dayLabel: String,
    val minutes: Int = 0,
    val flashcardsReviewed: Int = 0,
    val quizzesCompleted: Int = 0,
    val readingUpdates: Int = 0,
    val active: Boolean = false
)

@Serializable
data class ContinueReadingItemDto(
    val documentId: String,
    val title: String,
    val subjectId: String? = null,
    val subjectName: String? = null,
    val lastReadPage: Int = 1,
    val totalPages: Int? = null,
    val readingProgressPercent: Int = 0,
    val lastOpenedAt: String
)

@Serializable
data class UpcomingExamDto(
    val subjectId: String,
    val subjectName: String,
    val examDate: String,
    val daysUntilExam: Long = 0L,
    val documentCount: Int = 0,
    val avgReadingPercent: Int = 0,
    val avgQuizScore: Double? = null,
    val masteredCards: Long = 0L,
    val totalCards: Long = 0L
)

@Serializable
data class SubjectProgressDto(
    val subjectId: String,
    val subjectName: String,
    val examDate: String? = null,
    val daysUntilExam: Long? = null,
    val targetWeeklyMinutes: Int = 180,
    val documentCount: Int = 0,
    val avgReadingPercent: Int = 0,
    val completedQuizAttempts: Long = 0L,
    val avgQuizScore: Double? = null,
    val totalCards: Long = 0L,
    val dueCards: Long = 0L,
    val masteredCards: Long = 0L
)

@Serializable
data class StudyDashboardResponseDto(
    val streakDays: Int = 0,
    val longestStreakDays: Int = 0,
    val todayMinutes: Int = 0,
    val weeklyMinutes: Int = 0,
    val weeklyTargetMinutes: Int = 180,
    val todayFlashcardsReviewed: Int = 0,
    val todayQuizzesCompleted: Int = 0,
    val dueFlashcardsCount: Long = 0L,
    val wrongQuestionsCount: Int = 0,
    val last7Days: List<DailyStudyPointDto> = emptyList(),
    val continueReading: List<ContinueReadingItemDto> = emptyList(),
    val upcomingExams: List<UpcomingExamDto> = emptyList(),
    val subjectProgress: List<SubjectProgressDto> = emptyList()
)

internal fun StudyDashboardResponseDto.toDomain(): StudyDashboard = StudyDashboard(
    streakDays = streakDays,
    longestStreakDays = longestStreakDays,
    todayMinutes = todayMinutes,
    weeklyMinutes = weeklyMinutes,
    weeklyTargetMinutes = weeklyTargetMinutes,
    todayFlashcardsReviewed = todayFlashcardsReviewed,
    todayQuizzesCompleted = todayQuizzesCompleted,
    dueFlashcardsCount = dueFlashcardsCount,
    wrongQuestionsCount = wrongQuestionsCount,
    last7Days = last7Days.map {
        DailyStudyPoint(
            date = it.date,
            dayLabel = it.dayLabel,
            minutes = it.minutes,
            flashcardsReviewed = it.flashcardsReviewed,
            quizzesCompleted = it.quizzesCompleted,
            readingUpdates = it.readingUpdates,
            active = it.active
        )
    },
    continueReading = continueReading.map {
        ContinueReadingItem(
            documentId = it.documentId,
            title = it.title,
            subjectId = it.subjectId,
            subjectName = it.subjectName,
            lastReadPage = it.lastReadPage,
            totalPages = it.totalPages,
            readingProgressPercent = it.readingProgressPercent,
            lastOpenedAt = it.lastOpenedAt
        )
    },
    upcomingExams = upcomingExams.map {
        UpcomingExamItem(
            subjectId = it.subjectId,
            subjectName = it.subjectName,
            examDate = it.examDate,
            daysUntilExam = it.daysUntilExam,
            documentCount = it.documentCount,
            avgReadingPercent = it.avgReadingPercent,
            avgQuizScore = it.avgQuizScore,
            masteredCards = it.masteredCards,
            totalCards = it.totalCards
        )
    },
    subjectProgress = subjectProgress.map {
        SubjectProgressItem(
            subjectId = it.subjectId,
            subjectName = it.subjectName,
            examDate = it.examDate,
            daysUntilExam = it.daysUntilExam,
            targetWeeklyMinutes = it.targetWeeklyMinutes,
            documentCount = it.documentCount,
            avgReadingPercent = it.avgReadingPercent,
            completedQuizAttempts = it.completedQuizAttempts,
            avgQuizScore = it.avgQuizScore,
            totalCards = it.totalCards,
            dueCards = it.dueCards,
            masteredCards = it.masteredCards
        )
    }
)
