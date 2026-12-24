# OriginHooks v3.4.7

> **[Tiếng Việt](README.md)** · **[English](README_EN.md)**

> ⚠️ **LƯU Ý**
>
> Ứng dụng can thiệp sâu vào hệ thống OriginOS qua LSPosed. **Đã test thực tế trên iQOO Neo 10 Pro+ (OriginOS 6). Những điện thoại khác, OriginOS 5 hoặc OriginOS 7 có thể sẽ không hoạt động như mong muốn. Vui lòng tự chịu trách nhiệm khi sử dụng.**

**OriginHooks** là bộ công cụ tổng hợp dành cho điện thoại **Vivo / iQOO chạy OriginOS 5 (Android 15), OriginOS 6 (Android 16) và hỗ trợ OriginOS 7 (Android 17)**. Ứng dụng gom **49 tinh chỉnh cốt lõi** + **Studio Giao diện (Miuix & Material 3 Expressive)** + tiện ích hook bổ sung + 6 module TempRoot vào một nơi duy nhất, hỗ trợ **12 ngôn ngữ** (**Tiếng Việt, English, 简体中文, 繁體中文, Русский, Українська, Bahasa Indonesia, ภาษาไทย, Español, Português, 日本語, 한국어**) và áp dụng nóng qua LSPosed Hot Reload.

## Ảnh xem trước

<p align="center">
  <img src="screenshots/home.jpg" width="31%" alt="Trang chủ" />
  <img src="screenshots/features.jpg" width="31%" alt="Tính năng" />
  <img src="screenshots/settings.jpg" width="31%" alt="Cài đặt" />
</p>

## 49 tính năng chính

