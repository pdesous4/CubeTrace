<p align="center">
  <img src="docs/logo.png" width="280" alt="CubeTrace">
</p>

<p align="center">
  A Rubik's cube timer with detailed stats and charts. Bring your csTimer history; everything stays on your computer.
</p>

<p align="center">
  <a href="https://github.com/pdesous4/CubeTrace/releases/latest"><img src="https://img.shields.io/github/v/release/pdesous4/CubeTrace?label=download" alt="Latest release"></a>
  <a href="https://github.com/pdesous4/CubeTrace/actions/workflows/ci.yml"><img src="https://github.com/pdesous4/CubeTrace/actions/workflows/ci.yml/badge.svg" alt="CI"></a>
  <a href="LICENSE"><img src="https://img.shields.io/github/license/pdesous4/CubeTrace" alt="License: GPL-3.0"></a>
  <img src="https://img.shields.io/badge/platform-Windows-blue" alt="Platform: Windows">
</p>

![Progress chart](docs/screenshots/charts.png)

## Install

**Windows:** download `CubeTrace-x.y.z.msi` from the [latest release](https://github.com/pdesous4/CubeTrace/releases/latest) and run it.

- The installer isn't signed yet, so Windows SmartScreen may warn you. Choose **More info → Run anyway**.
- To update, download and run the newer `.msi`; it replaces the old version and keeps your solves.
- Your data lives in `%APPDATA%\CubeTrace` (with daily backups), separate from the app, so uninstalling doesn't delete it.

macOS and Linux builds are planned.

## What it does

**Time your solves**
- Hold-to-arm timer with WCA inspection (8 s and 12 s cues, automatic +2 and DNF)
- Official WCA scrambles for all 13 events, with a preview of the scrambled cube
- Practice and comp modes; comp gives you ao5 rounds with forced inspection and no retries
- Keyboard shortcuts for penalties, delete, undo and "retry this scramble"

**Split your solves into phases**
- CFOP, Roux, ZZ, BLD or your own phases: tap the stop key at each phase change
- See which phase is slowing you down, per-phase averages and a chart for each phase
- Or split hands-free: clap, click or whistle at each phase change and the mic finds the splits
- Check your splits against camera photos of the cube at each split (optional, never saved)
- Fix or add splits afterwards on a timeline

**Understand your progress**
- Single, mo3, ao5, ao12, ao50, ao100 and ao1000 (current and best), using WCA trimming and DNF rules
- Progress chart, histogram, PB history chart, phase chart, percentiles and sub-X counts
- Practice patterns: a calendar, streaks, and your mean by time of day and day of week, plus a daily journal
- Training sessions (F2L, PLL, ...) are kept separate from full-solve stats

**Drill cases**
- Cross, F2L (all four slots), OLL and PLL trainers with case diagrams and several algs per case
- Mark cases learned or in progress, then drill just those; weak cases come up more often

**Keep your history**
- Import csTimer exports (including multi-phase splits), Twisty Timer backups and generic CSV, with a preview and duplicate skipping
- Export to JSON or CSV at any time

**Planned:** smart cube splits and session comparison. See the [roadmap](docs/PLAN.md).

## Screenshots

| Stats | Phases |
|---|---|
| ![Stats](docs/screenshots/stats.png) | ![Phase chart](docs/screenshots/phases.png) |
| **Timer** | **Trainer** |
| ![Timer](docs/screenshots/timer.png) | ![Trainer](docs/screenshots/train.png) |
| **Patterns** | **Journal** |
| ![Practice patterns](docs/screenshots/patterns.png) | ![Journal](docs/screenshots/journal.png) |

*Screenshots use the built-in sample session (Settings → Sample data).*

## Development

Kotlin, Compose Multiplatform (Desktop) and SQLite (SQLDelight), in two Gradle modules:

| Module | What |
|---|---|
| `core` | Pure Kotlin: domain model, stats engine, importers, timer state machine. Unit-tested. |
| `desktop` | Compose Desktop app; charts are drawn by hand on Canvas. |

Requires JDK 25 (Temurin recommended). The Gradle wrapper downloads everything else.

```sh
./gradlew test                 # run the tests
./gradlew :desktop:run         # launch the app
./gradlew :desktop:packageMsi  # build the Windows installer
./gradlew :desktop:test --tests "*ScreenshotTest" -Pscreenshots=docs/screenshots  # re-render the screenshots
./gradlew :desktop:test --tests "*IconTest" -Picons=desktop/icons                 # re-render the app icon
```

Releases: push a tag like `v0.1.0` and GitHub Actions builds the installer and publishes it.

### How it's built

Most of v0.1 (the timer, stats and importers) was written with AI coding agents, on purpose: the main goal of CubeTrace is computer vision, and agents got the base app done fast. I made the architecture and stack decisions, set the rules (WCA stats, import formats, data model), and reviewed and tested the code. Commits are authored by me.

## Credits

The OLL, PLL and F2L algorithms in the trainer are from [speedcube.quest](https://speedcube.quest/), used with the site owner's written permission.

## License

[GPL-3.0](LICENSE). CubeTrace uses [TNoodle](https://github.com/thewca/tnoodle-lib) (GPL-3.0) for WCA scrambles.
