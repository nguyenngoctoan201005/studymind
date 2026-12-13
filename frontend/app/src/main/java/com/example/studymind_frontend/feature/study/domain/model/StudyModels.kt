package com.example.studymind_frontend.feature.study.domain.model

data class DailyStudyPoint(
    val date: String,
    val dayLabel: String,
    val minutes: Int,
    val flashcardsReviewed: Int,
    val quizzesCompleted: Int,
    val readingUpdates: Int,
    val active: Boolean
)

data class ContinueReadingItem(
    val documentId: String,
    val title: String,
    val subjectId: String?,
    val subjectName: String?,
    val lastReadPage: Int,
    val totalPages: Int?,
    val readingProgressPercent: Int,
    val lastOpenedAt: String
)

data class UpcomingExamItem(
    val subjectId: String,
    val subjectName: String,
    val examDate: String,
    val daysUntilExam: Long,
    val documentCount: Int,
    val avgReadingPercent: Int,
    val avgQuizScore: Double?,
    val masteredCards: Long,
    val totalCards: Long
)

data class SubjectProgressItem(
    val subjectId: String,
    val subjectName: String,
    val examDate: String?,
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

data class StudyDashboard(
    val streakDays: Int,
    val longestStreakDays: Int,
    val todayMinutes: Int,
    val weeklyMinutes: Int,
    val weeklyTargetMinutes: Int,
    val todayFlashcardsReviewed: Int,
    val todayQuizzesCompleted: Int,
    val dueFlashcardsCount: Long,
    val wrongQuestionsCount: Int,
    val last7Days: List<DailyStudyPoint>,
    val continueReading: List<ContinueReadingItem>,
    val upcomingExams: List<UpcomingExamItem>,
    val subjectProgress: List<SubjectProgressItem>
)
