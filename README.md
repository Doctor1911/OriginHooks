# OriginHooks v3.5.0

> **[Tiếng Việt](README.md)** · **[English](README_EN.md)**

> ⚠️ **LƯU Ý**
>
> Ứng dụng can thiệp sâu vào hệ thống OriginOS qua LSPosed. **Đã test thực tế trên iQOO Neo 10 Pro+ (OriginOS 6). Những điện thoại khác, OriginOS 5 hoặc OriginOS 7 có thể sẽ không hoạt động như mong muốn. Vui lòng tự chịu trách nhiệm khi sử dụng.**

**OriginHooks** là bộ công cụ tổng hợp dành cho điện thoại **Vivo / iQOO chạy OriginOS 5 (Android 15), OriginOS 6 (Android 16) và hỗ trợ OriginOS 7 (Android 17)**. Ứng dụng gom **56 tinh chỉnh cốt lõi** + **Studio Giao diện (Miuix & Material 3 Expressive)** + tiện ích hook bổ sung + 6 module TempRoot vào một nơi duy nhất, hỗ trợ **12 ngôn ngữ** (**Tiếng Việt, English, 简体中文, 繁體中文, Русский, Українська, Bahasa Indonesia, ภาษาไทย, Español, Português, 日本語, 한국어**) và áp dụng nóng qua LSPosed Hot Reload.

## Ảnh xem trước

<p align="center">
  <img src="screenshots/home.jpg" width="31%" alt="Trang chủ" />
  <img src="screenshots/features.jpg" width="31%" alt="Tính năng" />
  <img src="screenshots/settings.jpg" width="31%" alt="Cài đặt" />
</p>

## 56 tính năng chính

### Đảo Island (Dynamic Island)
| # | Tính năng | Mô tả dễ hiểu | Hỗ trợ |
| :-: | :--- | :--- | :-: |
| 1 | **Đảo Nguyên Tử cho mọi app** *(Fix)* | Đưa mọi thông báo, trình phát nhạc, tải xuống, ghi màn hình/ghi âm (tạm dừng/tiếp tục chuẩn thời gian thực), cuộc gọi VoIP, bấm giờ & OTP 1 chạm lên Đảo; **xoay vòng đa ứng dụng & nhiều sự kiện (3+ app)** bằng chạm vòng tròn phụ hoặc **vuốt trái/phải ngay trên Đảo**; **tùy chỉnh độ nhạy vuốt (`50–200%`) và tốc độ / độ nảy lò xo trực tiếp trên `DynamicCapsule`**; tùy chỉnh mở rộng thẻ lớn theo từng app. | OS 5, 6 & 7 |
| 2 | **Hiệu ứng phát sáng & Đèn nền Đảo (Island Glow)** *(Mới)* | Thêm viền phát sáng (Cầu vồng, Sao chổi, Neon, Aurora, Nhịp nhạc...) và đèn nền động bên trong Đảo (Cực quang, Sóng lỏng, Tinh vân, Bụi sao...) hỗ trợ cả khi mở rộng thẻ. | OS 5, 6 & 7 |
| 3 | **Sự kiện hệ thống trên Đảo** *(Mới)* | Hiển thị Sạc pin & FlashCharge, kết nối Bluetooth / tai nghe TWS, Đèn pin (chạm 1 lần để tắt) và chỉ báo Quyền riêng tư (Mic/Camera) ngay trên Đảo. | OS 5, 6 & 7 |
| 4 | **Thanh lời bài hát Karaoke dưới Đảo** *(Mới)* | Dải lời bài hát đồng bộ tự động ngay dưới Đảo theo màu ảnh bìa (Spotify, YouTube Music...), hỗ trợ 2 dòng xem trước và tự ẩn khi xoay ngang / khóa màn hình. | OS 5, 6 & 7 |
| 5 | **Bìa nhạc trên Always-On Display (AOD)** *(Mới)* | Mở rộng hiển thị bìa nhạc & thông tin bài hát cho mọi ứng dụng nghe nhạc bên thứ 3 trên màn hình AOD. | OS 5 & 6 |
| 6 | **Thông báo LSPosed trên Đảo** | Hiển thị thông báo cài đặt / cập nhật mô-đun LSPosed ngay trên Đảo Nguyên Tử (tự động nhường chỗ khi đang phát nhạc). | OS 5, 6 & 7 |
| 7 | **Lật bìa nhạc 3D & Đảo nhạc nâng cao** | Hiệu ứng lật 3D khi đổi bài hát trên thẻ nhạc, tinh chỉnh sóng nhạc thật theo nhịp âm thanh & giao diện bảng điều khiển nhạc. | OS 5, 6 & 7 |

