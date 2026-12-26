# OriginHooks v3.5.0

> **[Tiếng Việt](README.md)** · **[English](README_EN.md)**

> ⚠️ **DISCLAIMER**
>
> This app modifies OriginOS system behavior via LSPosed. **Tested on iQOO Neo 10 Pro+ (OriginOS 6). Other devices, OriginOS 5, or OriginOS 7 may not work as expected. Please use at your own risk.**

**OriginHooks** is an all-in-one customization hub for **Vivo / iQOO phones running OriginOS 5 (Android 15), OriginOS 6 (Android 16), and OriginOS 7 (Android 17)**. It brings **56 core tweaks**, a **Theme Studio (Miuix & Material 3 Expressive)**, built-in extra hooks, and 6 TempRoot modules together with **12 UI languages** (**Vietnamese, English, Simplified Chinese, Traditional Chinese, Russian, Ukrainian, Indonesian, Thai, Spanish, Portuguese, Japanese, Korean**) and LSPosed Hot Reload support.

## Previews

<p align="center">
  <img src="screenshots/home.jpg" width="31%" alt="Home" />
  <img src="screenshots/features.jpg" width="31%" alt="Features" />
  <img src="screenshots/settings.jpg" width="31%" alt="Settings" />
</p>

## 56 Core Features

### Atomic Island (Dynamic Island)
| # | Feature | What it does | Support |
| :-: | :--- | :--- | :-: |
| 1 | **Atomic Island for All Apps** *(Fix)* | Bring notifications, 3rd-party music players, downloads, screen/voice recording (real-time Pause/Resume sync), VoIP calls, timers & 1-tap OTP copy to Atomic Island; **multi-app & multi-event round-robin switching (3+ apps)** via Side Bubble tap or **horizontal swipe right on the Main Pill**; **live swipe sensitivity (`50–200%`) and direct `DynamicCapsule` spring speed/bounce tuning**; per-app expandable big cards. | OS 5, 6 & 7 |
| 2 | **Island Edge Glow & Ambient Spotlight** *(New)* | Animated edge glow styles (Rainbow, Comet, Neon, Aurora, Music Beat...) and inner ambient effects (Aurora, Liquid Wave, Nebula, Stardust...) with expanded card support. | OS 5, 6 & 7 |
| 3 | **System Events on Island** *(New)* | Live Charging / FlashCharge ring, Bluetooth & TWS battery popups, 1-tap Flashlight off, and Mic/Camera privacy indicators on Atomic Island. | OS 5, 6 & 7 |
| 4 | **Karaoke Lyric Strip under Island** *(New)* | Album-colored translucent synchronized lyrics bar right below Atomic Island (Spotify, YouTube Music...) with dual-line preview and auto-hide in landscape / lockscreen. | OS 5, 6 & 7 |
| 5 | **Always-On Display (AOD) Music Cover** *(New)* | Extends AOD music artwork and track info display to third-party music players. | OS 5 & 6 |
| 6 | **LSPosed Island Alerts** | Display LSPosed module install/update notifications directly on Atomic Island (automatically yields while music is playing). | OS 5, 6 & 7 |
| 7 | **3D Music Cover Flip & Enhanced Music Island** | Smooth 3D album cover flip animation on track changes, real audio-reactive island waveform tuning, and enhanced play panel controls. | OS 5, 6 & 7 |

