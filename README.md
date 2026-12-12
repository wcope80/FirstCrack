# First Crack

Coffee roasting software for tracking roast phases, plan comparison, and live ROR feedback.

![First Crack logo](artwork/icon.png)

## Overview

First Crack is a roast planning and tracking tool for coffee enthusiasts and professionals. Key capabilities:

- **Roast plans** with target temperature curve and ROR (Rate of Rise) targets
- **Live card** showing real-time status: On plan, Catching up, Running hot, Falling behind, and more
- **Roast level tracking** using Sweet Maria's scale (Cinnamon → City+ → Full City+ → etc.)
- **Phase-aware curve** (drying, Maillard, development) with exponent persistence
- **Unit support** Fahrenheit/Celsius with live conversion
- **Export** roast data as JSON
- **Detail chart** showing temperature and ROR over time

The app is rebranded from "RoastGuide" to "First Crack" with package `com.example.firstcrack`.

## Quick Start

### Build (Android Studio or CLI)

```bash
# From the project root
./gradlew assembleDebug        # Android Studio / CLI
./build_app.bat                # Windows batch (builds debug APK)
```

### Deploy to emulator (USB)

```bash
./deploy_emulator.bat          # Deploys to the first emulator device
./deploy_usb.bat               # Deploys via USB to a physical device
./deploy_wifi.bat              # Deploys over Wi‑Fi to an emulator/device
```

### Run tests

```bash
./run_tests.bat --no-pause     # Unit tests only (headless JVM)
```

### Start emulator

```bash
./start_emulator.bat           # Starts the default emulator instance
```

## Screens

| Screen | Description |
|---|---|
| **Main / Setup** | Set bean name, charge temperature, pre‑batch weight, target curve, and target ROR. Choose °F or °C. |
| **Roast** | Live roast view with timer, turning‑point entry, temperature graph, and the **Plan Tracking** card. |
| **Detail** | Post‑roast chart with ROR trend, phase shading, and per‑roast exponent. |
| **Export** | JSON export of the full roast session including readings and plan data. |

## Features (Implemented)

- **ROR‑first plan tracking**: ROR is the primary live signal; temperature provides context. The card answers "Is the roast on the planned ROR?" and "Is the gap closing?" using both signals.
- **Sweet Maria's roast scale**: Cinnamon, City, City+, Full City, Full City+, Vienna/Light French, Full French, Italian. Default: City+. Legacy aliases are normalized once by a Room migration (v7→v8) and then removed from runtime code.
- **3‑reading ROR smoothing**: The live card uses the slope across the last 3 temperature readings, falling back to the last interval when fewer readings exist.
- **Tolerance logic**: `ON_PLAN` requires both temperature and ROR within tolerance. ROR tolerance = `max(2°F/min, 15% of plan ROR)`. Trend threshold = `max(1°F/min, 3% of plan ROR)`.
- **Target curve exponent**: Persisted per‑roast (default 1.85). Phase 1 (target power curve) and Phase 2 (per‑roast exponent) are both saved.
- **Database migration v7→v8**: Rewrites old roast‑level values to the canonical Sweet Maria's scale. After migration the DB file is named `first_crack_db` (was `roast_guide_db`).
- **Chart axis labels**: Fractional tick spacings keep their decimals (1.5 stays 1.5, not rounded to 2). Whole‑number spacings render as integers.
- **Unit conversion**: Both °F and °C work throughout — ROR values, temperature gaps, and the live card all convert correctly.
- **Export to JSON**: Includes bean, dates, durations, targets, curve exponent, and all temperature readings with first‑crack flags.

## Known Issues (Fixed in this release)

1. **Chart x‑axis label rounding** — Labels now use `decimals` based on tick spacing: fractional spacings keep their precision (1.5→1.5, 2.5→2.5), whole‑number spacings render as integers. Added `ChartAxis.kt` + `ChartAxisTest.kt`.
2. **Legacy roast‑level aliases** — A one‑time Room migration (v7→v8) rewrites stored legacy values (`Light→Cinnamon`, `Medium→City+`, `Dark→Full City+`, etc.) to the canonical scale. Runtime `LEGACY_ALIASES` table removed; `RoastLevels.normalize()` now only handles current labels and blanks.
3. **Database filename** — Renamed from `roast_guide_db` to `first_crack_db`. Safe because the new `applicationId` starts with a fresh data directory.
4. **Celsius verification** — Manually tested on emulator: live card shows `ROR 175.0°C/min • Plan 23.2°C/min (+151.8)`, `Temp 12.5°C above plan`. Unit conversion works correctly.

## Roadmap (next steps)

- **Physical Pixel validation** — Install on a real device and run a full roast to confirm the ROR smoothing, tolerance logic, and live card status labels feel right in practice.
- **Expose ROR tolerance in Settings** — If the derived default (`max(2°F/min, 15% of plan ROR)`) feels too tight or loose, add a configurable override.
- **Card action hint** — Add a short suggestion such as "Reduce heat slightly" when the status is `RUNNING_HOT` or `FALLING_BEHIND`.
- **Detail chart ROR curve / trend marker** — Post‑roast view of the ROR trend line and where the actual roast falls relative to the plan.
- **README / docs** — This file; also expand `docs/plan-tracking-ror-first.md` with the full status‑model specification.

## License

MIT. See `LICENSE` for details.

## Contact

GitHub: https://github.com/wcope80/FirstCrack