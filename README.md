# CubeTrace

A local-first desktop app for Rubik's cube solvers: time your solves, import your
csTimer history, and dig into detailed stats and charts. Everything stays on your
computer.

> **Status:** early development. The timer, stats, progress chart, import/export and backups work.
> See [`docs/PLAN.md`](docs/PLAN.md) for the roadmap.

![Progress chart](docs/screenshots/charts.png)

| Stats | Solves | Timer |
|---|---|---|
| ![Stats](docs/screenshots/stats.png) | ![Solves](docs/screenshots/solves.png) | ![Timer](docs/screenshots/timer.png) |

*Screenshots use the built-in sample session (Settings → Sample data).*

## Features

- Timer with hold-to-arm, WCA inspection with 8 s/12 s cues, keyboard shortcuts for penalties, delete, undo and retry
- Official WCA scrambles for all 13 events (TNoodle) with a scramble preview
- Practice and comp modes: comp has forced inspection, no retries, deletes only within the current round, and ao5 rounds
- Stats: single, mo3, ao5/12/50/100/1000 (current and best) with WCA trimming and DNF rules, PB history
- Progress chart drawn by hand on Compose Canvas: singles, ao12 and ao100, outlier clipping, crosshair tooltip
- Phase splits: CFOP, Roux, ZZ, BLD or your own phases; tap the stop key at each phase change. Per-phase stats and chart, a timeline editor to fix or add splits, and csTimer multi-phase splits on import
- Solves table with search, penalty filter, sorting, editing and "retry this scramble"
- Import from csTimer (export file or CSV), Twisty Timer and generic CSV, with a preview and duplicate skipping
- Export to JSON (lossless, comp rounds included) and CSV; automatic daily backups; deleted sessions can be restored

**Planned:** histogram and session comparison, audio-cue and smart cube splits.

## Tech

Kotlin, Compose Multiplatform (Desktop), Gradle multi-module:

| Module | What |
|---|---|
| `core` | Pure Kotlin: domain model, stats engine, importers, timer state machine. Unit-tested. |
| `desktop` | Compose Desktop app. |

## Building

Requires JDK 25 (Temurin recommended). The Gradle wrapper downloads everything else.

```sh
./gradlew test               # run the core tests
./gradlew :desktop:run       # launch the app
./gradlew :desktop:packageMsi  # build a Windows installer
./gradlew :desktop:test --tests "*ScreenshotTest" -Pscreenshots=docs/screenshots  # re-render the screenshots
```

## License

[GPL-3.0](LICENSE). CubeTrace uses [TNoodle](https://github.com/thewca/tnoodle-lib) (GPL-3.0) for WCA scrambles.
