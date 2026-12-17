package com.example.sohoaghichu.util

/** Một dòng chữ OCR: nội dung, chiều cao khung chữ (px) và khối văn bản chứa dòng đó. */
data class OcrLine(val text: String, val height: Int, val block: Int)

/** Tiêu đề và nội dung tách từ ảnh; fromHeading = true khi ảnh có dòng tiêu đề riêng. */
data class SplitText(val title: String, val content: String, val fromHeading: Boolean)

/**
 * Tách dòng tiêu đề ra khỏi văn bản OCR để tiêu đề không lặp lại trong nội dung.
 * Dòng tiêu đề là các dòng đầu chữ to hơn thân bài, hoặc viết hoa toàn bộ,
 * hoặc là khối ngắn đứng riêng ở đầu ảnh. Không có tiêu đề thì giữ nguyên nội dung.
 */
object TitleSplitter {

    const val MAX_TITLE_LENGTH = 60
    private const val MAX_HEADING_LENGTH = 100
    private const val MAX_HEADING_LINES = 3
    private const val SIZE_RATIO = 1.2
    private const val MIN_LETTERS = 3

    private val STARTS_WITH_TIME_OR_BULLET = Regex("^\\s*(?:\\d{1,2}[:h.]\\d{0,2}|[-*•+–]|\\d{1,2}[.)]\\s)")
    private val ENDS_LIKE_SENTENCE = Regex("[.,;:!?]$")
    private val ENDS_WITH_PERIOD = Regex("[.,;]$")
    private val NON_ALNUM = Regex("[^\\p{L}\\p{Nd}]+")

    @JvmStatic
    fun split(rawLines: List<OcrLine>): SplitText {
        val lines = rawLines.map { it.copy(text = it.text.trim()) }.filter { it.text.isNotEmpty() }
        val fullText = lines.joinToString("\n") { it.text }
        // Bỏ qua các mẩu chữ rác ở đầu ảnh (biểu tượng bị đọc thành "XA", "O"...)
        val start = lines.indexOfFirst { letterCount(it.text) >= MIN_LETTERS }
        if (start < 0 || lines.size - start < 2) return SplitText(guessTitle(fullText), fullText, false)

        val rest = lines.subList(start, lines.size)
        val headingCount = headingLineCount(rest)
        if (headingCount == 0) return SplitText(guessTitle(fullText), fullText, false)

        val title = rest.take(headingCount).joinToString(" ") { it.text }.replace(Regex("\\s+"), " ").trim()
        val content = rest.drop(headingCount).joinToString("\n") { it.text }
        return SplitText(title, content, true)
    }

    private fun headingLineCount(lines: List<OcrLine>): Int {
        val body = lines.drop(1).map { it.height }.filter { it > 0 }.sorted()
        val bodyHeight = if (body.isEmpty()) 0 else body[body.size / 2]
        var count = 0
        var length = 0
        for (line in lines) {
            if (count >= MAX_HEADING_LINES || count >= lines.size - 1) break
            if (!canBeHeading(line.text)) break
            val bigger = bodyHeight > 0 && line.height >= bodyHeight * SIZE_RATIO
            if (!bigger && !isAllCaps(line.text)) break
            if (length + line.text.length > MAX_HEADING_LENGTH) break
            length += line.text.length + 1
            count++
        }
        if (count > 0) return count

        // Khối đầu tiên ngắn (1-2 dòng) và tách riêng khỏi phần còn lại: coi là tiêu đề
        val firstBlock = lines.takeWhile { it.block == lines[0].block }
        if (firstBlock.size in 1..2 && firstBlock.size < lines.size &&
            firstBlock.all { canBeHeading(it.text) } &&
            firstBlock.sumOf { it.text.length } <= MAX_TITLE_LENGTH &&
            !ENDS_LIKE_SENTENCE.containsMatchIn(firstBlock.last().text)
        ) return firstBlock.size
        return 0
    }

    private fun canBeHeading(text: String): Boolean =
        letterCount(text) >= MIN_LETTERS && !STARTS_WITH_TIME_OR_BULLET.containsMatchIn(text) &&
            !ENDS_WITH_PERIOD.containsMatchIn(text)

    private fun isAllCaps(text: String): Boolean {
        val letters = text.filter { it.isLetter() }
        return letters.length >= MIN_LETTERS && letters.count { it.isUpperCase() } >= letters.length * 0.85
    }

    private fun letterCount(text: String): Int = text.count { it.isLetter() }

    /** Tiêu đề tạm khi ảnh không có dòng tiêu đề: dòng đầu, cắt ở 60 ký tự. */
    @JvmStatic
    fun guessTitle(text: String?): String {
        val first = text.orEmpty().lines().map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: return ""
        return if (first.length > MAX_TITLE_LENGTH) first.substring(0, MAX_TITLE_LENGTH).trim() + "…" else first
    }

    /** Bỏ các dòng đầu của nội dung nếu chúng chính là tiêu đề (so sánh không dấu, bỏ dấu câu). */
    @JvmStatic
    fun stripLeadingTitle(content: String?, title: String?): String {
        val text = content.orEmpty().trim()
        val key = compact(title)
        if (key.isEmpty() || text.isEmpty()) return text
        val lines = text.lines()
        var acc = ""
        for (i in lines.indices) {
            if (i >= MAX_HEADING_LINES + 1) break
            val part = compact(lines[i])
            if (part.isEmpty()) continue
            acc += part
            if (acc == key) return lines.drop(i + 1).joinToString("\n").trim()
            if (!key.startsWith(acc)) break
        }
        return text
    }

    private fun compact(text: String?): String = TextNormalizer.normalize(text).replace(NON_ALNUM, "")
}
