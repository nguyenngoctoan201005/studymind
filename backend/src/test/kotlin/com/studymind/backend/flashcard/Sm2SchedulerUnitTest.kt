package com.studymind.backend.flashcard

import com.studymind.backend.flashcard.enums.FlashcardReviewRating
import com.studymind.backend.flashcard.service.Sm2Scheduler
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.temporal.ChronoUnit

class Sm2SchedulerUnitTest {

    private val scheduler = Sm2Scheduler()
    private val fixedNow = Instant.parse("2026-12-12T10:00:00Z")

    @Test
    fun `GOOD rating progresses intervals from 1 to 6 to ease-scaled days`() {
        val r1 = scheduler.schedule(2.5, 0, 0, FlashcardReviewRating.GOOD, fixedNow)
        assertEquals(1, r1.intervalDays)
        assertEquals(1, r1.repetitions)
        assertEquals(2.5, r1.easeFactor)
        assertEquals(fixedNow.plus(1, ChronoUnit.DAYS), r1.nextReviewAt)

        val r2 = scheduler.schedule(r1.easeFactor, r1.intervalDays, r1.repetitions, FlashcardReviewRating.GOOD, fixedNow)
        assertEquals(6, r2.intervalDays)
        assertEquals(2, r2.repetitions)

        val r3 = scheduler.schedule(r2.easeFactor, r2.intervalDays, r2.repetitions, FlashcardReviewRating.GOOD, fixedNow)
        assertEquals(15, r3.intervalDays)
        assertEquals(3, r3.repetitions)
    }

    @Test
    fun `AGAIN resets repetitions to 0 and clamps ease factor to 1_3`() {
        val result = scheduler.schedule(1.35, 20, 4, FlashcardReviewRating.AGAIN, fixedNow)
        assertEquals(0, result.repetitions)
        assertEquals(1, result.intervalDays)
        assertEquals(1.3, result.easeFactor)
    }

    @Test
    fun `EASY boosts ease factor and produces longer interval than GOOD`() {
        val good = scheduler.schedule(2.5, 6, 2, FlashcardReviewRating.GOOD, fixedNow)
        val easy = scheduler.schedule(2.5, 6, 2, FlashcardReviewRating.EASY, fixedNow)

        assertTrue(easy.easeFactor > good.easeFactor)
        assertTrue(easy.intervalDays > good.intervalDays)
    }

    @Test
    fun `HARD shrinks ease factor and keeps gentle interval growth`() {
        val result = scheduler.schedule(2.5, 10, 3, FlashcardReviewRating.HARD, fixedNow)
        assertEquals(2.35, result.easeFactor)
        assertEquals(12, result.intervalDays)
        assertEquals(3, result.repetitions)
    }

    @Test
    fun `previewIntervals returns all 4 ratings in ascending or equal order`() {
        val previews = scheduler.previewIntervals(2.5, 6, 2)
        assertEquals(4, previews.size)
        assertTrue(previews[FlashcardReviewRating.AGAIN]!! <= previews[FlashcardReviewRating.HARD]!!)
        assertTrue(previews[FlashcardReviewRating.HARD]!! <= previews[FlashcardReviewRating.GOOD]!!)
        assertTrue(previews[FlashcardReviewRating.GOOD]!! <= previews[FlashcardReviewRating.EASY]!!)
    }
}
