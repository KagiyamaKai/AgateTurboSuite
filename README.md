# Agate Turbo Suite (`v1.0.0`)

> **Xiaomi 11T Only (`agate` / `amber`, MT6893).**
> Built and tested specifically for the **Xiaomi 11T** (MediaTek Dimensity 1200, Mali-G77 MC9, KernelSU-Next). Do **not** flash the companion module on other devices.

Lightweight, zero-dependency Java Android gaming suite (`com.kagiyama.gameTurbo`) combining a minimalist floating **Game Turbo sidebar**, **ProcessGuard** smart RAM manager, portable JSON tuning profiles, **Body / Chip** temperature sensors, and **OLED display fixes**.

## Downloads (`v1.0.0`)
| Asset | Description |
|---|---|
| [`releases/AgateTurboSuite-v1.0.0.apk`](releases/AgateTurboSuite-v1.0.0.apk) | Signed app APK (`com.kagiyama.gameTurbo`, `v1.0.0`, `minSdk 29`, `targetSdk 34`) |
| [`releases/Agate_GPU_Smoothness_v1.0.0.zip`](releases/Agate_GPU_Smoothness_v1.0.0.zip) | Flashable KernelSU-Next / Magisk companion module (`agate_gpu_smooth`, `v1.0.0`) |

## Screenshots

| Home | Floating Sidebar |
| :---: | :---: |
| <img src="screenshots/home.png" width="260" alt="Home screen" /> | <img src="screenshots/sidebar.png" width="260" alt="Floating sidebar" /> |

| Guard (ProcessGuard) | Fixes (Sensors & Support) |
| :---: | :---: |
| <img src="screenshots/guard.png" width="260" alt="Guard tab" /> | <img src="screenshots/fixes.png" width="260" alt="Fixes tab" /> |

| Companion Module WebUI (`agate_gpu_smooth`) |
| :---: |
| <img src="screenshots/webui.png" width="280" alt="Module WebUI" /> |

## Features
- **Home** — Live telemetry (`BODY` / `CPU` | `120 Hz / FPS` | `BATTERY` / `AP / GPU`) with `tnum` tabular numerals, `Stock | Balanced | Gaming` segmented rail, Start/Preview Sidebar, and Smart Boost
- **Games** — Game Library + tall portrait freeform Floating Quick-Apps inside landscape games
- **Guard** — Integrated ProcessGuard (`RAM / Swap` bars, `Clean RAM`, `Hogs | Running | Shielded`, per-app `Shield` & `Stop`)
- **Profiles** — Built-in + portable `agate-turbo/v1` JSON Import/Export
- **Fixes** — Game-only edge bar toggle, Home shortcut pin, **Body (Game Turbo) | Chip (Raw Die)** sensor toggle, **°C | °F** unit switch, Vibrant Wide-Gamut (`crc=0, pq=1`), Cool Default (`-9923329`), Saturation Boost, and boot persistence
- **Quick Settings Tile** — **Turbo Boost** (`ClearRamTileService`)
- **Floating Sidebar** — Matte OLED obsidian swipe-in panel (`L/R` flip, 120 Hz animations, finger-tracking swipe-to-dismiss, collapsible `More` drawer, `HUD`, `Aim` crosshair, `120Hz`, `DND`)

## Compatibility
- **Device:** **Xiaomi 11T ONLY** (`agate` / `amber`, MediaTek Dimensity 1200 `MT6893`, Mali-G77 MC9)
- **Root:** KernelSU / KernelSU-Next (grant Superuser to `com.kagiyama.gameTurbo`)
- **Permission:** Display over other apps (`SYSTEM_ALERT_WINDOW`) for the floating sidebar

## Structure
- `app/` — Zero-dependency pure Java Android app with centralized `UiTokens.java` OLED design system
- `module/` — Companion `agate_gpu_smooth` module source (`v1.0.0`: `service.sh`, `module.prop`, `webroot/index.html`)
- `releases/` — Ready-to-install `AgateTurboSuite-v1.0.0.apk` and flashable `Agate_GPU_Smoothness_v1.0.0.zip`
- `screenshots/` — Live `v1.0.0` captures on Xiaomi 11T (`amber`)
- `profiles/` — Starter profile (`agate_mt6893_mlbb.json`)
- `design-baseline.json` — `mobile-design-review` audit & score baseline (`Design Score: A-`, `AI Slop Score: A`)

## Support
Built by **[@kagiyama](https://github.com/KagiyamaKai)**

[![Support me on Ko-fi](https://ko-fi.com/img/githubbutton_sm.svg)](https://ko-fi.com/kagiyama)

If this saved you time or smoothed out your games on Xiaomi 11T, consider supporting development at [ko-fi.com/kagiyama](https://ko-fi.com/kagiyama).

## Notes
- Core Android, Launcher, Games, and Floating Apps are automatically protected during Smart Boost / Clean RAM.
- All hardware thermal and battery limiters stay intact.
- Switching performance profiles never overrides your display color settings.
- Private signing keystores (`*.jks`) and temporary build directories (`build/`) are excluded via `.gitignore`.
