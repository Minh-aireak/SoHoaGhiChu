package com.example.sohoaghichu.data

/**
 * Một ghi chú được số hóa: ảnh gốc + văn bản nhận dạng (đã chỉnh sửa) + tóm tắt AI.
 * noteType là loại nội dung (VOCAB, WORK, STUDY, GENERAL), memo lưu danh sách việc cần làm
 * của ghi nhớ công việc, mỗi dòng một việc.
 *
 * Mọi tham số đều có giá trị mặc định nên Kotlin sinh thêm constructor rỗng,
 * phía Java gọi được `new Note()` và các getter/setter.
 */
data class Note(
    var id: Long = -1,
    var title: String = "",
    var content: String = "",
    var imagePath: String? = null,
    var categoryId: Long? = null,
    var isPinned: Boolean = false,
    var summary: String = "",
    var noteType: String = "GENERAL",
    var memo: String = "",
    var createdAt: Long = 0,
    var updatedAt: Long = 0
) {
    fun hasImage(): Boolean = !imagePath.isNullOrEmpty()
}