### Giao diện & Thông báo
| # | Tính năng | Mô tả dễ hiểu | Hỗ trợ |
| :-: | :--- | :--- | :-: |
| 8 | **Ẩn nút gợi ý xoay màn hình** *(Mới)* | Ẩn/hiện trực tiếp nút tròn gợi ý xoay màn hình nổi ở góc dưới khi nghiêng máy lúc tắt Tự động xoay (hoạt động cả điều hướng cử chỉ & 3 phím, áp dụng ngay). | OS 5 & 6 |
| 9 | **Quản lý bong bóng chat** *(Fix)* | Bật/tắt bong bóng chat toàn máy hoặc từng app (`BUBBLE_PREFERENCE_ALL`); ẩn nút bong bóng cho app bị chặn; chống tự bung lại bong bóng đã đóng; công tắc bật/tắt ngay trong màn hình chi tiết. | OS 5 & 6 |
| 10 | **Quản lý Font chữ hệ thống** | Nạp font `.ttf` / `.otf` / `.ttc` tùy chỉnh toàn hệ thống với bộ vá tự động font tiếng Việt (dấu ghép NFC/NFD, lỗi chữ nhỏ `ộ`/`ứ`), điều chỉnh độ đậm, khoảng cách chữ & xem trước trực tiếp ngay trong app. | OS 5, 6 & 7 |
| 11 | **Hiệu ứng tắt màn hình CRT** *(Fix)* | Hiệu ứng thu tia sáng màn hình TV cổ điển khi khóa máy, hỗ trợ chỉnh tốc độ, màu tia sáng & độ sáng lóe. | OS 5, 6 & 7 |
| 12 | **Gộp cột sóng 2 SIM** | Xếp chồng 2 cột sóng SIM gọn gàng theo chiều dọc trên thanh trạng thái, tùy chỉnh cỡ & khoảng cách. | OS 5, 6 & 7 |
| 13 | **Vá khoảng trống thông báo** | Sửa lỗi khoảng trống dư thừa / lệch bố cục trên thanh thông báo và trung tâm thông báo. | OS 5, 6 & 7 |
| 14 | **Sửa số đếm thông báo trên biểu tượng** | Hiển thị đúng số lượng thông báo chưa đọc trên icon ngoài màn hình chính cho mọi ứng dụng (Zalo, Telegram, Messenger...) trên cả OriginOS 5 & 6. | OS 5 & 6 |
| 15 | **Chặn thông báo hệ thống** | Mở khóa nút tắt thông báo của các ứng dụng hệ thống vốn bị ẩn và chặn triệt để các thông báo phiền (Chế độ nhà phát triển, USB, VPN, Không làm phiền...). | OS 5, 6 & 7 |
| 16 | **Khung Clipboard nổi** | Hiện bảng xem trước và chỉnh sửa nhanh ngay khi sao chép văn bản; tương thích cả chế độ Sáng/Tối. | OS 5 & 6 |
| 17 | **Hiển thị lưu lượng Wi-Fi & 4G/5G** | Xem trực tiếp lượng dữ liệu Wi-Fi và mạng di động đã dùng (theo ngày hoặc tháng) ngay trong Trung tâm điều khiển. | OS 5 & 6 |
| 18 | **Chặn thông báo nổi theo từng app** | Chọn ứng dụng không được phép hiện thông báo trượt từ trên xuống khi đang dùng máy hoặc chơi game (vẫn giữ thông báo cuộc gọi). | OS 5 & 6 |
| 19 | **Thông báo cuộc gọi thu gọn** | Biến màn hình cuộc gọi đến từ ứng dụng chat (Zalo, Messenger, Telegram...) thành thanh nhỏ gọn ở trên cùng. | OS 5, 6 & 7 |
| 20 | **Cho phép chụp & quay màn hình** | Chụp ảnh và quay video màn hình ở những ứng dụng bình thường bị chặn hoặc đen màn hình (`FLAG_SECURE`). | OS 5 & 6 |
| 21 | **Giữ hiển thị thao tác chạm** | Không bị tự tắt dấu chấm chạm khi quay màn hình S-capture, hỗ trợ tự bật lại sau khi khởi động / soft reboot. | OS 5 & 6 |
| 22 | **Tùy biến điểm chạm (TouchDot)** | Thay chấm tròn chạm mặc định bằng ảnh hoặc ảnh động GIF của riêng bạn (hỗ trợ tách nền tự động). | OS 5 & 6 |
| 23 | **Giữ thông báo trên màn hình khoá** | Không bị tự ẩn thông báo khỏi màn hình khoá sau khi mở máy hoặc kéo thanh trạng thái xuống xem; hỗ trợ gom gọn vào bong bóng "N thông báo" gốc của Vivo. | OS 5 & 6 |
| 24 | **Tùy biến thanh trạng thái (2 dòng, chữ chạy & mở rộng)** | Mở rộng chiều cao riêng cho dọc & ngang, chỉnh cỡ đồng hồ & icon, hiện **% pin chi tiết (`.xx%`)**, dương/âm lịch Việt Nam, giây đồng hồ, nhiệt độ/công suất pin (`W`/`mA`), **FPS thời gian thực**, **CPU % / CPU GHz / GPU %**, chu kỳ cập nhật riêng `0.5s–10.0s`, sóng chữ RGB 60 FPS mượt, và dải chữ chạy Marquee. | OS 5, 6 & 7 |
| 25 | **Nháy đèn Flash khi có thông báo** | Mở rộng nháy đèn flash camera sau cho mọi ứng dụng bên thứ 3 hoặc chọn riêng từng app, chỉnh số lần nháy, tốc độ, chỉ nháy khi tắt màn hình & tôn trọng Không làm phiền. | OS 5 & 6 |
| 26 | **Tắt tăng sáng HDR / XDR** | Ngăn màn hình tự tăng độ sáng chói mắt khi lướt trúng ảnh Ultra HDR hoặc video HDR mà vẫn giữ nguyên độ sáng ngoài trời nắng. | OS 5 & 6 |
| 27 | **Trộn ngẫu nhiên bàn phím PIN** | Đảo ngẫu nhiên vị trí phím số `0–9` trên màn hình khóa mỗi lần mở, hỗ trợ trộn lại khi nhập sai PIN và tự đảo định kỳ `1–3s`. | OS 5 & 6 |

