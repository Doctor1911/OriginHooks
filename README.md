# OriginHooks v3.4.6

> **[Tiếng Việt](README.md)** · **[English](README_EN.md)**

> ⚠️ **LƯU Ý**
>
> Ứng dụng can thiệp sâu vào hệ thống OriginOS qua LSPosed. **Đã test thực tế trên iQOO Neo 10 Pro+ (OriginOS 6). Những điện thoại khác hoặc OriginOS 5 có thể sẽ không hoạt động như mong muốn. Vui lòng tự chịu trách nhiệm khi sử dụng.**

**OriginHooks** là bộ công cụ tổng hợp dành cho điện thoại **Vivo / iQOO chạy OriginOS 5 (Android 15) và OriginOS 6 (Android 16)**. Ứng dụng gom **37 tinh chỉnh cốt lõi** + tiện ích hook bổ sung + 6 module TempRoot vào một nơi duy nhất, giao diện Miuix gọn đẹp, hỗ trợ **12 ngôn ngữ** (**Tiếng Việt, English, 简体中文, 繁體中文, Русский, Українська, Bahasa Indonesia, ภาษาไทย, Español, Português, 日本語, 한국어**) và áp dụng nóng qua LSPosed Hot Reload.

## Ảnh xem trước

<p align="center">
  <img src="screenshots/home.jpg" width="31%" alt="Trang chủ" />
  <img src="screenshots/features.jpg" width="31%" alt="Tính năng" />
  <img src="screenshots/settings.jpg" width="31%" alt="Cài đặt" />
</p>

## 37 tính năng chính

