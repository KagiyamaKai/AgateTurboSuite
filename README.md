# Agate Turbo Suite (`v1.0.0`)

Lightweight, zero-dependency Java Android gaming suite (`com.agateturbo.app`) combining a minimalist floating **Game Turbo sidebar**, **ProcessGuard** smart RAM manager, portable JSON tuning profiles, **Body / Chip** temperature sensors, and **OLED display fixes** for rooted Android devices (built and tested on Xiaomi 11T `agate`/`amber`, MT6893).

## Features
- **Home** — Live telemetry (`BODY` / `CPU` | `120 Hz / FPS` | `BATTERY` / `AP / GPU`) with `tnum` tabular numerals, `Stock | Balanced | Gaming` segmented rail, Start/Preview Sidebar, and Smart Boost
- **Games** — Game Library + tall portrait freeform Floating Quick-Apps inside landscape games
- **Guard** — Integrated ProcessGuard (`RAM / Swap` bars, `Clean RAM`, `Hogs | Running | Shielded`, per-app `Shield` & `Stop`)
- **Profiles** — Built-in + portable `agate-turbo/v1` JSON Import/Export (missing sysfs nodes are skipped safely on other devices)
- **Fixes** — Game-only edge bar toggle, Home shortcut pin, **Body (Game Turbo) | Chip (Raw Die)** sensor toggle, **°C | °F** unit switch, Vibrant Wide-Gamut (`crc=0, pq=1`), Cool Default (`-9923329`), Saturation Boost, and boot persistence
- **Quick Settings Tile** — **Turbo Boost** (`ClearRamTileService`)
- **Floating Sidebar** — Matte OLED obsidian swipe-in panel (`L/R` flip, 120 Hz animations, finger-tracking swipe-to-dismiss, collapsible `More` drawer, `HUD`, `Aim` crosshair, `120Hz`, `DND`)

## Structure
- `app/` — Zero-dependency pure Java Android app (`minSdk 29`, `targetSdk 34`) with centralized `UiTokens.java` OLED design system
- `module/` — Companion `agate_gpu_smooth` KernelSU-Next module (`v1.0.0`: `service.sh`, `module.prop`, `webroot/index.html`)
- `releases/Agate_GPU_Smoothness_v1.0.0.zip` — Ready-to-flash KernelSU-Next / Magisk module zip (`v1.0.0`)
- `profiles/` — Starter portable profile (`agate_mt6893_mlbb.json`)
- `design-baseline.json` — `mobile-design-review` audit & score baseline (`Design Score: A-`, `AI Slop Score: A`)

## Notes
- Core Android, Launcher, Games, and Floating Apps are automatically protected during Smart Boost / Clean RAM.
- All hardware thermal and battery limiters stay intact.
- Switching performance profiles never overrides your display color settings.
- Signing keystores (`*.jks`) and compiled APKs (`build/`) are excluded via `.gitignore`.
