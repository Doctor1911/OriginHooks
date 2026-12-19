# OriginHooks v3.4.4

> **[Tiếng Việt](README.md)** · **[English](README_EN.md)**

> ⚠️ **LƯU Ý**
>
> Ứng dụng can thiệp sâu vào hệ thống OriginOS qua LSPosed. **Đã test thực tế trên iQOO Neo 10 Pro+ (OriginOS 6). Những điện thoại khác hoặc OriginOS 5 có thể sẽ không hoạt động như mong muốn. Vui lòng tự chịu trách nhiệm khi sử dụng.**

**OriginHooks** là bộ công cụ tổng hợp dành cho điện thoại **Vivo / iQOO chạy OriginOS 5 (Android 15) và OriginOS 6 (Android 16)**. Ứng dụng gom 32 tinh chỉnh hữu ích nhất vào một nơi duy nhất, giao diện gọn đẹp, hỗ trợ **Tiếng Việt, English, Русский, 简体中文** và bật/tắt áp dụng nhanh qua LSPosed.

## Ảnh xem trước

<p align="center">
  <img src="screenshots/home.jpg" width="31%" alt="Trang chủ" />
  <img src="screenshots/features.jpg" width="31%" alt="Tính năng" />
  <img src="screenshots/settings.jpg" width="31%" alt="Cài đặt" />
</p>

## 32 tính năng chính

