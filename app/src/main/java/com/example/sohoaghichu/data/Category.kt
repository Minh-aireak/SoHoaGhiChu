package com.example.sohoaghichu.data

/**
 * Danh mục / môn học dùng để phân loại ghi chú.
 */
data class Category(
    var id: Long = -1,
    var name: String = "",
    var createdAt: Long = 0
) {
    override fun toString(): String = name
}
