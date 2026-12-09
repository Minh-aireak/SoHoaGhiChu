package com.example.sohoaghichu

import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.example.sohoaghichu.ai.Sm2Scheduler
import com.example.sohoaghichu.data.Flashcard
import com.example.sohoaghichu.data.NoteDbHelper
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView

/**
 * Màn hình ôn tập Flashcard theo thuật toán Spaced Repetition SM-2.
 */
class FlashcardReviewActivity : AppCompatActivity() {

    private lateinit var toolbar: MaterialToolbar
    private lateinit var layoutReview: LinearLayout
    private lateinit var layoutEmpty: LinearLayout
    private lateinit var layoutActions: LinearLayout
    private lateinit var tvProgress: TextView
    private lateinit var cardFlashcard: MaterialCardView
    private lateinit var tvCardSide: TextView
    private lateinit var tvCardText: TextView
    private lateinit var tvEmptyReview: TextView
    private lateinit var btnReviewAll: MaterialButton
    private lateinit var btnAgain: MaterialButton
    private lateinit var btnHard: MaterialButton
    private lateinit var btnGood: MaterialButton
    private lateinit var btnEasy: MaterialButton

    private lateinit var db: NoteDbHelper
    private val queue = ArrayList<Flashcard>()
    private var currentIndex = 0
    private var showingAnswer = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_flashcard_review)

        toolbar = findViewById(R.id.toolbar)
        layoutReview = findViewById(R.id.layoutReview)
        layoutEmpty = findViewById(R.id.layoutEmpty)
        layoutActions = findViewById(R.id.layoutActions)
        tvProgress = findViewById(R.id.tvProgress)
        cardFlashcard = findViewById(R.id.cardFlashcard)
        tvCardSide = findViewById(R.id.tvCardSide)
        tvCardText = findViewById(R.id.tvCardText)
        tvEmptyReview = findViewById(R.id.tvEmptyReview)
        btnReviewAll = findViewById(R.id.btnReviewAll)
        btnAgain = findViewById(R.id.btnAgain)
        btnHard = findViewById(R.id.btnHard)
        btnGood = findViewById(R.id.btnGood)
        btnEasy = findViewById(R.id.btnEasy)

        val appBar = findViewById<AppBarLayout>(R.id.appBar)
        toolbar.setNavigationOnClickListener { finish() }

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, 0, bars.right, bars.bottom)
            appBar.setPadding(0, bars.top, 0, 0)
            insets
        }

        db = NoteDbHelper.getInstance(this)
        cardFlashcard.setOnClickListener { flipCard() }
        btnAgain.setOnClickListener { submitReview(Sm2Scheduler.QUALITY_AGAIN) }
        btnHard.setOnClickListener { submitReview(Sm2Scheduler.QUALITY_HARD) }
        btnGood.setOnClickListener { submitReview(Sm2Scheduler.QUALITY_GOOD) }
        btnEasy.setOnClickListener { submitReview(Sm2Scheduler.QUALITY_EASY) }
        btnReviewAll.setOnClickListener { loadCards(includeAll = true) }

        loadCards(includeAll = false)
    }

    private fun loadCards(includeAll: Boolean) {
        queue.clear()
        val now = System.currentTimeMillis()
        queue.addAll(if (includeAll) db.getAllFlashcards() else db.getDueFlashcards(now))
        currentIndex = 0
        if (queue.isEmpty()) {
            showEmptyState()
        } else {
            layoutReview.visibility = View.VISIBLE
            layoutEmpty.visibility = View.GONE
            showCurrentCard()
        }
    }

    private fun showCurrentCard() {
        val card = queue[currentIndex]
        showingAnswer = false
        tvProgress.text = getString(R.string.review_progress, currentIndex + 1, queue.size)
        tvCardSide.text = getString(R.string.review_front_label)
        tvCardText.text = card.question
        layoutActions.visibility = View.INVISIBLE

        btnAgain.text = getString(R.string.sm2_again, Sm2Scheduler.previewIntervalDays(card, Sm2Scheduler.QUALITY_AGAIN))
        btnHard.text = getString(R.string.sm2_hard, Sm2Scheduler.previewIntervalDays(card, Sm2Scheduler.QUALITY_HARD))
        btnGood.text = getString(R.string.sm2_good, Sm2Scheduler.previewIntervalDays(card, Sm2Scheduler.QUALITY_GOOD))
        btnEasy.text = getString(R.string.sm2_easy, Sm2Scheduler.previewIntervalDays(card, Sm2Scheduler.QUALITY_EASY))
    }

    private fun flipCard() {
        if (queue.isEmpty() || currentIndex >= queue.size) return
        val card = queue[currentIndex]
        showingAnswer = !showingAnswer
        if (showingAnswer) {
            tvCardSide.text = getString(R.string.review_back_label)
            tvCardText.text = card.answer
            layoutActions.visibility = View.VISIBLE
        } else {
            tvCardSide.text = getString(R.string.review_front_label)
            tvCardText.text = card.question
        }
    }

    private fun submitReview(quality: Int) {
        if (currentIndex >= queue.size) return
        val card = queue[currentIndex]
        Sm2Scheduler.review(card, quality, System.currentTimeMillis())
        db.updateFlashcard(card)

        currentIndex++
        if (currentIndex < queue.size) {
            showCurrentCard()
        } else {
            Toast.makeText(this, R.string.review_completed, Toast.LENGTH_SHORT).show()
            showEmptyState()
        }
    }

    private fun showEmptyState() {
        layoutReview.visibility = View.GONE
        layoutEmpty.visibility = View.VISIBLE
        val total = db.countAllFlashcards()
        if (total == 0) {
            tvEmptyReview.text = getString(R.string.review_empty_all)
            btnReviewAll.visibility = View.GONE
        } else {
            tvEmptyReview.text = getString(R.string.review_empty_due)
            btnReviewAll.text = getString(R.string.btn_review_all, total)
            btnReviewAll.visibility = View.VISIBLE
        }
    }
}
