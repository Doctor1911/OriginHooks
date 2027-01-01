# Hướng dẫn Cộng tác & Phát triển OriginHooks (Team dùng AI)

Tài liệu thống nhất cách làm việc chung cho tất cả thành viên cùng phát triển **OriginHooks** (`io.github.doctor1911.originhooks`), dù mỗi người dùng công cụ AI khác nhau (Claude Code, Gemini / AntiGem, Codex, Cursor, GitHub Copilot, OpenCode...).

---

## 1. Quy tắc nhanh cho cả nhóm

- **Repo trung tâm duy nhất (repo gốc):** https://github.com/Doctor1911/OriginHooks
  - Mọi Issue, thảo luận và Pull Request đều tập trung về **repo gốc `Doctor1911/OriginHooks`** (không phát triển tách rời trên một bản fork riêng). Nếu cộng tác viên dùng fork cá nhân để push nhánh, **PR bắt buộc phải mở ngược về nhánh `dev` của repo gốc `Doctor1911/OriginHooks`**.
- **AI viết code, con người test trên điện thoại và quyết định.** Không merge code AI viết mà chưa kiểm tra thực tế hoặc chưa chạy CI xanh.
- **Mọi thứ đi qua GitHub (Issue / PR):** Không gửi file APK/zip trong nhóm chat để thay cho code.
- **Mô hình 2 nhánh chính trên repo gốc (`Doctor1911/OriginHooks`):**
  - `main`: Bản ổn định / phát hành. **Không ai push thẳng vào `main`** (chỉ Maintainer merge từ `dev` khi chốt release).
  - `dev`: Nhánh tích hợp chung, **nơi nhận toàn bộ Pull Request** của nhóm.
