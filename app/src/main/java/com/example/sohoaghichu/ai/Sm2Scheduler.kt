package com.example.sohoaghichu.ai

import com.example.sohoaghichu.data.Flashcard
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Thuật toán lặp lại ngắt quãng SuperMemo 2 (SM-2) tính lịch ôn tập Flashcard.
 *
 * Mức đánh giá quality:
 * - 1: Quên (reset số lần lặp, ôn lại sau 1 ngày)
 * - 3: Khó
 * - 4: Nhớ
 * - 5: Dễ
 */
object Sm2Scheduler {

    const val QUALITY_AGAIN = 1
    const val QUALITY_HARD = 3
    const val QUALITY_GOOD = 4
    const val QUALITY_EASY = 5
    private const val DAY_MS = 24L * 60L * 60L * 1000L

    @JvmStatic
    fun review(card: Flashcard, quality: Int, nowMillis: Long): Flashcard {
        val q = quality.coerceIn(0, 5)
        var reps = card.repetitions
        var interval = card.intervalDays
        var ef = card.easeFactor

        if (q < 3) {
            reps = 0
            interval = 1
        } else {
            interval = when (reps) {
                0 -> 1
                1 -> 6
                else -> max(1, (interval * ef).roundToInt())
            }
            reps += 1
        }

        val diff = 5 - q
        ef = max(1.3, ef + (0.1 - diff * (0.08 + diff * 0.02)))

        card.repetitions = reps
        card.intervalDays = interval
        card.easeFactor = ef
        card.nextReviewAt = nowMillis + interval * DAY_MS
        return card
    }

    /** Ước tính số ngày tới lần ôn tiếp theo để hiển thị gợi ý trên nút bấm. */
    @JvmStatic
    fun previewIntervalDays(card: Flashcard, quality: Int): Int {
        val copy = card.copy()
        review(copy, quality, 0L)
        return copy.intervalDays
    }
}
