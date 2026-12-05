# Lux Play

Trình nghe nhạc cho Android ô tô (đầu Android và Android Auto). App không chèn quảng cáo.

## Tính năng
- Nguồn: nhạc trong máy/USB, Audius, Internet Archive (netlabel, bản thu trực tiếp), Radio Browser, máy chủ Navidrome/Subsonic.
  Đài radio có thể có quảng cáo của chính đài.
- Tùy chọn lossless (FLAC/WAV) khi nguồn có.
- Bảng xếp hạng, yêu thích, playlist, nghe gần đây, "Top của tôi".
- Phát nền, tắt màn hình; điều khiển vô lăng; thư viện và tìm giọng nói trên Android Auto.
- Chỉnh âm: 8 chế độ và "Tự động" (chọn theo thể loại, giờ trong ngày).
- Hẹn giờ tắt, giao diện tối, nút lớn, bố cục ngang/dọc.

## Nhạc Việt
- Nhạc trẻ, TikTok Việt, Remix/Vinahouse, Bolero: kết quả tìm theo từ khóa trên Audius (người dùng tự đăng, nên số lượng,
  độ chính xác và bản quyền từng bài không được bảo đảm). "TikTok Việt" không phải bảng xếp hạng của TikTok.
- "BXH Việt Nam": bảng xếp hạng Apple Music VN; chạm vào bài để mở tìm kiếm trên Zing MP3, YouTube, TikTok, Spotify hoặc Apple Music.

## Tải APK
Tab **Actions** → lần chạy "Build APK" mới nhất → **LuxPlay-debug-apk**.
Đây là bản debug: mỗi lần build có thể ký khóa khác, cần gỡ bản cũ trước khi cài.
Phát hành chính thức cần keystore riêng (không commit lên repo).

Android Auto: app cài ngoài CH Play cần bật chế độ nhà phát triển trong Android Auto
và cho phép "Nguồn không xác định".

## Build
Cần JDK 17, Android SDK 35, Gradle 8.11.1: `gradle assembleDebug`

## Lưu ý
- Kiểm tra điều khoản của từng nguồn (Audius, Internet Archive, Radio Browser) trước khi bán app.
- Cho phép HTTP không mã hóa để nghe radio và máy chủ trong mạng nội bộ. Nên dùng HTTPS khi truy cập qua Internet.
- Mật khẩu máy chủ lưu trong vùng riêng của app, chưa mã hóa.