### Giao diện, Đảo Island & Thông báo
| # | Tính năng | Mô tả dễ hiểu | Hỗ trợ |
| :-: | :--- | :--- | :-: |
| 1 | **Đảo Nguyên Tử cho mọi app** *(Fix)* | Đưa thông báo, trình phát nhạc (YouTube, Spotify, Metrolist...), tiến trình tải, cuộc gọi VoIP (sóng âm thanh gốc `rightTemplate = 1`) và bộ đếm giờ lên Đảo Island; chữ chạy ngang Marquee liên tục đọc trọn thông báo; tách báo thức thường khỏi Timer cố định; sửa lặp 2 thẻ nhạc trên OS 5 & 6; nhận diện OTP 1 chạm; sóng nhạc thật & hiệu ứng bật nảy mượt. | OS 5, 6 & 7 |
| 2 | **Quản lý Font chữ hệ thống** *(Mới)* | Nạp font `.ttf` / `.otf` / `.ttc` tùy chỉnh toàn hệ thống với bộ vá tự động font tiếng Việt (dấu ghép NFC/NFD, lỗi chữ nhỏ `ộ`/`ứ`), điều chỉnh độ đậm, khoảng cách chữ & xem trước trực tiếp ngay trong app. | OS 5, 6 & 7 |
| 3 | **Hiệu ứng tắt màn hình CRT** *(Mới)* | Hiệu ứng thu tia sáng màn hình TV cổ điển khi khóa máy, hỗ trợ chỉnh tốc độ, màu tia sáng & độ sáng lóe. | OS 5, 6 & 7 |
| 4 | **Gộp cột sóng 2 SIM** *(Mới)* | Xếp chồng 2 cột sóng SIM gọn gàng theo chiều dọc trên thanh trạng thái, tùy chỉnh cỡ & khoảng cách. | OS 5, 6 & 7 |
| 5 | **Thông báo LSPosed trên Đảo** *(Mới)* | Hiển thị thông báo cài đặt / cập nhật mô-đun LSPosed ngay trên Đảo Nguyên Tử (tự động nhường chỗ khi đang phát nhạc). | OS 5, 6 & 7 |
| 6 | **Vá khoảng trống thông báo** *(Mới)* | Sửa lỗi khoảng trống dư thừa / lệch bố cục trên thanh thông báo và trung tâm thông báo. | OS 5, 6 & 7 |
| 7 | **Lật bìa nhạc 3D & Đảo nhạc nâng cao** *(Mới)* | Hiệu ứng lật 3D khi đổi bài hát trên thẻ nhạc, tinh chỉnh sóng nhạc thật theo nhịp âm thanh & giao diện bảng điều khiển nhạc. | OS 5, 6 & 7 |
| 8 | **Quản lý bong bóng chat** | Bật/tắt bong bóng chat cho toàn máy hoặc từng app; chặn lỗi bong bóng tự bật lại sau khi đã đóng; khắc phục lỗi mất thông báo nổi hoặc mất icon thanh trạng thái. | OS 5 & 6 |
| 9 | **Sửa số đếm thông báo trên biểu tượng** | Hiển thị đúng số lượng thông báo chưa đọc trên icon ngoài màn hình chính cho mọi ứng dụng (Zalo, Telegram, Messenger...) trên cả OriginOS 5 & 6. | OS 5 & 6 |
| 10 | **Chặn thông báo hệ thống** *(Fix)* | Mở khóa nút tắt thông báo của các ứng dụng hệ thống vốn bị ẩn và chặn triệt để các thông báo phiền (Chế độ nhà phát triển, USB, VPN, Không làm phiền...); cập nhật tương thích OriginOS 7. | OS 5, 6 & 7 |
| 11 | **Khung Clipboard nổi** | Hiện bảng xem trước và chỉnh sửa nhanh ngay khi sao chép văn bản; tương thích cả chế độ Sáng/Tối. | OS 5 & 6 |
| 12 | **Hiển thị lưu lượng Wi-Fi & 4G/5G** | Xem trực tiếp lượng dữ liệu Wi-Fi và mạng di động đã dùng (theo ngày hoặc tháng) ngay trong Trung tâm điều khiển. | OS 5 & 6 |
| 13 | **Chặn thông báo nổi theo từng app** | Chọn ứng dụng không được phép hiện thông báo trượt từ trên xuống khi đang dùng máy hoặc chơi game (vẫn giữ thông báo cuộc gọi). | OS 5 & 6 |
| 14 | **Thông báo cuộc gọi thu gọn** *(Fix)* | Biến màn hình cuộc gọi đến từ ứng dụng chat (Zalo, Messenger, Telegram...) thành thanh nhỏ gọn ở trên cùng; bổ sung tương thích OriginOS 7. | OS 5, 6 & 7 |
| 15 | **Cho phép chụp & quay màn hình** | Chụp ảnh và quay video màn hình ở những ứng dụng bình thường bị chặn hoặc đen màn hình (`FLAG_SECURE`). | OS 5 & 6 |
| 16 | **Giữ hiển thị thao tác chạm** | Không bị tự tắt dấu chấm chạm khi quay màn hình S-capture, hỗ trợ tự bật lại sau khi khởi động / soft reboot. | OS 5 & 6 |
| 17 | **Tùy biến điểm chạm (TouchDot)** | Thay chấm tròn chạm mặc định bằng ảnh hoặc ảnh động GIF của riêng bạn (hỗ trợ tách nền tự động). | OS 5 & 6 |
| 18 | **Giữ thông báo trên màn hình khoá** | Không bị tự ẩn thông báo khỏi màn hình khoá sau khi mở máy hoặc kéo thanh trạng thái xuống xem; hỗ trợ gom gọn vào bong bóng "N thông báo" gốc của Vivo. | OS 5 & 6 |
| 19 | **Tùy biến thanh trạng thái (2 dòng, chữ chạy & mở rộng)** | Mở rộng chiều cao riêng cho dọc & ngang, chỉnh cỡ đồng hồ & icon, hiện **% pin chi tiết (`.xx%`)**, dương/âm lịch Việt Nam, giây đồng hồ, nhiệt độ/công suất pin (`W`/`mA`), **FPS thời gian thực**, **CPU % / CPU GHz / GPU %**, **chu kỳ cập nhật riêng `0.5s–10.0s` cho từng chỉ số**, sóng chữ RGB 60 FPS mượt, và **dải chữ chạy Marquee** (tự ẩn khi xoay ngang hoặc chơi game, tùy chỉnh màu chữ). | OS 5, 6 & 7 |
| 20 | **Nháy đèn Flash khi có thông báo** | Mở rộng nháy đèn flash camera sau cho mọi ứng dụng bên thứ 3 hoặc chọn riêng từng app (gồm cả OriginHooks để test), chỉnh số lần nháy, tốc độ, chỉ nháy khi tắt màn hình & tôn trọng Không làm phiền. | OS 5 & 6 |
| 21 | **Tắt tăng sáng HDR / XDR** | Ngăn màn hình tự tăng độ sáng chói mắt khi lướt trúng ảnh Ultra HDR hoặc video HDR (TikTok, Facebook, YouTube, Album...) mà vẫn giữ nguyên độ sáng ngoài trời nắng. | OS 5 & 6 |
| 22 | **Trộn ngẫu nhiên bàn phím PIN** | Đảo ngẫu nhiên vị trí phím số `0–9` trên màn hình khóa mỗi lần mở, hỗ trợ trộn lại khi nhập sai PIN và tự đảo định kỳ `1–3s` chống nhìn trộm. | OS 5 & 6 |

