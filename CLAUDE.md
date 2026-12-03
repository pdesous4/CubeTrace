# CubeStats

Open-source (MIT) desktop app for Rubik's cube solvers: import timer exports, see detailed stats and charts, and time solves with a built-in timer.

## Decisions (2026-12-03)
- **Stack:** Kotlin + Compose Multiplatform (Desktop), Gradle multi-module:
  - `core`: parsers + stats engine (pure Kotlin, shared, unit-tested)
  - `desktop`: Compose Desktop UI, local SQLite storage, works offline
  - `server` (phase 2): Kotlin + Spring Boot (Web, Security/JWT, Data JPA), PostgreSQL, Docker, AWS. Adds optional accounts, sync and shareable stats profiles.
- **Why this stack:** see `CLAUDE.local.md` (private, gitignored) for the full reasoning and conversation history.
- **Platforms:** Windows first. macOS/Linux later, with installers built per-OS by a GitHub Actions matrix (jpackage can't cross-compile).
- **Develop on Windows** in IntelliJ IDEA with JDK 21.
- **Import formats:** csTimer first (JSON export + CSV export). Twisty Timer, generic CSV and others later.
- **Scope:** high detail with lots of stats and good-looking charts. Core stats (single, mo3, ao5/12/50/100/1000 current and best, DNF/+2), progress chart, distribution, PB history, session comparison, plus a timer.

## Working with the user
- Ask about big decisions (platform, stack, scope) before scaffolding or building. Don't jump straight to code.

## Current state
- The TypeScript files (`src/`, `tests/`, `package.json`, etc.) are a **prototype to port**, not the real app. The logic is tested (16 Vitest tests):
  - `src/lib/parsers/cstimer.ts`: csTimer JSON. Penalty 0 = OK, -1 = DNF, 2000·k = +2. Timestamps are in unix **seconds**. Session names, ranks and puzzles come from `properties.sessionData` (may be a JSON string).
  - `src/lib/stats.ts`: WCA-style trimmed averages. Trim ceil(5%) per side; more DNFs than the trim count makes the average a DNF. Rolling averages use a sorted window so ao1000 stays fast.
  - `src/lib/parsers/{csv,twisty,delimited}.ts`: later formats. Delimiter detection must sample several lines (Twisty backups have a comma header and semicolon rows).
- Port these and their tests into the Kotlin `core` module, then delete the TS prototype (ask first).
