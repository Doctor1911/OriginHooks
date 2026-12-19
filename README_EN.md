# OriginHooks v3.4.4

> **[Tiếng Việt](README.md)** · **[English](README_EN.md)**

> ⚠️ **DISCLAIMER**
>
> This app modifies OriginOS system behavior via LSPosed. **Tested on iQOO Neo 10 Pro+ (OriginOS 6). Other devices or OriginOS 5 may not work as expected. Please use at your own risk.**

**OriginHooks** is an all-in-one customization hub for **Vivo / iQOO phones running OriginOS 5 (Android 15) and OriginOS 6 (Android 16)**. It brings 32 practical tweaks together in a clean interface with **Vietnamese, English, Russian, and Simplified Chinese** support.

## Previews

<p align="center">
  <img src="screenshots/home.jpg" width="31%" alt="Home" />
  <img src="screenshots/features.jpg" width="31%" alt="Features" />
  <img src="screenshots/settings.jpg" width="31%" alt="Settings" />
</p>

## 32 Core Features

### UI, Atomic Island & Notifications
| # | Feature | What it does | Support |
| :-: | :--- | :--- | :-: |
| 1 | **Atomic Island for All Apps** | Show notifications, 3rd-party music players (YouTube, Spotify...), downloads, calls, and timers on Atomic Island; removes duplicate music notification cards; 1-tap OTP copy; smooth OriginOS 7 spring animations; removed redundant `ClassLoader.loadClass` hooks to speed up SystemUI soft-reboots on newer LSPosed builds. | OS 5 & 6 |
| 2 | **Chat Bubbles Control** | Turn chat bubbles on/off globally or per app; stop dismissed bubbles from popping back up; fix missing Heads-Up banners and status bar icons. | OS 5 & 6 |
| 3 | **Accurate App Icon Badges** | Show the real unread notification count on home screen app icons for all apps instead of staying stuck at 1 or missing completely; supports both OriginOS 5 (`DesktopIconProvider` / `NotificationOpsManager`) and OriginOS 6 (`supportBadge`). | OS 5 & 6 |
| 4 | **System Notification Filter** | Unlock hidden notification toggles for system apps and permanently silence annoying system alerts (Developer Mode, USB, VPN, DND...) so they don't re-enable themselves. | OS 5 & 6 |
| 5 | **Floating Clipboard Preview** | Preview and quickly edit copied text with a clean overlay that stays readable in both Dark and Light mode. | OS 5 & 6 |
| 6 | **Wi-Fi & Mobile Data Usage** | View daily or monthly Wi-Fi and cellular data usage right inside Control Center. | OS 5 & 6 |
| 7 | **Per-App Heads-Up Blocker** | Stop selected apps from dropping floating banners over your screen while keeping call alerts intact. | OS 5 & 6 |
| 8 | **Compact Call Banner** | Turn incoming VoIP calls (Zalo, Messenger, Telegram...) into a compact top banner instead of taking over the screen. | OS 5 & 6 |
| 9 | **Allow Screenshots & Recording** | Take screenshots and screen recordings inside apps that normally block them or show a black screen. | OS 5 & 6 |
| 10 | **Keep Show Touches** | Prevent S-capture screen recording from turning off touch indicators, with optional auto-enable on boot. | OS 5 & 6 |
| 11 | **Custom Touch Pointer (TouchDot)** | Replace the default white touch circle with your own image or animated GIF (with automatic background removal). | OS 5 & 6 |
| 12 | **Keep Notifications on Lockscreen** | Keep unread notifications on the lock screen even after unlocking or pulling down the notification shade without dismissing (fixed R8-renamed `unseenNotifFilter` on OriginOS 6); optionally folded into Vivo's native "N notifications" pill. | OS 5 & 6 |
| 13 | **Custom Status Bar (2-Line & Expand)** | Expand status bar height separately for portrait (`0 → +12dp`) & landscape (`0 → +14dp`), resize clock (`75–140%`, fixed Hot Reload size growth) & right icons (`75–130%`), show **stable live decimal battery percent (`.xx%`)**, solar/Vietnamese lunar dates, custom names, clock seconds, or charging/discharging battery power (`W`/`mA`, keeps `+` sign while trickle-charging at 100%); customize **Left \| Right \| Lock (Left)** independently with HSV palette & continuous 60 FPS RGB wave. | OS 5 & 6 |
| 14 | **Camera Flash Notification** | Blink the rear camera flash for incoming notifications from all 3rd-party apps (Telegram, Messenger, WhatsApp, Zalo...) or selected apps on Android 15/16 (OriginOS 5 & 6) with a **Send System Test Notification** button, blink count (`1–6`), speed (`100–500ms`), screen-off-only toggle, DND respect, and active camera/flashlight safety. | OS 5 & 6 |
| 15 | **ROG Real-Time Info (Game HUD)** | ROG Phone-style live gaming overlay with **11 independent metric toggles** (**FPS, CPU %, CPU GHz, GPU %, GPU MHz, CPU Temp, Battery Temp, Battery %, Battery Power/mA, RAM, Live Clock `HH:mm:ss`**), lower scale down to **`60%–130%`**, and smooth **`0.5s–3.0s`** (`0.1s` step) refresh slider with zero root; integrated **ROG Info** tile inside GameCube's **Game Tools** drawer. | OS 5 & 6 |

