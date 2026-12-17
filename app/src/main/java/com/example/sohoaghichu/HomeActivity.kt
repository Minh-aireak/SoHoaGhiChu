package com.example.sohoaghichu

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.sohoaghichu.adapter.NoteAdapter
import com.example.sohoaghichu.data.Note
import com.example.sohoaghichu.data.NoteDbHelper
import com.example.sohoaghichu.data.NoteStats
import com.example.sohoaghichu.data.UpcomingReminder
import com.example.sohoaghichu.reminder.ReminderScheduler
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Trang chủ: lời chào, thống kê nhanh, lời nhắc sắp tới, lối tắt tới các chức năng và ghi chú gần đây. */
class HomeActivity : AppCompatActivity() {

    private lateinit var db: NoteDbHelper
    private lateinit var tvGreeting: TextView
    private lateinit var tvNoteCount: TextView
    private lateinit var tvReminderCount: TextView
    private lateinit var tvTaskCount: TextView
    private lateinit var cardUpcoming: View
    private lateinit var layoutUpcoming: LinearLayout
    private lateinit var rvRecent: RecyclerView
    private lateinit var layoutRecentEmpty: View
    private val recentAdapter = NoteAdapter(onNoteClick = ::openNote, onNoteLongClick = ::openNote)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_home)
        // Biểu tượng thanh trạng thái màu trắng để nổi trên nền gradient
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = false

        db = NoteDbHelper.getInstance(this)
        // Tạo kênh thông báo và đặt lại các lời nhắc (phòng khi hệ thống đã xóa báo thức)
        ReminderScheduler.createChannels(this)
        Thread { ReminderScheduler.rescheduleAll(applicationContext) }.start()
        tvGreeting = findViewById(R.id.tvGreeting)
        cardUpcoming = findViewById(R.id.cardUpcoming)
        layoutUpcoming = findViewById(R.id.layoutUpcoming)
        rvRecent = findViewById(R.id.rvRecent)
        layoutRecentEmpty = findViewById(R.id.layoutRecentEmpty)

        tvNoteCount = bindStat(R.id.statNotes, R.string.home_stat_notes, R.color.feature_blue_fg)
        tvReminderCount = bindStat(R.id.statReminders, R.string.home_stat_reminders, R.color.feature_green_fg)
        tvTaskCount = bindStat(R.id.statTasks, R.string.home_stat_tasks, R.color.due_fg)

        bindFeature(R.id.featureNotes, R.drawable.ic_note, R.string.feature_notes_title,
            R.string.feature_notes_desc, R.color.feature_blue_bg, R.color.feature_blue_fg) { openNotes() }
        bindFeature(R.id.featureScan, R.drawable.ic_camera, R.string.feature_scan_title,
            R.string.feature_scan_desc, R.color.feature_orange_bg, R.color.feature_orange_fg) { openScan() }

        findViewById<View>(R.id.btnScanNow).setOnClickListener { openScan() }
        findViewById<View>(R.id.btnHomeSettings).setOnClickListener { openSettings() }
        findViewById<View>(R.id.btnSeeAll).setOnClickListener { openNotes() }

        rvRecent.layoutManager = LinearLayoutManager(this)
        rvRecent.adapter = recentAdapter

        val header = findViewById<View>(R.id.layoutHeader)
        val headerTop = header.paddingTop
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, 0, bars.right, bars.bottom)
            header.setPadding(header.paddingLeft, headerTop + bars.top, header.paddingRight, header.paddingBottom)
            insets
        }
    }

    override fun onResume() {
        super.onResume()
        tvGreeting.setText(greetingFor(Calendar.getInstance().get(Calendar.HOUR_OF_DAY)))

        val notes = db.getAllNotes()
        val stats = NoteStats.compute(notes, System.currentTimeMillis())
        tvNoteCount.text = stats.noteCount.toString()
        tvReminderCount.text = stats.reminderCount.toString()
        tvTaskCount.text = stats.pendingTasks.toString()
        showUpcoming(stats.upcoming.take(UPCOMING_LIMIT))

        val recent = notes.sortedByDescending { it.updatedAt }.take(RECENT_LIMIT)
        recentAdapter.submit(recent, db.getAllCategories().associate { it.id to it.name })
        rvRecent.isVisible = recent.isNotEmpty()
        layoutRecentEmpty.isVisible = recent.isEmpty()
    }

    private fun openNotes() = startActivity(Intent(this, MainActivity::class.java))

    private fun openScan() = startActivity(
        Intent(this, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_QUICK_ACTION, MainActivity.ACTION_SCAN)
    )

    private fun openSettings() = startActivity(Intent(this, SettingsActivity::class.java))

    /** Các lời nhắc gần nhất; bấm vào để mở ghi chú chứa lời nhắc đó. */
    private fun showUpcoming(items: List<UpcomingReminder>) {
        cardUpcoming.isVisible = items.isNotEmpty()
        layoutUpcoming.removeAllViews()
        val today = Calendar.getInstance()
        for (item in items) {
            val row = layoutInflater.inflate(R.layout.item_home_upcoming, layoutUpcoming, false)
            val at = Calendar.getInstance().apply { timeInMillis = item.reminder.triggerAt }
            row.findViewById<TextView>(R.id.tvUpcomingTime).text =
                SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(item.reminder.triggerAt))
            row.findViewById<TextView>(R.id.tvUpcomingDay).text = dayLabel(at, today)
            row.findViewById<TextView>(R.id.tvUpcomingTitle).text = item.reminder.text.lineSequence().first().removePrefix("• ")
            row.findViewById<TextView>(R.id.tvUpcomingNote).text = item.reminder.title
            row.setOnClickListener { openNote(item.note) }
            layoutUpcoming.addView(row)
        }
    }

    private fun dayLabel(at: Calendar, today: Calendar): String {
        val days = daysBetween(today, at)
        return when (days) {
            0 -> getString(R.string.home_day_today)
            1 -> getString(R.string.home_day_tomorrow)
            else -> SimpleDateFormat("dd/MM", Locale.getDefault()).format(at.time)
        }
    }

    private fun daysBetween(from: Calendar, to: Calendar): Int {
        val a = (from.clone() as Calendar).apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
        val b = (to.clone() as Calendar).apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
        return ((b.timeInMillis - a.timeInMillis) / 86_400_000L).toInt()
    }

    private fun openNote(note: Note) = startActivity(
        Intent(this, NoteEditActivity::class.java).putExtra(NoteEditActivity.EXTRA_NOTE_ID, note.id)
    )

    private fun bindStat(includeId: Int, @StringRes label: Int, @ColorRes valueColor: Int): TextView {
        val card = findViewById<View>(includeId)
        card.findViewById<TextView>(R.id.tvStatLabel).setText(label)
        return card.findViewById<TextView>(R.id.tvStatValue).apply {
            setTextColor(ContextCompat.getColor(this@HomeActivity, valueColor))
        }
    }

    private fun bindFeature(
        cardId: Int,
        @DrawableRes icon: Int,
        @StringRes title: Int,
        @StringRes desc: Int,
        @ColorRes iconBackground: Int,
        @ColorRes iconColor: Int,
        onClick: () -> Unit
    ) {
        val card = findViewById<View>(cardId)
        card.findViewById<ImageView>(R.id.ivFeatureIcon).apply {
            setImageResource(icon)
            backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(context, iconBackground))
            imageTintList = ColorStateList.valueOf(ContextCompat.getColor(context, iconColor))
        }
        card.findViewById<TextView>(R.id.tvFeatureTitle).setText(title)
        card.findViewById<TextView>(R.id.tvFeatureDesc).setText(desc)
        card.setOnClickListener { onClick() }
    }

    @StringRes
    private fun greetingFor(hour: Int): Int = when (hour) {
        in 4..10 -> R.string.home_greeting_morning
        in 11..12 -> R.string.home_greeting_noon
        in 13..17 -> R.string.home_greeting_afternoon
        else -> R.string.home_greeting_evening
    }

    private companion object {
        const val RECENT_LIMIT = 3
        const val UPCOMING_LIMIT = 3
    }
}
