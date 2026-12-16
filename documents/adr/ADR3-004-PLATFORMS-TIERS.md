# ADR3-004: Desktop and Android; two quality tiers

- Status: Accepted (the developer's choice, 2026-11-29) for the platforms; the tiers accepted (the developer, 2026-11-30).
  **Amended 2026-12-16** (the developer): minSdk 29 for games with 3D physics
- Date: 2026-11-29

## Context
The genres range from low-poly phone games to semirealistic desktop shooters.

## Decision
- **Platforms:** desktop (Windows, Linux, macOS; OpenGL 3.3+) and Android (minSdk 23, OpenGL ES 3.0).
- **Tiers:** `LOW_POLY` runs everywhere. `SEMIREALISTIC` is desktop only.
- **Per feature:** each feature states its tier support. A semirealistic feature falls back to the low-poly path or
  is marked desktop-only.
- **Selection:** a game picks its tier in `EngineConfig`; settings may lower it at run time.

## Amendment (the developer, 2026-12-16)
Games that use `ember-physics` have minSdk 29: xJolt's natives do not load on API 23 (spike S3-02). Google counted 93.9%
of devices on API 29 or higher on 1 October 2026. The engine, the kits and games without 3D physics, Ember Shooter among
them, stay on minSdk 23.

## Alternatives
1. **OpenGL ES 2.0:** wider device reach, but PBR and shadows are much harder; ES 3.0 is on almost all devices that
   run minSdk 23 games today. Spike S3-01 confirms it on the emulator.
2. **Desktop only:** simpler, but the developer wants Android.

## Consequences
- **Budgets are per tier**, measured on desktop and the API 23 emulator; real phones by the developer.