### Trò chơi (GameCube & ROG HUD)
| # | Tính năng | Mô tả dễ hiểu | Hỗ trợ |
| :-: | :--- | :--- | :-: |
| 23 | **Thông tin thời gian thực ROG (Game HUD)** | Bảng thông số chơi game phong cách ROG Phone với **11 công tắc thông số tách riêng** (**FPS, CPU %, Xung CPU, GPU %, Xung GPU, Nhiệt CPU, Nhiệt pin, Pin %, Dòng/Công suất pin, RAM, Thời gian**), không cần root; tích hợp nút **ROG Info** ngay trong GameCube. | OS 5, 6 & 7 |
| 24 | **Mở khóa GameCube (Nội suy & Siêu phân giải)** *(Mới)* | Mở khóa nội suy khung hình (FI) và siêu phân giải (SR) cho mọi tựa game ngay trong GameCube mà không cần cài APK sửa đổi. | OS 5, 6 & 7 |
| 25 | **Nhiệt độ CPU/GPU trên bảng GameCube** *(Mới)* | Hiển thị trực tiếp nhiệt độ CPU & GPU ngay trên bảng điều khiển cạnh bên của GameCube. | OS 5, 6 & 7 |
| 26 | **Thống kê hiệu năng mở rộng GameCube** *(Mới)* | Mở rộng bảng giám sát hiệu năng chi tiết ngay trong thanh bên GameCube khi chơi game. | OS 5, 6 & 7 |

### Cử chỉ, Đa nhiệm & Trợ lý AI
| # | Tính năng | Mô tả dễ hiểu | Hỗ trợ |
| :-: | :--- | :--- | :-: |
| 27 | **Chạm đúp Thanh trạng thái (Trái / Phải)** | Chia thanh trạng thái làm 2 nửa Trái và Phải với hành động chạm đúp độc lập: khóa màn hình, chụp ảnh, quay màn hình, bật đèn pin hoặc mở bất kỳ ứng dụng / **Activity** cụ thể nào; hoạt động mượt cả khi Đảo Nguyên Tử đang hiện nhạc. | OS 5 & 6 |
| 28 | **Circle to Search & Dịch trực tiếp** *(Fix)* | Khoanh tròn để tìm kiếm hoặc dịch văn bản ngay trên màn hình bằng cách giữ thanh điều hướng, vuốt góc hoặc giữ nút nguồn; vá tương thích OriginOS 7. | OS 5, 6 & 7 |
| 29 | **Mở cửa sổ nhỏ cho mọi app & game** | Cho phép mở dạng cửa sổ nổi (Mini Window) kể cả với các game hoặc ứng dụng vốn bị máy không hỗ trợ. | OS 5 & 6 |
| 30 | **Mở nhiều cửa sổ nổi cùng lúc** | Mở đồng thời từ 2 đến 10 cửa sổ nhỏ thay vì bị giới hạn 1–2 cửa sổ như mặc định. | OS 5 & 6 |
| 31 | **Ẩn khỏi đa nhiệm & chống đóng tất cả** | Giấu ứng dụng đã chọn khỏi màn hình đa nhiệm nhưng vẫn cho chạy ngầm bình thường và không bị đóng khi bấm Xóa tất cả. | OS 5 & 6 |
| 32 | **Tùy chỉnh nút AI** | Đổi tác vụ phím/nút AI sang Lịch sử thông báo, Cài đặt nhanh hoặc mở thẳng bất kỳ ứng dụng / **Activity** cụ thể nào. | OS 5 & 6 |
| 33 | **Bàn làm việc Origin (Workbench)** | Mở khóa chế độ đa nhiệm chia khung kiểu máy gập trên điện thoại thanh thường, hỗ trợ giữ app thanh bên chạy ngầm (Multi-Resume) và khóa bố cục Trên–Dưới. | OS 6 |

