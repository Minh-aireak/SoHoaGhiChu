package com.example.sohoaghichu.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.sohoaghichu.ai.NoteType
import com.example.sohoaghichu.data.NoteDbHelper

/** Nhận báo thức để hiện thông báo, và đặt lại lời nhắc khi khởi động máy / cập nhật app / đổi giờ. */
class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val appContext = context.applicationContext
        val pending = goAsync()
        Thread {
            try {
                handle(appContext, intent)
            } finally {
                pending.finish()
            }
        }.start()
    }

    private fun handle(context: Context, intent: Intent) {
        val db = NoteDbHelper.getInstance(context)
        when (intent.action) {
            ReminderScheduler.ACTION_REMIND -> {
                val noteId = intent.getLongExtra(ReminderScheduler.EXTRA_NOTE_ID, -1)
                val note = db.getNoteById(noteId) ?: return
                ReminderScheduler.showNoteNotification(
                    context, noteId,
                    intent.getIntExtra(ReminderScheduler.EXTRA_SLOT, 0),
                    intent.getStringExtra(ReminderScheduler.EXTRA_TITLE).orEmpty(),
                    intent.getStringExtra(ReminderScheduler.EXTRA_TEXT).orEmpty(),
                    NoteType.fromKey(intent.getStringExtra(ReminderScheduler.EXTRA_TYPE))
                )
                // Đặt lần nhắc kế tiếp (lịch hằng ngày, mốc hằng năm); cộng 1 phút để không nhắc lặp lại lần vừa xong
                ReminderScheduler.scheduleNote(context, note, System.currentTimeMillis() + 60_000)
            }
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> ReminderScheduler.rescheduleAll(context)
        }
    }
}
