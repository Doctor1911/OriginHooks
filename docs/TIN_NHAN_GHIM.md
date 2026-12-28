# Tin nhắn ghim cho nhóm chat / Закреплённое сообщение для чата

Bản ngắn gọn để ghim trong nhóm chat (theo thông báo chính thức của Doctor).

---

## 🇻🇳 Bản tiếng Việt

```text
📢 ORIGINHOOKS — QUY TRÌNH LÀM VIỆC NHÓM

Từ giờ mọi hoạt động phát triển OriginHooks tập trung tại repo gốc trên GitHub:
🔗 Repo chính: https://github.com/Doctor1911/OriginHooks
📘 Hướng dẫn đóng góp & Prompt AI: https://github.com/Doctor1911/OriginHooks/blob/dev/CONTRIBUTING.md
📋 Danh sách việc (chọn task có nhãn "ai-ready"): https://github.com/Doctor1911/OriginHooks/issues

📌 QUY TẮC NHANH
• Mọi Issue, PR và đóng góp đều đi về repo gốc Doctor1911/OriginHooks (không phát triển tách rời ở fork riêng).
• main = nhánh phát hành ổn định (không ai push thẳng vào main).
• dev = nhánh tích hợp, nơi nhận toàn bộ PR của nhóm.
• AI viết code; con người test trên máy thật và quyết định cuối cùng.
• Không gửi APK/ZIP trong chat thay cho code — mọi thứ được theo dõi qua GitHub Issues & PRs.
• Luôn dán Prompt chuẩn trong CONTRIBUTING.md trước khi cho AI code (tương thích OriginOS 5/6/7 + an toàn LSPosed Hot Reload + không sửa lan 5 file lõi).

🚀 QUY TRÌNH: TỪ Ý TƯỞNG ĐẾN APK PHÁT HÀNH
1️⃣ Ý tưởng & nhận việc (Issues): tạo Issue; maintainer gắn nhãn "ai-ready"; bình luận nhận việc trước khi làm để tránh trùng.
2️⃣ Phát triển bằng AI: luôn kéo `dev` mới nhất từ Doctor1911/OriginHooks rồi tạo nhánh riêng (feat/... hoặc fix/...). Dán prompt chuẩn trong CONTRIBUTING.md cho AI.
3️⃣ Test & mở Pull Request vào `dev`: chạy `./gradlew :app:detekt :app:compileDebugKotlin :app:assembleDebug` (0 lỗi); test trên máy thật (bật → chỉnh tùy chọn → cài đè APK 2 lần liên tiếp để kiểm tra Hot Reload → tắt và xác nhận giao diện gốc sạch, 0 crash trong log LSPosed); mở PR vào `dev` (kèm ảnh/video nếu thay đổi UI).
4️⃣ CI tự động & test chéo OS 5/6/7: GitHub Actions chạy Detekt, kiểm tra snapshot UI và build Debug APK trong PR Artifacts. Mọi người tải APK CI về test và báo kết quả ngay trên PR. CI xanh + test đạt → Maintainer merge vào `dev`.
5️⃣ Chuẩn bị phát hành (dev → main): Maintainer cập nhật badge NEW/FIX, README, tăng versionCode/versionName và merge `dev` → `main`. Cộng tác viên KHÔNG tự tăng version hay sửa badge.
6️⃣ Phát hành tự động 2 repo: push tag `v*` trên `main` → GitHub Actions tự build & ký Release APK + .sha256, đăng GitHub Release và đồng bộ thẳng lên LSPosed Module Repo.

🇻🇳 Người mới chưa rành GitHub/Android? Đọc thêm hướng dẫn đơn giản:
https://github.com/Doctor1911/OriginHooks/blob/dev/docs/BAT_DAU_NHANH.md

Cảm ơn mọi người ❤️
```

---

## 🇷🇺 Вариант на русском

```text
📢 ORIGINHOOKS — КОМАНДНЫЙ ПРОЦЕСС РАЗРАБОТКИ

Вся совместная работа теперь централизована в официальном репозитории:
🔗 Основной репозиторий: https://github.com/Doctor1911/OriginHooks
📘 Гайд контрибьютора и промпт для ИИ: https://github.com/Doctor1911/OriginHooks/blob/dev/CONTRIBUTING.md
📋 Список задач (берите с меткой "ai-ready"): https://github.com/Doctor1911/OriginHooks/issues

📌 КОРОТКИЕ ПРАВИЛА
• Все Issues, PR и вклад идут в репозиторий Doctor1911/OriginHooks (не развиваем изолированно в личных форках).
• main = стабильные релизы (никто не пушит напрямую в main).
• dev = интеграционная ветка, куда мержатся все PR команды.
• ИИ пишет код; люди тестируют на реальных устройствах и принимают финальное решение.
• Не присылаем APK/ZIP в чат вместо кода — всё отслеживается через GitHub Issues & PR.
• Всегда вставляйте стандартный промпт из CONTRIBUTING.md перед работой с ИИ (совместимость OriginOS 5/6/7 + безопасность LSPosed Hot Reload + без лишних правок 5 общих файлов).

🚀 ПРОЦЕСС: ОТ ИДЕИ ДО APK-РЕЛИЗА
1️⃣ Идеи и распределение задач (Issues): создайте Issue; мейнтейнеры ставят метку "ai-ready"; напишите комментарий, что берёте задачу, чтобы никто не дублировал.
2️⃣ Разработка с ИИ: всегда подтягивайте свежий `dev` из Doctor1911/OriginHooks и создавайте отдельную ветку (feat/... или fix/...). Вставьте стандартный промпт из CONTRIBUTING.md в ваш ИИ-инструмент.
3️⃣ Локальный тест и Pull Request в `dev`: запустите `./gradlew :app:detekt :app:compileDebugKotlin :app:assembleDebug` (0 ошибок); проверьте на реальном устройстве (включить → настроить → установить APK поверх ещё раз 2 раза подряд для Hot Reload → выключить и убедиться в чистом возврате к stock, 0 крашей в логах LSPosed); откройте PR в `dev` (при изменениях UI — скриншоты/видео).
4️⃣ Автоматический CI и кросс-тестирование OS 5/6/7: GitHub Actions запускает Detekt, проверку UI-снапшотов и собирает Debug APK в PR Artifacts. Участники с OS 5/6/7 скачивают CI APK и пишут отзыв прямо в PR. CI зелёный + тесты прошли → мейнтейнер мержит в `dev`.
5️⃣ Подготовка релиза (dev → main): мейнтейнер обновляет бейджи NEW/FIX, README, поднимает versionCode/versionName и мержит `dev` → `main`. Контрибьюторы НЕ меняют версию и бейджи.
6️⃣ Автоматический двойной релиз: пуш тега `v*` на `main` → GitHub Actions собирает и подписывает Release APK + .sha256, публикует GitHub Release и синхронизирует LSPosed Module Repo.

🇻🇳 Новичкам без опыта GitHub/Android: простая вьетнамская инструкция
https://github.com/Doctor1911/OriginHooks/blob/dev/docs/BAT_DAU_NHANH.md

Спасибо всем ❤️
```