### Giao diện, Đảo Island & Thông báo
| # | Tính năng | Mô tả dễ hiểu | Hỗ trợ |
| :-: | :--- | :--- | :-: |
| 1 | **Đảo Nguyên Tử cho mọi app** *(Fix)* | Đưa thông báo, trình phát nhạc (YouTube, Spotify, Metrolist...), tiến trình tải, cuộc gọi và bộ đếm giờ lên Đảo Island; sửa triệt để lỗi lặp 2 thẻ nhạc trên cả OriginOS 5 & 6; nhận diện mã OTP 1 chạm; hiệu ứng bật nảy mượt kiểu OriginOS 7. | OS 5 & 6 |
| 2 | **Quản lý bong bóng chat** | Bật/tắt bong bóng chat cho toàn máy hoặc từng app; chặn lỗi bong bóng tự bật lại sau khi đã đóng; khắc phục lỗi mất thông báo nổi hoặc mất icon thanh trạng thái. | OS 5 & 6 |
| 3 | **Sửa số đếm thông báo trên biểu tượng** | Hiển thị đúng số lượng thông báo chưa đọc trên icon ngoài màn hình chính cho mọi ứng dụng (Zalo, Telegram, Messenger...) trên cả OriginOS 5 & 6. | OS 5 & 6 |
| 4 | **Chặn thông báo hệ thống** | Mở khóa nút tắt thông báo của các ứng dụng hệ thống vốn bị ẩn và chặn triệt để các thông báo phiền (Chế độ nhà phát triển, USB, VPN, Không làm phiền...). | OS 5 & 6 |
| 5 | **Khung Clipboard nổi** | Hiện bảng xem trước và chỉnh sửa nhanh ngay khi sao chép văn bản; tương thích cả chế độ Sáng/Tối. | OS 5 & 6 |
| 6 | **Hiển thị lưu lượng Wi-Fi & 4G/5G** | Xem trực tiếp lượng dữ liệu Wi-Fi và mạng di động đã dùng (theo ngày hoặc tháng) ngay trong Trung tâm điều khiển. | OS 5 & 6 |
| 7 | **Chặn thông báo nổi theo từng app** | Chọn ứng dụng không được phép hiện thông báo trượt từ trên xuống khi đang dùng máy hoặc chơi game (vẫn giữ thông báo cuộc gọi). | OS 5 & 6 |
| 8 | **Thông báo cuộc gọi thu gọn** | Biến màn hình cuộc gọi đến từ ứng dụng chat (Zalo, Messenger, Telegram...) thành thanh nhỏ gọn ở trên cùng. | OS 5 & 6 |
| 9 | **Cho phép chụp & quay màn hình** | Chụp ảnh và quay video màn hình ở những ứng dụng bình thường bị chặn hoặc đen màn hình (`FLAG_SECURE`). | OS 5 & 6 |
| 10 | **Giữ hiển thị thao tác chạm** | Không bị tự tắt dấu chấm chạm khi quay màn hình S-capture, hỗ trợ tự bật lại sau khi khởi động / soft reboot. | OS 5 & 6 |
| 11 | **Tùy biến điểm chạm (TouchDot)** | Thay chấm tròn chạm mặc định bằng ảnh hoặc ảnh động GIF của riêng bạn (hỗ trợ tách nền tự động). | OS 5 & 6 |
| 12 | **Giữ thông báo trên màn hình khoá** | Không bị tự ẩn thông báo khỏi màn hình khoá sau khi mở máy hoặc kéo thanh trạng thái xuống xem; hỗ trợ gom gọn vào bong bóng "N thông báo" gốc của Vivo. | OS 5 & 6 |
| 13 | **Tùy biến thanh trạng thái (2 dòng, chữ chạy & mở rộng)** | Mở rộng chiều cao riêng cho dọc & ngang, chỉnh cỡ đồng hồ & icon, hiện **% pin chi tiết (`.xx%`)**, dương/âm lịch Việt Nam, giây đồng hồ, nhiệt độ/công suất pin (`W`/`mA`), **FPS thời gian thực**, sóng chữ RGB 60 FPS mượt, và **dải chữ chạy Marquee ngay dưới thanh trạng thái** (không mở rộng thanh trạng thái, chỉnh tốc độ chạy `5–150 dp/s`, tốc độ RGB riêng, hướng trái/phải, tự ẩn trên màn hình khóa). | OS 5 & 6 |
| 14 | **Nháy đèn Flash khi có thông báo** | Mở rộng nháy đèn flash camera sau cho mọi ứng dụng bên thứ 3 hoặc chọn riêng từng app, chỉnh số lần nháy, tốc độ, chỉ nháy khi tắt màn hình & tôn trọng Không làm phiền. | OS 5 & 6 |
| 15 | **Thông tin thời gian thực ROG (Game HUD)** *(Fix)* | Bảng thông số chơi game phong cách ROG Phone với **11 công tắc thông số tách riêng** (**FPS, CPU %, Xung CPU, GPU %, Xung GPU, Nhiệt CPU, Nhiệt pin, Pin %, Dòng/Công suất pin, RAM, Thời gian**), sửa lỗi đọc FPS chuẩn trên OriginOS 6, không cần root; tích hợp nút **ROG Info** ngay trong GameCube. | OS 5 & 6 |
| 16 | **Tắt tăng sáng HDR / XDR** | Ngăn màn hình tự tăng độ sáng chói mắt khi lướt trúng ảnh Ultra HDR hoặc video HDR (TikTok, Facebook, YouTube, Album...) mà vẫn giữ nguyên độ sáng ngoài trời nắng. | OS 5 & 6 |
| 17 | **Trộn ngẫu nhiên bàn phím PIN** | Đảo ngẫu nhiên vị trí phím số `0–9` trên màn hình khóa mỗi lần mở, hỗ trợ trộn lại khi nhập sai PIN và tự đảo định kỳ `1–3s` chống nhìn trộm. | OS 5 & 6 |

### Cử chỉ, Đa nhiệm & Trợ lý AI
| # | Tính năng | Mô tả dễ hiểu | Hỗ trợ |
| :-: | :--- | :--- | :-: |
| 18 | **Chạm đúp Thanh trạng thái (Trái / Phải)** *(Mới)* | Chia thanh trạng thái làm 2 nửa Trái và Phải với hành động chạm đúp độc lập: khóa màn hình, chụp ảnh, quay màn hình, bật đèn pin hoặc mở bất kỳ ứng dụng / **Activity** cụ thể nào; hoạt động mượt cả khi Đảo Nguyên Tử đang hiện nhạc. | OS 5 & 6 |
| 19 | **Circle to Search & Dịch trực tiếp** | Khoanh tròn để tìm kiếm hoặc dịch văn bản ngay trên màn hình bằng cách giữ thanh điều hướng, vuốt góc hoặc giữ nút nguồn. | OS 5 & 6 |
| 20 | **Mở cửa sổ nhỏ cho mọi app & game** | Cho phép mở dạng cửa sổ nổi (Mini Window) kể cả với các game hoặc ứng dụng vốn bị máy không hỗ trợ. | OS 5 & 6 |
| 21 | **Mở nhiều cửa sổ nổi cùng lúc** | Mở đồng thời từ 2 đến 10 cửa sổ nhỏ thay vì bị giới hạn 1–2 cửa sổ như mặc định. | OS 5 & 6 |
| 22 | **Ẩn khỏi đa nhiệm & chống đóng tất cả** | Giấu ứng dụng đã chọn khỏi màn hình đa nhiệm nhưng vẫn cho chạy ngầm bình thường và không bị đóng khi bấm Xóa tất cả. | OS 5 & 6 |
| 23 | **Tùy chỉnh nút AI** | Đổi tác vụ phím/nút AI sang Lịch sử thông báo, Cài đặt nhanh hoặc mở thẳng bất kỳ ứng dụng / **Activity** cụ thể nào. | OS 5 & 6 |
| 24 | **Bàn làm việc Origin (Workbench)** | Mở khóa chế độ đa nhiệm chia khung kiểu máy gập trên điện thoại thanh thường, hỗ trợ giữ app thanh bên chạy ngầm (Multi-Resume) và khóa bố cục Trên–Dưới. | OS 6 |

