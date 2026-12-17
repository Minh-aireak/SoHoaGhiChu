package com.example.sohoaghichu.data

import com.example.sohoaghichu.ai.ContentClassifier
import com.example.sohoaghichu.ai.DueTime
import com.example.sohoaghichu.ai.NoteType
import com.example.sohoaghichu.ai.PlannedReminder
import com.example.sohoaghichu.ai.ReminderPlanner
import com.example.sohoaghichu.ai.TaskItem

/** Lời nhắc sắp tới kèm ghi chú chứa nó (để mở ghi chú khi bấm vào). */
data class UpcomingReminder(val note: Note, val reminder: PlannedReminder)

/** Việc chưa xong kèm ghi chú chứa nó; due = null khi không đọc được hạn chót. */
data class PendingTask(val note: Note, val task: TaskItem, val due: DueTime?)

/** Số liệu tổng hợp cho trang chủ và màn Cài đặt. */
data class NoteStats(
    val noteCount: Int,
    val reminderCount: Int,
    val pendingTasks: Int,
    val upcoming: List<UpcomingReminder>,
    val pending: List<PendingTask>
) {
    companion object {
        @JvmStatic
        fun compute(notes: List<Note>, now: Long): NoteStats {
            val upcoming = ArrayList<UpcomingReminder>()
            val pending = ArrayList<PendingTask>()
            for (note in notes) {
                val type = NoteType.fromKey(note.noteType)
                if (type == NoteType.VOCAB || type == NoteType.GENERAL || note.memo.isBlank()) continue
                val items = ContentClassifier.decodeTasks(note.memo)
                if (type == NoteType.WORK) {
                    items.filter { !it.isDone }
                        .forEach { pending.add(PendingTask(note, it, ContentClassifier.parseDue(it.due, now))) }
                }
                ReminderPlanner.plan(note.title, type, items, now).forEach { upcoming.add(UpcomingReminder(note, it)) }
            }
            upcoming.sortBy { it.reminder.triggerAt }
            // Việc có hạn sớm nhất lên đầu, việc không rõ hạn xếp cuối
            pending.sortBy { it.due?.millis ?: Long.MAX_VALUE }
            return NoteStats(notes.size, upcoming.size, pending.size, upcoming, pending)
        }
    }
}
