package com.example.sohoaghichu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.example.sohoaghichu.ai.Sm2Scheduler;
import com.example.sohoaghichu.data.Flashcard;

import org.junit.Test;

public class Sm2SchedulerTest {

    private static final long DAY_MS = 24L * 60L * 60L * 1000L;

    @Test
    public void firstSuccessfulReviewsFollow1And6DayIntervals() {
        Flashcard card = new Flashcard();
        long now = 1_000_000L;

        Sm2Scheduler.review(card, Sm2Scheduler.QUALITY_GOOD, now);
        assertEquals(1, card.getRepetitions());
        assertEquals(1, card.getIntervalDays());
        assertEquals(now + DAY_MS, card.getNextReviewAt());

        Sm2Scheduler.review(card, Sm2Scheduler.QUALITY_GOOD, now);
        assertEquals(2, card.getRepetitions());
        assertEquals(6, card.getIntervalDays());
        assertEquals(now + 6 * DAY_MS, card.getNextReviewAt());
    }

    @Test
    public void thirdReviewScalesByEaseFactor() {
        Flashcard card = new Flashcard();
        Sm2Scheduler.review(card, Sm2Scheduler.QUALITY_EASY, 0L);
        Sm2Scheduler.review(card, Sm2Scheduler.QUALITY_EASY, 0L);
        Sm2Scheduler.review(card, Sm2Scheduler.QUALITY_EASY, 0L);

        assertEquals(3, card.getRepetitions());
        assertTrue(card.getIntervalDays() >= 15);
        assertTrue(card.getEaseFactor() > 2.5);
    }

    @Test
    public void againResetsRepetitionsAndIntervalToOneDay() {
        Flashcard card = new Flashcard();
        card.setRepetitions(4);
        card.setIntervalDays(20);
        card.setEaseFactor(2.5);

        Sm2Scheduler.review(card, Sm2Scheduler.QUALITY_AGAIN, 5_000L);
        assertEquals(0, card.getRepetitions());
        assertEquals(1, card.getIntervalDays());
        assertEquals(5_000L + DAY_MS, card.getNextReviewAt());
    }

    @Test
    public void easeFactorNeverDropsBelowMinimum() {
        Flashcard card = new Flashcard();
        for (int i = 0; i < 10; i++) {
            Sm2Scheduler.review(card, 0, 0L);
        }
        assertTrue(card.getEaseFactor() >= 1.3);
    }
}
