# ADR3-004: Desktop and Android; two quality tiers

- Status: Accepted (the developer's choice, 2026-11-29) for the platforms; the tiers accepted (the developer, 2026-11-30)
- Date: 2026-11-29

## Context
The genres range from low-poly phone games to semirealistic desktop shooters.

## Decision
- **Platforms:** desktop (Windows, Linux, macOS; OpenGL 3.3+) and Android (minSdk 23, OpenGL ES 3.0).
- **Tiers:** `LOW_POLY` runs everywhere. `SEMIREALISTIC` is desktop only.
- **Per feature:** each feature states its tier support. A semirealistic feature falls back to the low-poly path or
  is marked desktop-only.
- **Selection:** a game picks its tier in `EngineConfig`; settings may lower it at run time.

## Alternatives
1. **OpenGL ES 2.0:** wider device reach, but PBR and shadows are much harder; ES 3.0 is on almost all devices that
   run minSdk 23 games today. Spike S3-01 confirms it on the emulator.
2. **Desktop only:** simpler, but the developer wants Android.

## Consequences
- **Budgets are per tier**, measured on desktop and the API 23 emulator; real phones by the developer.