### Giao diện, Đảo Island & Thông báo
| # | Tính năng | Mô tả dễ hiểu | Hỗ trợ |
| :-: | :--- | :--- | :-: |
| 1 | **Đảo Nguyên Tử cho mọi app** | Đưa thông báo, trình phát nhạc (YouTube, Spotify...), tiến trình tải, cuộc gọi và bộ đếm giờ lên Đảo Island; tự gom gọn không bị lặp 2 thẻ nhạc; nhận diện mã OTP để sao chép chỉ với 1 chạm; hiệu ứng bật nảy mượt kiểu OriginOS 7; tối ưu giảm tải khởi động lại mềm SystemUI trên LSPosed mới. | OS 5 & 6 |
| 2 | **Quản lý bong bóng chat** | Bật/tắt bong bóng chat cho toàn máy hoặc từng app; chặn lỗi bong bóng tự bật lại sau khi đã đóng; khắc phục lỗi thỉnh thoảng mất thông báo nổi hoặc mất biểu tượng trên thanh trạng thái. | OS 5 & 6 |
| 3 | **Sửa số đếm thông báo trên biểu tượng** | Hiển thị đúng số lượng thông báo chưa đọc trên icon ngoài màn hình chính cho mọi ứng dụng (Zalo, Telegram, Messenger...) thay vì bị đứng ở số 1 hoặc không hiện; hỗ trợ đầy đủ cả `DesktopIconProvider` / `NotificationOpsManager` trên OriginOS 5 và `supportBadge` trên OriginOS 6. | OS 5 & 6 |
| 4 | **Chặn thông báo hệ thống** | Mở khóa nút tắt thông báo của các ứng dụng hệ thống vốn bị ẩn và chặn triệt để các thông báo phiền (Chế độ nhà phát triển, USB, VPN, Không làm phiền...) không cho tự bật lại. | OS 5 & 6 |
| 5 | **Khung Clipboard nổi** | Hiện bảng xem trước và chỉnh sửa nhanh ngay khi sao chép văn bản; sửa lỗi mất chữ ở chế độ Sáng/Tối, chữ vừa mắt và nút Xong dễ bấm. | OS 5 & 6 |
| 6 | **Hiển thị lưu lượng Wi-Fi & 4G/5G** | Xem trực tiếp lượng dữ liệu Wi-Fi và mạng di động đã dùng (theo ngày hoặc tháng) ngay trong Trung tâm điều khiển. | OS 5 & 6 |
| 7 | **Chặn thông báo nổi theo từng app** | Chọn ứng dụng không được phép hiện thông báo trượt từ trên xuống khi đang dùng máy hoặc chơi game (vẫn giữ thông báo cuộc gọi). | OS 5 & 6 |
| 8 | **Thông báo cuộc gọi thu gọn** | Biến màn hình cuộc gọi đến từ ứng dụng chat (Zalo, Messenger, Telegram...) thành thanh nhỏ gọn ở trên cùng, không che mất màn hình đang xem. | OS 5 & 6 |
| 9 | **Cho phép chụp & quay màn hình** | Chụp ảnh và quay video màn hình ở những ứng dụng bình thường bị chặn hoặc đen màn hình. | OS 5 & 6 |
| 10 | **Giữ hiển thị thao tác chạm** | Không bị tự tắt dấu chấm chạm khi dùng quay màn hình S-capture, hỗ trợ tự bật lại sau khi khởi động máy. | OS 5 & 6 |
| 11 | **Tùy biến điểm chạm (TouchDot)** | Thay chấm tròn chạm mặc định bằng ảnh hoặc ảnh động GIF của riêng bạn (hỗ trợ tách nền tự động). | OS 5 & 6 |
| 12 | **Giữ thông báo trên màn hình khoá** | Không bị tự ẩn thông báo khỏi màn hình khoá sau khi mở máy hoặc khi kéo thanh trạng thái xuống xem (sửa tương thích bộ lọc `unseenNotifFilter` R8 trên OriginOS 6); hỗ trợ gom gọn vào bong bóng "N thông báo" gốc của Vivo. | OS 5 & 6 |
| 13 | **Tùy biến thanh trạng thái (2 dòng & mở rộng)** | Mở rộng chiều cao riêng cho dọc (`0 → +12dp`) & ngang (`0 → +14dp`), chỉnh cỡ đồng hồ (`75–140%`, sửa lỗi phình chữ khi cài đè Hot Reload) & icon phải (`75–130%`), hiện **% pin chi tiết (`.xx%`)**, dương/âm lịch Việt Nam, tên riêng, giây đồng hồ, nhiệt độ/công suất pin (`W`/`mA`, giữ đúng dấu `+` khi chạm 100% vẫn còn nạp dòng); tùy chỉnh độc lập **Trái \| Phải \| Khóa (Trái)** với bảng màu HSV & sóng chữ RGB 60 FPS mượt. | OS 5 & 6 |
| 14 | **Nháy đèn Flash khi có thông báo** | Mở rộng nháy đèn flash camera sau cho mọi ứng dụng bên thứ 3 (Zalo, Telegram, Messenger...) hoặc chọn riêng từng app trên Android 15/16 (OriginOS 5 & 6) cùng nút **Gửi thông báo thử đến hệ thống**, chỉnh số lần nháy (`1–6`), tốc độ (`100–500ms`), chỉ nháy khi tắt màn hình, tôn trọng Không làm phiền & tự tránh khi đang dùng camera/đèn pin. | OS 5 & 6 |
| 15 | **Thông tin thời gian thực ROG (Game HUD)** | Hiển thị bảng thông số chơi game phong cách ROG Phone với **11 công tắc tách riêng từng thông số** (**FPS, CPU %, Xung CPU, GPU %, Xung GPU, Nhiệt CPU, Nhiệt pin, Pin %, Dòng/Công suất pin, RAM, Thời gian `HH:mm:ss`**), chỉnh tỷ lệ xuống **`60%–130%`** & chu kỳ cập nhật mượt **`0.5s–3.0s`** (bước `0.1s`), không cần root; tích hợp nút **ROG Info** ngay trong **Công cụ trò chơi** của GameCube. | OS 5 & 6 |

### Cử chỉ, Đa nhiệm & Trợ lý AI
| # | Tính năng | Mô tả dễ hiểu | Hỗ trợ |
| :-: | :--- | :--- | :-: |
| 16 | **Circle to Search & Dịch trực tiếp** *(Fix)* | Khoanh tròn để tìm kiếm hoặc dịch văn bản ngay trên màn hình bằng cách giữ thanh điều hướng, vuốt góc hoặc giữ nút nguồn; sửa lỗi dịch bị nháy quay về chữ gốc và sửa lỗi đăng ký `PointerEventListener` vuốt góc trong `system_server`. | OS 5 & 6 |
| 17 | **Mở cửa sổ nhỏ cho mọi app & game** | Cho phép mở dạng cửa sổ nổi (Mini Window) kể cả với các game hoặc ứng dụng vốn bị máy không hỗ trợ. | OS 5 & 6 |
| 18 | **Mở nhiều cửa sổ nổi cùng lúc** | Mở đồng thời từ 2 đến 10 cửa sổ nhỏ thay vì bị giới hạn 1–2 cửa sổ như mặc định. | OS 5 & 6 |
| 19 | **Ẩn khỏi đa nhiệm & chống đóng tất cả** | Giấu ứng dụng đã chọn khỏi màn hình đa nhiệm nhưng vẫn cho chạy ngầm bình thường, và không bị đóng khi bấm nút Xóa tất cả. | OS 5 & 6 |
| 20 | **Tùy chỉnh nút AI** | Đổi tác vụ của phím/nút AI sang mở Lịch sử thông báo, Cài đặt nhanh hoặc mở thẳng một ứng dụng bất kỳ bạn chọn. | OS 5 & 6 |
| 21 | **Bàn làm việc Origin (Workbench)** *(Fix)* | Mở khóa chế độ đa nhiệm chia khung kiểu máy gập ngay trên điện thoại thanh thường; thêm tùy chọn **Giữ app thanh bên chạy ngầm (Multi-Resume)** (ngăn `Task.setForceInvisible` tạm dừng app khi chuyển thẻ), khóa bố cục Trên–Dưới không bị quay về cột trái khi bấm đổi app, và sửa lỗi crash `SystemUI` (`VivoMultiTaskPointInfo` null) trên các máy thanh OriginOS 6. | OS 6 |

