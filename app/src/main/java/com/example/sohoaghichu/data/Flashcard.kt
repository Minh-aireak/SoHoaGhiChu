package com.example.sohoaghichu.data

/**
 * Thẻ ôn tập (Flashcard) gắn với một ghi chú và lịch ôn tập theo thuật toán SM-2.
 */
data class Flashcard(
    var id: Long = -1,
    var noteId: Long = -1,
    var question: String = "",
    var answer: String = "",
    var repetitions: Int = 0,
    var intervalDays: Int = 0,
    var easeFactor: Double = 2.5,
    var nextReviewAt: Long = 0,
    var createdAt: Long = 0
)
