# Số hóa ghi chú (SoHoaGhiChu)

Ứng dụng Android viết bằng **Kotlin + Java**: chụp hoặc chọn ảnh tài liệu, **nhận dạng văn bản ngoại tuyến (OCR)** bằng Google ML Kit, **tự tách tiêu đề khỏi nội dung** theo bố cục dòng chữ, **AI (Gemini) sửa lỗi chính tả cho cả tiêu đề và nội dung**, **tự nhận diện 5 loại nội dung (từ vựng tiếng Anh, công việc, lịch sinh hoạt, học tập, ghi chú chung) và nhắc lịch bằng thông báo**, đọc to (TTS), tìm kiếm tiếng Việt không dấu và xuất tệp **TXT / PDF A4**. Khi không có mạng hoặc chưa có API Key, app tự chuyển sang chế độ **Offline Fallback**.

> - Cách chạy: xem mục [Chạy dự án](#chạy-dự-án).
> - **Gemini API Key không có sẵn trong repo**, xem mục [Cấu hình Gemini API Key](#cấu-hình-gemini-api-key-mỗi-người-tự-lấy) để tự lấy.

---

## Kiến trúc tổng thể

```text
 HomeActivity (Kotlin) – trang chủ: lời chào, nút "Quét tài liệu mới", thống kê (NoteStats),
     mục "Sắp tới" (lời nhắc gần nhất), 2 thẻ tính năng, ghi chú gần đây, nút Cài đặt góc trên phải
     ├─ Thẻ "Ghi chú của tôi" → MainActivity
     ├─ Thẻ "Quét & nhận dạng" → MainActivity (mở sẵn hộp thoại Chụp/Chọn ảnh)
     └─ Nút Cài đặt (góc trên phải) → SettingsActivity

 [Chụp ảnh (FileProvider)]   [Chọn ảnh (Photo Picker)]   ← MainActivity (Kotlin)
               \                         /
        ImageUtils (Java): inSampleSize, xoay EXIF, lưu JPEG
                            |
        NoteEditActivity (Java) ──► OcrHelper (Java, ML Kit Offline) → văn bản + các dòng OcrLine
            ├── TitleSplitter (Kotlin): tách tiêu đề / nội dung theo chiều cao dòng chữ
            ├── GeminiHelper.fixSpelling(): AI sửa chính tả tiêu đề + nội dung (khi có API Key)
            ├── Phân loại 5 loại: GeminiHelper (Java) + ContentClassifier (Kotlin, offline)
            ├── Danh sách từ vựng / checklist công việc / lịch nhắc / tóm tắt + Offline Fallback
            ├── Nhắc lịch: ReminderPlanner + ReminderScheduler (AlarmManager) → ReminderReceiver → thông báo
            ├── Đọc to ngoại tuyến: Android TextToSpeech (vi-VN; từ vựng dùng en-US)
            └── Xuất TXT / PDF A4 nhiều trang / Chia sẻ: ExportUtils (Java)
                            |
        NoteDbHelper (Kotlin, SQLite v4 - Foreign Keys ON)
            └── categories (1) ── (N) notes
                            |
        ├── MainActivity (Kotlin): Lọc danh mục (Chip), Ghim, Tìm kiếm không dấu (TextNormalizer)
        └── SettingsActivity (Java): Cấu hình Gemini API Key (AiPrefs) & Thống kê CSDL
```

---

## Tính năng chính

- **Số hóa ảnh ngoại tuyến:** Chụp qua app Camera hệ thống (`FileProvider`) hoặc chọn từ thư viện (`Photo Picker`) mà không cần xin quyền `CAMERA` hay `READ_EXTERNAL_STORAGE`; tự động thu nhỏ ảnh và xoay đúng chiều EXIF trước khi OCR bằng ML Kit (`16.0.1`, model đóng gói sẵn trong APK).
- **Tách tiêu đề + nội dung:** `TitleSplitter.kt` bỏ các mẩu chữ rác ở đầu ảnh (dòng dưới 3 chữ cái), coi dòng đầu cao từ 1,2 lần chiều cao trung vị thân bài trở lên hoặc viết hoa là tiêu đề (tối đa 3 dòng). Nếu không có dòng nổi bật thì khối đầu ngắn (1–2 dòng, ≤ 60 ký tự) đứng riêng là tiêu đề. Tiêu đề không bị lặp lại ở đầu nội dung (`stripLeadingTitle`, so sánh không dấu).
- **AI sửa lỗi chính tả:** khi có API Key, ngay sau OCR app gọi `GeminiHelper.fixSpelling()` một lần, nhận JSON `{title, content}` để sửa chính tả, khôi phục dấu cho cả tiêu đề và nội dung (ví dụ “LỊCH UỐNG THUỐC HẢNG NGÀY” → “Lịch uống thuốc hằng ngày”). Tiêu đề người dùng tự gõ được giữ nguyên; nếu AI trả nội dung ngắn hơn một nửa bản gốc thì giữ nội dung cũ. Nút **Sửa lỗi AI** ở thanh dưới để chạy lại.
- **Xử lý theo loại nội dung & nhắc lịch:** sau khi OCR, app tự nhận diện loại (Gemini, hoặc bộ phân loại từ khóa `ContentClassifier` khi offline); người dùng có thể chọn lại bằng chip **Loại nội dung**. Ngày giờ chỉ được lấy khi thực sự có trong văn bản, AI không tự bịa ngày.

| Loại (tự nhận diện, có thể chọn lại) | Cách xử lý | Thông báo |
|---|---|---|
| **Từ vựng tiếng Anh** | Danh sách từ vựng: từ, phiên âm IPA, từ loại, nghĩa tiếng Việt, câu ví dụ; bấm loa để nghe phát âm | Không có |
| **Công việc** | Ghi nhớ dạng checklist: việc / tệp cần nộp kèm hạn chót, tự ghim lên đầu, đánh dấu xong từng việc | Trước hạn 1 ngày và 1 giờ (việc đã xong thì hủy) |
| **Lịch sinh hoạt** | Lịch nhắc theo từng mốc giờ (ví dụ lịch uống thuốc) | Đúng giờ, lặp lại mỗi ngày |
| **Học tập** | Tóm tắt 3–5 câu + danh sách mốc ngày tháng để tra cứu | 08:00 đúng ngày đó hằng năm ("Ngày này năm xưa") |
| **Ghi chú chung** | Chỉ tóm tắt | Không có |

  Thông báo dùng `AlarmManager.setExactAndAllowWhileIdle` (không có quyền báo thức chính xác thì dùng `setAndAllowWhileIdle`, có thể trễ vài phút) và được đặt lại sau khi khởi động lại máy hoặc cập nhật app.
- **Màn hình chi tiết ghi chú:** ảnh gốc ở đầu (chạm để phóng to), tiêu đề lớn kèm ngày cập nhật, khung chọn loại nội dung và danh mục, các khung riêng cho tóm tắt, ghi nhớ (đổi màu theo loại, có tiến độ việc đã xong) và từ vựng; thanh công cụ cố định ở cuối gồm **Sửa lỗi AI**, nút xử lý theo loại và **Đọc to**.
- **Quản lý ghi chú & CSDL SQLite 2 bảng:** tạo/lọc theo **Danh mục** (`categories`), **Ghim ghi chú** (`is_pinned`), lưu tóm tắt (`summary`), loại nội dung (`note_type`) và kết quả xử lý (`memo`); khóa ngoại `category_id` → `categories(id)` `ON DELETE SET NULL`.
- **Tìm kiếm tiếng Việt không dấu:** Chuẩn hóa Unicode NFD (`TextNormalizer.kt`), hỗ trợ nhiều từ khóa cùng lúc (gõ `lap trinh` khớp `Lập trình`).
- **Gemini AI & Offline Fallback:** repo không kèm khóa, mỗi người tự lấy khóa miễn phí theo mục [Cấu hình Gemini API Key](#cấu-hình-gemini-api-key-mỗi-người-tự-lấy) rồi dán ở nút **Cài đặt** (góc trên phải trang chủ, hoặc menu ⋮ của danh sách). Model mặc định `gemini-flash-lite-latest`, dự phòng `gemini-3.1-flash-lite`. Khi chưa có API Key hoặc mất mạng, `ContentClassifier` xử lý ngoại tuyến (trích câu trọng tâm làm tóm tắt, tách việc / giờ / ngày bằng biểu thức chính quy).
- **Xuất tệp & Chia sẻ:** Xuất ghi chú ra `.txt` (UTF-8), `.pdf` khổ A4 nhiều trang bằng `PdfDocument` + `StaticLayout` (qua Storage Access Framework) và chia sẻ nhanh sang ứng dụng khác.

---

## Công nghệ & Thư viện

| Thành phần | Công nghệ / Phiên bản |
|---|---|
| Ngôn ngữ | Kotlin + Java (tương tác 2 chiều, built-in Kotlin trên AGP `9.3.3`) |
| Android SDK | `minSdk 24` (Android 7.0) · `compileSdk / targetSdk 37` |
| Giao diện | Material 3 (`1.14.0`), Edge-to-Edge `WindowInsets`, DayNight (Sáng/Tối) |
| OCR & Hình ảnh | Google ML Kit Text Recognition (`16.0.1`), Glide (`4.16.0`), `ExifInterface` |
| Lưu trữ cục bộ | SQLite (`SQLiteOpenHelper` v4), `SharedPreferences`, Internal Storage + `FileProvider` |
| Nhắc lịch | `AlarmManager`, `BroadcastReceiver`, `NotificationCompat` (3 kênh thông báo) |
| Kiểm thử | JUnit 4 (`4.13.2`) — `TextNormalizerTest`, `TitleSplitterTest`, `GeminiOfflineFallbackTest`, `ContentClassifierTest` |

---

## Chạy dự án

**Yêu cầu**

| Thành phần | Yêu cầu |
|---|---|
| Android Studio | Bản mới, hỗ trợ AGP `9.3.3` (AGP 9 đã tích hợp Kotlin, không cần cài plugin Kotlin riêng) |
| Android SDK | Platform 37 (Android Studio tự nhắc cài khi thiếu) |
| Thiết bị | Điện thoại hoặc máy ảo Android 7.0 (API 24) trở lên |
| Internet | Lần đầu để Gradle tải thư viện; sau đó chỉ cần khi dùng Gemini AI |

**Các bước**

1. Tải mã nguồn: `git clone https://github.com/Minh-aireak/SoHoaGhiChu.git`
2. Mở Android Studio → **File → Open** → chọn thư mục `SoHoaGhiChu`, chờ **Gradle Sync** chạy xong (lần đầu khoảng 3–10 phút). Nếu được nhắc cài **SDK Platform 37**, bấm **Install**.
3. Chạy trên **điện thoại thật** (khuyên dùng, camera thật cho OCR tốt hơn): vào *Cài đặt → Thông tin điện thoại*, bấm 7 lần vào **Số hiệu bản tạo** để bật *Tùy chọn nhà phát triển* → bật **Gỡ lỗi USB** → cắm cáp, chọn **Cho phép** trên điện thoại → chọn máy ở thanh trên cùng Android Studio → **Run ▶** (Shift+F10).
4. Hoặc chạy trên **máy ảo**: **Device Manager → + → Create Virtual Device** (ví dụ Pixel 8, system image API 35 trở lên). Muốn chụp bằng webcam: **Advanced Settings → Camera → Back = Webcam0**. Kéo thả ảnh từ máy tính vào cửa sổ máy ảo để có ảnh khi bấm **Chọn ảnh**.
5. (Tùy chọn) Nhập Gemini API Key theo mục [Cấu hình Gemini API Key](#cấu-hình-gemini-api-key-mỗi-người-tự-lấy) để bật AI sửa chính tả và phân loại bằng AI.

**Build APK và chạy Unit Test**

```powershell
# Chạy toàn bộ Unit Test (21/21 test)
.\gradlew.bat :app:testDebugUnitTest

# Biên dịch file APK debug (app\build\outputs\apk\debug\app-debug.apk)
.\gradlew.bat :app:assembleDebug
```

Kết quả kiểm chứng hiện tại:
- `TextNormalizerTest`: 4/4 passed
- `TitleSplitterTest`: 4/4 passed
- `GeminiOfflineFallbackTest`: 2/2 passed
- `ContentClassifierTest`: 11/11 passed
- `assembleDebug`: Build thành công. Báo cáo test dạng HTML nằm ở `app\build\reports\tests\testDebugUnitTest\index.html`.

**Lỗi thường gặp**

| Hiện tượng | Cách sửa |
|---|---|
| Gradle Sync lỗi phiên bản AGP | Cập nhật Android Studio lên bản mới nhất |
| `Failed to find target android-37` | **Tools → SDK Manager**, tích *Android API 37* rồi bấm **Apply** |
| `SDK location not found` | **File → Project Structure → SDK Location**, chọn thư mục SDK (thường là `C:\Users\<tên>\AppData\Local\Android\Sdk`) |
| Lỗi plugin `org.jetbrains.kotlin.android` | AGP 9 đã tích hợp Kotlin, xóa dòng plugin đó khỏi `build.gradle.kts` |
| `jlink executable ... does not exist` khi mở bằng VS Code / Antigravity | Extension Java chạy Gradle bằng JRE thu gọn. Thêm setting `"java.import.gradle.java.home"` trỏ tới một JDK đầy đủ rồi reload, hoặc build bằng Android Studio |
| Bấm **Chụp ảnh** báo không tìm thấy ứng dụng máy ảnh | Máy ảo chưa có camera: đặt Camera Back = Webcam0 hoặc dùng điện thoại thật |
| OCR ra rỗng hoặc sai nhiều | Chụp gần hơn, đủ sáng, thẳng góc |
| Chữ tiếng Việt mất dấu | Giới hạn của ML Kit: nhập API Key rồi bấm **Sửa lỗi AI**, hoặc sửa tay trong ô Nội dung |
| Không thấy thông báo nhắc lịch | *Cài đặt → Ứng dụng → Số hóa ghi chú*: bật **Thông báo**, **Báo thức và lời nhắc**, mục Pin chọn **Không hạn chế**. Dùng **Xem thử thông báo** để kiểm tra |

---

## Cấu hình Gemini API Key (mỗi người tự lấy)

Repo **không kèm API Key**: khóa trong code và `local.properties` để trống (`GEMINI_API_KEY` mặc định là chuỗi rỗng). Không có khóa app vẫn chạy đầy đủ OCR, tách tiêu đề, phân loại, nhắc lịch ở chế độ **Offline Fallback**; chỉ phần **AI sửa lỗi chính tả** và **phân loại / tóm tắt bằng AI** cần khóa.

**Bước 1 – Lấy khóa miễn phí**

1. Mở https://aistudio.google.com/apikey (hoặc trong app bấm **Cài đặt** → **Lấy API Key miễn phí**).
2. Đăng nhập tài khoản Google, bấm **Create API key**, chọn hoặc tạo một Google Cloud project.
3. Sao chép khóa vừa tạo (bắt đầu bằng `AIza` hoặc `AQ.`).

**Bước 2 – Đưa khóa vào app (chọn một trong hai cách)**

- **Cách 1 – Nhập trong app (khuyên dùng):** mở app → nút **Cài đặt** (góc trên phải trang chủ) → dán khóa vào ô *Gemini API Key* → **Lưu cài đặt** → **Kiểm tra kết nối**. Khóa chỉ lưu trong `SharedPreferences` của điện thoại đó.
- **Cách 2 – Cài sẵn lúc build:** mở `local.properties` ở thư mục gốc dự án (Android Studio tự tạo, đã nằm trong `.gitignore`), thêm dòng sau rồi build lại:

  ```properties
  GEMINI_API_KEY=
  ```

  Dán khóa ngay sau dấu `=`. Khóa nhập ở Cách 1 luôn được ưu tiên hơn khóa cài sẵn.

> **Lưu ý bảo mật:** không dán khóa vào mã nguồn, README hay commit lên Git. Với Cách 2, khóa nằm trong APK nên đừng chia sẻ APK đó. Nếu lỡ lộ khóa, vào https://aistudio.google.com/apikey xóa khóa cũ và tạo khóa mới.

---

## Ảnh mẫu để demo

Thư mục `demo_images/`:

| Ảnh | Loại được nhận diện | Kết quả mong đợi |
|---|---|---|
| `01_lich_uong_thuoc.png` | Lịch sinh hoạt | Tiêu đề “Lịch uống thuốc hằng ngày” tách riêng; mỗi giờ uống thuốc thành một thông báo hằng ngày |
| `02_han_nop_bao_cao.png` | Công việc | Checklist báo cáo và các tệp cần nộp, thông báo trước hạn 1 ngày và 1 giờ |
| `03_lich_su_van_hoa.png` | Học tập | Tóm tắt và các mốc ngày lịch sử văn hóa Việt Nam, nhắc 08:00 đúng ngày hằng năm |
| `04_tu_vung_tieng_anh.png` | Từ vựng tiếng Anh | Danh sách từ vựng có phiên âm, từ loại, nghĩa, câu ví dụ và nút phát âm |

Chép ảnh vào điện thoại (ví dụ `adb push demo_images /sdcard/Pictures/SoHoaGhiChu_Mau`), mở app → **Quét tài liệu mới** → **Chọn ảnh** → album *SoHoaGhiChu_Mau*. Trong màn hình chi tiết ghi chú, menu ⋮ → **Xem thử thông báo** để thấy thông báo ngay mà không phải chờ đến giờ.

---

## Nhóm thực hiện (Nhóm 5)

| Thành viên | Mô-đun phụ trách |
|---|---|
| Nguyễn Tuấn Minh (`2023605229`) | Kiến trúc tổng thể, trang chủ `HomeActivity.kt` (thống kê `NoteStats.kt`, mục “Sắp tới”), `MainActivity.kt`, `NoteAdapter.kt`, `TextNormalizer.kt`, lọc danh mục & ghim ghi chú |
| Trịnh Vương Hưng | `NoteEditActivity.java` (giao diện chi tiết ghi chú), `ImageUtils.java`, `OcrHelper.java`, `TitleSplitter.kt`, OCR ML Kit & Text-to-Speech, danh sách từ vựng có phát âm, ảnh mẫu demo |
| Hoàng Văn Huy | `GeminiHelper.java` (`fixSpelling`, `analyzeNote`), `AiPrefs.kt`, `SettingsActivity.java`, AI Hybrid & Offline Fallback, `ContentClassifier.kt` (phân loại 5 loại nội dung) |
| Hoàng Phi Hồng | `NoteDbHelper.kt` (SQLite v4, 2 bảng), `ExportUtils.java`, `ReminderPlanner.kt`, `ReminderScheduler.kt`, `ReminderReceiver.kt` (nhắc lịch), Unit Test |