### Thông báo đẩy, Bảo mật & Tối ưu ROM nội địa
| # | Tính năng | Mô tả dễ hiểu | Hỗ trợ |
| :-: | :--- | :--- | :-: |
| 22 | **FCMFix — Sửa chậm thông báo** | Giúp nhận tin nhắn và cuộc gọi đến kịp thời từ Messenger, Zalo, Telegram... mà không cần giữ app chạy nặng nền (tiết kiệm pin) và vẫn giữ trọn 3/3 chứng nhận Google Play Integrity. | OS 5 & 6 |
| 23 | **Tùy chỉnh hạn nhập lại mật khẩu** | Tùy chỉnh chu kỳ 3 ngày bắt nhập lại mật khẩu mở khóa hoặc cho phép dùng vân tay sau khi khởi động lại mềm (có bảng cảnh báo kỹ trước khi bật). | OS 5 & 6 |
| 24 | **Tắt dịch vụ thu thập dữ liệu Vivo** | Tắt các tiến trình đo lường/chạy ngầm của Vivo để máy nhẹ hơn và giữ nguyên trạng thái tắt (không để `vivo.abe` tự chạy lại). | OS 5 & 6 |
| 25 | **Tắt chặn mạng nền khi tắt màn hình** | Giữ kết nối mạng ổn định cho các ứng dụng tải file hoặc đồng bộ khi khóa màn hình. | OS 5 & 6 |
| 26 | **Mở khóa dịch vụ Google (CN GMS)** | Kích hoạt sẵn hỗ trợ Google Play / GMS trên ROM nội địa mà không cần flash thêm module riêng. | OS 5 & 6 |
| 27 | **Chặn cập nhật hệ thống (OTA)** | Ngăn máy tự kiểm tra, tải về hoặc nhắc cập nhật phần mềm Vivo ngoài ý muốn. | OS 5 & 6 |
| 28 | **Mở khóa Launcher bên thứ 3** | Cho phép đặt Nova, Lawnchair, Niagara... làm màn hình chính mặc định trên ROM nội địa. | OS 5 & 6 |
| 29 | **Chặn chuyển hướng V-Appstore** | Giữ liên kết tải ứng dụng mở đúng Google Play và bỏ qua các cảnh báo phiền của ROM nội địa. | OS 5 & 6 |
| 30 | **Chặn tự khởi động lại ngầm** | Ngăn máy tự khởi động lại lúc nửa đêm hoặc khi không dùng lâu — rất hữu ích để không bị mất TempRoot. | OS 5 & 6 |
| 31 | **Phát nhiều âm thanh cùng lúc** | Cho phép nhiều ứng dụng phát nhạc và video song song mà không tự dừng nhau (ví dụ: nghe nhạc nền khi lướt video Facebook, TikTok hoặc chơi game), vẫn hỗ trợ tự tạm dừng khi có cuộc gọi & báo thức. | OS 5 & 6 |

### Sạc & Bảo vệ pin
| # | Tính năng | Mô tả dễ hiểu | Hỗ trợ |
| :-: | :--- | :--- | :-: |
| 32 | **Cấp nguồn trực tiếp tự động (Auto Direct-Drive)** | Hook trực tiếp trong `BatteryService` của `system_server` (chạy hoàn toàn tự động ngay cả khi đóng hẳn OriginHooks); tự kích hoạt khi pin chạm mốc tùy chỉnh (`20%–100%`) và sạc lại khi tụt theo khoảng (`1%–10%`). Hỗ trợ 2 chế độ phần cứng: **Cấp nguồn trực tiếp** (`disable_charge=1`, dòng vào pin `~0mA`, giữ nguyên % pin) hoặc **Ngắt hẳn nguồn vào từ củ sạc** (`keep_chg_soc` / `input_suspend`, pin tụt tự nhiên rồi mới sạc bù); có nút mở quyền phần cứng `su` 1 chạm & tự giữ sau soft-reboot. | OS 5 & 6 |

