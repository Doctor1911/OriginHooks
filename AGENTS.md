# OriginHooks — Shared AI Agent & Contributor Rules

This file is the single source of truth for all AI coding agents (Claude Code, Gemini / AntiGem, Codex, Cursor, GitHub Copilot, OpenCode, etc.) working on **OriginHooks** (`io.github.doctor1911.originhooks`).
Human-friendly Vietnamese onboarding guide: see `CONTRIBUTING.md`.

## 1. Repository & Branching Rules
- **Official repository**: `https://github.com/Doctor1911/OriginHooks`
- **MANDATORY — Pull latest `dev` BEFORE any feature or fix**: Before adding any feature, fixing a bug, or editing code, **ALWAYS fetch and pull the latest `Doctor1911/OriginHooks:dev` first** (`git fetch origin && git checkout -b <feat|fix>/<name> origin/dev`, or `git fetch upstream && git checkout -b <feat|fix>/<name> upstream/dev` if using a fork). Never start coding on an outdated local branch. If uncommitted local changes exist, inform the user before switching or rebasing.
- **Branch model**:
  - `main`: Stable release branch (protected — only `@Doctor1911` can merge/release).
  - `dev`: Shared integration branch (protected — **all PRs must target `Doctor1911/OriginHooks:dev`** and require `@Doctor1911` review).
- Keep each PR focused on **1 feature or 1 bugfix** (`feat/<name>`, `fix/<name>`, `chore/<name>`).
- **Never** modify `versionCode` / `versionName` in `app/build.gradle.kts`, **never** assign release `FeatureBadge.NEW` / `FeatureBadge.FIX`, and **never** run `git commit`, `git push`, or create tags/releases unless explicitly asked by the user.

## 2. Protect High-Conflict Core Files
Multiple contributors and AI agents work in parallel. In these 5 shared files, **only make minimal, surgical additions** at the relevant section — never reformat, reorder imports, or refactor unrelated code:
- `app/src/main/java/com/originhooks/app/xposed/OriginHooksModule.kt`
- `app/src/main/java/com/originhooks/app/model/FeatureRegistry.kt`
- `app/src/main/java/com/originhooks/app/data/HookPreferences.kt`
- `app/src/main/java/com/originhooks/app/ui/AppStrings.kt` (and `AppStrings*.kt`)
- `app/src/main/java/com/originhooks/app/ui/miuix/MiuixShell.kt` / `OriginHooksApp.kt`

## 3. Technical Standards (Mandatory for Every Hook)
- **Stack**: `libxposed` API 102 + `RemotePreferences`, JDK 21, Kotlin + Jetpack Compose (MIUIX + Material 3), `arm64-v8a`.
- **1 feature = 1 standalone handler** under `app/src/main/java/com/originhooks/app/xposed/handlers/` (or subfolder `sysui/`, `launcher/`, `freestyle/`).
- **Protective exception handling**:
  - Every `module.hook(...)` call MUST use `.setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)`.
  - Wrap all reflection and hidden-API calls in `runCatching { ... }`. Never let uncaught exceptions escape in `com.android.systemui` (repeated SystemUI crashes trigger LSPosed Safe Mode).
  - Verify stock ROM casts before replacing views/drawables (e.g., `VolumeDialogImpl` hard-casts `mRingerAndDrawerContainer.getBackground()` to `LayerDrawable`).
- **Multi-OS Compatibility (OriginOS 5 / 6 / 7)**:
  - Always support **OriginOS 5 (Android 15 / API 35)**, **OriginOS 6 (Android 16 / API 36)**, and **OriginOS 7 (Android 17 / API 37)** with safe reflection guards and fallbacks.
  - Never hardcode single-ROM ProGuard obfuscated names for `com.bbk.launcher2` — use DexKit / dynamic resolution (see `LauncherCompatResolver.kt`).
- **LSPosed Hot Reload Safety (No-Reboot Temp-Root Environment)**:
  - Every new or modified hook MUST implement `cleanupForHotReload()` and `onRemotePrefsChanged(key: String?)` and be wired into `OriginHooksModule.kt`.
  - `cleanupForHotReload()` MUST set `@Volatile private var cleanedUp = true`, tear down all `Handler` callbacks, `Choreographer` callbacks, `BroadcastReceiver`s, `ViewTreeObserver` listeners, `ValueAnimator`s, `ExecutorService`s, `WindowManager` overlays, and audio/Visualizer resources, and restore modified views/text/drawables to stock state without leaks or cumulative scaling bugs across repeated APK installs.
  - Preserve boot-only system references via `exportState()`/`restoreState()` or live discovery (`WindowManagerGlobal` / `ActivityThread`) so Hot Reload takes effect immediately.
- **Root Command Safety**:
  - NEVER write, suggest, or embed `rm -rf` (or `rm -fr`, `rm -r -f`) in any command, script, or module executed with `su` / root privileges.
  - NEVER write, suggest, or embed `dd` (especially targeting raw block devices `/dev/block/*` or system/boot/persist partitions) in any command, script, or KSU/TempRoot module executed with `su` / root privileges — writing raw blocks under TempRoot (locked bootloader) can permanently hard-brick the device.

## 4. Checklist for Adding a New Feature
1. Register `FEATURE_*` + `HookFeature` in `FeatureRegistry.kt`.
2. Add any new target packages to `app/src/main/resources/META-INF/xposed/scope.list` and `FeatureClassTargets.kt`.
3. Add preference keys, bounds, and accessors in `HookPreferences.kt`.
4. Implement standalone hook handler in `xposed/handlers/` with `install()`, `onRemotePrefsChanged()`, `cleanupForHotReload()`.
5. Wire minimally into `OriginHooksModule.kt`.
6. Add English defaults + Vietnamese overrides in `AppStrings.kt`.
7. Add settings UI (if configurable) under `ui/miuix/` and wire routes for both MIUIX & Material 3 shells.
8. Add a matching animated preview scene in `ui/miuix/OriginPreview.kt` (`OriginScene`, `originSceneFor`, `renderOriginScene`) — never leave new features falling back to `OriginScene.Generic`.

## 5. Pre-PR Verification
Before claiming work is ready:
1. Run static analysis & compile checks:
   ```bash
   ./gradlew :app:detekt :app:compileDebugKotlin :app:assembleDebug --console=plain
   ```
   (On phone/Termux, stop the daemon afterward: `./gradlew --stop`.)
2. Run PR hygiene check:
   ```bash
   python3 scripts/check_pr.py
   ```
3. On-device verification (when hardware is available): test enable → tweak options → install APK over itself twice (Hot Reload) → disable & verify clean restore to stock, confirming 0 exceptions in `/data/adb/lspd/log/modules_*.log`.