### Thông báo đẩy, Hệ thống & Tối ưu ROM nội địa
| # | Tính năng | Mô tả dễ hiểu | Hỗ trợ |
| :-: | :--- | :--- | :-: |
| 34 | **Menu nguồn mở rộng (Power Menu Plus)** *(Mới)* | Thêm nút **Khởi động lại mềm (Soft Reboot)**, Recovery, Bootloader, SystemUI Restart ngay trong menu nguồn gốc. | OS 5, 6 & 7 |
| 35 | **Lối tắt OriginHooks trong Cài đặt hệ thống** *(Mới)* | Thêm mục mở nhanh **OriginHooks** ngay trong trang chính ứng dụng Cài đặt gốc của OriginOS. | OS 5, 6 & 7 |
| 36 | **Mở khóa giới hạn âm lượng tai nghe** *(Mới)* | Bỏ cảnh báo và giới hạn âm lượng an toàn tự động giảm tiếng khi nghe tai nghe. | OS 5, 6 & 7 |
| 37 | **Dọn sạch Trình cài đặt gói gốc** | Chuyển thẳng sang giao diện cài APK AOSP sạch tích hợp sẵn trong `PackageInstaller` của Vivo — bỏ qua quét sâu bảo mật, cảnh báo chưa đăng ký và quảng cáo V-Appstore. | OS 5 & 6 |
| 38 | **Giữ quyền Trợ năng vĩnh viễn** | Ngăn OriginOS tự tắt quyền Trợ năng khi vuốt đóng app ở đa nhiệm hoặc dọn RAM, tự kết nối lại dịch vụ sau ~1.5s và phục hồi ổn định sau TempRoot → soft reboot. | OS 5 & 6 |
| 39 | **FCMFix — Sửa chậm thông báo** | Nhận tin nhắn và cuộc gọi đến kịp thời từ Messenger, Zalo, Telegram... tiết kiệm pin và giữ trọn Google Play Integrity. | OS 5 & 6 |
| 40 | **Tùy chỉnh hạn nhập lại mật khẩu** | Tùy chỉnh chu kỳ 3 ngày bắt nhập lại mật khẩu (`1–365` ngày) hoặc cho phép dùng vân tay sau khi khởi động lại mềm. | OS 5 & 6 |
| 41 | **Tắt dịch vụ thu thập dữ liệu Vivo** | Tắt các tiến trình đo lường/chạy ngầm của Vivo (`vivo.abe`...) và ngăn hệ thống tự bật lại. | OS 5 & 6 |
| 42 | **Tắt chặn mạng nền khi tắt màn hình** | Giữ kết nối mạng ổn định cho các ứng dụng tải file hoặc đồng bộ khi khóa màn hình. | OS 5 & 6 |
| 43 | **Mở khóa dịch vụ Google (CN GMS)** | Kích hoạt sẵn hỗ trợ Google Play / GMS trên ROM nội địa không cần flash module riêng. | OS 5 & 6 |
| 44 | **Chặn cập nhật hệ thống (OTA)** | Ngăn máy tự kiểm tra, tải về hoặc nhắc cập nhật phần mềm Vivo ngoài ý muốn. | OS 5 & 6 |
| 45 | **Mở khóa Launcher bên thứ 3** | Cho phép đặt Nova, Lawnchair, Niagara... làm màn hình chính mặc định trên ROM nội địa. | OS 5 & 6 |
| 46 | **Chặn chuyển hướng V-Appstore** | Giữ liên kết tải ứng dụng mở đúng Google Play và bỏ qua các cảnh báo phiền của ROM nội địa. | OS 5 & 6 |
| 47 | **Chặn tự khởi động lại ngầm** | Ngăn máy tự khởi động lại lúc nửa đêm hoặc khi không dùng lâu — tránh mất TempRoot. | OS 5 & 6 |
| 48 | **Phát nhiều âm thanh cùng lúc** | Cho phép nhiều ứng dụng phát nhạc/video song song mà không tự dừng nhau, vẫn tạm dừng khi có cuộc gọi & báo thức. | OS 5 & 6 |

### Sạc & Bảo vệ pin
| # | Tính năng | Mô tả dễ hiểu | Hỗ trợ |
| :-: | :--- | :--- | :-: |
| 49 | **Cấp nguồn trực tiếp tự động (Auto Direct-Drive)** | Hook trực tiếp trong `BatteryService` của `system_server`: tự ngắt sạc pin theo mốc % hoặc lịch trình; hỗ trợ **Cấp nguồn trực tiếp** (`disable_charge=1`, `~0mA`) hoặc **Ngắt hẳn nguồn vào** (`input_suspend`); **liên kết trực tiếp công tắc Sạc nhánh gốc** ở Cài đặt nhanh & GameCube kèm thanh chỉnh mức giữ pin khi chơi game (`50%–80%`, mặc định `60%`). | OS 5, 6 & 7 |

## Giao diện & Tiện ích đi kèm

