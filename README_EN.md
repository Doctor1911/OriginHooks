# OriginHooks v3.4.6

> **[Tiếng Việt](README.md)** · **[English](README_EN.md)**

> ⚠️ **DISCLAIMER**
>
> This app modifies OriginOS system behavior via LSPosed. **Tested on iQOO Neo 10 Pro+ (OriginOS 6). Other devices or OriginOS 5 may not work as expected. Please use at your own risk.**

**OriginHooks** is an all-in-one customization hub for **Vivo / iQOO phones running OriginOS 5 (Android 15) and OriginOS 6 (Android 16)**. It brings **37 core tweaks**, built-in extra hooks, and 6 TempRoot modules together in a clean Miuix interface with **12 languages** (**Vietnamese, English, Simplified Chinese, Traditional Chinese, Russian, Ukrainian, Indonesian, Thai, Spanish, Portuguese, Japanese, Korean**) and LSPosed Hot Reload support.

## Previews

<p align="center">
  <img src="screenshots/home.jpg" width="31%" alt="Home" />
  <img src="screenshots/features.jpg" width="31%" alt="Features" />
  <img src="screenshots/settings.jpg" width="31%" alt="Settings" />
</p>

## 37 Core Features

### UI, Atomic Island & Notifications
| # | Feature | What it does | Support |
| :-: | :--- | :--- | :-: |
| 1 | **Atomic Island for All Apps** *(Fix)* | Show notifications, 3rd-party music players (YouTube, Spotify, Metrolist...), downloads, calls, and timers on Atomic Island; fixes duplicate media notification cards on both OriginOS 5 & 6; 1-tap OTP copy; smooth OriginOS 7 spring animations. | OS 5 & 6 |
| 2 | **Chat Bubbles Control** | Turn chat bubbles on/off globally or per app; stop dismissed bubbles from popping back up; fix missing Heads-Up banners and status bar icons. | OS 5 & 6 |
| 3 | **Accurate App Icon Badges** | Show the real unread notification count on home screen app icons for all apps on both OriginOS 5 & 6. | OS 5 & 6 |
| 4 | **System Notification Filter** | Unlock hidden notification toggles for system apps and permanently silence annoying system alerts (Developer Mode, USB, VPN, DND...). | OS 5 & 6 |
| 5 | **Floating Clipboard Preview** | Preview and quickly edit copied text with a clean overlay that stays readable in both Dark and Light mode. | OS 5 & 6 |
| 6 | **Wi-Fi & Mobile Data Usage** | View daily or monthly Wi-Fi and cellular data usage right inside Control Center. | OS 5 & 6 |
| 7 | **Per-App Heads-Up Blocker** | Stop selected apps from dropping floating banners over your screen while keeping call alerts intact. | OS 5 & 6 |
| 8 | **Compact Call Banner** | Turn incoming VoIP calls (Zalo, Messenger, Telegram...) into a compact top banner instead of taking over the screen. | OS 5 & 6 |
| 9 | **Allow Screenshots & Recording** | Take screenshots and screen recordings inside apps that normally block them (`FLAG_SECURE`). | OS 5 & 6 |
| 10 | **Keep Show Touches** | Prevent S-capture screen recording from turning off touch indicators, with auto-enable on boot / soft reboot. | OS 5 & 6 |
| 11 | **Custom Touch Pointer (TouchDot)** | Replace the default touch circle with your own image or animated GIF (with automatic background removal). | OS 5 & 6 |
| 12 | **Keep Notifications on Lockscreen** | Keep unread notifications on the lock screen even after unlocking or pulling down the shade; optionally folded into Vivo's native "N notifications" pill. | OS 5 & 6 |
| 13 | **Custom Status Bar (2-Line, Marquee & Expand)** | Expand height separately for portrait & landscape, resize clock & icons, show **live decimal battery percent (`.xx%`)**, solar/Vietnamese lunar dates, clock seconds, battery temp/power (`W`/`mA`), **live FPS**, 60 FPS RGB text wave, and a **scrolling Marquee strip directly below the status bar** without expanding status bar height (configurable `5–150 dp/s` speed, independent RGB speed, LTR/RTL direction, auto-hide on lockscreen). | OS 5 & 6 |
| 14 | **Camera Flash Notification** | Blink the rear camera flash for incoming notifications from all or selected 3rd-party apps with blink count, speed, screen-off-only, and DND options. | OS 5 & 6 |
| 15 | **ROG Real-Time Info (Game HUD)** *(Fix)* | ROG Phone-style live gaming overlay with **11 independent metric toggles** (**FPS, CPU %, CPU GHz, GPU %, GPU MHz, CPU Temp, Battery Temp, Battery %, Battery Power/mA, RAM, Live Clock**), fixed live FPS readout on OriginOS 6, zero root; integrated **ROG Info** tile inside GameCube. | OS 5 & 6 |
| 16 | **Disable HDR / XDR Brightness Boost** | Stop the screen from suddenly blinding you on Ultra HDR photos or HDR videos (TikTok, Facebook, YouTube, Gallery...) while preserving outdoor HBM. | OS 5 & 6 |
| 17 | **Scramble Lockscreen PIN Pad** | Randomize `0–9` keypad digits on every unlock, with optional reshuffle on wrong PIN and `1–3s` periodic auto-shuffle. | OS 5 & 6 |