### Trò chơi (GameCube, ROG HUD & Tắt màn treo game)
| # | Tính năng | Mô tả dễ hiểu | Hỗ trợ |
| :-: | :--- | :--- | :-: |
| 28 | **Tắt màn chạy ngầm (Extinguish)** *(Mới)* | Cắt hẳn nguồn/đèn nền OLED trực tiếp qua `SurfaceControl` trong `system_server` để treo game siêu tiết kiệm pin mà không cần Shizuku/Trợ năng; hỗ trợ nút **Tắt màn** ngay trong thanh bên GameCube, Quick Settings, bóng nổi, khóa cảm ứng, hẹn giờ tự bật và khôi phục chính xác độ sáng cũ. | OS 5, 6 & 7 |
| 29 | **Thông tin thời gian thực ROG (Game HUD)** *(Fix)* | Bảng thông số chơi game phong cách ROG Phone với **11 công tắc thông số tách riêng**, không cần root; nút **ROG Info** tích hợp trong GameCube và sửa đồng bộ danh sách khi Tùy chỉnh công cụ GameCube. | OS 5, 6 & 7 |
| 30 | **Mở khóa GameCube (Nội suy & Siêu phân giải)** | Mở khóa nội suy khung hình (FI) và siêu phân giải (SR) cho mọi tựa game ngay trong GameCube mà không cần cài APK sửa đổi. | OS 5, 6 & 7 |
| 31 | **Nhiệt độ CPU/GPU trên bảng GameCube** | Hiển thị trực tiếp nhiệt độ CPU & GPU ngay trên bảng điều khiển cạnh bên của GameCube. | OS 5, 6 & 7 |
| 32 | **Thống kê hiệu năng mở rộng GameCube** | Mở rộng bảng giám sát hiệu năng chi tiết ngay trong thanh bên GameCube khi chơi game. | OS 5, 6 & 7 |

