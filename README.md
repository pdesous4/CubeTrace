# CubeStats

A local-first desktop app for Rubik's cube solvers: time your solves, import your
csTimer history, and dig into detailed stats and charts. Everything stays on your
computer.

> **Status:** early development. The stats engine and importers work; the desktop UI is
> just getting started. See [`docs/PLAN.md`](docs/PLAN.md) for the roadmap.

## Features (planned)

- Timer with hold-to-arm, WCA inspection and cues
- WCA scrambles
- Single, mo3, ao5/12/50/100/1000 (current and best), with WCA trimming and DNF rules
- Progress chart, histogram, PB history, session comparison
- Import from csTimer (JSON and CSV), Twisty Timer and generic CSV
- Phase splits (manual, audio cues, smart cubes)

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
```

## License

[GPL-3.0](LICENSE). CubeStats uses [TNoodle](https://github.com/thewca/tnoodle-lib) (GPL-3.0) for WCA scrambles.
