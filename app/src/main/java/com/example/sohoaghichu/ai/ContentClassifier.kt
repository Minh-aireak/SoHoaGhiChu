package com.example.sohoaghichu.ai

import com.example.sohoaghichu.util.TextNormalizer
import java.util.Calendar
import java.util.Locale

/** Loại nội dung của ghi chú, mỗi loại được xử lý theo một cách riêng. */
enum class NoteType {
    /** Tiếng Anh: tạo danh sách từ vựng (từ, phiên âm, từ loại, nghĩa, câu ví dụ). */
    VOCAB,

    /** Công việc: ghi nhớ gồm tóm tắt và việc cần làm, nhắc trước hạn chót. */
    WORK,

    /** Kiến thức học tập: tóm tắt, các mốc ngày tháng để tra cứu, nhắc vào đúng ngày đó hằng năm. */
    STUDY,

    /** Lịch sinh hoạt lặp lại mỗi ngày (ví dụ lịch uống thuốc): nhắc đúng giờ hằng ngày. */
    ROUTINE,

    /** Còn lại: chỉ tóm tắt. */
    GENERAL;

    companion object {
        @JvmStatic
        fun fromKey(key: String?): NoteType =
            entries.firstOrNull { it.name.equals(key?.trim(), ignoreCase = true) } ?: GENERAL
    }
}

/** Một từ vựng tiếng Anh trong danh sách từ vựng của ghi chú. */
data class VocabItem(
    val word: String,
    val ipa: String = "",
    val pos: String = "",
    val meaning: String = "",
    val example: String = ""
) {
    /** Phiên âm dạng /.../, rỗng nếu không có. */
    fun ipaText(): String {
        val clean = ipa.trim().trim('/', '[', ']').trim()
        return if (clean.isEmpty()) "" else "/$clean/"
    }

    /** Từ loại viết tắt không có ngoặc, ví dụ "n", "v", "adj". */
    fun posText(): String = pos.trim().trim('(', ')').trim()

    /** Một dòng để xuất tệp: "lantern /ˈlæntən/ (n): đèn lồng. Ví dụ: ..." */
    fun toPlainText(): String = buildString {
        append(word.trim())
        if (ipaText().isNotEmpty()) append(' ').append(ipaText())
        if (posText().isNotEmpty()) append(" (").append(posText()).append(')')
        if (meaning.isNotBlank()) append(": ").append(meaning.trim())
        if (example.isNotBlank()) append(". Ví dụ: ").append(example.trim())
    }
}

/**
 * Một mục của ghi nhớ: việc cần làm (due = hạn chót), mục lịch sinh hoạt (due = giờ HH:mm)
 * hoặc mốc thời gian trong bài học (due = ngày dd/MM/yyyy).
 */
data class TaskItem(
    var text: String,
    var due: String = "",
    var isDone: Boolean = false
)

/** Thời điểm đến hạn đã quy đổi; hasTime = false nghĩa là ghi chú chỉ có ngày, không có giờ. */
data class DueTime(val millis: Long, val hasTime: Boolean)

/**
 * Nhận diện loại nội dung và tách từ vựng, việc cần làm, giờ nhắc, mốc ngày hoàn toàn offline.
 * Khi có Gemini, AI sẽ phân loại và trích xuất chính xác hơn; lớp này là phương án dự phòng.
 */
object ContentClassifier {

    private const val MAX_VOCAB = 30
    private const val MAX_TASKS = 15
    private const val MAX_SCHEDULE = 20
    private const val MAX_EVENTS = 20
    private const val MAX_MEANING_WORDS = 7
    private const val DEFAULT_HOUR = 8
    private const val DAY_MS = 24 * 3_600_000L
    private const val DUE_SEPARATOR = " | Hạn: "