### Thông báo đẩy, Bảo mật & Tối ưu ROM nội địa
| # | Tính năng | Mô tả dễ hiểu | Hỗ trợ |
| :-: | :--- | :--- | :-: |
| 25 | **Dọn sạch Trình cài đặt gói gốc** *(Mới)* | Chuyển thẳng sang giao diện cài APK AOSP sạch tích hợp sẵn trong `PackageInstaller` của Vivo — bỏ qua màn hình quét sâu bảo mật, cảnh báo chưa đăng ký, hộp thoại Bảo vệ siêu cấp và quảng cáo V-Appstore. | OS 5 & 6 |
| 26 | **Giữ quyền Trợ năng vĩnh viễn** *(Fix)* | Ngăn OriginOS tự tắt quyền Trợ năng khi vuốt đóng app ở đa nhiệm hoặc dọn RAM, tự kết nối lại dịch vụ sau ~1.5s và phục hồi ổn định sau TempRoot → soft reboot. | OS 5 & 6 |
| 27 | **FCMFix — Sửa chậm thông báo** | Nhận tin nhắn và cuộc gọi đến kịp thời từ Messenger, Zalo, Telegram... tiết kiệm pin và giữ trọn Google Play Integrity. | OS 5 & 6 |
| 28 | **Tùy chỉnh hạn nhập lại mật khẩu** | Tùy chỉnh chu kỳ 3 ngày bắt nhập lại mật khẩu (`1–365` ngày) hoặc cho phép dùng vân tay sau khi khởi động lại mềm. | OS 5 & 6 |
| 29 | **Tắt dịch vụ thu thập dữ liệu Vivo** | Tắt các tiến trình đo lường/chạy ngầm của Vivo (`vivo.abe`...) và ngăn hệ thống tự bật lại. | OS 5 & 6 |
| 30 | **Tắt chặn mạng nền khi tắt màn hình** | Giữ kết nối mạng ổn định cho các ứng dụng tải file hoặc đồng bộ khi khóa màn hình. | OS 5 & 6 |
| 31 | **Mở khóa dịch vụ Google (CN GMS)** | Kích hoạt sẵn hỗ trợ Google Play / GMS trên ROM nội địa không cần flash module riêng. | OS 5 & 6 |
| 32 | **Chặn cập nhật hệ thống (OTA)** | Ngăn máy tự kiểm tra, tải về hoặc nhắc cập nhật phần mềm Vivo ngoài ý muốn. | OS 5 & 6 |
| 33 | **Mở khóa Launcher bên thứ 3** | Cho phép đặt Nova, Lawnchair, Niagara... làm màn hình chính mặc định trên ROM nội địa. | OS 5 & 6 |
| 34 | **Chặn chuyển hướng V-Appstore** | Giữ liên kết tải ứng dụng mở đúng Google Play và bỏ qua các cảnh báo phiền của ROM nội địa. | OS 5 & 6 |
| 35 | **Chặn tự khởi động lại ngầm** | Ngăn máy tự khởi động lại lúc nửa đêm hoặc khi không dùng lâu — tránh mất TempRoot. | OS 5 & 6 |
| 36 | **Phát nhiều âm thanh cùng lúc** | Cho phép nhiều ứng dụng phát nhạc/video song song mà không tự dừng nhau, vẫn tạm dừng khi có cuộc gọi & báo thức. | OS 5 & 6 |