## Tiện ích đi kèm trong ứng dụng

- **Tab "Khác" (Kho APK & Module TempRoot)**: gồm mục tải theo yêu cầu từ GitHub cho **GameCube Unlock** cùng **5 module TempRoot đã Việt hóa sẵn** (`VR.ko Killer`, `ViPER4Android AIDL Vivo Fix` kèm link tải APK, `Charge Boost V2463A`, `Thermal Killer v2.9.4 Unlock CPU/GPU`, `KernelSU AntiMagica Fix`), hỗ trợ triển khai trực tiếp vào `/data/adb/modules` (`su`) hoặc xuất file ZIP ra thư mục `Download/`.
- **Sao lưu & Khôi phục cấu hình (JSON)**: xuất toàn bộ công tắc tính năng, danh sách app tùy chỉnh và cài đặt giao diện ra tệp JSON, khôi phục 1 chạm và đồng bộ ngay sang LSPosed (rất tiện khi cài lại hoặc chuyển sang bản kho LSPosed).
- **Chỉnh cỡ hiển thị (DPI) riêng cho OriginHooks** (`75%–125%`) mà không làm thay đổi kích thước chữ toàn máy.
- **Tự động báo khi có bản mới trên GitHub** ngay ở Trang chủ (có thể tắt/bật trong Cài đặt).
- **Nhãn `Mới` / `Fix` thông minh**: tự động biến mất sau khi bạn bấm vào xem hoặc tùy chỉnh tính năng đó.

## Cách cài đặt & sử dụng

> **Lưu ý khi nâng cấp từ bản `v3.1.0-beta` trở về trước**: Từ bản `v3.1.1`, tên gói ứng dụng đã đổi sang `io.github.doctor1911.originhooks` và dùng khóa ký cố định để phát hành trên kho LSPosed. Hãy vào **Cài đặt → Sao lưu & Khôi phục** trên bản `v3.1.0-beta` để xuất tệp JSON, gỡ bản cũ, cài bản mới, bật lại trong LSPosed rồi **Khôi phục** tệp JSON chỉ với 1 chạm.

1. Tải và cài đặt file APK mới nhất tại mục **[Releases](https://github.com/Doctor1911/OriginHooks/releases)**.
2. Mở **LSPosed**, bật **OriginHooks** và giữ nguyên các ứng dụng được chọn sẵn (tích thêm `com.vivo.musicwidgetmix` nếu dùng Đảo nhạc và `com.vivo.gamecube` nếu dùng Thông tin thời gian thực ROG; **không cần tích Dịch vụ Google Play / GMS** để giữ Play Integrity).
3. Khởi động lại máy (hoặc **Khởi động lại mềm**) một lần.
4. Mở **OriginHooks** → chọn tab **Tính năng** → bật công tắc và chạm vào tên tính năng để tùy chỉnh chi tiết.

## Cảm ơn & Nguồn tham khảo

OriginHooks được phát triển và tổng hợp ý tưởng từ nhiều dự án cộng đồng tuyệt vời:
- **[OriginCTS](https://github.com/bonelag/origincts)** (bonelag) — Circle to Search & dịch trực tiếp
- **NeOrigin** (nefanizzz) — Hỗ trợ Đảo Nguyên Tử & trình phát nhạc bên thứ 3
- **DynamicAperture** — Ý tưởng mã OTP 1 chạm trên Đảo
- **MiCTS**, **FCMFix**, **FuckWB**, **Vivo Tool**, **Mooga**
- **[Miuix](https://github.com/compose-miuix-ui/miuix)** (YuKongA), **[DexKit](https://github.com/LuckyPray/DexKit)** (LuckyPray)

## Tác giả & Đóng góp

- **Tác giả**: Đoctor ([@The_Doctor_N](https://t.me/The_Doctor_N))
- **Đồng phát triển**: Antigravity AI (Google DeepMind)
- **Trang dự án**: [https://github.com/Doctor1911/OriginHooks](https://github.com/Doctor1911/OriginHooks)
