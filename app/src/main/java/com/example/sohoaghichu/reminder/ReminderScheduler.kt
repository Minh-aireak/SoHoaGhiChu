package com.example.sohoaghichu.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.TaskStackBuilder
import androidx.core.content.ContextCompat
import com.example.sohoaghichu.NoteEditActivity
import com.example.sohoaghichu.R
import com.example.sohoaghichu.ai.ContentClassifier
import com.example.sohoaghichu.ai.NoteType
import com.example.sohoaghichu.ai.PlannedReminder
import com.example.sohoaghichu.ai.ReminderPlanner
import com.example.sohoaghichu.data.Note
import com.example.sohoaghichu.data.NoteDbHelper

/**
 * Đặt / hủy thông báo nhắc bằng AlarmManager.
 * Mỗi lời nhắc là một PendingIntent riêng (requestCode = id ghi chú * 100 + slot) gửi tới ReminderReceiver.
 */
object ReminderScheduler {

    const val ACTION_REMIND = "com.example.sohoaghichu.action.REMIND"
    const val EXTRA_NOTE_ID = "extra_note_id"
    const val EXTRA_SLOT = "extra_slot"
    const val EXTRA_TITLE = "extra_title"
    const val EXTRA_TEXT = "extra_text"
    const val EXTRA_TYPE = "extra_type"

    private const val CHANNEL_ROUTINE = "routine_reminders"
    private const val CHANNEL_WORK = "work_reminders"
    private const val CHANNEL_STUDY = "study_reminders"
    private const val LEGACY_ACTION_REVIEW = "com.example.sohoaghichu.action.REVIEW"
    private const val LEGACY_REVIEW_REQUEST_CODE = 1

    /** Đặt lại toàn bộ lời nhắc của ghi chú theo danh sách mục hiện tại; trả về các lời nhắc đã đặt. */
    @JvmStatic
    @JvmOverloads
    fun scheduleNote(context: Context, note: Note, now: Long = System.currentTimeMillis()): List<PlannedReminder> {
        cancelNote(context, note.id)
        if (note.id <= 0) return emptyList()
        val planned = ReminderPlanner.plan(
            note.title, NoteType.fromKey(note.noteType), ContentClassifier.decodeTasks(note.memo), now
        )
        val am = context.getSystemService(AlarmManager::class.java) ?: return emptyList()
        for (p in planned) {
            val intent = baseIntent(context, ACTION_REMIND)
                .putExtra(EXTRA_NOTE_ID, note.id)
                .putExtra(EXTRA_SLOT, p.slot)
                .putExtra(EXTRA_TITLE, p.title)
                .putExtra(EXTRA_TEXT, p.text)
                .putExtra(EXTRA_TYPE, p.type.name)
            val pi = PendingIntent.getBroadcast(
                context, requestCode(note.id, p.slot), intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            setAlarm(am, p.triggerAt, pi)
        }
        return planned
    }

    @JvmStatic
    fun cancelNote(context: Context, noteId: Long) {
        if (noteId <= 0) return
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        for (slot in 0 until ReminderPlanner.MAX_SLOTS) {
            val pi = PendingIntent.getBroadcast(
                context, requestCode(noteId, slot), baseIntent(context, ACTION_REMIND),
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            ) ?: continue
            am.cancel(pi)
            pi.cancel()
        }
    }

    /** Đặt lại mọi lời nhắc (sau khi khởi động lại máy, cập nhật app hoặc đổi giờ hệ thống). */
    @JvmStatic
    fun rescheduleAll(context: Context) {
        for (note in NoteDbHelper.getInstance(context).getAllNotes()) {
            if (note.memo.isNotBlank()) scheduleNote(context, note)
        }
        cancelLegacyReview(context)
    }

    /** Bản cũ có báo thức nhắc ôn flashcard lúc 20:00; chức năng đã bỏ nên hủy báo thức đó. */
    private fun cancelLegacyReview(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(
            context, LEGACY_REVIEW_REQUEST_CODE, baseIntent(context, LEGACY_ACTION_REVIEW),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return
        am.cancel(pi)
        pi.cancel()
    }

    /** Android 12+ có thể chặn báo thức chính xác; khi đó thông báo vẫn có nhưng có thể trễ vài phút. */
    @JvmStatic
    fun canScheduleExact(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() ?: false
    }

    @JvmStatic
    fun canPostNotifications(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) return false
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    @JvmStatic
    fun showNoteNotification(context: Context, noteId: Long, slot: Int, title: String, text: String, type: NoteType) {
        val open = Intent(context, NoteEditActivity::class.java).putExtra(NoteEditActivity.EXTRA_NOTE_ID, noteId)
        val content = TaskStackBuilder.create(context)
            .addNextIntentWithParentStack(open)
            .getPendingIntent(requestCode(noteId, slot), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val channel = when (type) {
            NoteType.ROUTINE -> CHANNEL_ROUTINE
            NoteType.WORK -> CHANNEL_WORK
            else -> CHANNEL_STUDY
        }
        notify(context, requestCode(noteId, slot), channel, title, text, content)
    }

    /** Hiện ngay lời nhắc gần nhất của ghi chú để xem thử; trả về false nếu ghi chú chưa có mục nào. */
    @JvmStatic
    fun showPreview(context: Context, note: Note): Boolean {
        val type = NoteType.fromKey(note.noteType)
        if (type == NoteType.VOCAB || type == NoteType.GENERAL) return false
        val items = ContentClassifier.decodeTasks(note.memo)
        val first = ReminderPlanner.plan(note.title, type, items, System.currentTimeMillis()).firstOrNull()
        if (first != null) {
            showNoteNotification(context, note.id, first.slot, first.title, first.text, first.type)
            return true
        }
        val item = items.firstOrNull() ?: return false
        showNoteNotification(context, note.id, 0, note.title, item.text, type)
        return true
    }

    @JvmStatic
    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(
                    CHANNEL_ROUTINE, context.getString(R.string.channel_routine), NotificationManager.IMPORTANCE_HIGH
                ),
                NotificationChannel(
                    CHANNEL_WORK, context.getString(R.string.channel_work), NotificationManager.IMPORTANCE_HIGH
                ),
                NotificationChannel(
                    CHANNEL_STUDY, context.getString(R.string.channel_study), NotificationManager.IMPORTANCE_DEFAULT
                )
            )
        )
    }

    private fun notify(context: Context, id: Int, channel: String, title: String, text: String, content: PendingIntent?) {
        if (!canPostNotifications(context)) return
        createChannels(context)
        val notification = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(content)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (e: SecurityException) {
            // Người dùng vừa thu hồi quyền thông báo
        }
    }

    private fun setAlarm(am: AlarmManager, triggerAt: Long, pi: PendingIntent) {
        try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
                return
            }
        } catch (e: SecurityException) {
            // Không được đặt báo thức chính xác: dùng báo thức thường
        }
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
    }

    private fun baseIntent(context: Context, action: String) =
        Intent(context, ReminderReceiver::class.java).setAction(action)

    private fun requestCode(noteId: Long, slot: Int): Int = (noteId * ReminderPlanner.MAX_SLOTS + slot).toInt()
}