### UI & Notifications
| # | Feature | What it does | Support |
| :-: | :--- | :--- | :-: |
| 8 | **Hide Rotate Suggestion Button** *(New)* | Toggle Android/OriginOS's floating corner rotate-screen suggestion button directly at `DisplayRotation` (works on both gesture and 3-button nav, applies immediately). | OS 5 & 6 |
| 9 | **Chat Bubbles Control** *(Fix)* | Turn chat bubbles on/off globally or per app (`BUBBLE_PREFERENCE_ALL`); hide the shade bubble button for blocked apps; stop dismissed bubbles from auto-popping; in-screen master switch. | OS 5 & 6 |
| 10 | **System Font Manager** | Load custom `.ttf` / `.otf` / `.ttc` system fonts with automatic Vietnamese glyph patching (NFC/NFD diacritics & small-glyph fixes), weight/spacing tuning, and live in-app preview. | OS 5, 6 & 7 |
| 11 | **CRT Screen-Off Animation** *(Fix)* | Classic CRT television beam collapse animation when locking the screen, with customizable speed, beam color, and flash brightness. | OS 5, 6 & 7 |
| 12 | **Dual SIM Signal Stack** | Compact vertically stacked dual-SIM signal bars in the status bar with adjustable sizing and spacing. | OS 5, 6 & 7 |
| 13 | **Notification Gap Fix** | Eliminates excess blank gaps and alignment glitches in the status bar and notification shade. | OS 5, 6 & 7 |
| 14 | **Accurate App Icon Badges** | Show the real unread notification count on home screen app icons for all apps on both OriginOS 5 & 6. | OS 5 & 6 |
| 15 | **System Notification Filter** | Unlock hidden notification toggles for system apps and permanently silence annoying system alerts (Developer Mode, USB, VPN, DND...). | OS 5, 6 & 7 |
| 16 | **Floating Clipboard Preview** | Preview and quickly edit copied text with a clean overlay that stays readable in both Dark and Light mode. | OS 5 & 6 |
| 17 | **Wi-Fi & Mobile Data Usage** | View daily or monthly Wi-Fi and cellular data usage right inside Control Center. | OS 5 & 6 |
| 18 | **Per-App Heads-Up Blocker** | Stop selected apps from dropping floating banners over your screen while keeping call alerts intact. | OS 5 & 6 |
| 19 | **Compact Call Banner** | Turn incoming VoIP calls (Zalo, Messenger, Telegram...) into a compact top banner instead of taking over the screen. | OS 5, 6 & 7 |
| 20 | **Allow Screenshots & Recording** | Take screenshots and screen recordings inside apps that normally block them (`FLAG_SECURE`). | OS 5 & 6 |
| 21 | **Keep Show Touches** | Prevent S-capture screen recording from turning off touch indicators, with auto-enable on boot / soft reboot. | OS 5 & 6 |
| 22 | **Custom Touch Pointer (TouchDot)** | Replace the default touch circle with your own image or animated GIF (with automatic background removal). | OS 5 & 6 |
| 23 | **Keep Notifications on Lockscreen** | Keep unread notifications on the lock screen even after unlocking or pulling down the shade; optionally folded into Vivo's native "N notifications" pill. | OS 5 & 6 |
| 24 | **Custom Status Bar (2-Line, Marquee & Expand)** | Expand height separately for portrait & landscape, resize clock & icons, show **live decimal battery percent (`.xx%`)**, solar/Vietnamese lunar dates, clock seconds, battery temp/power (`W`/`mA`), **live FPS**, **CPU % / CPU GHz / GPU %**, per-metric refresh interval `0.5s–10.0s`, 60 FPS RGB wave, and scrolling Marquee strip. | OS 5, 6 & 7 |
| 25 | **Camera Flash Notification** | Blink the rear camera flash for incoming notifications from all or selected 3rd-party apps, with blink count, speed, screen-off-only, and DND options. | OS 5 & 6 |
| 26 | **Disable HDR / XDR Brightness Boost** | Stop the screen from suddenly blinding you on Ultra HDR photos or HDR videos while preserving outdoor HBM. | OS 5 & 6 |
| 27 | **Scramble Lockscreen PIN Pad** | Randomize `0–9` keypad digits on every unlock, with optional reshuffle on wrong PIN and `1–3s` periodic auto-shuffle. | OS 5 & 6 |

### Games (GameCube, ROG HUD & Screen-Off AFK)
| # | Feature | What it does | Support |
| :-: | :--- | :--- | :-: |
| 28 | **True Screen-Off Run (Extinguish)** *(New)* | Cuts OLED display power/backlight directly via `SurfaceControl` inside `system_server` for zero-Shizuku/zero-Accessibility AFK gaming; includes a native GameCube sidebar tile, Quick Settings tile, floating pill, touch lock, auto-wake timer, and accurate brightness restore. | OS 5, 6 & 7 |
| 29 | **ROG Real-Time Info (Game HUD)** *(Fix)* | ROG Phone-style live gaming overlay with **11 independent metric toggles**, zero root; integrated **ROG Info** tile inside GameCube with live GameCube Customize list sync fixed. | OS 5, 6 & 7 |
| 30 | **GameCube Unlock (Frame Interpolation & Super Resolution)** | Unlock Frame Interpolation (FI) and Super Resolution (SR) for all games directly inside stock GameCube without patched APKs. | OS 5, 6 & 7 |
| 31 | **GameCube Panel CPU/GPU Temps** | Show live CPU & GPU temperatures right inside the GameCube sidebar panel. | OS 5, 6 & 7 |
| 32 | **GameCube Extended Performance Stats** | Enable expanded live performance metrics inside the GameCube gaming sidebar. | OS 5, 6 & 7 |

