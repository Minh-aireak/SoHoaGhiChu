# Số hóa ghi chú (SoHoaGhiChu)

Ứng dụng Android viết bằng **Kotlin + Java** cho phép chụp hoặc chọn ảnh tài liệu/bảng giảng, **nhận dạng chữ viết ngoại tuyến (OCR)** bằng Google ML Kit, chỉnh sửa, phân loại theo danh mục, **hỗ trợ AI khôi phục dấu tiếng Việt – tóm tắt – sinh Flashcard** (kèm chế độ Offline Fallback), **đọc to văn bản (TTS)**, **ôn tập theo thuật toán Spaced Repetition SM-2**, tìm kiếm tiếng Việt không dấu và xuất tệp **TXT / PDF A4**.

> - Chi tiết hướng dẫn chạy, kiểm thử và câu hỏi bảo vệ: xem [HUONG_DAN_CHAY_DU_AN.md](HUONG_DAN_CHAY_DU_AN.md)
> - Báo cáo Bài tập lớn (Nhóm 15 – Phát triển ứng dụng trên thiết bị di động): [BaoCaoBTL_Nhom15_SoHoaGhiChu.docx](BaoCaoBTL_Nhom15_SoHoaGhiChu.docx)

---

## Kiến trúc tổng thể

```text
 [Chụp ảnh (FileProvider)]   [Chọn ảnh (Photo Picker)]   ← MainActivity (Kotlin)
               \                         /
        ImageUtils (Java): inSampleSize, xoay EXIF, lưu JPEG
                            |
        NoteEditActivity (Java) ──► OcrHelper (Java, ML Kit Offline)
            ├── AI Sửa dấu & Tóm tắt/Sinh thẻ: GeminiHelper (Java) + Offline Fallback
            ├── Đọc to ngoại tuyến: Android TextToSpeech (vi-VN)
            └── Xuất TXT / PDF A4 nhiều trang / Chia sẻ: ExportUtils (Java)
                            |
        NoteDbHelper (Kotlin, SQLite v2 - Foreign Keys ON)
            ├── categories (1) ── (N) notes (1) ── (N) flashcards
                            |
        ├── MainActivity (Kotlin): Lọc danh mục (Chip), Ghim, Tìm kiếm không dấu (TextNormalizer)
        ├── FlashcardReviewActivity (Kotlin): Lật thẻ ôn tập theo Sm2Scheduler (SM-2)
        └── SettingsActivity (Java): Cấu hình Gemini API Key (AiPrefs) & Thống kê CSDL
```

---

## Tính năng chính

- **Số hóa ảnh ngoại tuyến:** Chụp qua app Camera hệ thống (`FileProvider`) hoặc chọn từ thư viện (`Photo Picker`) mà không cần xin quyền `CAMERA` hay `READ_EXTERNAL_STORAGE`; tự động thu nhỏ ảnh và xoay đúng chiều EXIF trước khi OCR bằng ML Kit (`16.0.1`, model đóng gói sẵn trong APK).
- **Quản lý ghi chú & CSDL SQLite 3 bảng:** Hỗ trợ tạo/lọc theo **Danh mục** (`categories`), **Ghim ghi chú** (`is_pinned`), lưu tóm tắt (`summary`) và quản lý **Flashcard** (`flashcards`) với ràng buộc khóa ngoại `ON DELETE SET NULL` và `ON DELETE CASCADE`.
- **Tìm kiếm tiếng Việt không dấu:** Chuẩn hóa Unicode NFD (`TextNormalizer.kt`), hỗ trợ nhiều từ khóa cùng lúc (gõ `lap trinh` khớp `Lập trình`).
- **Trợ lý AI Hybrid & Offline Fallback:**
  - Khi có **Gemini API Key** (tự nhập ở Cài đặt, lưu trong `SharedPreferences`) và mạng: khôi phục dấu tiếng Việt cho kết quả OCR, tóm tắt ý chính và sinh 3–5 Flashcard dạng JSON.
  - Khi chưa có API Key hoặc mất mạng: tự động chuyển sang **Offline Fallback** (trích câu trọng tâm làm tóm tắt, tách cặp `:` / ` - ` thành Flashcard) hoặc thêm thẻ thủ công.
- **Ôn tập Flashcard (SM-2) & Đọc to (TTS):** Thuật toán lặp lại ngắt quãng SuperMemo 2 (`Sm2Scheduler.kt`) với 4 mức đánh giá (*Quên / Khó / Nhớ / Dễ*) và trình đọc văn bản ngoại tuyến `TextToSpeech`.
- **Xuất tệp & Chia sẻ:** Xuất ghi chú ra `.txt` (UTF-8), `.pdf` khổ A4 nhiều trang bằng `PdfDocument` + `StaticLayout` (qua Storage Access Framework) và chia sẻ nhanh sang ứng dụng khác.

---

## Công nghệ & Thư viện

| Thành phần | Công nghệ / Phiên bản |
|---|---|
| Ngôn ngữ | Kotlin + Java (tương tác 2 chiều, built-in Kotlin trên AGP `9.3.3`) |
| Android SDK | `minSdk 24` (Android 7.0) · `compileSdk / targetSdk 37` |
| Giao diện | Material 3 (`1.14.0`), Edge-to-Edge `WindowInsets`, DayNight (Sáng/Tối) |
| OCR & Hình ảnh | Google ML Kit Text Recognition (`16.0.1`), Glide (`4.16.0`), `ExifInterface` |
| Lưu trữ cục bộ | SQLite (`SQLiteOpenHelper` v2), `SharedPreferences`, Internal Storage + `FileProvider` |
| Kiểm thử | JUnit 4 (`4.13.2`) — `TextNormalizerTest`, `Sm2SchedulerTest`, `GeminiOfflineFallbackTest` |

---

## Build & Kiểm thử nhanh

```powershell
# Chạy toàn bộ Unit Test (10/10 test)
.\gradlew.bat :app:testDebugUnitTest

# Biên dịch file APK debug (app\build\outputs\apk\debug\app-debug.apk)
.\gradlew.bat :app:assembleDebug
```

Kết quả kiểm chứng hiện tại:
- `TextNormalizerTest`: 4/4 passed
- `Sm2SchedulerTest`: 4/4 passed
- `GeminiOfflineFallbackTest`: 2/2 passed
- `assembleDebug`: Build thành công (`app\build\outputs\apk\debug\app-debug.apk`).

---

## Nhóm thực hiện (Nhóm 15)

| Thành viên | Mô-đun phụ trách |
|---|---|
| Nguyễn Tuấn Minh (`2023605229`) | Kiến trúc tổng thể, `MainActivity.kt`, `NoteAdapter.kt`, `TextNormalizer.kt`, lọc danh mục & ghim ghi chú |
| Thành viên 2 | `NoteEditActivity.java`, `ImageUtils.java`, `OcrHelper.java`, OCR ML Kit & Text-to-Speech |
| Thành viên 3 | `GeminiHelper.java`, `AiPrefs.kt`, `SettingsActivity.java`, AI Hybrid & Offline Fallback |
| Thành viên 4 | `NoteDbHelper.kt` (SQLite 3 bảng), `Sm2Scheduler.kt`, `FlashcardReviewActivity.kt`, `ExportUtils.java`, Unit Test |