### Gestures, Multitasking & AI
| # | Feature | What it does | Support |
| :-: | :--- | :--- | :-: |
| 16 | **Circle to Search & Live Translate** *(Fix)* | Circle anything on screen to search or live-translate via nav-bar hold, corner swipe, or power button; fixes text reverting loop during full-screen translation and fixes corner `PointerEventListener` proxy registration in `system_server`. | OS 5 & 6 |
| 17 | **Small Window for All Apps & Games** | Open any app or game in a floating mini-window, even if Vivo doesn't natively allow it. | OS 5 & 6 |
| 18 | **Multiple Floating Windows** | Run 2 to 10 floating windows at the same time instead of being limited to 1–2. | OS 5 & 6 |
| 19 | **Hide from Recents & Protect from Kill All** | Keep selected apps running silently in the background while hidden from Recents and protected from the "Clear All" button. | OS 5 & 6 |
| 20 | **Customize AI Button** | Remap the AI button to open Notification History, quick system settings, or any app you choose. | OS 5 & 6 |
| 21 | **Origin Workbench** *(Fix)* | Unlock the foldable-style multi-window workspace on regular bar phones; added **Keep side apps running (Multi-Resume)** toggle (prevents `Task.setForceInvisible` from pausing side-strip apps when switching tabs), locked manual Top-Bottom layout when tapping apps, and fixed `SystemUI` `NullPointerException` (`VivoMultiTaskPointInfo`) on OriginOS 6 bar phones. | OS 6 |

### Push Notifications, Security & CN ROM Fixes
| # | Feature | What it does | Support |
| :-: | :--- | :--- | :-: |
| 22 | **FCMFix — Reliable Push Alerts** | Receive messages and calls on time from Messenger, Telegram, Zalo... without keeping apps draining battery in the background, while keeping 3/3 Google Play Integrity intact. | OS 5 & 6 |
| 23 | **Lockscreen Password Timeout** | Customize the 3-day mandatory password prompt or allow fingerprint unlock after a soft reboot (protected by a 10-second warning prompt). | OS 5 & 6 |
| 24 | **Vivo Telemetry & Privacy Control** | Disable unwanted Vivo background telemetry services and prevent `vivo.abe` from turning itself back on. | OS 5 & 6 |
| 25 | **Keep Background Network Alive** | Prevent OriginOS from cutting off background downloads or sync when the screen turns off. | OS 5 & 6 |
| 26 | **Unlock CN GMS** | Enable full Google Play Services support on Chinese OriginOS ROMs without a separate ZIP module. | OS 5 & 6 |
| 27 | **Block Vivo OTA Updates** | Stop automatic system update checks, downloads, and update nags. | OS 5 & 6 |
| 28 | **Unlock 3rd-Party Launchers** | Use Nova, Lawnchair, Niagara, or other custom launchers as default on CN ROMs. | OS 5 & 6 |
| 29 | **Block V-Appstore Redirects** | Open store links directly in Google Play and skip annoying CN ROM popups. | OS 5 & 6 |
| 30 | **Block Silent Auto-Reboot** | Prevent overnight or idle auto-reboots so you don't lose TempRoot sessions. | OS 5 & 6 |
| 31 | **Multi-App Audio Playback** | Play audio from multiple apps at the same time without interrupting each other (e.g., keep background music playing while scrolling Facebook/TikTok videos or gaming), while still pausing for phone calls & alarms. | OS 5 & 6 |