    private val EN_STOPWORDS = setOf(
        "the", "a", "an", "is", "are", "was", "were", "be", "been", "am", "of", "to", "in", "on", "at",
        "for", "with", "and", "or", "but", "this", "that", "these", "those", "it", "its", "you", "your",
        "i", "we", "our", "they", "their", "he", "she", "his", "her", "have", "has", "had", "do", "does",
        "did", "will", "would", "can", "could", "should", "not", "from", "by", "as", "my", "what", "which",
        "who", "how", "when", "where", "there", "here", "about", "into", "than", "then", "so", "if",
        "because", "all", "some", "any", "more", "most", "very", "also", "just", "only", "one", "many"
    )

    /** Từ tiếng Việt thông dụng (đã bỏ dấu) để nhận ra văn bản tiếng Việt bị mất dấu sau OCR. */
    private val VI_WORDS = setOf(
        "la", "cua", "va", "cac", "nhung", "duoc", "khong", "cho", "voi", "trong", "mot", "nguoi", "nay",
        "de", "co", "da", "se", "thi", "ma", "cung", "nhu", "khi", "den", "tu", "ve", "lam", "viec", "ngay",
        "hoc", "bai", "phai", "can", "nhieu", "rat", "dang", "neu", "hay", "minh", "ban", "toi", "chung"
    )

    private val WORK_KEYWORDS = listOf(
        "deadline", "han chot", "han nop", "cuoc hop", "hop nhom", "hop voi", "lich hop", "buoi hop",
        "meeting", "bao cao", "du an", "khach hang", "cong viec", "nhiem vu", "ke hoach", "viec can lam",
        "can lam", "todo", "to do", "task", "gui email", "gui mail", "email", "hop dong", "doi tac", "sep",
        "truong phong", "phong ban", "giao viec", "trien khai", "tien do", "checklist", "lien he",
        "goi dien", "thanh toan", "hoa don", "nop", "client", "project"
    )

    private val STUDY_KEYWORDS = listOf(
        "dinh nghia", "khai niem", "dinh ly", "cong thuc", "chuong", "bai hoc", "bai giang", "on tap",
        "ly thuyet", "vi du", "tinh chat", "phuong trinh", "ham so", "mon hoc", "de thi", "cau hoi",
        "giao trinh", "hoc ky", "hoc phan", "bai tap", "lecture", "chapter", "lich su", "van hoa", "di san",
        "trieu dai", "khoi nghia", "chien thang", "su kien", "tuyen ngon", "the ky", "nien dai", "unesco"
    )

    private val ROUTINE_KEYWORDS = listOf(
        "uong thuoc", "thuoc", "vien", "hang ngay", "moi ngay", "an sang", "an trua", "an toi", "bua sang",
        "bua trua", "bua toi", "truoc khi ngu", "di ngu", "thuc day", "tap the duc", "chay bo", "nghi trua",
        "lich sinh hoat", "lich uong thuoc", "sinh hoat", "uong nuoc"
    )

    private val TASK_HEADINGS = setOf(
        "viec can lam", "to do", "todo", "cong viec", "ghi chu", "nhac viec", "ke hoach", "lich lam viec",
        "checklist", "nhiem vu", "ghi nho"
    )

    private const val B_START = "(?<![\\p{L}\\d])"
    private const val B_END = "(?![\\p{L}\\d])"
    private const val POS = "n|v|adj|adv|prep|conj|pron|det|phr ?v|phr|idm|idiom|noun|verb|adjective|adverb"
    private const val WORD = "([A-Za-z][A-Za-z'’ .-]{0,40}?)"
    private const val IPA = "(/[^/]{1,40}/|\\[[^\\]]{1,40}])?"

