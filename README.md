# Đọc Cuộn — Scrollable EPUB Reader

Ứng dụng Android đọc file `.epub` hoàn toàn **offline**, được thiết kế theo trải nghiệm cuộn dọc liền mạch giống các trang web đọc truyện chữ và truyện tranh.

## Điểm nổi bật

- **Ghép chương liền mạch:** Tự động gom toàn bộ các file con trong `spine` thuộc cùng một mục lục (kể cả chữ xen kẽ tranh minh họa hoặc truyện tranh thuần ảnh) thành một dải cuộn dọc duy nhất — không bị ngắt trang giữa chừng.
- **Hỗ trợ EPUB 2 & EPUB 3:** Đọc mục lục `nav.xhtml` (EPUB 3) và `toc.ncx` (EPUB 2), kể cả XML có tiền tố namespace, đường dẫn mã hóa `%20`, ảnh bọc `<svg>`, và XHTML chưa chuẩn chặt.
- **Giá sách & Thư mục:**
  - Nhập file `.epub` từ máy, tự trích ảnh bìa, tự lưu chương và vị trí cuộn đang đọc dở.
  - Tạo thư mục, đổi tên, xóa thư mục (sách bên trong tự động đưa về Giá sách chính), và chuyển sách giữa các thư mục.
- **Trình đọc tùy biến:**
  - **Phông chữ:** Times New Roman (đóng gói `Tinos` đầy đủ tiếng Việt) và Droid Serif (đóng gói `Noto Serif` — bản kế nhiệm chính thức của Droid Serif với đầy đủ dấu tiếng Việt).
  - **Tùy chỉnh hiển thị:** Cỡ chữ (`14–30 px`), giãn dòng (`1.3–2.4`), khoảng cách từ (`0–10 px`), tự động tách khoảng cách đoạn văn (`<p>`), và 3 giao diện nền (**Sáng / Sepia / Tối**).
  - **Chuyển chương linh hoạt:** Nút **Chương trước / Chương sau**, nút cuối chương, chọn trực tiếp trong **Mục lục**, hoặc kéo quá đầu/cuối chương để tự chuyển chương.
  - **Khóa màn hình:** Ẩn thanh công cụ, chặn chạm mở menu, chặn link, zoom và nút Back — chỉ cho phép cuộn dọc và kéo chuyển chương. Chạm màn hình khi đang khóa để hiện nút **Mở khóa**.
- **Hoàn toàn offline:** Không yêu cầu quyền `INTERNET`; toàn bộ ảnh, CSS và phông chữ được phục vụ cục bộ cho WebView trực tiếp từ file EPUB và `assets`.

## Công nghệ sử dụng

- **Kotlin** + **Jetpack Compose** (Material 3)
- **jsoup** (phân tích XML/HTML linh hoạt & lọc script/event handler từ EPUB)
- **kotlinx.serialization** (lưu trữ danh sách sách và thư mục dạng JSON)
- **Android WebView** (hiển thị chương đã ghép với tài nguyên phục vụ qua `WebResourceResponse`)

## Cấu trúc dự án

```text
app/src/main/
├── assets/fonts/           # Bộ phông Tinos & Noto Serif (Regular/Italic/Bold/BoldItalic)
├── java/com/docuon/reader/
│   ├── data/               # LibraryStore (sách & thư mục), SettingsStore, BookImporter
│   ├── epub/               # EpubParser, ChapterGrouper, ChapterComposer, PathUtil
│   ├── reader/             # BookResourceServer (phục vụ ảnh/CSS/phông từ zip)
│   └── ui/
│       ├── library/        # LibraryScreen (giá sách & thư mục)
│       ├── reader/         # ReaderScreen, ReaderViewModel, ChapterWebView, TocSheet, SettingsSheet
│       └── theme/          # Theme Material 3
└── res/                    # Giao diện tiếng Việt (strings.xml), icon, theme
```

## Build & Chạy thử

### Yêu cầu
- Android Studio (hoặc Android SDK Platform `android-37.0`)
- JDK 21/25 (mặc định dùng JBR đi kèm Android Studio)
- `minSdk = 26`, `targetSdk = 37`

### Lệnh Gradle
```bash
# Chạy toàn bộ unit test
./gradlew :app:testDebugUnitTest

# Build APK debug
./gradlew :app:assembleDebug
```

File APK sau khi build nằm tại `app/build/outputs/apk/debug/app-debug.apk`.