### Gestures, Multitasking & AI
| # | Feature | What it does | Support |
| :-: | :--- | :--- | :-: |
| 33 | **Status Bar Double-Tap (Left / Right)** | Independent Left and Right double-tap zones on the status bar: lock screen, screenshot, screen record, flashlight, or launch any app / specific **Activity**. | OS 5 & 6 |
| 34 | **Circle to Search & Live Translate** *(Fix)* | Circle anything on screen to search or live-translate via nav-bar hold, corner swipe, or power button; improved power-key trigger & live translate reliability. | OS 5, 6 & 7 |
| 35 | **Small Window for All Apps & Games** | Open any app or game in a floating mini-window, even if not natively whitelisted. | OS 5 & 6 |
| 36 | **Multiple Floating Windows** | Run 2 to 10 floating windows simultaneously instead of being capped at 1–2. | OS 5 & 6 |
| 37 | **Hide from Recents & Protect from Kill All** | Keep selected apps running silently in the background while hidden from Recents and protected from "Clear All". | OS 5 & 6 |
| 38 | **Customize AI Button** | Remap the AI button to Notification History, quick settings, or any app / specific **Activity**. | OS 5 & 6 |
| 39 | **Origin Workbench** | Unlock the foldable-style multi-window workspace on bar phones, with Multi-Resume side apps and Top-Bottom layout lock. | OS 6 |

### Push Notifications, System & CN ROM Fixes
| # | Feature | What it does | Support |
| :-: | :--- | :--- | :-: |
| 40 | **Hide Active Device Admins (Per-App)** *(New)* | Hooks `DevicePolicyManagerService` directly inside `system_server` to report no active Device Admins or Profile/Device Owner (including Shelter Work Profile) to selected apps without adding them to LSPosed scope. | OS 5 & 6 |
| 41 | **Block Vivo OTA Updates** *(Fix)* | Stop automatic system update checks, downloads, and update nags with expanded update-service blocking. | OS 5 & 6 |
| 42 | **Power Menu Plus** | Add **Soft Reboot**, Recovery, Bootloader, and SystemUI Restart actions directly into the stock power menu. | OS 5, 6 & 7 |
| 43 | **OriginHooks Entry in System Settings** | Adds a quick **OriginHooks** entry right inside the stock OriginOS Settings home screen. | OS 5, 6 & 7 |
| 44 | **Unlock Safe Media Volume Limit** | Bypass the automatic headphone safe-volume warning and volume lowering prompt. | OS 5, 6 & 7 |
| 45 | **Clean Stock Package Installer** | Routes straight to the clean AOSP installer embedded in Vivo's `PackageInstaller` — skipping slow deep-security scan, unregistered-app warnings, and V-Appstore banners. | OS 5 & 6 |
| 46 | **Keep Accessibility Permanently On** | Prevent OriginOS from disabling Accessibility permissions when swiping apps away, auto-rebind killed services (~1.5s), and survive TempRoot → soft reboot. | OS 5 & 6 |
| 47 | **FCMFix — Reliable Push Alerts** | Deliver timely messages and calls from Messenger, Telegram, Zalo... with lower battery drain and intact Google Play Integrity. | OS 5 & 6 |
| 48 | **Lockscreen Password Timeout** | Customize the 3-day mandatory password prompt (`1–365` days) or allow fingerprint unlock after a soft reboot. | OS 5 & 6 |
| 49 | **Vivo Telemetry & Privacy Control** | Disable unwanted Vivo background telemetry services (`vivo.abe`...) and prevent auto re-enabling. | OS 5 & 6 |
| 50 | **Keep Background Network Alive** | Prevent OriginOS from cutting off background downloads or sync when the screen turns off. | OS 5 & 6 |
| 51 | **Unlock CN GMS** | Enable full Google Play Services support on Chinese OriginOS ROMs without a separate ZIP module. | OS 5 & 6 |
| 52 | **Unlock 3rd-Party Launchers** | Use Nova, Lawnchair, Niagara, or other custom launchers as default on CN ROMs. | OS 5 & 6 |
| 53 | **Block V-Appstore Redirects** | Open store links directly in Google Play and skip annoying CN ROM popups. | OS 5 & 6 |
| 54 | **Block Silent Auto-Reboot** | Prevent overnight or idle auto-reboots so you don't lose TempRoot sessions. | OS 5 & 6 |
| 55 | **Multi-App Audio Playback** | Play audio from multiple apps at the same time while still pausing cleanly for phone calls & alarms. | OS 5 & 6 |