### Gestures, Multitasking & AI
| # | Feature | What it does | Support |
| :-: | :--- | :--- | :-: |
| 18 | **Status Bar Double-Tap (Left / Right)** *(New)* | Independent Left and Right double-tap zones on the status bar: lock screen, screenshot, screen record, flashlight, or launch any app / specific **Activity**; works seamlessly even while Atomic Island is showing music. | OS 5 & 6 |
| 19 | **Circle to Search & Live Translate** | Circle anything on screen to search or live-translate via nav-bar hold, corner swipe, or power button. | OS 5 & 6 |
| 20 | **Small Window for All Apps & Games** | Open any app or game in a floating mini-window, even if not natively whitelisted. | OS 5 & 6 |
| 21 | **Multiple Floating Windows** | Run 2 to 10 floating windows simultaneously instead of being capped at 1–2. | OS 5 & 6 |
| 22 | **Hide from Recents & Protect from Kill All** | Keep selected apps running silently in the background while hidden from Recents and protected from "Clear All". | OS 5 & 6 |
| 23 | **Customize AI Button** | Remap the AI button to Notification History, quick settings, or any app / specific **Activity**. | OS 5 & 6 |
| 24 | **Origin Workbench** | Unlock the foldable-style multi-window workspace on bar phones, with Multi-Resume side apps and Top-Bottom layout lock. | OS 6 |

### Push Notifications, Security & CN ROM Fixes
| # | Feature | What it does | Support |
| :-: | :--- | :--- | :-: |
| 25 | **Clean Stock Package Installer** *(New)* | Routes straight to the clean AOSP installer embedded in Vivo's `PackageInstaller` — skipping slow deep-security scan, unregistered-app warnings, Super Guard upsell popups, and V-Appstore banners. | OS 5 & 6 |
| 26 | **Keep Accessibility Permanently On** *(Fix)* | Prevent OriginOS from disabling Accessibility permissions when swiping apps away, auto-rebind killed services (~1.5s), and survive TempRoot → soft reboot. | OS 5 & 6 |
| 27 | **FCMFix — Reliable Push Alerts** | Deliver timely messages and calls from Messenger, Telegram, Zalo... with lower battery drain and intact Google Play Integrity. | OS 5 & 6 |
| 28 | **Lockscreen Password Timeout** | Customize the 3-day mandatory password prompt (`1–365` days) or allow fingerprint unlock after a soft reboot. | OS 5 & 6 |
| 29 | **Vivo Telemetry & Privacy Control** | Disable unwanted Vivo background telemetry services (`vivo.abe`...) and prevent auto re-enabling. | OS 5 & 6 |
| 30 | **Keep Background Network Alive** | Prevent OriginOS from cutting off background downloads or sync when the screen turns off. | OS 5 & 6 |
| 31 | **Unlock CN GMS** | Enable full Google Play Services support on Chinese OriginOS ROMs without a separate ZIP module. | OS 5 & 6 |
| 32 | **Block Vivo OTA Updates** | Stop automatic system update checks, downloads, and update nags. | OS 5 & 6 |
| 33 | **Unlock 3rd-Party Launchers** | Use Nova, Lawnchair, Niagara, or other custom launchers as default on CN ROMs. | OS 5 & 6 |
| 34 | **Block V-Appstore Redirects** | Open store links directly in Google Play and skip annoying CN ROM popups. | OS 5 & 6 |
| 35 | **Block Silent Auto-Reboot** | Prevent overnight or idle auto-reboots so you don't lose TempRoot sessions. | OS 5 & 6 |
| 36 | **Multi-App Audio Playback** | Play audio from multiple apps at the same time while still pausing cleanly for phone calls & alarms. | OS 5 & 6 |

