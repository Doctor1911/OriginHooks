# Làm việc với trợ lý AI: hướng dẫn từng bước

Trong dự án này, **AI viết code, con người test và quyết định**. Hướng dẫn dưới đây giúp bạn giao việc cho AI rõ ràng để nhận lại một Pull Request (yêu cầu gộp code) đúng chuẩn. Bản ngắn gọn hơn cho người mới: [docs/BAT_DAU_NHANH.md](https://github.com/Doctor1911/OriginHooks/blob/dev/docs/BAT_DAU_NHANH.md).

> Hỗ trợ **OriginOS 6/7 đang thử nghiệm**. Mọi thay đổi phải chạy được hoặc tự tắt an toàn trên cả OriginOS 5/6/7.

## 1. Chuẩn bị (một lần)

1. **Fork** (tạo bản sao riêng) repo gốc `https://github.com/Doctor1911/OriginHooks` nếu bạn chưa được thêm làm Collaborator: bấm **Fork** → **Create fork**. Nếu đã là Collaborator, bạn có thể clone trực tiếp repo gốc và tạo nhánh. Không có máy tính thì làm ngay trên trình duyệt điện thoại.
2. Đảm bảo AI của bạn biết đọc repo GitHub / làm việc với git, hoặc sẵn sàng trả về bản vá (`git diff` / patch).
3. Nếu AI chạy trên máy có git và dùng được tài khoản của bạn:
   ```bash
   git clone https://github.com/<tài-khoản-của-bạn>/OriginHooks.git
   cd OriginHooks
   git remote add upstream https://github.com/Doctor1911/OriginHooks.git
   git fetch upstream
   git checkout -b fix/<tên-ngắn> upstream/dev
   ```
   Điều quan trọng nhất: nhánh mới phải bắt đầu từ **`dev`**, không phải `main`.

> Không rành git? Bạn không cần tự chạy các lệnh trên — cứ đưa prompt ở mục 3 cho AI, hoặc nhờ chủ repo hỗ trợ.

## 2. Chọn nhiệm vụ (Issue)

Mở [Issues](https://github.com/Doctor1911/OriginHooks/issues) và chọn việc có nhãn **`ai-ready`** (hoặc tạo Issue mới theo mẫu tại [issues/new/choose](https://github.com/Doctor1911/OriginHooks/issues/new/choose)). Một Issue tốt cần có:

- mục tiêu và hành vi mong đợi;
- file / feature ID (mã tính năng, ví dụ `atom_workbench`) bị ảnh hưởng (nếu biết);
- phiên bản OriginOS cần hướng tới (`os5`, `os6`, `os7`);
- tiêu chí hoàn thành và kế hoạch kiểm tra trên máy.

Trước khi bắt đầu, viết bình luận vào Issue **"Mình nhận task này"** và nhờ chủ repo gắn nhãn `in-progress` (hoặc tự gắn nếu bạn có quyền). Không nhận Issue đã có `in-progress` của người khác.

| Nhãn | Nghĩa |
|---|---|
| `ai-ready` | Sẵn sàng giao cho AI làm |
| `in-progress` | Đang có người làm |
| `needs-testing` | Có code rồi, cần test trên máy |
| `needs-review` | Chờ chủ repo duyệt |
| `blocked` | Đang vướng mắc (xem bình luận trong Issue) |
| `experimental` | Thử nghiệm, nhất là OS 6/7 |

## 3. Copy gì cho AI

Dán đoạn dưới đây cho AI, thay `#<SỐ ISSUE>` bằng số Issue thật (ví dụ `#42`), và dán link hoặc toàn bộ nội dung Issue vào chỗ trống:

```text
Bạn đang làm việc với dự án OriginHooks (module LSPosed cho vivo/iQOO OriginOS 5/6/7; OriginOS 5/6 bắt buộc hỗ trợ, OriginOS 7 hỗ trợ song song/thử nghiệm).
Repo chính thức: https://github.com/Doctor1911/OriginHooks
Nhiệm vụ: Issue #<SỐ ISSUE> — <dán link Issue hoặc toàn bộ nội dung Issue>
Nhánh làm việc phải bắt đầu từ nhánh `dev` mới nhất của repo gốc (KHÔNG phải `main` và KHÔNG phải fork cũ).

Trước khi viết hoặc sửa bất kỳ code nào, hãy đọc và tuân thủ nghiêm ngặt:
1. CONTRIBUTING.md — quy tắc chính thức của nhóm và prompt chuẩn.
2. AGENTS.md — hợp đồng bắt buộc cho AI.
3. docs/COORDINATION.md và docs/COMPATIBILITY.md.
4. Issue #<SỐ ISSUE> — mục tiêu, tiêu chí hoàn thành, kế hoạch kiểm tra.

Quy tắc bắt buộc:
- Tạo nhánh mới từ `dev` (feat/..., fix/..., chore/...). 1 PR = 1 Issue. KHÔNG push thẳng vào `main` hay `dev`.
- Chỉ sửa đúng phạm vi task; KHÔNG tự ý refactor/format lại file hay sửa tính năng khác. Trong 5 file điểm nóng (OriginHooksModule.kt, FeatureRegistry.kt, HookPreferences.kt, AppStrings.kt, MiuixShell.kt/OriginHooksApp.kt) chỉ chèn thêm phần tối thiểu ở cuối mục liên quan.
- KHÔNG đổi versionCode/versionName, KHÔNG gắn FeatureBadge.NEW/FIX, KHÔNG tạo tag/release, KHÔNG tự git commit/push khi chưa được xác nhận.
- KHÔNG sửa LICENSE, NOTICE, thư mục upstream/OriginHooks-3.6.0/ và không đụng tính năng/chuỗi/khóa cài đặt của người khác.
- Mọi hook dùng libxposed API 102 + ExceptionMode.PROTECTIVE; bọc reflection/hidden API trong runCatching; không để uncaught exception trong com.android.systemui. Giữ tương thích OriginOS 5/6/7, không hardcode tên ProGuard của một bản ROM (dùng DexKit/resolver động cho com.bbk.launcher2). Nếu thiếu method/field thì có fallback rõ ràng hoặc tự tắt an toàn.
- Mọi hook mới/sửa đổi bắt buộc có cleanupForHotReload() và onRemotePrefsChanged() đầy đủ: dọn Handler/Receiver/Overlay/View state, không cộng dồn hiệu ứng khi cài đè APK (LSPosed Hot Reload), tắt công tắc phải khôi phục giao diện gốc sạch sẽ.
- Chuỗi hiển thị: thêm mặc định tiếng Anh + tiếng Việt trong AppStrings.kt, không đổi tên khóa cũ. Nếu thêm tính năng: thêm preview thật trong OriginPreview.kt (không để Generic).
- TUYỆT ĐỐI không dùng rm -rf / rm -fr / rm -r -f với quyền root.
- Không commit APK, thư mục build/, log hay khóa ký.
- Trước khi báo xong: chạy `./gradlew :app:detekt :app:compileDebugKotlin :app:assembleDebug --console=plain` (0 lỗi) và `python3 scripts/check_pr.py`; rà soát Hot Reload, luồng trạng thái và fallback OS 5/6/7. Nếu không build được, ghi rõ lý do và nguyên văn lỗi.
- Mở Pull Request vào `Doctor1911/OriginHooks:dev` (base: dev), ghi `Closes #<SỐ ISSUE>` và điền mẫu Pull Request.

Nếu bạn KHÔNG có quyền truy cập GitHub: đừng cố push. Hãy trả về `git diff` (unified diff), danh sách file đã sửa và nội dung PR gợi ý.

Trả lời bằng tiếng Việt, gồm:
1. Link Pull Request (nếu có) hoặc git diff + danh sách file.
2. Tóm tắt đã sửa gì.
3. Kết quả build (thành công / lỗi / không build được vì sao).
4. Cách kiểm tra trên điện thoại từng bước (kèm Hot Reload: cài đè APK 2 lần liên tiếp, bật → chỉnh tùy chọn → tắt và kiểm tra giao diện gốc sạch sẽ) và rủi ro.
5. Những gì chưa kiểm tra được.
```

Nếu AI không có quyền truy cập GitHub, gửi thêm đoạn này:

```text
Hãy sửa trong bản sao cục bộ rồi gửi cho tôi git diff dạng unified diff kèm danh sách file mới/đã sửa. Không push bất cứ thứ gì lên main.
```

Nếu AI trả lời bằng tiếng Anh, nhắn: **"Hãy trả lời bằng tiếng Việt."**

## 4. AI phải đọc và tuân theo gì

Trước khi sửa code, AI **bắt buộc** đọc:

1. **[AGENTS.md](https://github.com/Doctor1911/OriginHooks/blob/dev/AGENTS.md)** — hợp đồng bắt buộc: nhánh, giới hạn file, tương thích OS, quy tắc code.
2. **[docs/COORDINATION.md](https://github.com/Doctor1911/OriginHooks/blob/dev/docs/COORDINATION.md)** — quy trình làm việc, vai trò, nhánh `dev`/`main`, release.
3. **[docs/COMPATIBILITY.md](https://github.com/Doctor1911/OriginHooks/blob/dev/docs/COMPATIBILITY.md)** — bảng tương thích OriginOS 5/6/7; cập nhật nếu thay đổi hỗ trợ OS.
4. **Issue được giao** — mục tiêu, tiêu chí hoàn thành, kế hoạch kiểm tra.

Checklist việc AI phải làm:

- [ ] Tạo nhánh từ `dev` (`fix/...`, `feat/...`, `docs/...`), không làm trên `main`.
- [ ] Không đổi `versionCode` / `versionName` trong `app/build.gradle.kts`.
- [ ] Không sửa `LICENSE`, `NOTICE`, `upstream/OriginHooks-3.6.0/**`; không xóa, đổi tên hay thay đổi hành vi tính năng, feature ID, khóa cài đặt, chuỗi của người khác.
- [ ] Sửa tối thiểu, đúng phong cách code xung quanh, không định dạng lại cả file.
- [ ] Nếu thêm chuỗi hiển thị: cập nhật `AppStrings.kt` và `AppStringsRu.kt`. Nếu thêm tính năng: thêm preview thật trong `OriginPreview.kt` (không để `Generic`).
- [ ] Giữ tương thích OriginOS 5/6/7: kiểm tra `isSupported()` trước khi cài hook, dùng `runCatching` cho các thành phần có thể không tồn tại trên bản OS khác.
- [ ] Không đưa APK, thư mục `build/`, log, khóa ký vào commit.
- [ ] Đã chạy `./gradlew :app:detekt :app:compileDebugKotlin :app:assembleDebug --console=plain` (hoặc ghi rõ lý do không build được).
- [ ] Mở Pull Request vào `dev` với `Closes #N` và điền mẫu Pull Request.

## 5. Sau khi AI làm xong

1. Kiểm tra PR mở vào **`dev`** của repo gốc `Doctor1911/OriginHooks` — không phải `main` và không phải fork cá nhân.
2. Kiểm tra PR không đổi version và không có file thừa (APK, zip, log, ảnh...).
3. Đọc mô tả PR: thay đổi gì, file nào, rủi ro, kết quả build.
4. Nếu có thể: cài APK/build và test theo kế hoạch trong Issue.
5. Ghi kết quả vào PR/Issue theo mẫu ở mục 6 và cho chủ repo biết đã sẵn sàng duyệt.

Nếu AI chỉ trả `git diff` + danh sách file: xem cách đưa thay đổi lên GitHub web trong [docs/BAT_DAU_NHANH.md](https://github.com/Doctor1911/OriginHooks/blob/dev/docs/BAT_DAU_NHANH.md) (mục "Tự mở Pull Request trên GitHub web"). Nếu vẫn bí, nhờ chủ repo làm giúp.

## 6. Mẫu báo cáo người test

```text
Điện thoại: <model máy của bạn>
OriginOS / Android: <ví dụ: OriginOS 5 / Android 15 (SDK 35)>
APK / bản build: <ví dụ: v3.6.0 (b80) hoặc build từ CI Artifacts>
Đã kiểm tra: <tính năng + các bước đã làm>
Kết quả: ✅ chạy tốt / ⚠️ chạy một phần / ❌ không chạy
Chi tiết và log: <mô tả ngắn, không có IMEI / số serial / số điện thoại>
```

Lấy log (nếu biết dùng adb):

```bash
adb logcat -d | grep -E "OriginHooks|VolteVowifi|WindowStyle|WB\."
```

Hoặc dùng mục **Gỡ lỗi & Chẩn đoán** trong app để xuất file `.txt`. **Luôn mở log ra xem và xóa thông tin cá nhân trước khi gửi.** Không đính kèm ảnh/log có IMEI, số serial, số điện thoại, địa chỉ hay dữ liệu cá nhân khác.

## 7. Sự cố thường gặp

**PR bị xung đột (conflict) — GitHub báo "This branch has conflicts"**
Nhắn AI:

```text
Hãy chạy git fetch upstream && git rebase upstream/dev, xử lý xung đột tối thiểu, rồi push lại vào nhánh của tôi. Không force-push vào nhánh chung.
```

Chỉ dùng `--force-with-lease` cho nhánh PR của riêng bạn (khi bạn là người duy nhất sửa nhánh đó); không bao giờ force-push `main`/`dev`.

**Build lỗi / không build được**
- Ghi lỗi vào Issue (kèm nguyên văn thông báo lỗi), không đánh dấu PR là "sẵn sàng".
- Nhờ AI sửa lỗi build và gửi lại vào cùng nhánh.
- Nếu môi trường của bạn không build được, ghi rõ trong PR; chủ repo sẽ build giúp.

**AI mở PR sai nhánh (`main` hoặc fork cá nhân)**
Bấm **Edit** cạnh tiêu đề PR để đổi base branch sang `dev` và base repository thành `Doctor1911/OriginHooks`; hoặc đóng PR và nhờ AI mở lại đúng đích.

**AI sửa lung tung / đụng file cấm**
Nhắc AI đọc lại `AGENTS.md`, yêu cầu hoàn tác các thay đổi ngoài phạm vi và mở lại PR với thay đổi tối thiểu. Báo chủ repo nếu không xử lý được.

**Test thất bại sau khi đã gộp**
Bình luận vào Issue/PR kèm mẫu báo cáo test và log. Chủ repo sẽ quyết định sửa tiếp hay hoàn tác; bạn không cần tự sửa code.

**Không biết nhờ ai**
Viết Issue mới với nhãn `question` hoặc bình luận ngay trong Issue/PR đang làm, kèm link.

## 8. Điều cấm (bắt buộc)

- ❌ Push trực tiếp vào `main` hoặc `dev` khi chưa có PR (trừ chủ repo).
- ❌ Đổi `versionCode` / `versionName` trong PR.
- ❌ Gửi APK / file zip trong chat hoặc commit vào repo thay cho Pull Request.
- ❌ Sửa `LICENSE`, `NOTICE`, `upstream/OriginHooks-3.6.0/**`; xóa/đổi tên tính năng, feature ID, khóa cài đặt, chuỗi của người khác.
- ❌ Đưa IMEI, số serial, số điện thoại, địa chỉ, log có dữ liệu cá nhân lên Issue/PR/chat.
- ❌ Chạy lệnh phá hủy trên điện thoại: đổi phân vùng, đụng bootloader/OTA, xóa dữ liệu người dùng, `pm uninstall`, `rm -rf`, khởi động lại vào bootloader... khi chưa được chủ máy cho phép.
- ❌ Gộp nhiều việc không liên quan vào một PR, hoặc định dạng lại cả file.
- ❌ Nhận là "đã test" khi chưa test trên máy; không build/test được thì phải nói rõ.

## 9. Liên kết

- [Issues](https://github.com/Doctor1911/OriginHooks/issues)
- [Tạo Issue mới](https://github.com/Doctor1911/OriginHooks/issues/new/choose)
- [CONTRIBUTING.md](https://github.com/Doctor1911/OriginHooks/blob/dev/CONTRIBUTING.md)
- [docs/BAT_DAU_NHANH.md](https://github.com/Doctor1911/OriginHooks/blob/dev/docs/BAT_DAU_NHANH.md)
- [docs/COMPATIBILITY.md](https://github.com/Doctor1911/OriginHooks/blob/dev/docs/COMPATIBILITY.md)
- [AGENTS.md](https://github.com/Doctor1911/OriginHooks/blob/dev/AGENTS.md)
- [docs/COORDINATION.md](https://github.com/Doctor1911/OriginHooks/blob/dev/docs/COORDINATION.md)
- [Releases](https://github.com/Doctor1911/OriginHooks/releases)
