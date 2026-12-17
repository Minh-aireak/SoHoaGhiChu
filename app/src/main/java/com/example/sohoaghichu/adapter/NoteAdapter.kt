package com.example.sohoaghichu.adapter

import android.annotation.SuppressLint
import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.example.sohoaghichu.R
import com.example.sohoaghichu.ai.ContentClassifier
import com.example.sohoaghichu.ai.NoteType
import com.example.sohoaghichu.data.Note
import com.example.sohoaghichu.util.DateTimeUtils
import java.io.File

class NoteAdapter(
    private val onNoteClick: (Note) -> Unit,
    private val onNoteLongClick: (Note) -> Unit
) : RecyclerView.Adapter<NoteAdapter.NoteViewHolder>() {

    private val notes = ArrayList<Note>()
    private var categoryNames: Map<Long, String> = emptyMap()

    @SuppressLint("NotifyDataSetChanged")
    fun submit(data: List<Note>, categories: Map<Long, String> = categoryNames) {
        notes.clear()
        notes.addAll(data)
        categoryNames = categories
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): NoteViewHolder {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_note, parent, false)
        return NoteViewHolder(v)
    }

    override fun onBindViewHolder(h: NoteViewHolder, position: Int) {
        val note = notes[position]
        h.tvTitle.text = note.title
        h.ivPinned.visibility = if (note.isPinned) View.VISIBLE else View.GONE

        val context = h.itemView.context
        val type = NoteType.fromKey(note.noteType)
        val previewSource = note.content.ifBlank { note.summary }
        val snippet = previewSource.take(SNIPPET_LENGTH).replace(Regex("\\s+"), " ").trim()
        h.tvSnippet.text = memoSnippet(context, type, note.memo) ?: snippet.ifEmpty { context.getString(R.string.no_content) }
        bindTypeBadge(h.tvType, type)

        val dateText = DateTimeUtils.format(note.updatedAt)
        val catName = note.categoryId?.let { categoryNames[it] }
        h.tvDate.text = if (!catName.isNullOrBlank()) "$catName · $dateText" else dateText

        if (note.hasImage()) {
            h.ivThumb.scaleType = ImageView.ScaleType.CENTER_CROP
            Glide.with(h.ivThumb).load(File(note.imagePath!!)).into(h.ivThumb)
        } else {
            Glide.with(h.ivThumb).clear(h.ivThumb)
            h.ivThumb.scaleType = ImageView.ScaleType.CENTER
            h.ivThumb.setImageResource(R.drawable.ic_image)
        }

        h.itemView.setOnClickListener { onNoteClick(note) }
        h.itemView.setOnLongClickListener {
            onNoteLongClick(note)
            true
        }
    }

    override fun getItemCount(): Int = notes.size

    /**
     * Ghi nhớ công việc hiện số việc còn lại, lịch sinh hoạt hiện các giờ nhắc,
     * ghi chú tiếng Anh hiện các từ vựng thay cho đoạn trích nội dung.
     */
    private fun memoSnippet(context: android.content.Context, type: NoteType, memo: String): String? {
        if (type == NoteType.VOCAB) {
            val words = ContentClassifier.decodeVocab(memo)
            if (words.isEmpty()) return null
            return context.getString(R.string.memo_snippet_vocab, words.size, words.joinToString(", ") { it.word })
        }
        val items = ContentClassifier.decodeTasks(memo)
        if (items.isEmpty()) return null
        return when (type) {
            NoteType.WORK -> {
                val pending = items.filter { !it.isDone }
                if (pending.isEmpty()) {
                    context.getString(R.string.memo_snippet_done, items.size)
                } else {
                    context.getString(
                        R.string.memo_snippet, pending.size, items.size, pending.joinToString(" · ") { it.text }
                    )
                }
            }
            NoteType.ROUTINE -> context.getString(
                R.string.memo_snippet_routine, items.joinToString(" · ") { it.due }
            )
            else -> null
        }
    }

    private fun bindTypeBadge(view: TextView, type: NoteType) {
        val (label, bg, fg) = when (type) {
            NoteType.VOCAB -> Triple(R.string.badge_vocab, R.color.feature_purple_bg, R.color.feature_purple_fg)
            NoteType.WORK -> Triple(R.string.badge_work, R.color.feature_orange_bg, R.color.feature_orange_fg)
            NoteType.ROUTINE -> Triple(R.string.badge_routine, R.color.feature_green_bg, R.color.feature_green_fg)
            NoteType.STUDY -> Triple(R.string.badge_study, R.color.feature_blue_bg, R.color.feature_blue_fg)
            NoteType.GENERAL -> {
                view.visibility = View.GONE
                return
            }
        }
        view.visibility = View.VISIBLE
        view.setText(label)
        view.backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(view.context, bg))
        view.setTextColor(ContextCompat.getColor(view.context, fg))
    }

    class NoteViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val ivThumb: ImageView = itemView.findViewById(R.id.ivThumb)
        val tvTitle: TextView = itemView.findViewById(R.id.tvTitle)
        val ivPinned: ImageView = itemView.findViewById(R.id.ivPinned)
        val tvSnippet: TextView = itemView.findViewById(R.id.tvSnippet)
        val tvType: TextView = itemView.findViewById(R.id.tvType)
        val tvDate: TextView = itemView.findViewById(R.id.tvDate)
    }

    private companion object {
        const val SNIPPET_LENGTH = 200
    }
}