    private val TOKEN = Regex("[\\p{L}']+")
    private val NON_ALNUM = Regex("[^a-z0-9]+")
    private val BULLET = Regex("^\\s*(?:[-*•+–]\\s*)?(?:\\[[ xX✓]?]|[☐☑✓✔□■]|\\d{1,2}[.)])?\\s*")
    private val BULLET_PREFIX = Regex("^\\s*(?:[-*•+–]|\\[[ xX✓]?]|[☐☑✓✔□■]|\\d{1,2}[.)])")
    private val CHECKBOX = Regex("^\\s*(?:[-*•]\\s*)?(?:\\[[ xX✓]?]|[☐☑✓✔□])")
    private val DONE_MARK = Regex("^\\s*(?:[-*•]\\s*)?(?:\\[[xX✓]]|[☑✓✔])")
    private val EXAMPLE_LINE = Regex(
        "^\\s*(?:[-*•]\\s*)?(?:ex|e\\.g\\.?|example|vd|ví dụ)\\s*[:.)]\\s*(.+)$", RegexOption.IGNORE_CASE
    )
    private val VOCAB_WITH_SEP = Regex(
        "^$WORD\\s*$IPA\\s*(?:\\(\\s*($POS)\\.?\\s*\\))?\\s*(?:[:=–—]|\\s-\\s)\\s*(.+)$", RegexOption.IGNORE_CASE
    )
    private val VOCAB_NO_SEP = Regex(
        "^$WORD\\s*$IPA\\s*\\(\\s*($POS)\\.?\\s*\\)\\s*(.+)$", RegexOption.IGNORE_CASE
    )
    private val DEFINITION = Regex("^[^:]{2,40}:\\s*(?:\\S+\\s+){4,}\\S+|\\slà\\s", RegexOption.IGNORE_CASE)

    /** Giờ trong ngày: 07:30, 7h, 17h00, 9 giờ 30 tối. Nhóm: giờ, phút (sau ':'), phút (sau h), buổi. */
    private val CLOCK = Regex(
        "$B_START(\\d{1,2})(?::(\\d{2})|\\s?(?:h|giờ)(?:\\s?(\\d{2}))?)(?:\\s?(sáng|trưa|chiều|tối|đêm|am|pm))?$B_END",
        RegexOption.IGNORE_CASE
    )

    /** Ngày: 25/12, 2/9/1945, 25-12-2026. Nhóm: ngày, tháng, năm. */
    private val DATE = Regex("$B_START(\\d{1,2})[/-](\\d{1,2})(?:[/-](\\d{2,4}))?$B_END")
    private val DATE_WORDS = Regex(
        "${B_START}ngày\\s+(\\d{1,2})\\s+tháng\\s+(\\d{1,2})(?:\\s+năm\\s+(\\d{2,4}))?$B_END", RegexOption.IGNORE_CASE
    )
    private val WORD_DUE = Regex(
        "$B_START(?:thứ\\s?(?:[2-7]|hai|ba|tư|năm|sáu|bảy)|chủ nhật|hôm nay|ngày mai|tuần (?:này|sau|tới)" +
            "|cuối tuần|monday|tuesday|wednesday|thursday|friday|saturday|sunday|tomorrow|today)$B_END",
        RegexOption.IGNORE_CASE
    )
    private val DUE_LABEL = Regex(
        "$B_START(?:hạn chót|hạn nộp|hạn|deadline|due)\\s*[:：]\\s*(.+)$", RegexOption.IGNORE_CASE
    )
    private val WEEKDAY = Regex("${B_START}(?:thu\\s?([2-7]|hai|ba|tu|nam|sau|bay)|(chu nhat|sunday)|(monday|tuesday|wednesday|thursday|friday|saturday))$B_END")

    // ---------------------------------------------------------------- Phân loại

