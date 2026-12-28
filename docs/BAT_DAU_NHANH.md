# Bắt đầu nhanh — dành cho mọi thành viên

**OriginHooks** là bản phát triển riêng của cộng đồng, dựa trên module LSPosed **OriginHooks** gốc, giúp tùy biến sâu điện thoại vivo/iQOO chạy OriginOS. Dự án chạy theo một quy tắc đơn giản: **AI viết code, con người test và quyết định** — mọi việc quan trọng đều đi qua **GitHub Issues / Pull Request**, không gửi APK hay file zip trong chat.

> ⚠️ **Lưu ý:** OriginOS 5 đã được test thực tế. Hỗ trợ **OriginOS 6/7 vẫn đang thử nghiệm** — hãy cẩn thận khi dùng và ghi lại kết quả test cho nhóm.

## 1. Quy tắc vàng

- **AI viết code, người test và quyết định.** Bạn không cần biết lập trình.
- **Không gửi APK / zip trong chat** thay cho code. Ai gửi trong chat thì không ai kiểm tra được và dễ bị quên.
- **Một Issue = một việc = một Pull Request.** Không gom nhiều việc vào một chỗ.
- **Không ai sửa thẳng vào `main`.** Mọi thay đổi đi qua nhánh `dev` và được chủ repo duyệt.

## 2. GitHub là gì? (hiểu như một trò chơi)

| Thuật ngữ | Hiểu đơn giản là... | Trong dự án này |
|---|---|---|
| **Repository** (repo, kho code) | Kho chứa toàn bộ code và lịch sử thay đổi | `Doctor1911/OriginHooks` |
| **Fork** (bản sao riêng) | Bản sao repo về tài khoản của bạn — muốn thử gì cũng được, không ảnh hưởng kho chính | `github.com/<tài-khoản-của-bạn>/OriginHooks` |
| **Branch** (nhánh làm việc) | Một lối đi riêng để sửa, tách khỏi code chung | nhánh `dev`, nhánh `fix/...` của bạn |
| **Pull Request** (PR, yêu cầu gộp) | Lời đề nghị: "tôi sửa cái này rồi, duyệt gộp vào code chung nhé" | PR luôn mở vào nhánh `dev` |
| **Issue** (thẻ việc) | Thẻ ghi một việc, một lỗi hoặc một ý tưởng cần làm | Issue có nhãn `ai-ready` |

Hai nhánh quan trọng của kho chính:

- **`main`** — "kệ trưng bày": chỉ chứa bản phát hành (Release) đã test xong. Chỉ chủ repo cập nhật khi làm bản mới.
- **`dev`** — "phòng làm việc chung": mọi Pull Request đều gộp vào đây trước.

Một vài nhãn (label) hay gặp trên Issue: `ai-ready` (sẵn sàng cho AI làm), `in-progress` (đang có người làm), `needs-testing` (có code rồi, cần test), `needs-review` (chờ chủ repo duyệt), `blocked` (đang vướng), `bug` (lỗi), `question` (câu hỏi).

**Luồng làm việc cơ bản:**

```text
Issue (thẻ việc, thường có nhãn ai-ready)
   ↓
Fork (bản sao riêng của bạn)
   ↓
Branch tạo từ `dev` (nhánh làm việc riêng)
   ↓
Sửa code bằng AI
   ↓
Pull Request vào `dev` (yêu cầu gộp)
   ↓
Chủ repo duyệt → test trên máy → Release (gộp vào `main`)
```

## 3. Bạn chọn đường nào?

- **Đường A — "Tôi chỉ muốn test":** chỉ cần điện thoại, không cần đụng tới code.
- **Đường B — "Tôi muốn dùng AI để làm task":** có AI agent đọc được repo GitHub, hoặc nhờ chủ repo hỗ trợ phần git.

## 4. Đường A — "Tôi chỉ muốn test"

