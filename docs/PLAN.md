# CubeTrace: Project Plan

> **Status:** Phases 0, 2, 3 (⭐ resume milestone), 4 and 4b done, Phase 5 manual splits and correction UI done (audio next), Phase 6 release pipeline ready (first tag pending), Phase 1 core port done; spikes deferred (2026-12-03). Nothing here is final. Open decisions are listed in [§12](#12-open-decisions).

---

## 1. Goals and non-goals

### Goals
- A **local-first desktop app** for timing Rubik's cube solves and analysing them in depth: stats, charts, splits and 3D playback.
- **Personal tool first.** Patrick is the main user, and it may be shared with the Western Rubik's cube club.
- **Resume value.** It's a real Kotlin/JVM project with interesting engineering: an on-device audio pipeline, BLE protocol decoding, a hand-written 3D renderer and charts.
- **Open source (GPL-3.0).** Switched from MIT on 2026-12-03 so the app can use TNoodle (official WCA scrambler) and learn from csTimer, both GPL-3.0.

### Non-goals (for now)
- No server, accounts, sync, multiplayer or community features. They're tracked in [§11](#11-later--backlog) and kept possible by the [server-ready rules](#43-server-ready-rules).
- No mobile app or PWA.
- No macOS or Linux builds until someone asks. The code stays cross-platform; only the installers are per-OS.

---

## 2. Tech stack

| Concern | Choice | Notes |
|---|---|---|
| Language | **Kotlin** (JVM) | |
| JDK | **Temurin 25 LTS** | Newest LTS. Fall back to Temurin 21 LTS if any tool in the chain doesn't support 25 yet |
| Build | Gradle (Kotlin DSL) + version catalog | Use the Gradle wrapper; no global Gradle install needed |
| UI | **Compose Multiplatform (Desktop)** | Material 3, dark and light themes |
| Concurrency | kotlinx.coroutines | Timer ticks, audio pipeline, BLE events |
| Serialization | kotlinx.serialization | csTimer JSON, export, settings, BLE helper IPC |
| Storage | SQLite via **SQLDelight** | Type-safe SQL and migrations |
| Scrambles | **TNoodle** (official WCA scrambler, Java) | Verify Maven coordinates and license when adding it |
| Speech keywords | **Vosk** (offline, Java bindings) | Grammar-restricted to the user's keywords |
| Voice activity detection | **Silero VAD** via ONNX Runtime (Java) | Rejects cube clack noise |
| Audio I/O | `javax.sound.sampled` | Mic capture, cue beeps, Stackmat line-in |
| BLE (smart cubes) | **C# helper process** (.NET, Windows Bluetooth API) over stdin/stdout | Decided after the spike; SimpleBLE as fallback |
| Charts and 3D | Hand-drawn on **Compose Canvas** | No chart or 3D library, on purpose |
| Camera / vision (stretch, Phase 9) | **OpenCV + FFmpeg via JavaCV** (Bytedeco) | Capture, image processing, clip recording. Depend on per-OS native artifacts only (~100 MB, not the ~1 GB all-platform bundle) |
| Vision model (stretch, tier 3 only) | Train in **Python/PyTorch**, run with **ONNX Runtime (Java)** | Python is never shipped in the app |
| Tests | kotlin.test + JUnit 5 | |
| CI/CD | GitHub Actions | Build and test on push; `.msi` built on `v*` tag |

All versions are pinned to the latest stable release when the project is scaffolded.

---

## 3. Architecture

```
┌──────────────────────────── desktop (Compose app) ────────────────────────────┐
│  ui/        screens, components, charts (Canvas), render3d (Canvas)          │
│  timer/     TimerStateMachine wiring, key handling, inspection cues          │
│  audio/     mic capture, ring buffer, VAD, Vosk, onset detection, Stackmat   │
│  bluetooth/ SmartCubeTransport impl → spawns ble-helper.exe                  │
│  vision/    (Phase 9) camera capture, sticker detection, clip recording      │
│  data/      SQLDelight DB, repositories, migrations, settings                │
└───────────────────────────────┬──────────────────────────────────────────────┘
                                │ depends on
┌───────────────────────────────▼──────────── core (pure Kotlin/JVM) ───────────┐
│  model/     Solve, Session, Split, Penalty, Event, Cube, MoveStream          │
│  time/      parse/format "1:02.34", "DNF(12.34)"                             │
│  stats/     trimmed averages, rolling sorted window, summary, PBs, sub-X    │
│  parse/     csTimer JSON/CSV, Twisty Timer, generic CSV                      │
│  export/    CSV / JSON writers                                               │
│  scramble/  TNoodle wrapper                                                  │
│  cube/      cube state, move notation, CFOP phase detector, reconstruction   │
│  smartcube/ protocol decoders (bytes → moves), per brand                     │
│  vision/    (Phase 9) colour classification, faces → cube state (RGB in)     │
│  math/      Vec3, Mat3, Quaternion (used by render3d and gyro)               │
│  timer/     TimerStateMachine (pure, uses an injected clock)                 │
└──────────────────────────────────────────────────────────────────────────────┘

native/ble-helper/   C# console app (Windows Bluetooth API) ⇄ JSON lines over stdio
```

**Rules**
- `core` has **no** Compose, SQL, file I/O, audio or Bluetooth. It's pure logic with injected clocks, so it can be tested and reused by a future server.
- The UI never touches SQL directly. It goes through repository interfaces (`SolveRepository`, `SessionRepository`, `SettingsRepository`).
- Hardware (mic, BLE, Stackmat) sits behind interfaces with fake implementations for tests and demos.

---

## 4. Data model

### 4.1 Tables (SQLite)

| Table | Key columns |
|---|---|
| `session` | `id` UUID, `name`, `event` (333, 222, …), `category` (`full` or a training category; added in `1.sqm`), `phases` (JSON array of phase names, empty = no splits; added in `3.sqm`), `sort_order`, timestamps |
| `solve` | `id` UUID, `session_id`, `time_ms` (raw, **without** penalty), `penalty` (OK / PLUS2 / DNF), `scramble`, `event`, `mode` (PRACTICE / COMP), `round_id?` (comp only), `cube_id?`, `comment?`, `solved_at` (epoch ms UTC), `retry_of?` (solve id, practice only), `source` (timer / import / smartcube), `import_key?` (dedupe), timestamps |
| `comp_round` | `id` UUID, `session_id`, `event`, `started_at`, `completed_at?` (set when the 5th solve lands), `abandoned_at?`, timestamps. A round's solves are the `solve` rows with its `round_id`, in `solved_at` order |
| `split` | `id`, `solve_id`, `phase` (cross / f2l / oll / pll / custom label), `offset_ms`, `source` (manual / audio / smartcube / camera), `edited` bool |
| `solve_moves` | `solve_id`, `encoding_version`, `data` BLOB (compact move + ms offset stream, optional gyro quaternions) |
| `cube` | `id` UUID, `name`, `puzzle`, `notes`, `retired` bool, timestamps |
| `setting` | `key`, `value` (JSON) |
| `goal` | `id`, `metric` (e.g. ao100), `target_ms`, `deadline?`, `session_id?` / `event?` (not in v1: added later as the first migration) |

Every table except `setting` has `created_at`, `updated_at` and `deleted_at`.

### 4.2 Rules
- **Store raw solves only; never store averages.** Compute stats from the data each time, with caching in memory.
- Effective time = `time_ms + 2000` if +2. DNF = +∞.
- Retries are always stored. Whether they count is a stats-time filter (see the retry feature).
- Soft delete: setting `deleted_at` lets undo work by clearing it.

### 4.3 Server-ready rules
- Use UUIDs, never auto-increment IDs.
- `updated_at` on every write; `deleted_at` instead of DELETE.
- Use schema migrations (`.sqm` files) from v1.
- All times are UTC epoch ms.

---

## 5. Feature specs

### 5.1 Timer
**State machine** (in `core/timer`, tested with a fake clock):
```
Idle ─press─▶ Holding ─(held ≥ armDelay)─▶ Armed(green) ─release─▶ [Inspection] ─press/release─▶ Running ─any key─▶ Stopped ─▶ Idle
              └─release early─▶ Idle
```
- Arm delay is configurable from 0.30 to 0.55 s (default 0.30). The timer turns red while holding and green when armed.
- Timing uses `System.nanoTime()`, captured in the key event handler and not on the next frame.
- **Inspection** (optional): 15 s countdown, with a cue (beep plus flash) at 8 s and 12 s. Stopping between 15 and 17 s gives an automatic +2; over 17 s gives an automatic DNF.
- **Distraction-free mode:** hide the running time and dim the UI.
- Display precision: 0.01 s (setting for 0.001).
- After a solve, keyboard shortcuts for OK / +2 / DNF / delete / comment / retry.

### 5.2 Scrambles
- TNoodle generates them; the next scramble is pre-generated in the background so it's ready instantly.
- 3x3 for the MVP, then the other WCA events (2x2–7x7, Pyraminx, Skewb, Megaminx, Square-1, Clock). OH and BLD reuse 3x3 scrambles with their own session event.
- Preview: TNoodle's 2D net first, then the 3D renderer for NxN.
- The scramble is saved with every solve.

### 5.3 Practice and comp modes (decided 2026-12-03)
- **Mode is a tag on each solve** (`solve.mode`). A toggle on the timer screen switches between Practice and Comp at any time, inside the same session. Imported solves are Practice.
- **Stats are split by mode:** the stats and charts screens show Practice or Comp (a mode selector), never the two mixed.
- **Practice mode:** everything is allowed: retries, deleting, inspection per the user's setting.
- **Comp mode** rules:
  - **No retries.** The Retry button and hotkey are hidden.
  - **Deleting only in the current round** (changed 2026-12-08, after a mis-start in a real comp-mode round). A comp solve can be deleted while its round is the session's newest round and not abandoned, even if that solve just finished it. Deleting reopens the round, and the next comp solve fills the gap. Once the next round starts, earlier rounds are locked. +2 / DNF can still be set, as in a real comp.
  - **Inspection always on** (15 s, auto +2 over 15 s, DNF over 17 s), ignoring the practice setting.
  - **Rounds of 5:** comp solves are grouped into WCA-style ao5 rounds (`comp_round`). The screen shows "Solve 3/5" and the round's ao5 when it completes. A round left unfinished (switch to practice, close the app) stays open and resumes when you come back to comp mode; it can also be abandoned explicitly, which keeps the solves but gives the round no result.
  - **Distraction-free timer:** optional setting for comp mode (hide the running time), default off.
- **Comp stats:** round history (each round's ao5 and its 5 times with best/worst bracketed), best round, mean of the last N rounds, plus the usual single / mean / sub-X over comp solves.

### 5.4 Retry scramble (practice only)
- A **Retry** button and hotkey after a solve make the next attempt use the same scramble.
- **"Retry this scramble"** is also available on any old practice solve in the solves list.
- The retry is saved with `retry_of` pointing at the original solve.
- Setting **"Include retries in stats"**, default **off** (retries are saved but excluded from stats).
- In the solve list, retries show with a ↻ marker.

### 5.5 Sessions and solve management
- Create, rename, reorder and delete sessions. Each session has an event. Each session also has a category: `Full solve` or training (Cross, Cross+F2L, F2L, Last slot, Last layer, OLL, PLL, BLD memo/execution, or a custom name). **F2L means the four pairs only** (the cross is not timed), matching csTimer's F2L training scrambles and CFOP splits; Cross+F2L (start to end of F2L) is its own category. Stats screens can show the session alone or "All <event>", which combines every session with the same event and category, so training times never count toward full-solve stats. The timer always records into the current session.
- Edit a solve's penalty, comment and cube after the fact.
- Delete with undo (soft delete); "delete last solve" hotkey.
- Gear: tag solves with the cube used, with a default cube per session.

### 5.6 Statistics (`core/stats`)
- Single, mo3, ao5, ao12, ao50, ao100, ao1000 (current and best).
- WCA trimming: drop ceil(5%) per side; more DNFs than the trim count makes the average a DNF. mo3 is DNF if any solve is DNF.
- Rolling averages use a sorted sliding window (binary-search insert/remove).
- Summary: count, DNFs, +2s, best/worst single, mean, sample std dev, total time.
- Sub-X %: share of solves under a threshold (user-defined thresholds).
- PB progression for single and each average.
- Filters: mode (practice / comp, always one), date range, session, event, cube, time of day, retries included or excluded.
- Cube comparison: the same stats for each cube side by side.
- Goals: target metric and deadline, with a progress bar and a projection from the trend.

### 5.7 Charts (Canvas)
Style rules from the design notes:
- Series colors: blue `#257de0` / `#338ced` and orange `#f47230` / `#e76624` (light / dark).
- 2px lines; bars at most 24px wide with a 4px rounded top and 2px gaps.
- Thin gridlines, text in text colors, never a dual axis.
- The legend is always shown, with a crosshair tooltip.

| Chart | Details |
|---|---|
| Progress | Gray dots for singles, ao12 (blue) and ao100 (orange) lines, y-axis clipped at Q3 + 3·IQR, zoom/pan |
| Histogram | Nice bin widths (0.5 s / 1 s / 2 s…), mean and median markers |
| PB history | Step chart of when each PB fell |
| Per-phase | Stacked bars or lines of cross/F2L/OLL/PLL time over time |
| Session/cube compare | Small multiples, never overlaid on a dual axis |

### 5.8 Import and export
- **Import:** csTimer JSON and CSV, then Twisty Timer and generic CSV. Flow: choose file → preview the sessions found → choose which to import → map to existing or new sessions. Dedupe on `import_key` (date + time + scramble). An optional **auto-detect** suggests each session's category (§5.14).
- **Export:** CubeTrace JSON (lossless, including splits and moves) and CSV. Possibly a csTimer-compatible export later.
- Export doubles as backup, with an optional automatic backup on exit.

### 5.9 Splits
Every source writes the same `split` rows, so per-phase stats work no matter how splits were captured.

1. **Manual:** each session picks its phases (a preset: CFOP, Roux, ZZ, BLD; or 2–8 custom names; stored in `session.phases`). With N phases the stop key records N-1 splits and the Nth press stops the timer (80 ms bounce lockout per split, so a PLL skip double tap still counts). Split i is the end of phase i (named after it); the last phase has no row. Per-phase stats match splits to phases by position and skip DNFs and solves whose split count doesn't fit. csTimer multi-phase exports (`[pen, total, splits newest first]`) import as splits; 4 phases are named CFOP.
2. **Click/whistle trigger:** onset detection only, no ML.
3. **Spoken keywords:** see the pipeline below.
4. **Correction UI** after the solve (timer screen and solve dialog): drag markers on a timeline, nudge with ←/→, or type the times; can add splits to a solve without them. Edited splits get `edited = true`.

**Audio pipeline**
```
Mic (48 kHz mono) → ring buffer (~3 s) → Silero VAD (speech vs clack)
                                       → Vosk (grammar = user keywords + [unk])
keyword recognised ─▶ search back in buffer for the VAD speech onset ─▶ split time = onset, NOT detection time
```
- Clock alignment: map the audio frame position to `nanoTime`, plus a measured input latency.
- Calibration wizard: (1) record turning noise for the VAD threshold, (2) record each keyword 3 times, (3) a clap test to measure latency.
- Everything runs on-device; no network.
- **Stretch:** passive splits from gaps in turning sound, plus an estimate of turn count and TPS from turn onsets.

### 5.10 Smart cubes
**Layers:** transport (desktop) → protocol decoder (core) → cube state + analysis (core).

- **Transport:** the `SmartCubeTransport` interface. The Windows implementation spawns `ble-helper.exe`, which handles scan, connect and subscribe and streams `{"type":"notify","data":"<base64>"}` JSON lines over stdio.
- **Protocols:** start with the cube Patrick owns *(open)*. GAN cubes use AES encryption with a per-device key. Since the project is GPL-3.0, csTimer (GPL-3.0) and other GPL-compatible sources such as `gan-web-bluetooth` can be used; credit them in the file header.
- **Analysis:**
  - Cube state from the scramble plus moves, and detection of cube rotation/orientation.
  - CFOP phases (cross colour configurable or auto): cross done → F2L pairs 1–4 → OLL (last layer oriented) → PLL (solved).
  - Move count, TPS (overall and per phase), recognition (pause) vs execution time.
  - Moves are stored in `solve_moves`, which enables playback.
- Auto-start the timer on the first move, and stop it when the cube reaches the solved state.
- Connection UI: scan list, battery level, "mark cube as solved" reset.

### 5.11 3D renderer and playback
- **Renderer:** NxN cube on Canvas. Stickers are quads; project with a rotation matrix or quaternion, sort by depth (painter's algorithm), and add simple shading per face. Layer-turn animation rotates that slice's stickers with easing. Drag to rotate the camera.
- **Used for:** 3D scramble preview, smart cube live view, playback, and later a virtual cube.
- **Playback:**
  - Play/pause, speed 0.25x–4x, step ±1 move, timeline scrubber.
  - Split markers on the timeline with click-to-jump, and the move list highlighted in sync.
  - Optionally use the cube's gyro data to follow how the solver actually held it.
  - Pasted reconstructions (alg text) can also be animated.

### 5.12 Camera / vision (Phase 9)
> **The main goal after v0.1** (v0.1.0 shipped; the timer and stats were built quickly so the time goes here). Still ambitious: each tier starts only once the previous one is solid. Smart cubes (§5.10) stay the reliable way to get moves and splits; the camera is the no-extra-hardware alternative.

Tiers, in build order (decided 2026-12-10). Tiers 2 and 3 are interchangeable: pick whichever looks more workable once tier 1 is done.

| Tier | What it does | Difficulty |
|---|---|---|
| 1. Scramble verification (live) | From any live feed, the solver shows each face (or turns the cube in view) during or before inspection; the stickers are read and compared with the scramble, flagging a mis-scramble before the solve starts. Also shows the scanned state in 3D | Medium: grid detection is well known; colour calibration under real lighting is the fiddly part |
| 2. Live phase tracking | Watch the solve live and detect when cross / F2L / OLL / PLL finish (e.g. top face all one colour = OLL done), writing `split` rows with `source = camera` | Hard: hands block the cube, motion blur, only ~3 faces visible, and it must keep up on a laptop. Expect approximate results that need the correction UI (§5.9) |
| 3. Reconstruction from uploaded video | Import a clip (ideally a 120–240 fps phone recording) plus the scramble → move-by-move reconstruction, exact phase splits, turn count, TPS, pauses and recognition vs execution time. The clip is saved with the solve and can be scrubbed alongside the moves | Very hard, but offline: no real-time limit, high fps, and a known starting state |
| 4. Live full solve tracking | Track every move live; stats and the reconstruction are ready the moment the solve stops | Research-level: tier 3's accuracy at live speed on a user's PC |

- **Layering:** camera capture and OpenCV processing live in `desktop/vision` behind a `CameraSource` interface, with a fake that replays recorded frames for tests. Colour classification and "six faces → cube state" are pure Kotlin in `core/vision` (RGB samples in), so they're unit-testable without OpenCV.
- **Camera input (decided 2026-12-10):** three ways in, all feeding the same pipeline (it only sees timestamped frames):
  1. **Webcam:** any camera device the OS exposes, with a camera picker in settings. Live.
  2. **Phone as webcam:** works through existing phone-as-webcam apps (DroidCam, Iriun, Camo, Windows Phone Link) at no extra build cost, with much better image quality than most webcams. Live, but these apps top out around 30–60 fps (unverified; measure in Spike C), and USB is steadier than Wi-Fi.
  3. **Dedicated high-fps USB camera** (e.g. AR0234 global-shutter modules, 1080p at 90 fps): live, for users who want it. Must be colour; the cheap 120 fps OV9281 modules are monochrome and can't read stickers.
  - **Live vs afterwards (hybrid):** live analysis is limited by the user's PC more than by the camera (cubevision's live mode manages ~10–15 fps on a laptop). So live mode aims for what any PC can keep up with: start/stop from the hands and rough splits. For accuracy, the user can import a high-fps clip recorded with the phone's own camera app (120–240 fps) after the solve. It's processed in seconds and replaces the rough splits with exact ones (`source = camera`, still editable).
  - **Later, maybe:** a built-in phone page (the desktop app serves a local web page, paired by QR code on the same Wi-Fi). Open questions: browsers only allow the camera over HTTPS (a self-signed cert shows a warning, iOS Safari is awkward), and phone browsers usually cap capture at 30 fps (sometimes 60) while fast turning wants 60–120 fps. Decide after tier 2 shows what frame rate the model needs; a native phone app may be the better answer.
- **Storage:** clips are files in the data dir (`videos/<solve id>.mp4`), referenced by a new `solve_video` table (`solve_id`, `path`, `offset_ms` to line up with the timer, timestamps) added as a migration. Deleting a solve soft-deletes the row; files are cleaned up separately.
- **Timing:** align video frames to the timer's `nanoTime` the same way audio does (§5.9), with a measured camera latency.
- **Privacy:** recording is off by default and fully local.
- **Improving the model (decided 2026-12-10):** no full "train the model" option for users. Training is too heavy for most PCs, the training stack (Python/PyTorch) is never shipped, per-user models can't be reproduced when someone reports a bug, and one user's data barely helps. Instead:
  1. **Calibration** (tier 1): a short step (show each face once) adapts to the user's lighting, camera and sticker colours. No training.
  2. **Corrections become labels, stored locally:** every split or move the user fixes in the correction UI is saved as a labelled example (clip reference + frame range + corrected value + model version). Same idea as §5.14's "Later". These are the cases the model got wrong, so they're the most valuable data.
  3. **Opt-in sharing:** a "help improve CubeTrace" action exports the user's clips and labels as a file they can send or attach to a GitHub issue (later: upload to the phase-2 server). Clearly opt-in, never automatic, and it shows exactly what will be shared, since clips can show hands, faces and rooms. Patrick retrains the shared model and ships it in the next release. Collecting data is expected to be the bottleneck, more than compute.
  4. **Maybe later, light personalization:** retrain only a tiny part on-device (e.g. the final colour classifier) from the user's own corrections: seconds on a CPU, doable in Kotlin. Only if calibration turns out not to be enough.

### 5.13 Settings
Arm delay, inspection on/off (practice; comp always on), cue sounds, timer precision, distraction-free mode (separately for practice and comp), include retries in stats (default off), theme, keyboard shortcuts, split keywords, audio device, default cube.

### 5.14 Import category auto-detect (decided 2026-12-08)
Guesses whether an imported session is full solves or training, so it lands in the right category without manual tagging.

**Categories detected:** Full, Cross, Cross+F2L, F2L (pairs only), LL, OLL, PLL. Others (Last slot, BLD, custom) are never guessed. csTimer sessions that record a training `scrType` are already categorised by the importer.

**Scrambles first (revised 2026-12-08).** Practising F2L pairs or the last layer means training scrambles: nobody solves up to that step untimed and then starts the timer. Each scramble is applied to a virtual 3x3 (`core/cube/Cube3`), checking all six faces:
- cross solved, F2L not → **F2L**;
- F2L solved and the last layer oriented → **PLL**;
- F2L solved, last layer not oriented → **OLL or LL**: told apart by times when there is OLL/LL practice data, else by the name, else a tie.

At least 80% of the readable scrambles (≥ 10) must agree; otherwise the session is a mix and Unsure. Scramble results need no reference data.

**Then times**, for regular scrambles or none (cross and cross+F2L are practised on regular scrambles): **Full, Cross or Cross+F2L** only. Times never guess F2L, LL, OLL or PLL.

**References for times, best first:**
1. **The user's own practice in CubeTrace.** Each category with enough solves gets a per-user distribution (median and spread of the times). The imported session gets the closest category: a small statistical classifier fitted to that user, so it works at any skill level and with any timing style.
2. **Full solves only (fallback).** Expected ratios of the user's full average: cross about 10–20%, cross+F2L about 60–70%, full 100%.
3. **Session name** as a hint ("f2l", "cross", "pll", ...): raises confidence and breaks ties.

**Improvement over time:** the full-average reference comes from solves near the imported session's dates when that data exists (a 2023 import is compared with the 2023 average, not today's).

**Thresholds:** the imported session needs ≥ 25 solves; the full reference needs ≥ 50 full solves; a training category needs ≥ 25 solves to be a reference. Below these, or at low confidence, the result is **Unsure**.

**Ties:** when the two best categories are close, show both (e.g. "OLL or LL" on last layer scrambles without practice data) and let the user pick. Never assign silently.

**Import preview UX:** an "Auto-detect" option fills each session's category with the suggestion, a confidence badge and a short reason ("median 9.8 s ≈ 64% of your full average"). Every suggestion can be changed before importing.

**Calibration wizard** (Data screen; offered from the import preview when references are missing):
- A checklist: the user picks the categories they practise. Full is always required (it is the fallback reference).
- Each chosen category collects only the solves still missing for it to be a reference (25 per training category, up to 50 full solves in total), counting solves the user already has. They are recorded in the normal timer (practice mode) into the user's 3x3 session of that category, created if missing, so the practice data is kept. A banner shows the step, progress and the instruction ("solve only the cross, then stop"); a step ends on its own once it has its solves, and can be skipped or the whole run stopped. The import preview is kept while calibrating and its suggestions refresh afterwards. (Implemented 2026-12-08.)
- Full, cross and cross+F2L steps use regular scrambles. F2L and PLL need no calibration (the scramble decides). OLL and LL steps need last layer training scrambles, which TNoodle doesn't make: generate them by applying random OLL/PLL algorithms to a solved cube (not random-state, fine for calibration).

**Code:** `core/cube/Cube3` (sticker model, reused later by 3D and smart cubes) and `core/detect`, both pure Kotlin. Input: session scrambles, times, dates and name, plus reference data. Output: a category (or a tie, or Unsure), a confidence and a reason. Unit-tested with synthetic sessions. Desktop: preview integration and the wizard.

**Later:** store each confirmed or corrected suggestion as a labelled example (locally). Once there are enough real labels, train a proper classifier on them to replace the hand-built one.

---

## 6. Roadmap

Each phase ends with something usable. ⭐ = resume-ready milestone.

### Phase 0: Setup
- [x] Install Temurin JDK 25 and point IntelliJ at it.
- [x] `git init` and create `main`; merge `.gitignore` (Gradle, IntelliJ, `CLAUDE.local.md`).
- [x] Gradle wrapper, `settings.gradle.kts` (`core`, `desktop`), `libs.versions.toml`.
- [x] `LICENSE` (MIT at first, GPL-3.0 since 2026-12-03), `README.md`, `docs/PLAN.md`.
- [x] GitHub Actions: `./gradlew build` on `windows-latest`.
- [x] An empty Compose window opens; `core` has one passing test.

### Phase 1: Core and spikes
- [x] Port `types.ts` → `model/` with the new schema fields.
- [x] Port `time.ts`, `stats.ts`, `sample.ts`; add sub-X and filters.
- [x] Port all parsers (csTimer JSON/CSV, Twisty, generic CSV).
- [x] Port the 16 tests; add a perf test (rolling ao1000 over 50k solves in under 1 s).
- [x] `TimerStateMachine` with fake-clock tests.
- [x] Smart cube skeleton in `core`: `cube/Move` (notation), `smartcube/` transport and protocol interfaces, `SmartCubeConnection`, `MoveStream` encoding (v1), tests with a fake transport.
- [ ] **Spike A, BLE:** deferred until Patrick buys a smart cube (none owned as of 2026-12-03). C# helper connects and prints raw notifications in the Kotlin app.
- [ ] **Spike B, audio:** capture mic, run Vosk with a 4-word grammar, print keyword and time.
- [x] Delete the TS prototype (approved 2026-12-03).

### Phase 2: Timer, scrambles, sessions (MVP 1–3)
- [x] SQLDelight schema v1, migrations setup, repositories (interfaces in `core/repo`, SQL in `desktop/data`), repository tests.
- [x] App shell: nav (Timer / Solves / Stats / Charts / Settings), light and dark themes, session picker, Practice/Comp toggle.
- [x] Timer screen with hold-to-arm, inspection with cues (beep + flash), distraction-free mode, practice stats and comp round side panels.
- [x] TNoodle scrambles (all WCA events, pre-generated in the background) with 2D preview.
- [x] Penalties, comments, delete/undo, retry scramble on the timer screen (Ctrl+1/2/3, Ctrl+Del, Ctrl+Z, Ctrl+R). "Retry this scramble" from the solves list comes with the solves table.
- [x] Practice / comp mode toggle; comp rules (forced inspection, no retry, no delete); ao5 rounds.
- [x] Sessions CRUD (create, select, rename, reorder, soft delete).
- [x] Settings screen (theme, arm delay, precision, inspection, cues, hide time per mode, include retries).

### Phase 3: Stats and progress chart (MVP 4) ⭐
- [x] Stats tiles, current/best averages table, solves table (sort, filter, edit).
- [x] Progress chart (Canvas) with crosshair tooltip.
- [x] Sample data generator for the demo.
- [x] README screenshots → **put it on the resume.**

### Phase 4: Import and export (MVP 5)
- [x] csTimer import flow with preview and dedupe; Twisty Timer import.
- [x] JSON and CSV export; automatic backup.

### Phase 4b: Import category auto-detect (§5.14)
- [x] Add the Cross+F2L category; F2L = pairs only in names and docs.
- [x] `core/cube/Cube3` virtual 3x3 + scramble classification (F2L / LL / PLL / regular).
- [x] `core/detect`: training scrambles first, then times for full / cross / cross+F2L; per-user references (practice sessions, else full-average ratios by date), name hints, thresholds, ties/Unsure, confidence + reason. Tests.
- [x] Import preview: Auto-detect option, confidence badge, reason, pick buttons for ties, editable.
- [x] Calibration wizard: category checklist, missing solves per step, saved as training sessions; last layer scrambles from F2L-preserving algorithms.
- [ ] Later: store confirmed/corrected suggestions as labels; train a classifier once there are enough.

### Phase 5: Splits (MVP 6)
- [x] Manual splits (presets CFOP / Roux / ZZ / BLD or custom phases per session; the stop key splits); per-phase stats and chart; csTimer multi-phase splits on import (done 2026-12-09).
- [ ] Click/whistle onset trigger.
- [ ] Vosk + VAD keyword splits with look-back timestamps.
- [x] Post-solve correction UI: timeline editor with draggable markers and typed times (done 2026-12-09).
- [ ] Audio calibration wizard.

### Phase 6: v0.1 release
- [x] `packageMsi` via the Compose Gradle plugin; app icon drawn in code (`ui/AppIcon.kt`), rendered to `desktop/icons/` by `IconTest` (done 2026-12-09).
- [x] GitHub Actions release on `v*` tag that uploads the `.msi` (`.github/workflows/release.yml`; the tag sets the version) (done 2026-12-09).
- [ ] Share with the cube club.

### Phase 7: Smart cubes and 3D
- [ ] 3D renderer (static, then animated turns, then camera drag); 3D scramble preview.
- [ ] Production BLE helper (packaging, reconnects, errors).
- [ ] Protocol decoder for Patrick's cube; cube state + CFOP detector (tested on recorded sessions).
- [ ] Auto-start/stop timer, auto splits, move stream storage.
- [ ] Playback screen.
- [ ] Additional brands.

### Phase 8: Post-MVP features
Roughly in priority order:
- All WCA events.
- Histogram, PB history, session and cube comparison.
- Gear tracking UI and goals.
- OLL/PLL/ZBLL trainers with per-case times and weak-case highlighting; cross trainer.
- Stackmat input.
- Passive audio splits and TPS.
- Virtual cube (keyboard controls).
- Themes, custom layout and full keyboard shortcuts.

### Phase 9: Camera / vision (main goal after v0.1)
v0.1 has shipped. Each tier is its own go/no-go decision (see §5.12). Tiers 2 and 3 can be built in either order.
- [ ] **Spike C, camera:** JavaCV opens the webcam and shows a live feed in a Compose window; measure frame latency. Also try a phone through a phone-as-webcam app (DroidCam or Iriun) and compare its fps and latency with a webcam.
- [ ] Tier 1, scramble verification (live): camera picker, sticker-grid overlay, a colour calibration step, read the faces → cube state, compare with the scramble's expected state, 3D preview of the scanned state.
- [ ] Tier 2, live phase tracking: detect cross / F2L / OLL / PLL ends → `camera` splits, editable afterwards. Record and label solves, train a small model in PyTorch, export to ONNX, run it with ONNX Runtime.
- [ ] Tier 3, reconstruction from uploaded video: import a clip + scramble → moves, exact splits and per-solve stats (turns, TPS, pauses, recognition vs execution); `solve_video` migration; playback with a scrubber synced to the moves; replaces tier 2's rough splits.
- [ ] Tier 4, live full solve tracking: tier 3 at live speed, with the reconstruction and stats ready when the solve stops.
- [ ] Model improvement loop (alongside tiers 2–4, see §5.12): save corrections as local labels; opt-in export of clips + labels; retrain and ship the model with releases. Light on-device personalization only if calibration isn't enough.

---

## 7. Testing strategy

| Area | How |
|---|---|
| Stats | Unit tests for WCA trimming and DNF rules; rolling result == direct computation on random data; perf test |
| Parsers | Real anonymised export fixtures in `core/src/test/resources` |
| Timer | State machine tests with a fake clock (arm delay, inspection +2/DNF edges at 15.00 s / 17.00 s) |
| Audio | Offline tests on recorded `.wav` fixtures: keyword detected, onset within ±30 ms, clacks rejected |
| Smart cube | Recorded BLE packet logs → expected moves; recorded solves → expected CFOP splits |
| Vision | Pure colour classification tests in `core`; recorded frame/clip fixtures → expected face colours (tier 1), expected splits within a tolerance (tier 2) and expected move sequences (tiers 3–4) |
| Cube model | Move application, inverse, and scramble + solution = solved |
| Storage | Migration tests (v1 database → latest) |
| UI | Light: a few screenshot or smoke tests; mostly manual |

---

## 8. Risks

| Risk | Likelihood | Mitigation |
|---|---|---|
| BLE on the JVM | Medium | Spike A in Phase 1; C# helper; SimpleBLE fallback |
| GAN encryption or protocol changes across models | Medium | Start with one owned cube; keep decoders isolated and tested with captured packets |
| Audio split accuracy (latency, clack false positives) | Medium | Spike B; look-back onset; calibration; manual correction UI as a safety net |
| Vosk model size (~50 MB) bloats the installer | Low | Download the model on first use of audio splits |
| TNoodle packaging or license | Low | Check early in Phase 2 |
| Scope creep vs the job-hunt timeline | **High** | Protect the ⭐ milestone; everything after Phase 3 is optional polish |
| Camera vision accuracy (lighting, sticker colours, occlusion) | **High** | Phase 9 is a stretch goal; tiers are independent; calibration step; correction UI; smart cubes cover the reliable path |
| JavaCV native libs bloat the installer | Medium | Per-OS native artifacts only; optionally download vision components on first use |
| Compose Desktop rough edges (keyboard focus, packaging) | Low/Med | Keep the UI simple; check packaging early with an empty app |

---

## 9. Repository layout (planned)

```
CubeTrace/
├─ core/src/{main,test}/kotlin/...      # pure logic
├─ desktop/src/main/kotlin/...          # Compose app
├─ desktop/src/main/sqldelight/...      # schema + migrations
├─ native/ble-helper/                   # C# project
├─ docs/PLAN.md
├─ gradle/libs.versions.toml
├─ .github/workflows/{ci,release}.yml
├─ LICENSE  README.md  settings.gradle.kts  build.gradle.kts
```

---

## 10. Definition of done (per feature)
- Logic is in `core` with tests.
- It works with the keyboard alone.
- It looks right in both light and dark themes.
- No regressions in `./gradlew test`.
- README updated if the feature is visible to users.

---

## 11. Later / backlog
- **Server (Spring Boot, Kotlin):** accounts (JWT), cross-device sync (last-write-wins on `updated_at`), PostgreSQL, Docker, AWS.
- **Community:** public profiles, leaderboards, race rooms (WebSockets).
- **Platforms:** macOS/Linux installers (Actions matrix), Android (Compose, reusing `core`).

---

## 12. Open decisions
1. ~~JDK~~: **Temurin 25 LTS** (decided 2026-12-03; 21 as fallback).
2. ~~Storage library~~: **SQLDelight** (decided).
- **Package:** `io.github.pdesous4.cubetrace` (decided).
- **Git:** local only for now; Patrick creates the GitHub repo and pushes later.
3. **Smart cube model:** none owned yet (2026-12-03). The model he buys decides the first protocol and Spike A.
4. ~~Retry setting direction~~: retries excluded from stats by default (decided 2026-12-03).
5. ~~Retry scope~~: last scramble and any old practice solve; never in comp mode (decided 2026-12-03).
6. ~~Split phases~~: **presets plus custom phases per session** (decided 2026-12-09). Splits match phases by position.
7. **Vosk model:** bundled vs downloaded on first use.
8. ~~CLAUDE.md~~: updated to the local-first plan. `CLAUDE.local.md` is private; Patrick updates it.
9. ~~Vision scope~~: four tiers in order: live scramble verification, live phase tracking, reconstruction from uploaded video, live full tracking (decided 2026-12-10, §5.12). Each tier is still a go/no-go once the previous one is solid.
