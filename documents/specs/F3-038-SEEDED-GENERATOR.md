# F3-038 — Seeded generator

- Status: Outline (2026-12-14); expanded to template depth when I3-420 starts
- Phase: 3
- Module / package: `kit-gameplay` (`dev.ember3d.kit.procgen`, new)
- Depends on: ADR3-006 (generated worlds, determinism, versioning), ADR3-007 (`kit.procgen`), F3-035 (room modules
  and `RoomGrid`), spike S3-08 (the prototype generator and budgets)
- Task: I3-420

## Goal
Generate a sector of the world from a seed: room modules placed on the grid and joined at their sockets into a room
graph with a start, a main path, branches, locked doors and special rooms, from rules in JSON. The same seed and
generator version always give the same sector, on every device.

## Proposed scope
- **`SectorGenerator`** with rules from JSON (`procgen` asset): grid size, room count range, modules by role and
  weight (`RoomModule.weight`), special rooms (boss, treasure, safe room) with where they may go, locked doors and
  their key tags, how many exits a sector has.
- **Randomness:** one `RandomXS128` per sector, seeded by mixing the world seed, the sector's coordinates and the
  generator version (S3-08's SplitMix64 steps); integers only; no hash order or clock.
- **Joining sectors:** for each sector edge, the cells where doors cross it are chosen from the edge's own seed
  (the world seed and the two sectors' coordinates), so two neighbours generated independently, in any order, line
  up at the same cells. A sector's exits are those edge doors.
- **Output `SectorLayout`** (plain data, no entities): rooms (module, cell, quarter turns, depth from the start, role,
  room index), connections (two room sockets, locked, key tag), caps (unused sockets), exits (edge, cell, the
  neighbour sector), and a 64-bit layout hash.
- **Golden tests:** fixed seeds and their layout hashes in the test sources; a hash change fails the build unless
  `VERSION` changes too (ADR3-006).
- **Budget** (S3-08): generating a 20-room sector under 2 ms on the phone.

## Owns / uses
- **Owns:** `SectorLayout`, the room index within a sector, the room key used by saves (`"s<sx>_<sz>r<n>"`, S3-08),
  `VERSION`, the rules format.
- **Uses:** `RoomModules`, `RoomModule`, `RoomSocket`, `RoomGrid` (F3-035).
- **Used by:** streaming (F3-039) to load; persistence (F3-040) for room keys and the version; rooms and doors
  (F3-041) for locks and special rooms; the minimap (F3-042) to draw.

## Non-goals
- Loading entities (F3-039); room state (F3-040); enemy and loot placement (Phase 4, from spawn points the rooms
  already carry).
- Old generator versions kept side by side (F3-040 decides migration).

## Open questions
1. Which sector holds the start and the safe room: sector (0, 0) only, or a safe room in every sector (GD3-001: the
   player returns to a safe room after a death)?
2. Locked doors and keys: is the key always found in the same sector, before the lock on the main path?
3. Tiled layouts as a source of hand-made sector plans (ADR3-006, alternative 2): not now?
