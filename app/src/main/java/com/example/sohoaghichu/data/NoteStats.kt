package com.example.sohoaghichu.data

import com.example.sohoaghichu.ai.ContentClassifier
import com.example.sohoaghichu.ai.NoteType
import com.example.sohoaghichu.ai.PlannedReminder
import com.example.sohoaghichu.ai.ReminderPlanner

/** Lời nhắc sắp tới kèm ghi chú chứa nó (để mở ghi chú khi bấm vào). */
data class UpcomingReminder(val note: Note, val reminder: PlannedReminder)

/** Số liệu tổng hợp cho trang chủ và màn Cài đặt. */
data class NoteStats(
    val noteCount: Int,
    val reminderCount: Int,
    val pendingTasks: Int,
    val upcoming: List<UpcomingReminder>
) {
    companion object {
        @JvmStatic
        fun compute(notes: List<Note>, now: Long): NoteStats {
            val upcoming = ArrayList<UpcomingReminder>()
            var pending = 0
            for (note in notes) {
                val type = NoteType.fromKey(note.noteType)
                if (type == NoteType.VOCAB || type == NoteType.GENERAL || note.memo.isBlank()) continue
                val items = ContentClassifier.decodeTasks(note.memo)
                if (type == NoteType.WORK) pending += ContentClassifier.countPending(items)
                ReminderPlanner.plan(note.title, type, items, now).forEach { upcoming.add(UpcomingReminder(note, it)) }
            }
            upcoming.sortBy { it.reminder.triggerAt }
            return NoteStats(notes.size, upcoming.size, pending, upcoming)
        }
    }
}
