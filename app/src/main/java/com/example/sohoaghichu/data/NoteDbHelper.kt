package com.example.sohoaghichu.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Quản lý CSDL SQLite gồm 3 bảng quan hệ:
 * - categories (1) --- (N) notes (1) --- (N) flashcards
 */
class NoteDbHelper private constructor(context: Context) :
    SQLiteOpenHelper(context, DATABASE_NAME, null, DATABASE_VERSION) {

    companion object {
        private const val DATABASE_NAME = "so_hoa_ghi_chu.db"
        private const val DATABASE_VERSION = 2

        private const val TABLE_CATEGORIES = "categories"
        private const val CAT_ID = "id"
        private const val CAT_NAME = "name"
        private const val CAT_CREATED_AT = "created_at"

        private const val TABLE_NOTES = "notes"
        private const val COL_ID = "id"
        private const val COL_TITLE = "title"
        private const val COL_CONTENT = "content"
        private const val COL_IMAGE_PATH = "image_path"
        private const val COL_CATEGORY_ID = "category_id"
        private const val COL_IS_PINNED = "is_pinned"
        private const val COL_SUMMARY = "summary"
        private const val COL_CREATED_AT = "created_at"
        private const val COL_UPDATED_AT = "updated_at"

        private const val TABLE_FLASHCARDS = "flashcards"
        private const val FC_ID = "id"
        private const val FC_NOTE_ID = "note_id"
        private const val FC_QUESTION = "question"
        private const val FC_ANSWER = "answer"
        private const val FC_REPETITIONS = "repetitions"
        private const val FC_INTERVAL_DAYS = "interval_days"
        private const val FC_EASE_FACTOR = "ease_factor"
        private const val FC_NEXT_REVIEW_AT = "next_review_at"
        private const val FC_CREATED_AT = "created_at"

        @Volatile
        private var instance: NoteDbHelper? = null

        // @JvmStatic để phía Java gọi được NoteDbHelper.getInstance(context)
        @JvmStatic
        fun getInstance(context: Context): NoteDbHelper =
            instance ?: synchronized(this) {
                instance ?: NoteDbHelper(context.applicationContext).also { instance = it }
            }
    }

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        createCategoriesTable(db)
        db.execSQL(
            "CREATE TABLE $TABLE_NOTES (" +
                "$COL_ID INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "$COL_TITLE TEXT NOT NULL, " +
                "$COL_CONTENT TEXT NOT NULL DEFAULT '', " +
                "$COL_IMAGE_PATH TEXT, " +
                "$COL_CATEGORY_ID INTEGER REFERENCES $TABLE_CATEGORIES($CAT_ID) ON DELETE SET NULL, " +
                "$COL_IS_PINNED INTEGER NOT NULL DEFAULT 0, " +
                "$COL_SUMMARY TEXT NOT NULL DEFAULT '', " +
                "$COL_CREATED_AT INTEGER NOT NULL, " +
                "$COL_UPDATED_AT INTEGER NOT NULL)"
        )
        createFlashcardsTable(db)
        seedDefaultCategories(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            createCategoriesTable(db)
            seedDefaultCategories(db)
            db.execSQL(
                "ALTER TABLE $TABLE_NOTES ADD COLUMN $COL_CATEGORY_ID INTEGER " +
                    "REFERENCES $TABLE_CATEGORIES($CAT_ID) ON DELETE SET NULL"
            )
            db.execSQL("ALTER TABLE $TABLE_NOTES ADD COLUMN $COL_IS_PINNED INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE $TABLE_NOTES ADD COLUMN $COL_SUMMARY TEXT NOT NULL DEFAULT ''")
            createFlashcardsTable(db)
        }
    }

    private fun createCategoriesTable(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS $TABLE_CATEGORIES (" +
                "$CAT_ID INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "$CAT_NAME TEXT NOT NULL UNIQUE, " +
                "$CAT_CREATED_AT INTEGER NOT NULL)"
        )
    }

    private fun createFlashcardsTable(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS $TABLE_FLASHCARDS (" +
                "$FC_ID INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "$FC_NOTE_ID INTEGER NOT NULL REFERENCES $TABLE_NOTES($COL_ID) ON DELETE CASCADE, " +
                "$FC_QUESTION TEXT NOT NULL, " +
                "$FC_ANSWER TEXT NOT NULL, " +
                "$FC_REPETITIONS INTEGER NOT NULL DEFAULT 0, " +
                "$FC_INTERVAL_DAYS INTEGER NOT NULL DEFAULT 0, " +
                "$FC_EASE_FACTOR REAL NOT NULL DEFAULT 2.5, " +
                "$FC_NEXT_REVIEW_AT INTEGER NOT NULL, " +
                "$FC_CREATED_AT INTEGER NOT NULL)"
        )
    }

    private fun seedDefaultCategories(db: SQLiteDatabase) {
        val now = System.currentTimeMillis()
        for (name in listOf("Chung", "Học tập", "Công việc")) {
            val cv = ContentValues().apply {
                put(CAT_NAME, name)
                put(CAT_CREATED_AT, now)
            }
            db.insertWithOnConflict(TABLE_CATEGORIES, null, cv, SQLiteDatabase.CONFLICT_IGNORE)
        }
    }

    // ---------------------------------------------------------------- Categories

    fun getAllCategories(): List<Category> =
        readableDatabase.query(TABLE_CATEGORIES, null, null, null, null, null, "$CAT_ID ASC")
            .use { c ->
                val list = ArrayList<Category>()
                while (c.moveToNext()) {
                    list.add(
                        Category(
                            id = c.getLong(c.getColumnIndexOrThrow(CAT_ID)),
                            name = c.getString(c.getColumnIndexOrThrow(CAT_NAME)) ?: "",
                            createdAt = c.getLong(c.getColumnIndexOrThrow(CAT_CREATED_AT))
                        )
                    )
                }
                list
            }

    fun insertCategory(name: String): Long {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return -1
        val cv = ContentValues().apply {
            put(CAT_NAME, trimmed)
            put(CAT_CREATED_AT, System.currentTimeMillis())
        }
        return writableDatabase.insertWithOnConflict(TABLE_CATEGORIES, null, cv, SQLiteDatabase.CONFLICT_IGNORE)
    }

    // ---------------------------------------------------------------- Notes

    fun insertNote(note: Note): Long {
        val id = writableDatabase.insert(TABLE_NOTES, null, toValues(note))
        note.id = id
        return id
    }

    fun updateNote(note: Note): Int =
        writableDatabase.update(TABLE_NOTES, toValues(note), "$COL_ID = ?", arrayOf(note.id.toString()))

    fun setPinned(noteId: Long, pinned: Boolean): Int {
        val cv = ContentValues().apply {
            put(COL_IS_PINNED, if (pinned) 1 else 0)
        }
        return writableDatabase.update(TABLE_NOTES, cv, "$COL_ID = ?", arrayOf(noteId.toString()))
    }

    fun deleteNote(id: Long): Int =
        writableDatabase.delete(TABLE_NOTES, "$COL_ID = ?", arrayOf(id.toString()))

    /** Trả về null nếu không có ghi chú với id này. */
    fun getNoteById(id: Long): Note? =
        readableDatabase.query(TABLE_NOTES, null, "$COL_ID = ?", arrayOf(id.toString()), null, null, null)
            .use { c -> if (c.moveToFirst()) fromCursor(c) else null }

    /** Lấy tất cả ghi chú: ghi chú ghim lên đầu, sau đó theo thời gian cập nhật mới nhất. */
    fun getAllNotes(): List<Note> =
        readableDatabase.query(
            TABLE_NOTES, null, null, null, null, null,
            "$COL_IS_PINNED DESC, $COL_UPDATED_AT DESC"
        ).use { c ->
            val notes = ArrayList<Note>()
            while (c.moveToNext()) notes.add(fromCursor(c))
            notes
        }

    fun countNotes(): Int =
        readableDatabase.rawQuery("SELECT COUNT(*) FROM $TABLE_NOTES", null).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }

    private fun toValues(note: Note) = ContentValues().apply {
        put(COL_TITLE, note.title)
        put(COL_CONTENT, note.content)
        put(COL_IMAGE_PATH, note.imagePath)
        val catId = note.categoryId
        if (catId != null && catId > 0) put(COL_CATEGORY_ID, catId) else putNull(COL_CATEGORY_ID)
        put(COL_IS_PINNED, if (note.isPinned) 1 else 0)
        put(COL_SUMMARY, note.summary)
        put(COL_CREATED_AT, note.createdAt)
        put(COL_UPDATED_AT, note.updatedAt)
    }

    private fun fromCursor(c: Cursor): Note {
        val catIdx = c.getColumnIndexOrThrow(COL_CATEGORY_ID)
        val catId = if (c.isNull(catIdx)) null else c.getLong(catIdx)
        return Note(
            id = c.getLong(c.getColumnIndexOrThrow(COL_ID)),
            title = c.getString(c.getColumnIndexOrThrow(COL_TITLE)) ?: "",
            content = c.getString(c.getColumnIndexOrThrow(COL_CONTENT)) ?: "",
            imagePath = c.getString(c.getColumnIndexOrThrow(COL_IMAGE_PATH)),
            categoryId = catId,
            isPinned = c.getInt(c.getColumnIndexOrThrow(COL_IS_PINNED)) == 1,
            summary = c.getString(c.getColumnIndexOrThrow(COL_SUMMARY)) ?: "",
            createdAt = c.getLong(c.getColumnIndexOrThrow(COL_CREATED_AT)),
            updatedAt = c.getLong(c.getColumnIndexOrThrow(COL_UPDATED_AT))
        )
    }

    // ---------------------------------------------------------------- Flashcards

    fun insertFlashcard(card: Flashcard): Long {
        val cv = ContentValues().apply {
            put(FC_NOTE_ID, card.noteId)
            put(FC_QUESTION, card.question)
            put(FC_ANSWER, card.answer)
            put(FC_REPETITIONS, card.repetitions)
            put(FC_INTERVAL_DAYS, card.intervalDays)
            put(FC_EASE_FACTOR, card.easeFactor)
            put(FC_NEXT_REVIEW_AT, card.nextReviewAt)
            put(FC_CREATED_AT, card.createdAt)
        }
        val id = writableDatabase.insert(TABLE_FLASHCARDS, null, cv)
        card.id = id
        return id
    }

    fun updateFlashcard(card: Flashcard): Int {
        val cv = ContentValues().apply {
            put(FC_QUESTION, card.question)
            put(FC_ANSWER, card.answer)
            put(FC_REPETITIONS, card.repetitions)
            put(FC_INTERVAL_DAYS, card.intervalDays)
            put(FC_EASE_FACTOR, card.easeFactor)
            put(FC_NEXT_REVIEW_AT, card.nextReviewAt)
        }
        return writableDatabase.update(TABLE_FLASHCARDS, cv, "$FC_ID = ?", arrayOf(card.id.toString()))
    }

    fun deleteFlashcard(cardId: Long): Int =
        writableDatabase.delete(TABLE_FLASHCARDS, "$FC_ID = ?", arrayOf(cardId.toString()))

    fun getFlashcardsByNoteId(noteId: Long): List<Flashcard> =
        readableDatabase.query(
            TABLE_FLASHCARDS, null, "$FC_NOTE_ID = ?", arrayOf(noteId.toString()),
            null, null, "$FC_ID ASC"
        ).use { c ->
            val list = ArrayList<Flashcard>()
            while (c.moveToNext()) list.add(flashcardFromCursor(c))
            list
        }

    fun getDueFlashcards(nowMillis: Long): List<Flashcard> =
        readableDatabase.query(
            TABLE_FLASHCARDS, null, "$FC_NEXT_REVIEW_AT <= ?", arrayOf(nowMillis.toString()),
            null, null, "$FC_NEXT_REVIEW_AT ASC, $FC_ID ASC"
        ).use { c ->
            val list = ArrayList<Flashcard>()
            while (c.moveToNext()) list.add(flashcardFromCursor(c))
            list
        }

    fun getAllFlashcards(): List<Flashcard> =
        readableDatabase.query(TABLE_FLASHCARDS, null, null, null, null, null, "$FC_NEXT_REVIEW_AT ASC, $FC_ID ASC")
            .use { c ->
                val list = ArrayList<Flashcard>()
                while (c.moveToNext()) list.add(flashcardFromCursor(c))
                list
            }

    fun countDueFlashcards(nowMillis: Long): Int =
        readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM $TABLE_FLASHCARDS WHERE $FC_NEXT_REVIEW_AT <= ?",
            arrayOf(nowMillis.toString())
        ).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }

    fun countAllFlashcards(): Int =
        readableDatabase.rawQuery("SELECT COUNT(*) FROM $TABLE_FLASHCARDS", null).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }

    private fun flashcardFromCursor(c: Cursor) = Flashcard(
        id = c.getLong(c.getColumnIndexOrThrow(FC_ID)),
        noteId = c.getLong(c.getColumnIndexOrThrow(FC_NOTE_ID)),
        question = c.getString(c.getColumnIndexOrThrow(FC_QUESTION)) ?: "",
        answer = c.getString(c.getColumnIndexOrThrow(FC_ANSWER)) ?: "",
        repetitions = c.getInt(c.getColumnIndexOrThrow(FC_REPETITIONS)),
        intervalDays = c.getInt(c.getColumnIndexOrThrow(FC_INTERVAL_DAYS)),
        easeFactor = c.getDouble(c.getColumnIndexOrThrow(FC_EASE_FACTOR)),
        nextReviewAt = c.getLong(c.getColumnIndexOrThrow(FC_NEXT_REVIEW_AT)),
        createdAt = c.getLong(c.getColumnIndexOrThrow(FC_CREATED_AT))
    )
}