- **Chia việc rõ ràng:** Chọn việc trong mục [Issues](https://github.com/Doctor1911/OriginHooks/issues) của repo gốc (ưu tiên các task có nhãn `ai-ready`) và comment nhận task trước khi bắt đầu để tránh 2 người làm trùng tính năng hoặc đụng cùng 1 hook.
- **Tương thích đa phiên bản ROM:**
  - **OriginOS 6** (Android 16 / API 36) & **OriginOS 5** (Android 15 / API 35): bắt buộc hỗ trợ đầy đủ.
  - **OriginOS 7** (Android 17 / API 37): hỗ trợ song song; khuyến khích thành viên có máy OS 5 / OS 7 test chéo và báo log nếu khác tên class/method.

---

## 2. Quy trình Git cho cộng tác viên (từng bước)

1. **Chọn task** trong [Issues của repo gốc](https://github.com/Doctor1911/OriginHooks/issues) (nhãn `ai-ready`) → comment nhận task.
2. **Đồng bộ nhánh `dev` mới nhất từ repo gốc `Doctor1911/OriginHooks`** (tuyệt đối không code trên nhánh cũ của fork kẻo conflict nặng):
   ```bash
   # Nếu bạn clone từ fork cá nhân, thêm remote upstream trỏ về repo gốc (chỉ làm 1 lần):
   git remote add upstream https://github.com/Doctor1911/OriginHooks.git

   # Luôn kéo nhánh dev mới nhất của repo gốc trước khi tạo nhánh mới:
   git fetch upstream
   git checkout -B dev upstream/dev
   ```
   *(Nếu bạn là Collaborator clone trực tiếp repo gốc `Doctor1911/OriginHooks`, chỉ cần `git fetch origin && git checkout dev && git pull origin dev`.)*
3. **Tạo nhánh riêng cho đúng 1 việc** (`1 PR = 1 tính năng` hoặc `1 bugfix`):
   - Tính năng mới: `git checkout -b feat/<ten-tinh-nang>`
   - Sửa lỗi: `git checkout -b fix/<ten-loi>`
   - Dịch / UI / tài liệu: `git checkout -b chore/<mo-ta>`
4. **Đưa Prompt chuẩn (Mục 6 bên dưới) cho AI** để triển khai và tự rà soát.
5. **Chạy kiểm tra build & test trên điện thoại** (Mục 5).
6. **Mở Pull Request hướng về nhánh `dev` của repo gốc `Doctor1911/OriginHooks`** (không mở vào `main` và không giữ code nằm riêng ở fork), điền đủ mẫu PR kèm ảnh/video nếu có thay đổi UI.

> **Lưu ý về phiên bản & Badge:** Cộng tác viên **không** tự sửa `versionCode` / `versionName` trong `app/build.gradle.kts`, **không** tự gắn `FeatureBadge.NEW` / `FeatureBadge.FIX`, và **không** tự tạo release/tag. Maintainer sẽ chốt tập trung khi merge `dev` → `main`.

---

## 3. Luật kỹ thuật bắt buộc cho mọi AI & Developer

### 3.1. Chống xung đột trên 5 file "điểm nóng"
Đây là 5 file lớn nhiều người cùng đụng vào:
- `app/src/main/java/com/originhooks/app/xposed/OriginHooksModule.kt`
- `app/src/main/java/com/originhooks/app/model/FeatureRegistry.kt`
- `app/src/main/java/com/originhooks/app/data/HookPreferences.kt`
- `app/src/main/java/com/originhooks/app/ui/AppStrings.kt` (và các file `AppStrings*.kt`)
- `app/src/main/java/com/originhooks/app/ui/miuix/MiuixShell.kt` / `OriginHooksApp.kt`

**Luật cứng:** Chỉ chèn thêm phần tối thiểu ở cuối mục liên quan. **Cấm** AI tự ý format lại toàn file, sắp xếp lại import cũ, hay sửa code tính năng không thuộc task đang làm.

### 3.2. Kiến trúc Hook & An toàn hệ thống
- **1 tính năng = 1 file handler độc lập** trong `app/src/main/java/com/originhooks/app/xposed/handlers/` (hoặc thư mục con `sysui/`, `launcher/`, `freestyle/`).
- Nền tảng: `libxposed` API 102 + `RemotePreferences`, JDK 21, `compileSdk 37`, `minSdk 29`, `targetSdk 35`, `arm64-v8a`.
- Mọi lời gọi `module.hook(...)` **phải có** `.setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)`.
- Bọc toàn bộ reflection / hidden API trong `runCatching { ... }`. **Tuyệt đối không để uncaught exception xảy ra trong `com.android.systemui`** (crash 2 lần liên tiếp sẽ đẩy LSPosed vào **Safe Mode**).
- Kiểm tra kỹ kiểu gốc của ROM trước khi thay View/Drawable (ví dụ `VolumeDialogImpl` ép kiểu cứng `(LayerDrawable)` trên `mRingerAndDrawerContainer.getBackground()`).
- **Tuyệt đối cấm** viết, gợi ý, hoặc nhúng `rm -rf` (hay `rm -fr`, `rm -r -f`) trong bất kỳ lệnh/script nào chạy với quyền `su` / root.

### 3.3. Tương thích OriginOS 5 / 6 / 7
- Không hardcode tên class/method/field bị ProGuard obfuscate của riêng 1 bản ROM.
- Với app obfuscate mạnh (như `com.bbk.launcher2`), dùng **DexKit** / resolver động (theo mẫu `LauncherCompatResolver.kt`) kèm fallback theo từng đời OS 5 / 6 / 7.

### 3.4. Bắt buộc hỗ trợ LSPosed Hot Reload (cài đè APK không reboot)
Người dùng Vivo/iQOO thường dùng temp root nên **không thể reboot sau mỗi lần cập nhật**. Mọi hook mới hoặc sửa đổi phải đảm bảo:
- Có `cleanupForHotReload()`:
  - Bật cờ `@Volatile private var cleanedUp = true`.
  - Dọn sạch mọi `Handler` callback (`removeCallbacksAndMessages(null)`), `Choreographer`, `BroadcastReceiver`, `ViewTreeObserver` listener, `ValueAnimator`, `ExecutorService`, `WindowManager` overlay, tài nguyên audio/Visualizer.
  - Khôi phục View/Drawable/Text/LayoutParams về trạng thái gốc khi tắt công tắc hoặc khi Hot Reload (tránh lỗi cộng dồn kích thước sau mỗi lần cài đè và tránh rò rỉ ClassLoader cũ).
- Có `onRemotePrefsChanged(key: String?)` để bật/tắt & kéo thanh trượt nhận hiệu lực ngay lập tức khi có thể.
- Nếu cần giữ reference đối tượng chỉ tạo lúc boot (`ActivityManagerService`, controller trong SystemUI, `LauncherEnvironmentManager`...), phải triển khai `exportState()`/`restoreState()` hoặc tự tìm lại View đang hiển thị qua `WindowManagerGlobal`/`ActivityThread`.
- Đăng ký đủ trong `OriginHooksModule.kt` (`install`, `onRemotePrefsChanged`, `cleanupForHotReload`, và `exportState`/`restoreState` nếu có).

---

## 4. Checklist 7 bước khi thêm tính năng mới

1. **Feature Registry**: Thêm `FEATURE_*` và `HookFeature` vào `app/src/main/java/com/originhooks/app/model/FeatureRegistry.kt`.
2. **Scope LSPosed**: Nếu cần thêm package đích mới, cập nhật `app/src/main/resources/META-INF/xposed/scope.list` và `app/src/main/java/com/originhooks/app/xposed/diag/FeatureClassTargets.kt`.
3. **Preferences**: Thêm key + hằng số + getter/setter trong `app/src/main/java/com/originhooks/app/data/HookPreferences.kt` (`BackupRestoreManager` tự sao lưu mọi hook key không nằm trong danh sách ephemeral).
4. **Hook Handler**: Tạo file riêng trong `xposed/handlers/` với đầy đủ `install()`, `onRemotePrefsChanged()`, `cleanupForHotReload()`.
5. **Đăng ký Entrypoint**: Nối handler vào `OriginHooksModule.kt` (chỉ thêm phần tối thiểu).
6. **Ngôn ngữ (i18n)**: Thêm chuỗi mặc định tiếng Anh và bản tiếng Việt trong `app/src/main/java/com/originhooks/app/ui/AppStrings.kt` (các file `AppStrings*.kt` khác tự kế thừa tiếng Anh mặc định).
7. **Giao diện cài đặt** (nếu có tùy chọn): Thêm màn hình trong `app/src/main/java/com/originhooks/app/ui/miuix/` và nối route trong `OriginHooksApp.kt` / `MiuixShell.kt` / `MaterialShell.kt` (đảm bảo chạy được cả MIUIX lẫn Material 3).

---

## 5. Kiểm tra trước khi gửi Pull Request

### Bước 1: Kiểm tra bằng Gradle (khớp CI `.github/workflows/ci.yml`)
```bash
./gradlew :app:detekt :app:compileDebugKotlin :app:assembleDebug --console=plain
```
> Nếu build trên điện thoại / Termux, nhớ dừng daemon sau khi xong (`./gradlew --stop`) để giải phóng RAM.

### Bước 2: Kiểm tra thực tế trên điện thoại
- Cài đè APK (`pm install -r`) **ít nhất 2 lần liên tiếp** để xác nhận Hot Reload không lỗi, không nhân đôi hiệu ứng.
- Kiểm tra `/data/adb/lspd/log/modules_*.log`: **0 exception / 0 ClassCastException / 0 crash**.
- Test đủ chu trình: **Bật tính năng → chỉnh tùy chọn → tắt tính năng (quay về giao diện gốc sạch sẽ)**.

### Bước 3: Mẫu mô tả Pull Request (nhắm vào nhánh `dev`)
```markdown
## Liên quan Issue
Closes #<số-issue>

## Tóm tắt thay đổi
- Tính năng / lỗi đã xử lý:
- Phạm vi LSPosed (scope):

## Kiểm tra trước khi merge
- [ ] PR nhắm vào nhánh `dev` (không phải `main`)
- [ ] Pass `./gradlew :app:detekt :app:compileDebugKotlin :app:assembleDebug`
- [ ] Đã kiểm tra `cleanupForHotReload()` và cài đè APK (Hot Reload) không lỗi
- [ ] Đã kiểm tra fallback / tương thích OriginOS 5 / 6 / 7
- [ ] Đã kiểm tra tắt công tắc khôi phục về gốc sạch sẽ
- [ ] Máy & bản ROM đã test: (ví dụ: iQOO Neo 10 Pro+, OriginOS 6)
- [ ] Đính kèm ảnh chụp / video kết quả (nếu có thay đổi UI)
```

---

## 6. Prompt chuẩn để dán cho AI trước khi bắt đầu code

Copy nguyên khung dưới đây dán cho Claude / Gemini / AntiGem / Codex / Cursor / Copilot khi mở phiên mới (hoặc yêu cầu AI đọc trực tiếp file `CONTRIBUTING.md`):

```text
Trước khi viết hoặc sửa bất kỳ code nào trong repo OriginHooks, hãy đọc và tuân thủ nghiêm ngặt `CONTRIBUTING.md`:
1. Repo gốc chính thức là `https://github.com/Doctor1911/OriginHooks`. **BẮT BUỘC chạy `git fetch` và kéo nhánh `dev` mới nhất của repo gốc về TRƯỚC MỌI LẦN thêm tính năng hay sửa lỗi**, rồi tách nhánh mới (`feat/...` hoặc `fix/...`) từ `dev` mới nhất và mở PR về `Doctor1911/OriginHooks:dev` (KHÔNG code trên nhánh cũ, KHÔNG push thẳng `main` hay `dev`). 1 PR = 1 task gọn gàng.
2. Chỉ sửa đúng phạm vi task; KHÔNG tự ý refactor, format lại, hay sửa code tính năng khác trong 5 file điểm nóng (`OriginHooksModule.kt`, `FeatureRegistry.kt`, `HookPreferences.kt`, `AppStrings.kt`, `MiuixShell.kt`).
3. Mọi hook dùng `libxposed` API 102 + `ExceptionMode.PROTECTIVE`, bọc reflection trong `runCatching`, hỗ trợ đồng thời OriginOS 5 / 6 / 7 (không hardcode tên ProGuard của 1 bản ROM, dùng DexKit/resolver động cho `com.bbk.launcher2`).
4. Mọi hook mới/sửa bắt buộc có `cleanupForHotReload()` và `onRemotePrefsChanged()` đầy đủ: dọn sạch Handler/Receiver/Overlay/View state, không cộng dồn khi cài đè APK (LSPosed Hot Reload), tắt công tắc phải khôi phục trạng thái gốc sạch sẽ.
5. Tuyệt đối không dùng `rm -rf` với quyền root, không tự sửa `versionCode`/`versionName`, không gắn `FeatureBadge.NEW`/`FIX`, và không tự `git commit`/`git push` khi chưa được xác nhận.
6. Trước khi báo xong, rà soát kỹ luồng trạng thái, Hot Reload và chạy `./gradlew :app:detekt :app:compileDebugKotlin :app:assembleDebug` đảm bảo 0 lỗi.
```

---

## 7. Tin nhắn mẫu ngắn gọn để gửi vào nhóm chat

```text
Chào mọi người! Từ giờ team cùng phát triển OriginHooks tập trung tại repo gốc trên GitHub:
https://github.com/Doctor1911/OriginHooks

📘 HƯỚNG DẪN & PROMPT DÁN CHO AI:
https://github.com/Doctor1911/OriginHooks/blob/dev/CONTRIBUTING.md

📋 DANH SÁCH VIỆC (chọn task có nhãn "ai-ready"):
https://github.com/Doctor1911/OriginHooks/issues

📌 QUY TẮC NHANH:
• Toàn bộ Issue & PR đều tập trung về nhánh `dev` của repo gốc `Doctor1911/OriginHooks` (không tách nhánh làm riêng ở fork).
• Nhánh `main` = bản phát hành ổn định; nhánh `dev` = nơi nhận PR của team. Không ai push thẳng vào `main`.
• AI viết code, mọi người test thực tế trên điện thoại và quyết định.
• Không gửi APK/zip trong chat thay cho code — mọi thay đổi & báo lỗi đi qua GitHub (Issue/PR).
• Bắt buộc dán Prompt chuẩn trong `CONTRIBUTING.md` cho AI trước khi code (hỗ trợ OS 5/6/7 + LSPosed Hot Reload + không sửa lan 5 file điểm nóng).
```