### Cử chỉ, Đa nhiệm & Trợ lý AI
| # | Tính năng | Mô tả dễ hiểu | Hỗ trợ |
| :-: | :--- | :--- | :-: |
| 33 | **Chạm đúp Thanh trạng thái (Trái / Phải)** | Chia thanh trạng thái làm 2 nửa Trái và Phải với hành động chạm đúp độc lập: khóa màn hình, chụp ảnh, quay màn hình, bật đèn pin hoặc mở bất kỳ ứng dụng / **Activity** cụ thể nào. | OS 5 & 6 |
| 34 | **Circle to Search & Dịch trực tiếp** *(Fix)* | Khoanh tròn để tìm kiếm hoặc dịch văn bản ngay trên màn hình bằng cách giữ thanh điều hướng, vuốt góc hoặc giữ nút nguồn; cải tiến ổn định nút nguồn & dịch trực tiếp. | OS 5, 6 & 7 |
| 35 | **Mở cửa sổ nhỏ cho mọi app & game** | Cho phép mở dạng cửa sổ nổi (Mini Window) kể cả với các game hoặc ứng dụng vốn bị máy không hỗ trợ. | OS 5 & 6 |
| 36 | **Mở nhiều cửa sổ nổi cùng lúc** | Mở đồng thời từ 2 đến 10 cửa sổ nhỏ thay vì bị giới hạn 1–2 cửa sổ như mặc định. | OS 5 & 6 |
| 37 | **Ẩn khỏi đa nhiệm & chống đóng tất cả** | Giấu ứng dụng đã chọn khỏi màn hình đa nhiệm nhưng vẫn cho chạy ngầm bình thường và không bị đóng khi bấm Xóa tất cả. | OS 5 & 6 |
| 38 | **Tùy chỉnh nút AI** | Đổi tác vụ phím/nút AI sang Lịch sử thông báo, Cài đặt nhanh hoặc mở thẳng bất kỳ ứng dụng / **Activity** cụ thể nào. | OS 5 & 6 |
| 39 | **Bàn làm việc Origin (Workbench)** | Mở khóa chế độ đa nhiệm chia khung kiểu máy gập trên điện thoại thanh thường, hỗ trợ giữ app thanh bên chạy ngầm (Multi-Resume) và khóa bố cục Trên–Dưới. | OS 6 |