- **Studio Giao diện & Phong cách kép (Miuix / Material 3 Expressive) *(Mới)***:
  - Chuyển đổi tức thì giữa **Miuix gốc** và **Material 3 Expressive** (kiểu SukiSU Nova) đồng bộ trên toàn bộ 30+ màn hình cài đặt con.
  - Hình nền ảnh / video động kèm **trình cắt & phóng to/thu nhỏ khung hình tương tác** (kéo 1 ngón, chụm zoom `100%–250%`, lưới 3×3), độ trong suốt thẻ kính, phủ kính tiêu đề, tùy chỉnh màu chữ dễ đọc.
  - **Thẻ Trang chủ & Sticker tùy biến**: cắt khung ảnh thẻ, **tách nền sticker tự động + chạm xóa vùng kín**, chỉnh vị trí X/Y chính xác, xuất/nhập gói theme `.ohtheme`.
  - Danh mục tab **Tính năng** mặc định thu gọn gọn gàng và có nút chuyển lưới 2 cột.
- **Cài đặt → Gỡ lỗi & Chẩn đoán**: quét trạng thái thực tế toàn bộ hook qua **Live Probe** + **Auto Check-in** (không cần Root), tùy chọn **Quét sâu bằng Root** và **Class Reflection Inspector**; xuất duy nhất 1 file `.txt`.
- **Tab "Khác"**: **Fake Root Vĩnh Viễn (KSU)** + **6 module TempRoot Việt hóa sẵn** (`VR.ko Killer`, `ViPER4Android RE AIDL Vivo Fix`, `ViPER4Android RE HIDL Vivo Fix v2.1.2`, `Charge Boost V2463A v3581`, `Thermal Killer v2.9.6-unlock`, `KernelSU AntiMagica Fix`).
- **Sao lưu & Khôi phục cấu hình (JSON)**, **Chỉnh cỡ DPI riêng (`75%–125%`)**, **Kiểm tra cập nhật GitHub tự động**, và **12 ngôn ngữ giao diện**.

## Cách cài đặt & sử dụng

1. Tải và cài đặt file APK mới nhất tại mục **[Releases](https://github.com/Doctor1911/OriginHooks/releases)**.
2. Mở **LSPosed**, bật **OriginHooks** và giữ nguyên các ứng dụng được chọn sẵn (tích thêm `com.vivo.musicwidgetmix` cho Đảo nhạc, `com.vivo.gamecube` cho ROG HUD & GameCube, `com.android.packageinstaller` cho Dọn sạch trình cài đặt gốc, `com.android.settings` cho lối tắt Cài đặt; **không cần tích GMS** để giữ Play Integrity).
3. Khởi động lại máy (hoặc **Khởi động lại mềm**) một lần.
4. Mở **OriginHooks** → tab **Tính năng** → bật công tắc và chạm vào tên tính năng để tùy chỉnh chi tiết.

## Cảm ơn & Nguồn tham khảo

- **[OriginCTS](https://github.com/bonelag/origincts)** (bonelag) · **NeOrigin** (nefanizzz) · **DynamicAperture** · **MiCTS** · **FCMFix** · **FuckWB** · **Vivo Tool** · **Mooga**
- **[OriginHooks-Fork](https://github.com/Vaccinator424/OriginHooks-Fork)** (Vaccinator424) — Menu nguồn mở rộng, gộp cột sóng 2 SIM, lật bìa nhạc 3D, vá khoảng trống thông báo & thông báo LSPosed trên Đảo
- **[SukiSU Nova](https://github.com/SukiSU-Nova/SukiSU-Nova)** (SukiSU-Nova) — Cảm hứng giao diện Material 3 Expressive, Studio Giao diện, nền động & sticker
- **[@huyzxr](https://github.com/huyzxr/vivo-iqoo-thermal-killer)** — Cải tiến Thermal Killer `v2.9.6-unlock`
- **[ViPERFX_RE](https://github.com/likelikeslike/ViPERFX_RE)** · **[Miuix](https://github.com/compose-miuix-ui/miuix)** (YuKongA) · **[DexKit](https://github.com/LuckyPray/DexKit)** (LuckyPray) · **Coil** · **libxposed API 102 (LSPosed)**

## Tác giả & Đóng góp

- **Tác giả**: Đoctor ([@The_Doctor_N](https://t.me/The_Doctor_N))
- **Đồng phát triển**: Antigravity AI (Google DeepMind)
- **Trang dự án**: [https://github.com/Doctor1911/OriginHooks](https://github.com/Doctor1911/OriginHooks)