    @JvmStatic
    fun classify(text: String?): NoteType {
        val raw = text?.trim().orEmpty()
        val tokens = TOKEN.findAll(raw).map { it.value }.toList()
        if (tokens.isEmpty()) return NoteType.GENERAL

        val lines = nonEmptyLines(raw)
        val norm = " " + TextNormalizer.normalize(raw).replace(NON_ALNUM, " ") + " "
        val vocabLines = lines.count { parseVocabLine(it) != null }
        val workHits = countHits(norm, WORK_KEYWORDS)
        val studyHits = countHits(norm, STUDY_KEYWORDS)
        val routineHits = countHits(norm, ROUTINE_KEYWORDS)
        val clockLines = lines.count { line -> CLOCK.findAll(line).any { clockMinutes(it) >= 0 } }
        val hasNumericDue = clockLines > 0 || DATE.containsMatchIn(raw)
        val hasDue = hasNumericDue || WORD_DUE.containsMatchIn(raw)
        val checkboxLines = lines.count { CHECKBOX.containsMatchIn(it) }
        val enRatio = tokens.count { it.lowercase() in EN_STOPWORDS }.toDouble() / tokens.size
        val viRatio = tokens.count { isVietnameseToken(it) }.toDouble() / tokens.size

        // Danh sách "word: nghĩa" chiếm phần lớn ghi chú
        if (vocabLines >= 3 && vocabLines * 5 >= lines.size * 3 && !(workHits >= 2 && hasNumericDue)) {
            return NoteType.VOCAB
        }
        // Nhiều dòng có giờ + từ khóa sinh hoạt (uống thuốc, ăn sáng, đi ngủ...)
        if (clockLines >= 2 && routineHits >= 1 && routineHits >= workHits) return NoteType.ROUTINE

        val workSignal = checkboxLines >= 2 || workHits >= 2 || (workHits >= 1 && hasDue)
        val workScore = workHits + (if (checkboxLines >= 2) 2 else 0)
        if (workSignal && workScore > studyHits) return NoteType.WORK
        // Đoạn văn tiếng Anh
        if (tokens.size >= 5 && enRatio >= 0.15 && viRatio <= 0.1) return NoteType.VOCAB
        if (vocabLines >= 2 && vocabLines * 5 >= lines.size * 3) return NoteType.VOCAB

        val definitionLines = lines.count { DEFINITION.containsMatchIn(it) }
        if (studyHits >= 1 || definitionLines >= 2) return NoteType.STUDY
        if (workSignal) return NoteType.WORK
        if (clockLines >= 3) return NoteType.ROUTINE
        return NoteType.GENERAL
    }

    // ---------------------------------------------------------------- Từ vựng

    /** Tách các dòng dạng "word (pos): nghĩa" hoặc "word /ipa/ - nghĩa"; dòng "Ex: ..." là ví dụ của từ phía trên. */
    @JvmStatic
    fun extractVocab(text: String?): List<VocabItem> {
        val items = ArrayList<VocabItem>()
        for (line in nonEmptyLines(text.orEmpty())) {
            val example = EXAMPLE_LINE.find(line)
            if (example != null) {
                if (items.isNotEmpty()) items[items.size - 1] = items.last().copy(example = example.groupValues[1].trim())
                continue
            }
            val item = parseVocabLine(line) ?: continue
            if (items.none { it.word.equals(item.word, ignoreCase = true) }) items.add(item)
            if (items.size >= MAX_VOCAB) break
        }
        return items
    }

    private fun parseVocabLine(line: String): VocabItem? {
        val body = line.replace(BULLET, "").trim()
        if (EXAMPLE_LINE.containsMatchIn(body)) return null
        val m = VOCAB_WITH_SEP.find(body) ?: VOCAB_NO_SEP.find(body) ?: return null
        val word = m.groupValues[1].trim().trimEnd('.', '-', ' ')
        val meaning = m.groupValues[4].trim()
        val wordParts = word.split(' ').filter { it.isNotEmpty() }
        if (word.length < 2 || wordParts.size > 4) return null
        if (wordParts.any { TextNormalizer.normalize(it) in VI_WORDS }) return null
        if (meaning.none { it.isLetter() } || meaning.split(Regex("\\s+")).size > MAX_MEANING_WORDS) return null
        return VocabItem(
            word = word,
            ipa = m.groupValues[2].trim('/', '[', ']').trim(),
            pos = m.groupValues[3].trim().lowercase(),
            meaning = meaning
        )
    }