### Charging & Battery Protection
| # | Feature | What it does | Support |
| :-: | :--- | :--- | :-: |
| 32 | **Auto Direct-Drive / Bypass Charging** | Hooks `BatteryService` directly inside `system_server` (100% automatic even when OriginHooks is closed); triggers at a custom target (`20%–100%`) and resumes after a custom drop (`1%–10%`). Supports 2 hardware modes: **Direct Drive** (`disable_charge=1`, `~0mA` into battery, holds battery %) or **Cut Charger Input** (`keep_chg_soc` / `input_suspend`, lets battery drain naturally before resuming); includes 1-tap `su` hardware permission grant & soft-reboot persistence. | OS 5 & 6 |

## App Extras

- **"Extras" Tab (Companion APKs & TempRoot Modules)**: includes on-demand GitHub download for **GameCube Unlock** plus **5 bundled TempRoot modules** (`VR.ko Killer`, `ViPER4Android AIDL Vivo Fix` with companion APK link, `Charge Boost V2463A`, `Thermal Killer v2.9.4 CPU/GPU Unlock`, `KernelSU AntiMagica Fix`), with 1-tap deploy to `/data/adb/modules` (`su`) or ZIP export to `Download/`.
- **Backup & Restore Configuration (JSON)**: export all feature switches, custom app lists, and UI preferences to a JSON file, then restore with 1 tap and auto-sync directly to LSPosed.
- **Per-App Display Scale / DPI (`75%–125%`)** for OriginHooks only.
- **Built-in GitHub Update Checker** shown right on the Home tab (auto-check toggle in Settings).
- **Smart `New` / `Fix` Badges**: automatically disappear once you open a feature to configure it.

## Quick Setup

> **Upgrading from `v3.1.0-beta` or earlier**: Starting with `v3.1.1`, the package name changed to `io.github.doctor1911.originhooks` with a permanent release signing key for the LSPosed Module Repository. Export a JSON backup in `v3.1.0-beta` (**Settings → Backup & Restore**), uninstall the old app, install the new APK, re-enable in LSPosed, and restore your JSON backup in 1 tap.

1. Install the latest APK from **[Releases](https://github.com/Doctor1911/OriginHooks/releases)**.
2. Enable **OriginHooks** in **LSPosed** with its recommended scopes (also check `com.vivo.musicwidgetmix` for Music Island and `com.vivo.gamecube` for ROG Real-Time Info; **leave Google Play Services / GMS unchecked** to keep Play Integrity).
3. Reboot (or **Soft Reboot**) once.
4. Open **OriginHooks** → **Features** tab → toggle what you need and tap any feature name to customize it.

## Credits

- **[OriginCTS](https://github.com/bonelag/origincts)** (bonelag), **NeOrigin** (nefanizzz), **DynamicAperture**, **MiCTS**, **FCMFix**, **FuckWB**, **Vivo Tool**, **Mooga**
- **[Miuix](https://github.com/compose-miuix-ui/miuix)** (YuKongA), **[DexKit](https://github.com/LuckyPray/DexKit)** (LuckyPray)

## Author & Contributors

- **Author**: Đoctor ([@The_Doctor_N](https://t.me/The_Doctor_N))
- **Co-developer**: Antigravity AI (Google DeepMind)
- **Repository**: [https://github.com/Doctor1911/OriginHooks](https://github.com/Doctor1911/OriginHooks)
