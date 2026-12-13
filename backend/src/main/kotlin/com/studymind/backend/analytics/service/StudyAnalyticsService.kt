package com.studymind.backend.analytics.service

import com.studymind.backend.analytics.dto.ContinueReadingItemResponse
import com.studymind.backend.analytics.dto.DailyStudyPointResponse
import com.studymind.backend.analytics.dto.StudyDashboardResponse
import com.studymind.backend.analytics.dto.SubjectProgressResponse
import com.studymind.backend.analytics.dto.UpcomingExamResponse
import com.studymind.backend.analytics.entity.DailyStudyStat
import com.studymind.backend.analytics.repository.DailyStudyStatRepository
import com.studymind.backend.document.repository.DocumentRepository
import com.studymind.backend.flashcard.repository.FlashcardRepository
import com.studymind.backend.quiz.repository.QuizAttemptAnswerRepository
import com.studymind.backend.quiz.repository.QuizAttemptRepository
import com.studymind.backend.subject.repository.SubjectRepository
import com.studymind.backend.user.repository.UserRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlin.math.roundToInt

@Service
class StudyAnalyticsService(
    private val dailyStatRepository: DailyStudyStatRepository,
    private val subjectRepository: SubjectRepository,
    private val documentRepository: DocumentRepository,
    private val quizAttemptRepository: QuizAttemptRepository,
    private val quizAttemptAnswerRepository: QuizAttemptAnswerRepository,
    private val flashcardRepository: FlashcardRepository,
    private val userRepository: UserRepository
) {

    @Transactional
    fun recordReadingProgressActivity(userId: UUID, zoneId: ZoneId = DEFAULT_ZONE) {
        val stat = getOrCreateDailyStat(userId, LocalDate.now(zoneId))
        stat.readingUpdates += 1
        stat.totalSeconds += ESTIMATED_READING_SECONDS_PER_UPDATE
        dailyStatRepository.saveAndFlush(stat)
    }

    @Transactional
    fun recordFlashcardReviewActivity(userId: UUID, zoneId: ZoneId = DEFAULT_ZONE) {
        val stat = getOrCreateDailyStat(userId, LocalDate.now(zoneId))
        stat.flashcardsReviewed += 1
        stat.totalSeconds += ESTIMATED_FLASHCARD_SECONDS
        dailyStatRepository.saveAndFlush(stat)
    }

    @Transactional
    fun recordQuizCompletionActivity(
        userId: UUID,
        durationSeconds: Int,
        zoneId: ZoneId = DEFAULT_ZONE
    ) {
        val stat = getOrCreateDailyStat(userId, LocalDate.now(zoneId))
        stat.quizzesCompleted += 1
        stat.totalSeconds += durationSeconds.coerceIn(MIN_QUIZ_SECONDS, MAX_SINGLE_ACTIVITY_SECONDS)
        dailyStatRepository.saveAndFlush(stat)
    }

    @Transactional(readOnly = true)
    fun getDashboard(userId: UUID, zoneIdRaw: String? = null): StudyDashboardResponse {
        val zone = parseZoneId(zoneIdRaw)
        val today = LocalDate.now(zone)
        val now = Instant.now()

        val allStats = dailyStatRepository.findAllByUser_IdOrderByStudyDateDesc(userId)
        val statByDate = allStats.associateBy { it.studyDate }
        val activeDates = allStats
            .filter { it.totalSeconds > 0 || it.flashcardsReviewed > 0 || it.quizzesCompleted > 0 || it.readingUpdates > 0 }
            .map { it.studyDate }
            .toSet()

        val (streakDays, longestStreakDays) = calculateStreaks(activeDates, today)

        val last7Days = (6L downTo 0L).map { daysAgo ->
            val date = today.minusDays(daysAgo)
            val stat = statByDate[date]
            val seconds = stat?.totalSeconds ?: 0
            val minutes = if (seconds > 0) ((seconds + 30) / 60).coerceAtLeast(1) else 0
            val active = date in activeDates
            DailyStudyPointResponse(
                date = date,
                dayLabel = shortVietnameseDayLabel(date.dayOfWeek),
                minutes = minutes,
                flashcardsReviewed = stat?.flashcardsReviewed ?: 0,
                quizzesCompleted = stat?.quizzesCompleted ?: 0,
                readingUpdates = stat?.readingUpdates ?: 0,
                active = active
            )
        }

        val todayStat = statByDate[today]
        val todayMinutes = last7Days.last().minutes
        val weeklyMinutes = last7Days.sumOf { it.minutes }

        val dueFlashcardsCount = flashcardRepository.countDueCards(userId, now, null, null, null)
        val wrongQuestionsCount = countCurrentWrongQuestions(userId)

        val allDocs = documentRepository.findAllWithSubjectByUserId(userId)
        val continueReading = allDocs
            .filter { it.lastReadPage != null && it.lastOpenedAt != null }
            .sortedWith(
                compareBy<com.studymind.backend.document.entity.Document> { doc ->
                    val pct = computeReadingPercent(doc.maxReadPage, doc.totalPages)
                    if (pct >= 100) 1 else 0
                }.thenByDescending { it.lastOpenedAt }
            )
            .take(MAX_CONTINUE_READING)
            .map { doc ->
                ContinueReadingItemResponse(
                    documentId = requireNotNull(doc.id),
                    title = doc.title,
                    subjectId = doc.subject?.id,
                    subjectName = doc.subject?.name,
                    lastReadPage = doc.lastReadPage ?: 1,
                    totalPages = doc.totalPages,
                    readingProgressPercent = computeReadingPercent(doc.maxReadPage, doc.totalPages),
                    lastOpenedAt = doc.lastOpenedAt ?: now
                )
            }

        val subjects = subjectRepository.findAllByUser_IdOrderByNameAsc(userId)
        val docsBySubject = allDocs.filter { it.subject?.id != null }.groupBy { it.subject!!.id!! }
        val quizStatsBySubject = quizAttemptRepository.summarizeCompletedBySubject(userId).associateBy { it.getSubjectId() }
        val cardStatsBySubject = flashcardRepository.countStatsBySubject(userId, now).associateBy { it.getSubjectId() }

        val subjectProgress = subjects.map { subject ->
            val sid = requireNotNull(subject.id)
            val sDocs = docsBySubject[sid].orEmpty()
            val avgReading = if (sDocs.isEmpty()) {
                0
            } else {
                sDocs.map { computeReadingPercent(it.maxReadPage, it.totalPages) }.average().roundToInt()
            }
            val qStats = quizStatsBySubject[sid]
            val cStats = cardStatsBySubject[sid]
            val daysUntil = subject.examDate?.let { ChronoUnit.DAYS.between(today, it) }

            SubjectProgressResponse(
                subjectId = sid,
                subjectName = subject.name,
                examDate = subject.examDate,
                daysUntilExam = daysUntil,
                targetWeeklyMinutes = subject.targetWeeklyMinutes,
                documentCount = sDocs.size,
                avgReadingPercent = avgReading,
                completedQuizAttempts = qStats?.getCompletedAttempts() ?: 0L,
                avgQuizScore = qStats?.getAvgScore()?.let { (it * 10.0).roundToInt() / 10.0 },
                totalCards = cStats?.getTotalCards() ?: 0L,
                dueCards = cStats?.getDueCards() ?: 0L,
                masteredCards = cStats?.getMasteredCards() ?: 0L
            )
        }

        val upcomingExams = subjectProgress
            .filter { it.examDate != null && (it.daysUntilExam ?: -1L) >= 0L }
            .sortedBy { it.daysUntilExam }
            .map { sp ->
                UpcomingExamResponse(
                    subjectId = sp.subjectId,
                    subjectName = sp.subjectName,
                    examDate = sp.examDate!!,
                    daysUntilExam = sp.daysUntilExam!!,
                    documentCount = sp.documentCount,
                    avgReadingPercent = sp.avgReadingPercent,
                    avgQuizScore = sp.avgQuizScore,
                    masteredCards = sp.masteredCards,
                    totalCards = sp.totalCards
                )
            }

        val weeklyTargetMinutes = if (subjects.isNotEmpty()) {
            subjects.sumOf { it.targetWeeklyMinutes }
        } else {
            DEFAULT_WEEKLY_TARGET_MINUTES
        }

        return StudyDashboardResponse(
            streakDays = streakDays,
            longestStreakDays = longestStreakDays,
            todayMinutes = todayMinutes,
            weeklyMinutes = weeklyMinutes,
            weeklyTargetMinutes = weeklyTargetMinutes,
            todayFlashcardsReviewed = todayStat?.flashcardsReviewed ?: 0,
            todayQuizzesCompleted = todayStat?.quizzesCompleted ?: 0,
            dueFlashcardsCount = dueFlashcardsCount,
            wrongQuestionsCount = wrongQuestionsCount,
            last7Days = last7Days,
            continueReading = continueReading,
            upcomingExams = upcomingExams,
            subjectProgress = subjectProgress
        )
    }

    private fun getOrCreateDailyStat(userId: UUID, date: LocalDate): DailyStudyStat =
        dailyStatRepository.findByUser_IdAndStudyDate(userId, date)
            ?: DailyStudyStat(
                user = userRepository.getReferenceById(userId),
                studyDate = date
            )

    private fun countCurrentWrongQuestions(userId: UUID): Int {
        val answers = quizAttemptAnswerRepository.findCompletedAnswersForUser(userId, null, null)
        val seenQuestions = HashSet<UUID>()
        var wrongCount = 0
        for (ans in answers) {
            val qid = ans.question.id ?: continue
            // Answers are ordered by answeredAt DESC, so first entry is latest attempt
            if (seenQuestions.add(qid) && !ans.isCorrect) {
                wrongCount++
            }
        }
        return wrongCount
    }

    internal fun calculateStreaks(activeDates: Set<LocalDate>, today: LocalDate): Pair<Int, Int> {
        if (activeDates.isEmpty()) return 0 to 0

        val sortedAsc = activeDates.sorted()
        var longest = 1
        var run = 1
        for (i in 1 until sortedAsc.size) {
            if (ChronoUnit.DAYS.between(sortedAsc[i - 1], sortedAsc[i]) == 1L) {
                run++
                if (run > longest) longest = run
            } else {
                run = 1
            }
        }

        // Current streak stays alive if user studied today OR yesterday (hasn't missed a full day)
        var anchor = when {
            today in activeDates -> today
            today.minusDays(1) in activeDates -> today.minusDays(1)
            else -> return 0 to longest
        }
        var current = 0
        while (anchor in activeDates) {
            current++
            anchor = anchor.minusDays(1)
        }
        return current to longest
    }

    private fun computeReadingPercent(maxReadPage: Int, totalPages: Int?): Int {
        if (totalPages == null || totalPages <= 0) return 0
        return ((maxReadPage.coerceAtLeast(0).toDouble() / totalPages.toDouble()) * 100.0)
            .roundToInt()
            .coerceIn(0, 100)
    }

    private fun parseZoneId(raw: String?): ZoneId {
        if (raw.isNullOrBlank()) return DEFAULT_ZONE
        return runCatching { ZoneId.of(raw.trim()) }.getOrDefault(DEFAULT_ZONE)
    }

    private fun shortVietnameseDayLabel(dayOfWeek: DayOfWeek): String = when (dayOfWeek) {
        DayOfWeek.MONDAY -> "T2"
        DayOfWeek.TUESDAY -> "T3"
        DayOfWeek.WEDNESDAY -> "T4"
        DayOfWeek.THURSDAY -> "T5"
        DayOfWeek.FRIDAY -> "T6"
        DayOfWeek.SATURDAY -> "T7"
        DayOfWeek.SUNDAY -> "CN"
    }

    companion object {
        val DEFAULT_ZONE: ZoneId = ZoneId.of("Asia/Ho_Chi_Minh")
        private const val ESTIMATED_READING_SECONDS_PER_UPDATE = 60
        private const val ESTIMATED_FLASHCARD_SECONDS = 20
        private const val MIN_QUIZ_SECONDS = 30
        private const val MAX_SINGLE_ACTIVITY_SECONDS = 14_400
        private const val MAX_CONTINUE_READING = 3
        private const val DEFAULT_WEEKLY_TARGET_MINUTES = 180
    }
}