### Charging & Battery Protection
| # | Feature | What it does | Support |
| :-: | :--- | :--- | :-: |
| 56 | **Auto Direct-Drive / Bypass Charging** | Hooks `BatteryService` inside `system_server`: automatic hardware bypass by target % or time schedules (**Direct Drive** `disable_charge=1` `~0mA` or **Input Suspend**); **linked directly to OriginOS's native Bypass Charge switch** in Quick Settings & GameCube with a configurable gaming target slider (`50%–80%`, default `60%`). | OS 5, 6 & 7 |

## UI Studio & App Extras

- **Theme Studio & Dual UI Style (Miuix / Material 3 Expressive) *(New)***:
  - Switch seamlessly between **stock Miuix** and **Material 3 Expressive** (SukiSU Nova inspired) across all 30+ settings sub-screens.
  - Custom image / live video wallpapers with an **interactive pan & pinch-zoom crop editor** (`100%–250%`, 3×3 grid), glass card opacity, frosted header pills, and readable text color override.
  - **Home Hero Card & Custom Stickers**: interactive hero framing, **one-tap sticker background removal + tap-to-erase interior pockets**, precise X/Y position sliders, and `.ohtheme` export/import.
  - Feature categories open cleanly collapsed by default with a 2-column grid toggle.
- **Settings → Debug & Diagnostics**: live health check of every enabled hook via **Live Probe** + **Auto Check-in** (zero root), optional **Root Deep Scan**, and **Class Reflection Inspector**; exports a single `.txt` report.
- **"Extras" Tab**: **Fake Permanent Root (KSU)** + **6 bundled TempRoot modules** (`VR.ko Killer`, `ViPER4Android RE AIDL Vivo Fix`, `ViPER4Android RE HIDL Vivo Fix v2.1.2`, `Charge Boost V2463A v3581`, `Thermal Killer v2.9.12-unlock`, `KernelSU AntiMagica Fix`).
- **Backup & Restore Configuration (JSON)**, **Per-App Display Scale (`75%–125%`)**, **Built-in GitHub Update Checker**, and **12 UI languages**.

## Quick Setup

1. Install the latest APK from **[Releases](https://github.com/Doctor1911/OriginHooks/releases)**.
2. Enable **OriginHooks** in **LSPosed** with its recommended scopes (also check `com.vivo.musicwidgetmix` for Music Island, `com.vivo.gamecube` for ROG HUD & GameCube, `com.android.packageinstaller` for Clean Stock Installer, `com.android.settings` for Settings Home Entry; **leave GMS unchecked** to keep Play Integrity).
3. Reboot (or **Soft Reboot**) once.
4. Open **OriginHooks** → **Features** tab → toggle what you need and tap any feature name to customize it.

## Credits

- **[OriginCTS](https://github.com/bonelag/origincts)** (bonelag) · **[NeOrigin](https://github.com/NeFaniZzz/NeOrigin)** (NeFaniZzz) · **[Extinguish](https://github.com/Moderpach/Extinguish)** (Moderpach) · **[ColorIsland](https://github.com/victhorcaius/ColorIsland)** (victhorcaius) · **DynamicAperture** · **MiCTS** · **FCMFix** · **FuckWB** · **Vivo Tool** · **Mooga**
- **[OriginHooks-Fork](https://github.com/Vaccinator424/OriginHooks-Fork)** (Vaccinator424) — Power Menu Plus, Dual SIM signal stack, 3D album flip, notification gap patch & LSPosed Island alerts
- **[SukiSU Nova](https://github.com/SukiSU-Nova/SukiSU-Nova)** (SukiSU-Nova) — Material 3 Expressive UI, Theme Studio, dynamic wallpaper & sticker inspiration
- **[@huyzxr](https://github.com/huyzxr/vivo-iqoo-thermal-killer)** — Thermal Killer `v2.9.12-unlock` improvements
- **[ViPERFX_RE](https://github.com/likelikeslike/ViPERFX_RE)** · **[Miuix](https://github.com/compose-miuix-ui/miuix)** (YuKongA) · **[DexKit](https://github.com/LuckyPray/DexKit)** (LuckyPray) · **Coil** · **libxposed API 102 (LSPosed)**

## Author & Contributors

- **Author**: Đoctor ([@The_Doctor_N](https://t.me/The_Doctor_N))
- **Co-developer**: Antigravity AI (Google DeepMind)
- **Repository**: [https://github.com/Doctor1911/OriginHooks](https://github.com/Doctor1911/OriginHooks)
