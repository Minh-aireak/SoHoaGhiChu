package com.example.sohoaghichu.ai

import java.util.Calendar

/** Một lần nhắc đã tính sẵn thời điểm; slot phân biệt các lời nhắc của cùng một ghi chú. */
data class PlannedReminder(
    val slot: Int,
    val triggerAt: Long,
    val title: String,
    val text: String,
    val type: NoteType
)

/**
 * Tính thời điểm thông báo cho từng mục của ghi chú (không phụ thuộc Android nên kiểm thử được):
 * - Lịch sinh hoạt: nhắc đúng giờ mỗi ngày.
 * - Công việc chưa xong: nhắc trước hạn 1 ngày và trước 1 giờ (chỉ có ngày thì nhắc 8:00 sáng hôm đó).
 * - Học tập: nhắc "Ngày này năm xưa" lúc 8:00 vào đúng ngày của mốc lịch sử mỗi năm.
 * Lời nhắc lặp lại chỉ đặt lần gần nhất; khi thông báo hiện xong sẽ tính lại lần kế tiếp.
 * Nhiều việc cùng hạn được gộp thành một thông báo.
 */
object ReminderPlanner {

    const val MAX_SLOTS = 100
    private const val DEFAULT_MINUTES = 8 * 60
    private const val HOUR_MS = 3_600_000L
    private const val DAY_MS = 24 * HOUR_MS

    private class WorkHit(val slot: Int, val at: Long, val prefix: String, val item: TaskItem)

    @JvmStatic
    fun plan(noteTitle: String, type: NoteType, items: List<TaskItem>, now: Long): List<PlannedReminder> {
        val result = ArrayList<PlannedReminder>()
        val workHits = ArrayList<WorkHit>()
        items.forEachIndexed { index, item ->
            val slot = index * 2
            if (slot + 1 >= MAX_SLOTS) return@forEachIndexed
            when (type) {
                NoteType.ROUTINE -> {
                    val minutes = ContentClassifier.parseClockMinutes(item.due.ifBlank { item.text })
                    if (minutes >= 0) {
                        result.add(
                            PlannedReminder(
                                slot, nextDaily(minutes, now),
                                ContentClassifier.formatMinutes(minutes) + " · " + noteTitle, item.text, type
                            )
                        )
                    }
                }
                NoteType.WORK -> {
                    if (item.isDone) return@forEachIndexed
                    val due = ContentClassifier.parseDue(item.due, now) ?: return@forEachIndexed
                    val dayBefore = due.millis - DAY_MS
                    if (dayBefore > now) workHits.add(WorkHit(slot, dayBefore, "Còn 1 ngày", item))
                    val last = if (due.hasTime) due.millis - HOUR_MS else due.millis
                    if (last > now) {
                        workHits.add(WorkHit(slot + 1, last, if (due.hasTime) "Còn 1 giờ" else "Hôm nay đến hạn", item))
                    }
                }
                NoteType.STUDY -> {
                    val date = ContentClassifier.findDate(item.due) ?: return@forEachIndexed
                    result.add(
                        PlannedReminder(
                            slot, nextYearly(date[0], date[1], DEFAULT_MINUTES, now),
                            "Ngày này năm xưa · " + item.due, item.text, type
                        )
                    )
                }
                else -> Unit
            }
        }
        for (group in workHits.groupBy { it.at }.values) {
            val first = group[0]
            if (group.size == 1) {
                result.add(
                    PlannedReminder(
                        first.slot, first.at, first.prefix + ": " + first.item.text,
                        "Hạn: " + first.item.due + " · " + noteTitle, NoteType.WORK
                    )
                )
            } else {
                result.add(
                    PlannedReminder(
                        first.slot, first.at, first.prefix + ": " + group.size + " việc · " + noteTitle,
                        group.joinToString("\n") { "• " + it.item.text } + "\nHạn: " + first.item.due, NoteType.WORK
                    )
                )
            }
        }
        return result.sortedBy { it.triggerAt }
    }

    /** Lần gần nhất (sau thời điểm now) của giờ minutes trong ngày. */
    @JvmStatic
    fun nextDaily(minutes: Int, now: Long): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, minutes / 60)
            set(Calendar.MINUTE, minutes % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (cal.timeInMillis <= now) cal.add(Calendar.DAY_OF_YEAR, 1)
        return cal.timeInMillis
    }

    /** Lần gần nhất (sau thời điểm now) của ngày day/month, lúc minutes trong ngày. */
    @JvmStatic
    fun nextYearly(day: Int, month: Int, minutes: Int, now: Long): Long {
        val cal = Calendar.getInstance()
        cal.timeInMillis = now
        val year = cal.get(Calendar.YEAR)
        for (y in year..year + 1) {
            cal.clear()
            cal.set(y, month - 1, day, minutes / 60, minutes % 60, 0)
            if (cal.timeInMillis > now) return cal.timeInMillis
        }
        return cal.timeInMillis
    }
}
