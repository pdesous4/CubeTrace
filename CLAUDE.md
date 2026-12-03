# CubeStats

Open-source (MIT) local-first desktop app for Rubik's cube solvers: a timer, csTimer/Twisty imports, and detailed stats and charts. The full plan and roadmap are in `docs/PLAN.md`.

## Stack
- Kotlin 2.5, Compose Multiplatform 1.13 (Desktop), Gradle 9.9 wrapper with a version catalog (`gradle/libs.versions.toml`).
- JDK: Temurin 25 via `jvmToolchain(25)`. The shell's default `java` may be a different JDK, so set `JAVA_HOME` to `C:\Program Files\Eclipse Adoptium\jdk-25.0.5.10002-hotspot` when running Gradle from a terminal.
- Modules:
  - `core`: pure Kotlin. Model, stats, importers, timer state machine. No Compose, SQL, file I/O, audio or Bluetooth. Package `io.github.pdesous4.cubestats.core`.
  - `desktop`: Compose Desktop app. Package `io.github.pdesous4.cubestats.desktop`.
- 100% local for now (no server). Keep it server-ready: UUID ids, `updated_at`, soft deletes, repositories, migrations.

## Commands
- `./gradlew test` runs the core tests.
- `./gradlew :desktop:run` launches the app.
- `./gradlew :desktop:packageMsi` builds the Windows installer.

## Domain rules (core)
- `Solve.timeMs` is the raw time WITHOUT the penalty. Effective = +2000 for +2, +Infinity for DNF.
- aoN trims ceil(5% of N) per side. More DNFs than the trim count makes it a DNF. mo3 is a plain mean; any DNF makes it a DNF.
- Rolling averages use a sorted sliding window (perf test: ao1000 over 50k solves in under 1 s).
- csTimer JSON: penalty 0 = OK, -1 = DNF, 2000·k = +2; timestamps are unix seconds; session names come from `properties.sessionData`, which may be a JSON string.
- Delimiter detection samples several lines (Twisty backups have a comma header and semicolon rows).
- The timer state machine takes event times in nanoseconds; inspection over 15 s is +2, over 17 s is DNF.

## Working with the user
- Ask about big decisions (platform, stack, scope) before building. Don't jump straight to code.
- Git is local only; the user pushes. Never add Co-Authored-By or other AI attribution to commits.