    // ---------------------------------------------------------------- Việc cần làm

    /**
     * Mỗi dòng (hoặc mỗi câu nếu chỉ có 1-2 dòng) là một việc; tự tìm hạn chót/thời gian trong câu.
     * Dòng đầu không gạch đầu dòng trong khi các dòng sau có thì coi là tiêu đề.
     * Dòng "Hạn nộp: ..." đứng riêng là hạn chung cho các việc chưa ghi hạn.
     */
    @JvmStatic
    fun extractTasks(text: String?): List<TaskItem> {
        var parts = nonEmptyLines(text.orEmpty())
        if (parts.size <= 2) {
            parts = parts.flatMap { it.split(Regex("(?<=[.;!?])\\s+")) }.map { it.trim() }.filter { it.isNotEmpty() }
        }
        if (parts.size >= 3 && !BULLET_PREFIX.containsMatchIn(parts[0])) {
            val bulleted = parts.drop(1).count { BULLET_PREFIX.containsMatchIn(it) }
            if (bulleted * 2 >= parts.size - 1) parts = parts.drop(1)
        }
        val tasks = ArrayList<TaskItem>()
        var sharedDue = ""
        for (part in parts) {
            val done = DONE_MARK.containsMatchIn(part)
            val cleaned = part.replace(BULLET, "").trim().trimEnd('.', ';').trim()
            if (cleaned.length < 3 || isHeading(cleaned)) continue
            val label = DUE_LABEL.find(cleaned)
            if (label != null && label.range.first == 0) {
                if (sharedDue.isEmpty()) sharedDue = extractDue(cleaned)
                continue
            }
            val taskText = if (label != null) {
                cleaned.substring(0, label.range.first).trimEnd(' ', '|', '-', '–', ',', '(', ':').trim()
            } else cleaned
            tasks.add(TaskItem(taskText.ifEmpty { cleaned }, extractDue(cleaned), done))
            if (tasks.size >= MAX_TASKS) break
        }
        if (sharedDue.isNotEmpty()) tasks.filter { it.due.isEmpty() }.forEach { it.due = sharedDue }
        return tasks
    }

    /** Lấy các cụm chỉ thời gian trong câu, ví dụ "Nộp trước 17h thứ 6 (20/12)" -> "17h thứ 6 20/12". */
    @JvmStatic
    fun extractDue(line: String): String {
        val source = DUE_LABEL.find(line)?.groupValues?.get(1) ?: line
        val found = (CLOCK.findAll(source) + DATE.findAll(source) + DATE_WORDS.findAll(source) + WORD_DUE.findAll(source))
            .sortedBy { it.range.first }
            .map { it.value.trim() }
            .distinct()
            .toList()
        if (found.isNotEmpty()) return found.joinToString(" ")
        return if (source === line) "" else source.trim().trimEnd('.', ';', ')').trim()
    }

    private fun isHeading(line: String): Boolean {
        if (line.endsWith(":")) return true
        val norm = TextNormalizer.normalize(line).replace(NON_ALNUM, " ").trim()
        return norm in TASK_HEADINGS
    }

    // ---------------------------------------------------------------- Lịch sinh hoạt & mốc thời gian

    /** Mỗi dòng có giờ là một mục lịch hằng ngày: "07:30 - Uống thuốc huyết áp" -> (Uống thuốc huyết áp, 07:30). */
    @JvmStatic
    fun extractSchedule(text: String?): List<TaskItem> {
        val items = ArrayList<TaskItem>()
        for (line in nonEmptyLines(text.orEmpty())) {
            val body = line.replace(BULLET, "").trim()
            val m = CLOCK.findAll(body).firstOrNull { clockMinutes(it) >= 0 } ?: continue
            val minutes = clockMinutes(m)
            val rest = if (m.range.first <= 1) {
                body.substring(m.range.last + 1).trimStart(' ', '-', '–', '—', ':', '|', ',', '.').trim()
            } else body
            if (rest.isEmpty()) continue
            items.add(TaskItem(rest, formatMinutes(minutes)))
            if (items.size >= MAX_SCHEDULE) break
        }
        return items.sortedBy { parseClockMinutes(it.due) }
    }

