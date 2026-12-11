# OriginHooks

A modular, pure-LSPosed system tweak hub for **Vivo / iQOO OriginOS 5 (Android 15)** and **OriginOS 6 (Android 16)** — built with **Jetpack Compose + Miuix** and **Modern `libxposed` API 102** (`minApiVersion = 101`, `targetApiVersion = 102`, Hot Reload enabled, **zero `su` / root shell required** inside the app).

> **Author:** Đoctor · Telegram: `@The_Doctor_N`  
> **Contributors:** Đoctor (`@Doctor1911`) & Antigravity AI (Google DeepMind)  
> **Languages:** Tiếng Việt · English · Русский · 简体中文

---

## Screenshots

<p align="center">
  <img src="screenshots/home.jpg" alt="Home" width="30%" />
  &nbsp;
  <img src="screenshots/features.jpg" alt="Features" width="30%" />
  &nbsp;
  <img src="screenshots/settings.jpg" alt="Settings" width="30%" />
</p>

---

## Highlights

- **100% Pure LSPosed:** Runs entirely via `libxposed` hooks and `RemotePreferences` — no root shell (`su`), no Magisk/KernelSU overlay ZIPs required.
- **Dual OriginOS 5 & 6 Support:** **21/21** features work on OriginOS 6 (Android 16) and **20/21** on OriginOS 5 (Android 15).
- **Modern UI:** Pure Miuix Jetpack Compose interface with collapsible categories, live search, per-feature settings screens, status badges, and 1-tap Force Stop bridges.
- **Lightweight & Safe:** Lazy hook installation, lock-free caches, Hot Reload state preservation, and protective exception handling across all hooks.

---

## Feature List (21 Features)

| # | Feature | OriginOS 5 (A15) | OriginOS 6 (A16) | Scope |
| :-: | :--- | :-: | :-: | :--- |
| 1 | **Keep Show Taps + Auto-Enable on Boot** | ✅ | ✅ | `com.vivo.smartshot`, `system` |
| 2 | **Custom Touch Dot (TouchDot)** with live preview | ✅ | ✅ | `system` |
| 3 | **Disable Screen-Off Background Network Restriction** | ✅ | ✅ | `system` |
| 4 | **Unlock CN GMS** (Full Google services on China ROM) | ✅ | ✅ | `system` |
| 5 | **Block Vivo OTA Updates** | ✅ | ✅ | `com.bbk.updater`, `com.vivo.daemonService` |
| 6 | **Customize Notification Center AI Button** (Notification History, Settings shortcuts, OriginHooks, or any custom app) | ✅ | ✅ | `com.android.systemui` |
| 7 | **Wi-Fi Data Usage in Notification Shade** (Today / Month) | ✅ | ✅ | `com.android.systemui` |
| 8 | **System Notification Control & Blocker** (Unlock Settings toggles, 1-tap presets incl. Dev Options / USB / BG / VPN / Vivo, recent 1-tap block, channel/pkg/keyword rules) | ✅ | ✅ | `system`, `com.android.systemui` |
| 9 | **Circle to Search (OriginCTS + MiCTS)** (QS Tile, Home long-press, bottom-left corner swipe, configurable delay) | ✅ | ✅ | `system`, `com.android.systemui`, `com.vivo.upslide`, `com.google.android.googlequicksearchbox` |
| 10 | **FCMFix for OriginOS** (Per-app FCM wake-up, Force-Stop wake-up & push reliability) | ✅ | ✅ | `system`, `com.google.android.gms` |
| 11 | **Clipboard Preview & Editor Overlay** (Global/Pixel style) | ✅ | ✅ | `com.android.systemui` |
| 12 | **Unlock 3rd-Party Launchers** | ✅ | ✅ | `system` |
| 13 | **Block V-Appstore Redirects & CN Prompts** | ✅ | ✅ | `system` |
| 14 | **Compact Call Banner (Zalo / Messenger / VoIP)** | ✅ | ✅ | `com.android.systemui` |
| 15 | **Origin Workbench (Atom Workbench / Multitask Desktop)** | ❌ (OS 6 only) | ✅ | `system`, `com.android.systemui`, `com.bbk.launcher2`, `com.vivo.upslide`, `com.android.settings`, `com.vivo.systemuiplugin` |
| 16 | **Disable `FLAG_SECURE`** (Allow screenshots, recording & casting) | ✅ | ✅ | `system`, `com.android.systemui`, `com.vivo.smartshot` |
| 17 | **Block Silent Auto-Reboot** (Temp-root friendly) | ✅ | ✅ | `system`, `com.vivo.sps` |
| 18 | **Multiple Floating Windows (2–10) & Pad Bounds** | ✅ | ✅ | `system` |
| 19 | **SystemUI Realtime Blur & Island Blur Sync** | ✅ | ✅ | `com.android.systemui`, `com.vivo.systemuiplugin` |
| 20 | **Disable Vivo Telemetry & Anti-Fraud** (Pure LSPosed `system_server`) | ✅ | ✅ | `system` |
| 21 | **Per-App Heads-Up Banner Blocker** | ✅ | ✅ | `com.android.systemui` |

> **Note for Feature #19 (Blur):** Do not run SystemUI blur scaling simultaneously with other `View.setMaterial*` blur/glass modules (e.g., Mooga or OriginRootToolbox / `originceiler`) to avoid double-hooking and thermal overhead. Leaving sliders at `100%` or disabling #19 installs zero `View` hooks.

---

## Installation & Setup

1. Download the latest APK from [GitHub Releases](https://github.com/Doctor1911/OriginHooks/releases/latest).
2. Install the APK on your rooted OriginOS 5 / OriginOS 6 device (LSPosed with modern `libxposed` API ≥ 101 required).
3. Open **LSPosed Manager → Modules → OriginHooks** and enable the module along with the recommended scopes.
4. Perform a **Soft Reboot** once after initial activation (or after changing `system_server` hooks).
5. Open **OriginHooks** and configure each feature individually.

---

## Building from Source

Requirements: JDK 17+, Android SDK (Compile SDK 37 / Target SDK 35).

```bash
./gradlew assembleRelease
```

The built APK will be output to `app/build/outputs/apk/release/app-release.apk`.

---

## Contributors

- **Đoctor** (`@Doctor1911` · Telegram `@The_Doctor_N`) — Project Author, Reverse Engineering Direction, Testing & Release Maintainer
- **Antigravity AI** (Google DeepMind) — Co-Developer, Hook Architecture & Dual OriginOS 5 / 6 Implementation