### Charging & Battery Protection
| # | Feature | What it does | Support |
| :-: | :--- | :--- | :-: |
| 37 | **Auto Direct-Drive / Bypass Charging** *(Fix)* | Hooks `BatteryService` inside `system_server`: automatic hardware bypass by target % or time schedules (**Direct Drive** `disable_charge=1` `~0mA` or **Input Suspend**); **linked directly to OriginOS's native Bypass Charge switch** in Quick Settings & GameCube with a configurable gaming target slider (`50%–80%`, default `60%`). | OS 5 & 6 |

## App Extras

- **Settings → Debug & Diagnostics *(New)***: live health check of every enabled hook via **Live Probe** + **Auto Check-in** (zero root), per-method execution **`hits`** counter, optional **Root Deep Scan** (`logcat`, LSPosed log, live PIDs, KSU/Magisk modules), and **Class Reflection Inspector** for cross-ROM / OS 5 debugging; exports a single `.txt` report ready to share directly to Telegram `@The_Doctor_N` or GitHub Issues.
- **"Extras" Tab (Built-in Extra Hooks, Companion APKs & TempRoot Modules)**:
  - **Built-in Extra Hook — Fake Permanent Root (KSU)** *(New)*: cosmetic Home UI spoof hiding *Jailbreak Mode* & *Custom* badges in KernelSU-family managers (`FinaSU`, `KernelSU`, `KSUNext`, `SukiSU-Ultra`, `BakaSU`, `YukiSU`, `RKSU`, `MKSU`, `WildKSU`...) while preserving Soft Reboot and locked-bootloader flash warnings.
  - **6 bundled TempRoot modules** (`VR.ko Killer`, `ViPER4Android RE AIDL Vivo Fix`, `ViPER4Android RE HIDL Vivo Fix v2.1.2` *(New)*, `Charge Boost V2463A v3581` consolidated into one directory, `Thermal Killer v2.9.6-unlock` enhanced with `@huyzxr`, `KernelSU AntiMagica Fix`) + **GameCube Unlock** download.
- **Backup & Restore Configuration (JSON)**, **Per-App Display Scale (`75%–125%`)**, **Built-in GitHub Update Checker**, and **12 UI languages**.

## Quick Setup

1. Install the latest APK from **[Releases](https://github.com/Doctor1911/OriginHooks/releases)**.
2. Enable **OriginHooks** in **LSPosed** with its recommended scopes (also check `com.vivo.musicwidgetmix` for Music Island, `com.vivo.gamecube` for ROG HUD, `com.android.packageinstaller` for Clean Stock Installer; **leave GMS unchecked** to keep Play Integrity).
3. Reboot (or **Soft Reboot**) once.
4. Open **OriginHooks** → **Features** tab → toggle what you need and tap any feature name to customize it.

## Credits

- **[OriginCTS](https://github.com/bonelag/origincts)** (bonelag) · **NeOrigin** (nefanizzz) · **DynamicAperture** · **MiCTS** · **FCMFix** · **FuckWB** · **Vivo Tool** · **Mooga**
- **[@huyzxr](https://github.com/huyzxr/vivo-iqoo-thermal-killer)** — Thermal Killer `v2.9.6-unlock` improvements
- **[ViPERFX_RE](https://github.com/likelikeslike/ViPERFX_RE)** · **[Miuix](https://github.com/compose-miuix-ui/miuix)** (YuKongA) · **[DexKit](https://github.com/LuckyPray/DexKit)** (LuckyPray)

## Author & Contributors

- **Author**: Đoctor ([@The_Doctor_N](https://t.me/The_Doctor_N))
- **Co-developer**: Antigravity AI (Google DeepMind)
- **Repository**: [https://github.com/Doctor1911/OriginHooks](https://github.com/Doctor1911/OriginHooks)