    /** Các câu có ngày cụ thể trong bài học (ví dụ "Ngày 2/9/1945, ...") để tra cứu và nhắc vào đúng ngày. */
    @JvmStatic
    fun extractEvents(text: String?): List<TaskItem> {
        val lines = nonEmptyLines(text.orEmpty())
        val joined = StringBuilder()
        lines.forEachIndexed { i, line ->
            if (i > 0) {
                val prev = lines[i - 1]
                // Dòng tiêu đề viết hoa, không có dấu câu ở cuối: tách riêng khỏi câu phía sau
                val heading = prev.last() !in ".!?;:," && prev == prev.uppercase() && line.first().isUpperCase()
                joined.append(if (heading) "\n" else " ")
            }
            joined.append(line)
        }
        val items = ArrayList<TaskItem>()
        for (sentence in joined.split(Regex("(?<=[.!?;])\\s+|\\n"))) {
            val s = sentence.trim()
            val date = findDate(s) ?: continue
            val due = if (date[2] > 0) {
                String.format(Locale.ROOT, "%02d/%02d/%d", date[0], date[1], date[2])
            } else {
                String.format(Locale.ROOT, "%02d/%02d", date[0], date[1])
            }
            if (items.none { it.due == due && it.text == s }) items.add(TaskItem(s, due))
            if (items.size >= MAX_EVENTS) break
        }
        return items
    }

    /** Phút trong ngày của giờ đầu tiên trong chuỗi ("21h30" -> 1290), -1 nếu không có. */
    @JvmStatic
    fun parseClockMinutes(text: String?): Int =
        CLOCK.findAll(text.orEmpty()).map { clockMinutes(it) }.firstOrNull { it >= 0 } ?: -1

    /** [ngày, tháng, năm] của ngày đầu tiên trong chuỗi; năm = 0 nếu không ghi. */
    @JvmStatic
    fun findDate(text: String?): IntArray? {
        val source = text.orEmpty()
        val m = listOfNotNull(DATE.find(source), DATE_WORDS.find(source)).minByOrNull { it.range.first } ?: return null
        val day = m.groupValues[1].toInt()
        val month = m.groupValues[2].toInt()
        var year = m.groupValues[3].toIntOrNull() ?: 0
        if (year in 1..99) year += 2000
        if (day !in 1..31 || month !in 1..12) return null
        return intArrayOf(day, month, year)
    }

    /** Mọi ngày [ngày, tháng, năm] xuất hiện trong chuỗi (năm = 0 nếu không ghi). */
    @JvmStatic
    fun findAllDates(text: String?): List<IntArray> {
        val source = text.orEmpty()
        return (DATE.findAll(source) + DATE_WORDS.findAll(source)).mapNotNull { m ->
            val day = m.groupValues[1].toInt()
            val month = m.groupValues[2].toInt()
            var year = m.groupValues[3].toIntOrNull() ?: 0
            if (year in 1..99) year += 2000
            if (day in 1..31 && month in 1..12) intArrayOf(day, month, year) else null
        }.toList()
    }

    /** Ngày do AI trả về chỉ được nhận nếu ghi chú thật sự có ngày đó (tránh AI tự bịa ngày). */
    @JvmStatic
    fun isDateInText(date: String?, text: String?): Boolean {
        val d = findDate(date) ?: return false
        return findAllDates(text).any { c ->
            c[0] == d[0] && c[1] == d[1] && (c[2] == 0 || d[2] == 0 || c[2] == d[2])
        }
    }