### Sạc & Bảo vệ pin
| # | Tính năng | Mô tả dễ hiểu | Hỗ trợ |
| :-: | :--- | :--- | :-: |
| 37 | **Cấp nguồn trực tiếp tự động (Auto Direct-Drive)** *(Fix)* | Hook trực tiếp trong `BatteryService` của `system_server`: tự ngắt sạc pin theo mốc % hoặc lịch trình; hỗ trợ **Cấp nguồn trực tiếp** (`disable_charge=1`, `~0mA`) hoặc **Ngắt hẳn nguồn vào** (`input_suspend`); **liên kết trực tiếp công tắc Sạc nhánh gốc** ở Cài đặt nhanh & GameCube kèm thanh chỉnh mức giữ pin khi chơi game (`50%–80%`, mặc định `60%`). | OS 5 & 6 |

## Tiện ích đi kèm trong ứng dụng

- **Cài đặt → Gỡ lỗi & Chẩn đoán *(Mới)***: quét trạng thái thực tế toàn bộ hook đang bật qua **Live Probe** + **Auto Check-in** (không cần Root), đếm số lần thực thi (`hits`) của từng method, tùy chọn **Quét sâu bằng Root** (`logcat`, LSPosed log, PID, module KSU/Magisk) và **Class Reflection Inspector** cho OS 5 / ROM khác; xuất gọn duy nhất 1 file `.txt` chia sẻ thẳng tới Telegram `@The_Doctor_N` hoặc GitHub Issues.
- **Tab "Khác" (Hook bổ sung, Kho APK & Module TempRoot)**:
  - **Tiện ích Hook bổ sung — Fake Root Vĩnh Viễn (KSU)** *(Mới)*: ẩn nhãn *Chế độ Jailbreak* & *Tuỳ chỉnh* trên màn hình chính các trình quản lý họ KernelSU (`FinaSU`, `KernelSU`, `KSUNext`, `SukiSU-Ultra`, `BakaSU`, `YukiSU`, `RKSU`, `MKSU`, `WildKSU`...) trong khi vẫn giữ nguyên Soft Reboot và cảnh báo khóa bootloader.
  - **6 module TempRoot Việt hóa sẵn** (`VR.ko Killer`, `ViPER4Android RE AIDL Vivo Fix`, `ViPER4Android RE HIDL Vivo Fix v2.1.2` *(Mới)*, `Charge Boost V2463A v3581` gom gọn 1 thư mục, `Thermal Killer v2.9.6-unlock` tối ưu cùng `@huyzxr`, `KernelSU AntiMagica Fix`) + tải **GameCube Unlock**.
- **Sao lưu & Khôi phục cấu hình (JSON)**, **Chỉnh cỡ DPI riêng (`75%–125%`)**, **Kiểm tra cập nhật GitHub tự động**, và **12 ngôn ngữ giao diện**.

## Cách cài đặt & sử dụng

1. Tải và cài đặt file APK mới nhất tại mục **[Releases](https://github.com/Doctor1911/OriginHooks/releases)**.
2. Mở **LSPosed**, bật **OriginHooks** và giữ nguyên các ứng dụng được chọn sẵn (tích thêm `com.vivo.musicwidgetmix` cho Đảo nhạc, `com.vivo.gamecube` cho ROG HUD, `com.android.packageinstaller` cho Dọn sạch trình cài đặt gốc; **không cần tích GMS** để giữ Play Integrity).
3. Khởi động lại máy (hoặc **Khởi động lại mềm**) một lần.
4. Mở **OriginHooks** → tab **Tính năng** → bật công tắc và chạm vào tên tính năng để tùy chỉnh chi tiết.

## Cảm ơn & Nguồn tham khảo

- **[OriginCTS](https://github.com/bonelag/origincts)** (bonelag) · **NeOrigin** (nefanizzz) · **DynamicAperture** · **MiCTS** · **FCMFix** · **FuckWB** · **Vivo Tool** · **Mooga**
- **[@huyzxr](https://github.com/huyzxr/vivo-iqoo-thermal-killer)** — Cải tiến Thermal Killer `v2.9.6-unlock`
- **[ViPERFX_RE](https://github.com/likelikeslike/ViPERFX_RE)** · **[Miuix](https://github.com/compose-miuix-ui/miuix)** (YuKongA) · **[DexKit](https://github.com/LuckyPray/DexKit)** (LuckyPray)

## Tác giả & Đóng góp

- **Tác giả**: Đoctor ([@The_Doctor_N](https://t.me/The_Doctor_N))
- **Đồng phát triển**: Antigravity AI (Google DeepMind)
- **Trang dự án**: [https://github.com/Doctor1911/OriginHooks](https://github.com/Doctor1911/OriginHooks)
