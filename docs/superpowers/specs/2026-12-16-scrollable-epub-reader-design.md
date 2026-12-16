# Đọc Cuộn — app đọc EPUB cuộn dọc (thiết kế)

## Mục đích
Đọc EPUB (light novel, truyện tranh) offline trên Android theo kiểu web đọc truyện:
mỗi chương là một dải cuộn dọc liền mạch, chuyển chương bằng nút trái/phải hoặc mục lục.
Lý do: các EPUB reader thường chia trang / ngắt ở từng file XHTML, làm đứt mạch đọc.

## Mục tiêu
- Giá sách: lưới bìa, nút "+" nhập file `.epub` từ máy (Storage Access Framework). Nhớ chương + vị trí cuộn của từng sách.
- Một chương = mọi mục spine từ mục được TOC trỏ tới đến trước mục TOC kế tiếp, ghép thành một trang HTML duy nhất
  (ví dụ SAO "Chương 3" = chapter003 + 003a(tranh) + 003b + 003c(tranh) + 003d).
- Màn hình Đọc: chạm giữa màn hình để hiện/ẩn thanh trên (tên chương, nút mục lục, nút cài đặt) và thanh dưới
  (◀ Chương trước | n/N | Chương sau ▶). Cuối mỗi chương có nút "Chương sau".
- Mục lục: danh sách, chương hiện tại tô đậm.
- Cài đặt đọc: cỡ chữ, giãn dòng, nền Sáng/Tối/Sepia.
- Toàn bộ giao diện tiếng Việt. Nội dung sách hiển thị bằng phông Times New Roman.

## Không làm
- Không có tính năng online, đồng bộ, tài khoản.
- Không có chế độ chia trang, ghi chú, đánh dấu, tìm kiếm, TTS.

## Ràng buộc / quyết định của người dùng
- Android, offline.
- Giao diện tiếng Việt.
- Phông nội dung EPUB: Times New Roman.

## Cách làm (các phương án)
1. **WebView hiển thị HTML ghép của chương (chọn).** Giữ đúng định dạng XHTML/CSS của sách (in nghiêng, căn giữa, tranh),
   ghép các file của chương thành một tài liệu. Chi phí: cầu nối JS ↔ Kotlin cho vị trí cuộn và chạm.
2. Chuyển XHTML sang Compose `Text`/`Image` trong LazyColumn. Mượt và "native", nhưng phải tự diễn giải CSS; dễ mất định dạng.
3. Dùng thư viện reader có sẵn (Readium). Nặng, thiên về phân trang, khó ép mô hình "chương ghép".

## Quyết định của tôi (người xây dựng)
- Kotlin + Jetpack Compose + Material 3, một Activity, điều hướng bằng state đơn giản.
- Tự viết bộ đọc EPUB: `ZipFile` + jsoup (parser XML/HTML dễ dãi). Hỗ trợ TOC EPUB3 (nav) và EPUB2 (NCX), TOC lồng nhau được làm phẳng (giữ độ sâu để thụt lề).
- Spine nằm trước mục TOC đầu tiên → chương "Mở đầu". Nhiều mục TOC cùng trỏ vào một file → chỉ mục đầu tạo chương. Không có TOC → mỗi mục spine là một chương "Phần N".
- File nhập được sao chép vào bộ nhớ trong của app (id = SHA-1 của file, nhập trùng thì mở sách đã có).
- Tài nguyên sách (ảnh, CSS) phục vụ cho WebView qua `https://appassets.androidplatform.net/book/<path>` đọc thẳng từ zip.
- Phông: Times New Roman không có trên Android và không được phép phân phối lại; dùng **Tinos** (Apache 2.0, cùng số đo/hình dạng với Times New Roman, hỗ trợ tiếng Việt) đóng gói trong app, khai báo `font-family: 'Times New Roman', Tinos`.
- CSS ghi đè của app: phông, cỡ chữ, giãn dòng, màu nền/chữ theo theme; ảnh `max-width:100%`.
- Lưu trữ: JSON (kotlinx.serialization) cho giá sách + tiến độ; SharedPreferences cho cài đặt. Tiến độ = chỉ số chương + tỉ lệ cuộn (0..1).
- Liên kết nội bộ trong sách (ví dụ trang mục lục của sách) → nhảy tới chương chứa file đó. Liên kết ngoài bị bỏ qua.
- Giữ bìa: trích ảnh bìa (meta cover / properties="cover-image") ra file khi nhập.
- Xóa sách: nhấn giữ bìa → hộp thoại xác nhận.
