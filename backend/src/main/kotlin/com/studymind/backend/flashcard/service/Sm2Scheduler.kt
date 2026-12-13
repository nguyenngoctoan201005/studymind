package com.studymind.backend.flashcard.service

import com.studymind.backend.flashcard.enums.FlashcardReviewRating
import org.springframework.stereotype.Component
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.math.max
import kotlin.math.roundToInt

data class Sm2ScheduleResult(
    val easeFactor: Double,
    val intervalDays: Int,
    val repetitions: Int,
    val nextReviewAt: Instant
)

/**
 * Modified SM-2 spaced repetition scheduler supporting 4 study ratings:
 * AGAIN, HARD, GOOD, EASY.
 */
@Component
class Sm2Scheduler {

    fun schedule(
        currentEaseFactor: Double,
        currentIntervalDays: Int,
        currentRepetitions: Int,
        rating: FlashcardReviewRating,
        now: Instant = Instant.now()
    ): Sm2ScheduleResult {
        val safeEase = currentEaseFactor.coerceAtLeast(MIN_EASE_FACTOR)
        val safeInterval = currentIntervalDays.coerceAtLeast(0)
        val safeReps = currentRepetitions.coerceAtLeast(0)

        val (nextEase, nextInterval, nextReps) = when (rating) {
            FlashcardReviewRating.AGAIN -> {
                val updatedEase = max(MIN_EASE_FACTOR, roundTwoDecimals(safeEase - 0.20))
                Triple(updatedEase, 1, 0)
            }
            FlashcardReviewRating.HARD -> {
                val updatedEase = max(MIN_EASE_FACTOR, roundTwoDecimals(safeEase - 0.15))
                val updatedInterval = if (safeInterval == 0) {
                    1
                } else {
                    max(1, (safeInterval * 1.2).roundToInt())
                }
                val updatedReps = if (safeReps == 0) 1 else safeReps
                Triple(updatedEase, updatedInterval, updatedReps)
            }
            FlashcardReviewRating.GOOD -> {
                val updatedReps = safeReps + 1
                val updatedInterval = when (updatedReps) {
                    1 -> 1
                    2 -> 6
                    else -> max(safeInterval + 1, (safeInterval * safeEase).roundToInt())
                }
                Triple(roundTwoDecimals(safeEase), updatedInterval, updatedReps)
            }
            FlashcardReviewRating.EASY -> {
                val updatedEase = roundTwoDecimals(safeEase + 0.15)
                val updatedReps = safeReps + 1
                val updatedInterval = when (updatedReps) {
                    1 -> 4
                    2 -> 8
                    else -> max(safeInterval + 2, (safeInterval * updatedEase * 1.3).roundToInt())
                }
                Triple(updatedEase, updatedInterval, updatedReps)
            }
        }

        val cappedInterval = nextInterval.coerceIn(1, MAX_INTERVAL_DAYS)
        return Sm2ScheduleResult(
            easeFactor = nextEase,
            intervalDays = cappedInterval,
            repetitions = nextReps,
            nextReviewAt = now.plus(cappedInterval.toLong(), ChronoUnit.DAYS)
        )
    }

    fun previewIntervals(
        currentEaseFactor: Double,
        currentIntervalDays: Int,
        currentRepetitions: Int
    ): Map<FlashcardReviewRating, Int> = FlashcardReviewRating.entries.associateWith { rating ->
        schedule(
            currentEaseFactor = currentEaseFactor,
            currentIntervalDays = currentIntervalDays,
            currentRepetitions = currentRepetitions,
            rating = rating
        ).intervalDays
    }

    private fun roundTwoDecimals(value: Double): Double = (value * 100.0).roundToInt() / 100.0

    companion object {
        const val MIN_EASE_FACTOR = 1.3
        const val DEFAULT_EASE_FACTOR = 2.5
        const val MAX_INTERVAL_DAYS = 365
    }
}