**Bước 1. Tải APK mới nhất**
1. Mở trang **[Releases](https://github.com/Doctor1911/OriginHooks/releases)**.
2. Chọn bản mới nhất → mở mục **Assets**.
3. Tải file có đuôi `.apk` (tên thường có dạng `OriginHooks-<phiên bản>.apk`).

**Bước 2. Cài đặt và bật module**
1. Cài APK như ứng dụng bình thường.
2. Mở **LSPosed** → bật **OriginHooks** → giữ nguyên các ứng dụng (scope) được tích sẵn. Xem thêm trong [README](https://github.com/Doctor1911/OriginHooks/blob/dev/README.md) nếu cần tích thêm app cho tính năng bạn test.
3. Khởi động lại máy (hoặc **Khởi động lại mềm**) một lần.
4. Mở **OriginHooks** → tab **Tính năng** → bật tính năng muốn thử và chạm vào tên tính năng để tùy chỉnh.

**Bước 3. Test**
- Bật → tắt tính năng vài lần, xem nó có bật/tắt đúng không.
- Nếu test theo một Issue: làm đúng các bước trong "kế hoạch kiểm tra" của Issue đó.
- Ghi lại: máy gì, OriginOS/Android nào, build nào, đã làm gì, kết quả ra sao.
- Chụp ảnh màn hình nếu thấy lỗi hiển thị.

**Bước 4. Viết báo cáo**
Dùng mẫu ở [mục 8](#8-mẫu-báo-cáo-test-tiếng-việt) và dán vào Issue hoặc PR liên quan. Nếu chỉ test bản Release, hãy mở Issue mới hoặc bình luận vào Issue đang có.

**Bước 5. Báo lỗi hoặc đề xuất ý tưởng**
1. Vào **[tạo Issue mới](https://github.com/Doctor1911/OriginHooks/issues/new/choose)**.
2. Chọn mẫu phù hợp (tên mẫu có thể đang bằng tiếng Nga — cứ viết tiếng Việt, chủ repo đọc được; muốn thì nhờ AI dịch):
   - 🐞 **Báo lỗi** (`Баг`) — tính năng không chạy, app bị crash, treo máy.
   - ✨ **Tính năng mới / cải tiến** (`Новая функция / улучшение`) — ý tưởng mới.
   - 🤖 **Việc cho AI** (`Задача для ИИ-помощника`) — một việc rõ ràng để giao cho AI.
3. Điền đủ: chuyện gì xảy ra, bạn mong đợi gì, các bước để làm lại lỗi, máy/phiên bản OS/build APK, log (nếu có).

**Nên có trong báo cáo:**
- [ ] Tên máy (model), OriginOS / Android, build APK.
- [ ] Các bước tái hiện ngắn gọn (1, 2, 3...).
- [ ] Kết quả ✅ / ⚠️ / ❌.
- [ ] Ảnh chụp màn hình hoặc log **đã xem qua**.

**Tuyệt đối KHÔNG đưa lên Issue/PR/chat:**
- [ ] IMEI, số serial (số máy).
- [ ] Số điện thoại, thông tin SIM, số tài khoản.
- [ ] Địa chỉ nhà, email cá nhân, danh bạ, ảnh có thông tin riêng.
- [ ] File log chưa kiểm tra nội dung (log có thể lẫn dữ liệu cá nhân).

**Cách lấy log:** nếu biết dùng adb thì chạy `adb logcat -d | grep -E "OriginHooks|VolteVowifi|WindowStyle|WB\."`; hoặc vào mục **Gỡ lỗi & Chẩn đoán** trong app để xuất một file `.txt`. **Luôn mở file ra xem và xóa thông tin cá nhân trước khi gửi.** Không rành kỹ thuật thì chỉ cần mô tả triệu chứng + ảnh chụp màn hình.

## 5. Đường B — "Tôi muốn dùng AI để làm task"

**Bước 1. Chọn Issue**
1. Mở **[Issues](https://github.com/Doctor1911/OriginHooks/issues)** và lọc nhãn **`ai-ready`**.
2. Đọc kỹ: mục tiêu, tiêu chí hoàn thành, kế hoạch test trên máy.
3. Chưa có việc phù hợp? Tạo Issue mới bằng mẫu 🤖 hoặc hỏi chủ repo.
4. Không nhận Issue đã có nhãn `in-progress` của người khác.

**Bước 2. Nhận việc**
1. Bình luận vào Issue: **`Mình nhận task này`**.
2. Nhờ chủ repo gắn nhãn **`in-progress`** (nếu bạn chưa có quyền).
3. Thống nhất nhanh trong chat để tránh 2 người làm trùng — nhưng luôn ghi lại kết quả cuối cùng vào Issue.

**Bước 3. (Tuỳ chọn) Tạo Fork trên web GitHub**
1. Mở repo gốc `https://github.com/Doctor1911/OriginHooks` → bấm **Fork** → **Create fork** (bỏ qua bước này nếu bạn đã được thêm làm Collaborator và được cấp quyền push).
2. Bạn có bản sao riêng tại `https://github.com/<tài-khoản-của-bạn>/OriginHooks`.
3. Nếu AI của bạn tự dùng được GitHub (bạn đã cấp quyền), có thể bỏ qua bước này — AI sẽ tự fork và tạo nhánh.

**Bước 4. Giao việc cho AI**
Sao chép (copy) đoạn prompt (câu lệnh mẫu cho AI) dưới đây, thay `#<SỐ ISSUE>` bằng số Issue thật (ví dụ `#42`) và dán link hoặc toàn bộ nội dung Issue vào chỗ trống, rồi gửi cho AI:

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

**Bước 5. Kiểm tra câu trả lời của AI**
- [ ] Có link Pull Request **vào nhánh `dev`** (không phải `main`), hoặc có `git diff` + danh sách file nếu AI không có quyền GitHub.
- [ ] Không đổi `versionCode` / `versionName`, không gắn `FeatureBadge.NEW` / `FIX`.
- [ ] Không có file lạ (APK, zip, log, ảnh, file tạm...).
- [ ] Có kết quả build (thành công, hoặc lỗi/không build được kèm lý do rõ ràng).
- [ ] Có hướng dẫn test trên máy từng bước.

**Bước 6. Test và ghi kết quả**
Test theo hướng dẫn trong Issue/PR nếu làm được, rồi viết báo cáo (mẫu ở mục 8) vào PR hoặc Issue. AI đã mở được PR thì vẫn kiểm tra các ô ở Bước 5; AI chưa mở được thì làm theo mục 6.

## 6. Tự mở Pull Request trên GitHub web (khi AI không làm được)

Chỉ cần trình duyệt trên điện thoại hoặc máy tính, đã đăng nhập GitHub.

1. **Fork:** mở `https://github.com/Doctor1911/OriginHooks` → **Fork** → **Create fork**.
2. **Chọn nhánh `dev`:** mở repo của bạn (fork), bấm ô chọn nhánh (thường đang ghi `main`) → chọn **`dev`**. Nếu fork chưa có `dev`: bấm **Sync fork** để cập nhật từ repo gốc, hoặc nhờ chủ repo hỗ trợ.
3. **Tạo nhánh mới từ `dev`:** bấm ô chọn nhánh → gõ tên mới (ví dụ `fix/loi-genie`) → **Create branch: fix/loi-genie from dev**.
4. **Đưa thay đổi vào nhánh** (chọn 1 cách):
   - **Sửa trực tiếp:** mở file cần sửa → bấm bút chì (**Edit**) → dán nội dung AI đưa (hoặc dán cả file nếu là file mới: **Add file → Create new file**) → **Commit changes** → chọn nhánh của bạn.
   - **Tải file lên:** **Add file → Upload files** → kéo thả các file AI đã sửa (giữ đúng tên và thư mục) → **Commit changes** → chọn nhánh của bạn.
   - Nếu AI chỉ đưa file `.patch`: GitHub web không bấm áp dụng trực tiếp được — nhờ chủ repo hoặc một AI có quyền GitHub làm giúp.
5. **Mở yêu cầu gộp:** bấm **Contribute** → **Open pull request** (hoặc **Compare & pull request**).
6. **Kiểm tra đúng đích:**
   - **base repository:** `Doctor1911/OriginHooks`
   - **base branch:** `dev`
   - **head repository:** fork của bạn
   - **compare branch:** nhánh bạn vừa tạo
7. **Điền mẫu PR** (tên trường có thể bằng tiếng Nga — cứ viết tiếng Việt):
   - `Closes #<số Issue>` — để Issue tự đóng khi PR được gộp.
   - Thay đổi gì, file nào, feature ID (mã tính năng, ví dụ `atom_workbench`) nếu có.
   - Bảng OS 5 / 6 / 7: ✅ / 🧪 / ⛔ / chưa test.
   - Kết quả build và test (hoặc ghi rõ "chưa test được").
   - Tick các ô trong checklist.
8. Bấm **Create pull request**, rồi dán link PR vào Issue để mọi người biết.

## 7. Chủ repo làm gì khi PR tới

1. Đọc mô tả, mở **Files changed**: có đúng Issue không, có sửa file cấm (`LICENSE`, `NOTICE`, `upstream/OriginHooks-3.6.0/**`) không, có đổi version không, có file thừa (APK, `build/`, log, khóa ký) không.
2. Yêu cầu chỉnh sửa nếu cần — AI của bạn sửa và gửi tiếp vào cùng nhánh, PR tự cập nhật.
3. **Gộp (merge) vào `dev`** — chưa phải `main`.
4. Build APK từ `dev` và test trên máy.
5. Khi mọi thứ ổn định: gộp `dev` → `main`, tăng version, gắn thẻ và đăng **Release** mới.

## 8. Mẫu báo cáo test (tiếng Việt)

```text
Điện thoại: <model máy của bạn>
OriginOS / Android: <ví dụ: OriginOS 5 / Android 15 (SDK 35)>
APK / bản build: <ví dụ: v3.6.0 (b80) hoặc build từ CI Artifacts>
Đã kiểm tra: <tính năng + các bước đã làm>
Kết quả: ✅ chạy tốt / ⚠️ chạy một phần / ❌ không chạy
Chi tiết và log: <mô tả ngắn + log đã xóa thông tin cá nhân>
```

Dán vào bình luận ở PR hoặc Issue. Có ảnh chụp màn hình thì càng tốt — nhớ che thông tin cá nhân.

## 9. Liên kết hữu ích

- Danh sách việc: **[Issues](https://github.com/Doctor1911/OriginHooks/issues)**
- Tạo Issue mới: [issues/new/choose](https://github.com/Doctor1911/OriginHooks/issues/new/choose)
- Quy định đóng góp: **[CONTRIBUTING.md](https://github.com/Doctor1911/OriginHooks/blob/dev/CONTRIBUTING.md)**
- Hướng dẫn làm việc với AI (tiếng Việt): **[docs/AI_WORKFLOW_VI.md](https://github.com/Doctor1911/OriginHooks/blob/dev/docs/AI_WORKFLOW_VI.md)**
- Bảng tương thích OriginOS 5/6/7: **[docs/COMPATIBILITY.md](https://github.com/Doctor1911/OriginHooks/blob/dev/docs/COMPATIBILITY.md)**
- Quy tắc bắt buộc cho AI: **[AGENTS.md](https://github.com/Doctor1911/OriginHooks/blob/dev/AGENTS.md)**
- Tải APK: **[Releases](https://github.com/Doctor1911/OriginHooks/releases)**
- Phối hợp nhóm, vai trò, nhánh: [docs/COORDINATION.md](https://github.com/Doctor1911/OriginHooks/blob/dev/docs/COORDINATION.md)

## 10. Câu hỏi thường gặp

**Tôi không biết git?**
Không sao. Bạn chỉ cần chọn Issue và dán prompt ở mục 5 cho AI — AI làm git thay bạn. Nếu AI không mở được PR, làm theo mục 6 hoặc nhờ chủ repo; bạn chỉ cần gửi số Issue.

**Tôi không có máy tính?**
Vẫn làm được. GitHub web chạy tốt trên trình duyệt điện thoại; mọi thao tác ở mục 6 đều làm bằng điện thoại được, và test APK cũng ngay trên điện thoại.

**AI của tôi trả lời bằng tiếng Anh?**
Nhắn lại: "Hãy trả lời bằng tiếng Việt." Prompt ở mục 5 đã có sẵn yêu cầu này; hướng dẫn tiếng Việt cho AI nằm ở [docs/AI_WORKFLOW_VI.md](https://github.com/Doctor1911/OriginHooks/blob/dev/docs/AI_WORKFLOW_VI.md).

**AI nói đã sửa xong nhưng tôi không biết đúng không?**
Cứ test trên điện thoại theo các bước trong Issue/PR rồi ghi kết quả ✅ / ⚠️ / ❌ vào PR hoặc Issue. Chủ repo sẽ kiểm tra lại code và quyết định — bạn không cần tự đánh giá code đúng hay sai.

**Tôi sợ làm hỏng code?**
Bạn không sửa trực tiếp `main`. Mọi thay đổi nằm ở nhánh riêng và PR vào `dev`; chủ repo duyệt trước khi gộp, còn `main` chỉ nhận bản Release đã test. Có sai sót cũng không ảnh hưởng bản phát hành.

**Có được gửi APK/zip trong chat không?**
Không. APK/zip gửi trong chat không được tính là đóng góp — không ai kiểm tra được và rất dễ bị quên. Code phải đi qua Pull Request vào `dev`; kết quả test thì ghi vào Issue/PR (được đính ảnh chụp màn hình và log đã xóa dữ liệu cá nhân).

**Máy tôi chạy OriginOS 6/7 thì sao?**
Cứ test và ghi rõ phiên bản. Hỗ trợ OS 6/7 đang thử nghiệm nên kết quả test của bạn đặc biệt có giá trị.