### Thông báo đẩy, Hệ thống & Tối ưu ROM nội địa
| # | Tính năng | Mô tả dễ hiểu | Hỗ trợ |
| :-: | :--- | :--- | :-: |
| 40 | **Ẩn Quản trị viên thiết bị (theo app)** *(Mới)* | Hook trực tiếp `DevicePolicyManagerService` trong `system_server` để khai báo với các ứng dụng đã chọn rằng không có Quản trị viên thiết bị hay Profile/Device Owner (che cả Shelter Work Profile) mà không cần tích app đó vào LSPosed. | OS 5 & 6 |
| 41 | **Chặn cập nhật hệ thống (OTA)** *(Fix)* | Ngăn máy tự kiểm tra, tải về hoặc nhắc cập nhật phần mềm Vivo ngoài ý muốn (mở rộng lớp chặn dịch vụ cập nhật). | OS 5 & 6 |
| 42 | **Menu nguồn mở rộng (Power Menu Plus)** | Thêm nút **Khởi động lại mềm (Soft Reboot)**, Recovery, Bootloader, SystemUI Restart ngay trong menu nguồn gốc. | OS 5, 6 & 7 |
| 43 | **Lối tắt OriginHooks trong Cài đặt hệ thống** | Thêm mục mở nhanh **OriginHooks** ngay trong trang chính ứng dụng Cài đặt gốc của OriginOS. | OS 5, 6 & 7 |
| 44 | **Mở khóa giới hạn âm lượng tai nghe** | Bỏ cảnh báo và giới hạn âm lượng an toàn tự động giảm tiếng khi nghe tai nghe. | OS 5, 6 & 7 |
| 45 | **Dọn sạch Trình cài đặt gói gốc** | Chuyển thẳng sang giao diện cài APK AOSP sạch tích hợp sẵn trong `PackageInstaller` của Vivo — bỏ qua quét sâu bảo mật, cảnh báo chưa đăng ký và quảng cáo V-Appstore. | OS 5 & 6 |
| 46 | **Giữ quyền Trợ năng vĩnh viễn** | Ngăn OriginOS tự tắt quyền Trợ năng khi vuốt đóng app ở đa nhiệm hoặc dọn RAM, tự kết nối lại dịch vụ sau ~1.5s và phục hồi ổn định sau TempRoot → soft reboot. | OS 5 & 6 |
| 47 | **FCMFix — Sửa chậm thông báo** | Nhận tin nhắn và cuộc gọi đến kịp thời từ Messenger, Zalo, Telegram... tiết kiệm pin và giữ trọn Google Play Integrity. | OS 5 & 6 |
| 48 | **Tùy chỉnh hạn nhập lại mật khẩu** | Tùy chỉnh chu kỳ 3 ngày bắt nhập lại mật khẩu (`1–365` ngày) hoặc cho phép dùng vân tay sau khi khởi động lại mềm. | OS 5 & 6 |
| 49 | **Tắt dịch vụ thu thập dữ liệu Vivo** | Tắt các tiến trình đo lường/chạy ngầm của Vivo (`vivo.abe`...) và ngăn hệ thống tự bật lại. | OS 5 & 6 |
| 50 | **Tắt chặn mạng nền khi tắt màn hình** | Giữ kết nối mạng ổn định cho các ứng dụng tải file hoặc đồng bộ khi khóa màn hình. | OS 5 & 6 |
| 51 | **Mở khóa dịch vụ Google (CN GMS)** | Kích hoạt sẵn hỗ trợ Google Play / GMS trên ROM nội địa không cần flash module riêng. | OS 5 & 6 |
| 52 | **Mở khóa Launcher bên thứ 3** | Cho phép đặt Nova, Lawnchair, Niagara... làm màn hình chính mặc định trên ROM nội địa. | OS 5 & 6 |
| 53 | **Chặn chuyển hướng V-Appstore** | Giữ liên kết tải ứng dụng mở đúng Google Play và bỏ qua các cảnh báo phiền của ROM nội địa. | OS 5 & 6 |
| 54 | **Chặn tự khởi động lại ngầm** | Ngăn máy tự khởi động lại lúc nửa đêm hoặc khi không dùng lâu — tránh mất TempRoot. | OS 5 & 6 |
| 55 | **Phát nhiều âm thanh cùng lúc** | Cho phép nhiều ứng dụng phát nhạc/video song song mà không tự dừng nhau, vẫn tạm dừng khi có cuộc gọi & báo thức. | OS 5 & 6 |

### Sạc & Bảo vệ pin
| # | Tính năng | Mô tả dễ hiểu | Hỗ trợ |
| :-: | :--- | :--- | :-: |
| 56 | **Cấp nguồn trực tiếp tự động (Auto Direct-Drive)** | Hook trực tiếp trong `BatteryService` của `system_server`: tự ngắt sạc pin theo mốc % hoặc lịch trình; hỗ trợ **Cấp nguồn trực tiếp** (`disable_charge=1`, `~0mA`) hoặc **Ngắt hẳn nguồn vào** (`input_suspend`); **liên kết trực tiếp công tắc Sạc nhánh gốc** ở Cài đặt nhanh & GameCube kèm thanh chỉnh mức giữ pin khi chơi game (`50%–80%`, mặc định `60%`). | OS 5, 6 & 7 |

## Giao diện & Tiện ích đi kèm

- **Studio Giao diện & Phong cách kép (Miuix / Material 3 Expressive) *(Mới)***:
  - Chuyển đổi tức thì giữa **Miuix gốc** và **Material 3 Expressive** (kiểu SukiSU Nova) đồng bộ trên toàn bộ 30+ màn hình cài đặt con.
  - Hình nền ảnh / video động kèm **trình cắt & phóng to/thu nhỏ khung hình tương tác** (kéo 1 ngón, chụm zoom `100%–250%`, lưới 3×3), độ trong suốt thẻ kính, phủ kính tiêu đề, tùy chỉnh màu chữ dễ đọc.
  - **Thẻ Trang chủ & Sticker tùy biến**: cắt khung ảnh thẻ, **tách nền sticker tự động + chạm xóa vùng kín**, chỉnh vị trí X/Y chính xác, xuất/nhập gói theme `.ohtheme`.
  - Danh mục tab **Tính năng** mặc định thu gọn gọn gàng và có nút chuyển lưới 2 cột.
