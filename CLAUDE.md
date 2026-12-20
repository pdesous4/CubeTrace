# CubeTrace

Open-source (GPL-3.0) local-first desktop app for Rubik's cube solvers: a timer, csTimer/Twisty imports, and detailed stats and charts. The full plan and roadmap are in `docs/PLAN.md`.

## Stack
- Kotlin 2.5, Compose Multiplatform 1.13 (Desktop), Gradle 9.9 wrapper with a version catalog (`gradle/libs.versions.toml`).
- JDK: Temurin 25 via `jvmToolchain(25)`. The shell's default `java` may be a different JDK, so set `JAVA_HOME` to `C:\Program Files\Eclipse Adoptium\jdk-25.0.5.10002-hotspot` when running Gradle from a terminal.
- Modules:
  - `core`: pure Kotlin. Model, stats, importers, timer state machine. No Compose, SQL, file I/O, audio or Bluetooth. Package `io.github.pdesous4.cubetrace.core`.
  - `desktop`: Compose Desktop app. Package `io.github.pdesous4.cubetrace.desktop`. SQLDelight schema in `src/main/sqldelight` (v1 = the `.sq` files; later changes are numbered `.sqm` migrations). Repository interfaces live in `core/repo`, SQL implementations in `desktop/data`.
- Practice/comp modes: each solve has a `mode`; comp rules (no retry, delete only in the current round, forced inspection, ao5 rounds) live in `core/model/Comp.kt` (`ModeRules`).
- 100% local for now (no server). Keep it server-ready: UUID ids, `updated_at`, soft deletes, repositories, migrations.

## Commands
- `./gradlew test` runs the core and desktop (repository) tests.
- `./gradlew :desktop:run` launches the app. Data lives in `%APPDATA%\CubeTrace\cubetrace.db` (daily JSON backups in `backups\` next to it); pass `-Dcubetrace.dataDir=<dir>` (e.g. via `JAVA_TOOL_OPTIONS`) to use a throwaway folder.
- `./gradlew :desktop:packageMsi` builds the Windows installer (`-PappVersion=x.y.z` sets its version; default 0.1.0). Pushing a `v*` tag runs `.github/workflows/release.yml`, which builds it and publishes a GitHub release.
- The app icon is drawn in code (`desktop/ui/AppIcon.kt`); after changing it, re-render `desktop/icons/` with `./gradlew :desktop:test --tests "*IconTest" -Picons=desktop/icons`.
- `./gradlew :desktop:test --tests "*ScreenshotTest" -Pscreenshots=docs/screenshots` renders the README screenshots offscreen from the sample session (no window needed).

## Domain rules (core)
- `Solve.timeMs` is the raw time WITHOUT the penalty. Effective = +2000 for +2, +Infinity for DNF.
- Singles count truncated to 0.01 s (WCA 9f1, as csTimer does) via `Solve.countedMs(decimals)`; stored times stay exact to the ms, and averages round when shown. With the 0.001 s precision setting nothing is truncated.
- aoN trims ceil(5% of N) per side. More DNFs than the trim count makes it a DNF. mo3 is a plain mean; any DNF makes it a DNF.
- Rolling averages use a sorted sliding window (perf test: ao1000 over 50k solves in under 1 s).
- csTimer JSON: penalty 0 = OK, -1 = DNF, 2000·k = +2; timestamps are unix seconds; session names come from `properties.sessionData`, which may be a JSON string.
- Delimiter detection samples several lines (Twisty backups have a comma header and semicolon rows).
- Sessions have a category (`core/model/Category.kt`): `full` or training (built-in key or custom name). "All" stats pool sessions with the same event AND category, so training never mixes into full-solve stats. csTimer training scramble types (f2l, pll, zbll, ...) import as 3x3 in their category.
- The timer state machine takes event times in nanoseconds; inspection over 15 s is +2, over 17 s is DNF.
- Splits: a session's `phases` (empty = none) make the stop key record N-1 splits before stopping. `Split` i ends phase i, offset from the start; phase times come from the raw time (a +2 is in no phase). Per-phase stats (`core/stats/PhaseStats.kt`) match splits by position. csTimer stores multi-phase splits newest first after the total.
- Audio splits: a session's `splitInput` (KEY or SOUND; a clap, click or whistle all count). In an audio session the stop key only stops, and `core/audio` finds the splits in the solve's recording right after the stop (detectors are streaming, so live use can reuse them). The mic code lives in `desktop/audio` behind `SplitMic`, so tests use a fake.
- Split photos ("Verify splits"): `desktop/vision/CameraRecorder` (OpenCV via `org.bytedeco:opencv`, Windows natives) behind `SplitCamera`. Never persisted: off at launch and on session change; only the last solve's frames are kept, in memory.
- F2L trainer slots (`core/train/F2lSlot.kt`): each slot's case is the site's own setup for that slot (`F2L_SLOT_SETUPS`, from speedcube.quest's tabs; the FL and BR tabs are mirror cases, numbered by their tab label). Solve tags: `f2l:12` = FR (unchanged), `f2l:12@BL` otherwise; status and chosen alg are per slot, keyed like the tag (`CaseTag.stateKey`; `8.sqm` copied older per-case statuses to every slot). "Train in progress" drills only the case-slots with that status.

## Working with the user
- Ask about big decisions (platform, stack, scope) before building. Don't jump straight to code.
- Git is local only; the user pushes.