    /**
     * Quy đổi hạn chót dạng chữ ("17h00 25/12", "9h thứ 2", "ngày mai") ra thời điểm cụ thể.
     * Ngày không ghi năm thì lấy lần sắp tới; chỉ có ngày mà không có giờ thì mặc định 8:00.
     */
    @JvmStatic
    fun parseDue(due: String?, now: Long): DueTime? {
        val text = due?.trim().orEmpty()
        if (text.isEmpty()) return null
        val minutes = parseClockMinutes(text)
        val hasTime = minutes >= 0
        val cal = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val norm = TextNormalizer.normalize(text).replace(NON_ALNUM, " ")
        val date = findDate(text)
        var weekday = -1
        if (date != null) {
            if (date[2] > 0) cal.set(Calendar.YEAR, date[2])
            cal.set(Calendar.DAY_OF_MONTH, 1)
            cal.set(Calendar.MONTH, date[1] - 1)
            cal.set(Calendar.DAY_OF_MONTH, date[0])
        } else {
            weekday = findWeekday(norm)
            when {
                weekday > 0 -> {
                    val diff = (weekday - cal.get(Calendar.DAY_OF_WEEK) + 7) % 7
                    cal.add(Calendar.DAY_OF_YEAR, diff)
                }
                norm.contains("ngay mai") || norm.contains("tomorrow") -> cal.add(Calendar.DAY_OF_YEAR, 1)
                norm.contains("hom nay") || norm.contains("today") || hasTime -> Unit
                else -> return null
            }
        }
        val dayMinutes = if (hasTime) minutes else DEFAULT_HOUR * 60
        cal.set(Calendar.HOUR_OF_DAY, dayMinutes / 60)
        cal.set(Calendar.MINUTE, dayMinutes % 60)

        if (date != null && date[2] == 0 && cal.timeInMillis < now - 30 * DAY_MS) cal.add(Calendar.YEAR, 1)
        if (date == null && cal.timeInMillis <= now) {
            if (weekday > 0) cal.add(Calendar.DAY_OF_YEAR, 7)
            else if (!norm.contains("hom nay") && !norm.contains("today")) cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return DueTime(cal.timeInMillis, hasTime)
    }

    @JvmStatic
    fun formatMinutes(minutes: Int): String =
        String.format(Locale.ROOT, "%02d:%02d", minutes / 60, minutes % 60)

    private fun clockMinutes(m: MatchResult): Int {
        var hour = m.groupValues[1].toInt()
        val minute = (m.groupValues[2].ifEmpty { m.groupValues[3] }).toIntOrNull() ?: 0
        val period = m.groupValues[4].lowercase()
        if (period in setOf("chiều", "tối", "pm") && hour in 1..11) hour += 12
        if (period == "đêm" && hour in 1..11) hour += if (hour >= 9) 12 else 0
        if ((period == "đêm" || period == "sáng" || period == "am") && hour == 12) hour = 0
        if (hour > 23 || minute > 59) return -1
        return hour * 60 + minute
    }

    /** Calendar.MONDAY..SUNDAY của thứ trong chuỗi đã bỏ dấu, -1 nếu không có. */
    private fun findWeekday(norm: String): Int {
        val m = WEEKDAY.find(norm) ?: return -1
        if (m.groupValues[2].isNotEmpty()) return Calendar.SUNDAY
        val english = m.groupValues[3]
        if (english.isNotEmpty()) {
            return listOf("monday", "tuesday", "wednesday", "thursday", "friday", "saturday")
                .indexOf(english) + Calendar.MONDAY
        }
        return when (m.groupValues[1]) {
            "2", "hai" -> Calendar.MONDAY
            "3", "ba" -> Calendar.TUESDAY
            "4", "tu" -> Calendar.WEDNESDAY
            "5", "nam" -> Calendar.THURSDAY
            "6", "sau" -> Calendar.FRIDAY
            else -> Calendar.SATURDAY
        }
    }

    // ---------------------------------------------------------------- Lưu trữ

    /** Lưu danh sách mục thành văn bản: "[ ] việc | Hạn: ..." hoặc "[x] việc đã xong". */
    @JvmStatic
    fun encodeTasks(tasks: List<TaskItem>): String =
        tasks.joinToString("\n") { t ->
            val text = t.text.replace('\n', ' ').trim()
            val due = t.due.replace('\n', ' ').trim()
            (if (t.isDone) "[x] " else "[ ] ") + text + (if (due.isNotEmpty()) DUE_SEPARATOR + due else "")
        }

    @JvmStatic
    fun decodeTasks(memo: String?): List<TaskItem> {
        val tasks = ArrayList<TaskItem>()
        for (line in nonEmptyLines(memo.orEmpty())) {
            val done = line.startsWith("[x]", ignoreCase = true)
            var body = if (line.startsWith("[")) line.substringAfter(']').trim() else line
            var due = ""
            val sep = body.lastIndexOf(DUE_SEPARATOR)
            if (sep >= 0) {
                due = body.substring(sep + DUE_SEPARATOR.length).trim()
                body = body.substring(0, sep).trim()
            }
            if (body.isNotEmpty()) tasks.add(TaskItem(body, due, done))
        }
        return tasks
    }

    @JvmStatic
    fun countPending(tasks: List<TaskItem>): Int = tasks.count { !it.isDone }

    /** Danh sách từ vựng lưu mỗi từ một dòng, các trường cách nhau bằng dấu tab. */
    @JvmStatic
    fun encodeVocab(items: List<VocabItem>): String =
        items.joinToString("\n") { v ->
            listOf(v.word, v.ipa, v.pos, v.meaning, v.example)
                .joinToString("\t") { it.replace('\t', ' ').replace('\n', ' ').trim() }
        }

    @JvmStatic
    fun decodeVocab(memo: String?): List<VocabItem> =
        nonEmptyLines(memo.orEmpty()).mapNotNull { line ->
            val f = line.split('\t')
            val word = f[0].trim()
            if (word.isEmpty()) null
            else VocabItem(word, f.getOrElse(1) { "" }, f.getOrElse(2) { "" }, f.getOrElse(3) { "" }, f.getOrElse(4) { "" })
        }

    /** Phần ghi nhớ của ghi chú (từ vựng hoặc danh sách mục) dạng văn bản để xuất tệp / chia sẻ. */
    @JvmStatic
    fun memoToPlainText(type: NoteType, memo: String?): String =
        if (type == NoteType.VOCAB) decodeVocab(memo).joinToString("\n") { "• " + it.toPlainText() }
        else tasksToPlainText(type, decodeTasks(memo))

    /** Danh sách mục dạng văn bản để xuất tệp / chia sẻ. */
    @JvmStatic
    fun tasksToPlainText(type: NoteType, tasks: List<TaskItem>): String =
        tasks.joinToString("\n") { t ->
            when (type) {
                NoteType.ROUTINE -> "${t.due} - ${t.text}"
                NoteType.STUDY -> "${t.due}: ${t.text}"
                else -> (if (t.isDone) "[x] " else "[ ] ") + t.text + (if (t.due.isNotBlank()) " (hạn: ${t.due})" else "")
            }
        }

    // ---------------------------------------------------------------- Tiện ích

    private fun nonEmptyLines(text: String): List<String> =
        text.lines().map { it.trim() }.filter { it.isNotEmpty() }

    private fun countHits(normalizedText: String, keywords: List<String>): Int =
        keywords.count { normalizedText.contains(" $it ") }

    private fun isVietnameseToken(token: String): Boolean {
        val norm = TextNormalizer.normalize(token)
        return norm != token.lowercase() || norm in VI_WORDS
    }
}