- **Cài đặt → Gỡ lỗi & Chẩn đoán**: quét trạng thái thực tế toàn bộ hook qua **Live Probe** + **Auto Check-in** (không cần Root), tùy chọn **Quét sâu bằng Root** và **Class Reflection Inspector**; xuất duy nhất 1 file `.txt`.
- **Tab "Khác"**: **Fake Root Vĩnh Viễn (KSU)** + **6 module TempRoot Việt hóa sẵn** (`VR.ko Killer`, `ViPER4Android RE AIDL Vivo Fix`, `ViPER4Android RE HIDL Vivo Fix v2.1.2`, `Charge Boost V2463A v3581`, `Thermal Killer v2.9.12-unlock`, `KernelSU AntiMagica Fix`).
- **Sao lưu & Khôi phục cấu hình (JSON)**, **Chỉnh cỡ DPI riêng (`75%–125%`)**, **Kiểm tra cập nhật GitHub tự động**, và **12 ngôn ngữ giao diện**.

## Cách cài đặt & sử dụng

1. Tải và cài đặt file APK mới nhất tại mục **[Releases](https://github.com/Doctor1911/OriginHooks/releases)**.
2. Mở **LSPosed**, bật **OriginHooks** và giữ nguyên các ứng dụng được chọn sẵn (tích thêm `com.vivo.musicwidgetmix` cho Đảo nhạc, `com.vivo.gamecube` cho ROG HUD & GameCube, `com.android.packageinstaller` cho Dọn sạch trình cài đặt gốc, `com.android.settings` cho lối tắt Cài đặt; **không cần tích GMS** để giữ Play Integrity).
3. Khởi động lại máy (hoặc **Khởi động lại mềm**) một lần.
4. Mở **OriginHooks** → tab **Tính năng** → bật công tắc và chạm vào tên tính năng để tùy chỉnh chi tiết.

## Cảm ơn & Nguồn tham khảo

- **[OriginCTS](https://github.com/bonelag/origincts)** (bonelag) · **[NeOrigin](https://github.com/NeFaniZzz/NeOrigin)** (NeFaniZzz) · **[Extinguish](https://github.com/Moderpach/Extinguish)** (Moderpach) · **[ColorIsland](https://github.com/victhorcaius/ColorIsland)** (victhorcaius) · **DynamicAperture** · **MiCTS** · **FCMFix** · **FuckWB** · **Vivo Tool** · **Mooga**
- **[OriginHooks-Fork](https://github.com/Vaccinator424/OriginHooks-Fork)** (Vaccinator424) — Menu nguồn mở rộng, gộp cột sóng 2 SIM, lật bìa nhạc 3D, vá khoảng trống thông báo & thông báo LSPosed trên Đảo
- **[SukiSU Nova](https://github.com/SukiSU-Nova/SukiSU-Nova)** (SukiSU-Nova) — Cảm hứng giao diện Material 3 Expressive, Studio Giao diện, nền động & sticker
- **[@huyzxr](https://github.com/huyzxr/vivo-iqoo-thermal-killer)** — Cải tiến Thermal Killer `v2.9.12-unlock`
- **[ViPERFX_RE](https://github.com/likelikeslike/ViPERFX_RE)** · **[Miuix](https://github.com/compose-miuix-ui/miuix)** (YuKongA) · **[DexKit](https://github.com/LuckyPray/DexKit)** (LuckyPray) · **Coil** · **libxposed API 102 (LSPosed)**

## Tác giả & Đóng góp

- **Tác giả**: Đoctor ([@The_Doctor_N](https://t.me/The_Doctor_N))
- **Đồng phát triển**: Antigravity AI (Google DeepMind)
- **Trang dự án**: [https://github.com/Doctor1911/OriginHooks](https://github.com/Doctor1911/OriginHooks)
