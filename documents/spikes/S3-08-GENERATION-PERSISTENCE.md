# S3-08 — Generation and persistence budgets

- Time box: 1 day (used: half a day)
- Phase: start of Phase 3 (it decides the Phase 3 task list)
- Related spec/ADR: ADR3-006 (levels, room modules, seeded persistent worlds), ADR3-007 (`kit.procgen`), F3-021
  (level loading), GD3-001 (decision 1: after a death the player returns to a safe room, cleared rooms stay cleared)
- Status: run 2026-12-14 on desktop, the API 23 emulator and the developer's phone; finding and consequences
  approved by the developer 2026-12-14

## Question
How long does it take to generate and load a sector of 20 rooms on the emulator? How big is a save after 50
explored rooms? Is the layout the same on desktop and Android for the same seed? Yes or no for determinism, with
the numbers for the rest.

## Approach
A throwaway module, `demos/spike-s3-08` (`core`, `desktop`, `android`), with launchers copied from `spike-s3-07`.
- **Room modules** (`make_rooms.py`): nine glTF rooms written as Blender exports them: a floor, walls with 3 m door
  gaps, two pillars, four prop prefab nodes (`prop-N`, crates and barrels) and three enemy spawn points per 12 m
  cell, and `socket` nodes (custom properties `socket: "door"`, `width: 3`). Footprints are 1 x 1, 2 x 1 and 2 x 2
  cells: start, small, corridor, corner, T, long, large, boss (one socket) and treasure (one socket). A
  `modules.json` beside them lists each module's footprint and sockets for the generator.
- **Prototype generator** (`SectorGenerator`, the model for `kit.procgen`):
  - an 8 x 8 cell sector (96 x 96 m); integers only;
  - one `RandomXS128` per sector, seeded by mixing the world seed, the sector's coordinates and the generator
    version (SplitMix64 steps), as ADR3-006 asks;
  - the start room in the middle, then rooms grown from random open sockets: modules in a random order, each tried
    in four turns, its sockets matched to the open one, the footprint checked against the grid;
  - when 18 rooms stand, the boss room goes at the deepest open socket that fits it (its door locked), then the
    treasure room at a random open socket; sockets that meet another room's socket are joined;
  - sockets that lead out of the sector: two become exits, the rest are capped like every other unused socket;
  - a 64-bit FNV-1a hash over every number of the layout.
- **Loading:** each room through `LevelLoader.load(world, room, placement)` (F3-021), then a door, locked door,
  cap or exit prefab at every socket.
- **Persistence:** 50 rooms explored across three sectors, each cleared, its connected doors opened, about half
  its props destroyed and some loot taken. Saved in two layouts through `WorldFlags`:
  - A: one flag per changed field (`s0_0r3.c`, `.d`, `.p`, `.l`);
  - B: one string per room, `"s0_0r3": "<doors>,<props>,<loot>"` in base 36 (a room with a flag is cleared).
  Layout B was written to a real save slot (`SaveStore`), read back, compared, the three sectors regenerated from
  the saved seed and compared by hash, and sector (0, 0) reloaded with the destroyed props removed and the opened
  doors left out.
- **Determinism:** a digest over 400 sectors (seeds 1 to 100, sectors (0, 0), (1, 0), (0, 1), (-1, -1)),
  compared across devices by eye from the caption. A unit test (`SectorGeneratorTest`) checks 200 seeds for
  overlapping rooms, open sockets and unreachable rooms.
- **Measured:** at start the digest and the layout time, then sector (0, 0) generated and loaded; after 3 seconds
  sector (1, 0) generated and loaded inside one frame (generation "on approach"); after 6 seconds the persistence
  test. Results go to the log and to the caption (the phone's logcat shows no app lines, as before).
- **Success:** a sector generates and loads well inside a second on the emulator, a save after 50 rooms stays in
  kilobytes, and the digest is the same everywhere.

## Out of scope
- Sector joining: exits are markers; the next sector is placed beside the last one, not entered through an exit.
- Enemies, room combat, doors that open and close, the minimap: Phase 3 tasks, not budget questions.
- Unloading cost and memory over a long session.
- Reading module metadata from the glTF itself (the spike reads `modules.json`).
- The real `kit.procgen` and `ember.save` APIs; the prototypes only measure.

## Finding
- **Answer: yes.** The layout is the same on desktop, the API 23 emulator and the phone (the same digest of 400
  sectors and the same sector hashes); generation is negligible, a 50-room save is about 1.3 KB, and loading is the
  cost to plan for.
- **Evidence:**

  | | Desktop (RTX 4070) | API 23 emulator | Phone (developer's) |
  |---|---|---|---|
  | Digest of 400 sectors | `bc0a1252485d31c1` | `bc0a1252485d31c1` | `bc0a1252485d31c1` |
  | Layout only, per sector | 0.027 ms avg, 0.44–0.50 ms max | 0.052 ms avg, 0.64 ms max | 0.42 ms avg, 0.93 ms max |
  | First sector: generate, load (651 entities) | 0.02–0.05 ms, 17.2–19.5 ms | 0.04 ms, 7.0 ms | 0.20 ms, 123.1 ms |
  | Next sector in one frame (649 entities) | 7.7–9.0 ms | 8.7 ms | 57.4 ms |
  | Sector reload with saved changes | 4.4–4.8 ms | 7.0–7.5 ms | 55.2 ms |
  | Save after 50 rooms: layout A / B | 4009 B / 1290 B | 4009 B / 1290 B | 4009 B / 1290 B |
  | Save slot write, read (layout B) | 1.3–1.6 ms, 0.7 ms | 0.3 ms, 0.2 ms | 1.6 ms, 0.6 ms |
  | Frame with the whole sector on screen | 5.6 ms, 534 render calls | 17.5 ms, 534 calls | 16.7 ms (vsync), engine 16.1 ms, 534 calls |

  - Every check passed on all three: flags read back equal, the three sectors regenerated from the saved seed with
    equal hashes, no boss fallbacks and no short sectors in 100 seeds. `SectorGeneratorTest` (3 tests: same seed
    same layout and 96 or more distinct layouts in 100 seeds; 200 seeds without overlaps, open sockets or
    unreachable rooms; the room-state encoding) passed.
  - Screenshots: `S3-08-desktop.png`, `S3-08-emulator.png`, `S3-08-phone.png`.
- **Surprises:**
  - **Loading, not generating, is the cost, and the phone is the slow device.** 57 ms on the phone is three to
    four frames; the emulator, on the host's CPU, takes 7–9 ms. A sector loaded "on approach" must be spread over
    frames (a few rooms a frame), or loaded room by room as the player nears them.
  - **The engine has no view culling.** With a whole sector loaded, every model is drawn whether it is on screen
    or not: 534 render calls, more than twice S3-07's 250 for the phone, and the phone's engine time is already
    16 ms with nothing else running. In the game the camera sees two or three rooms; Phase 3 needs culling (models
    outside the camera's view are skipped, from the bounds `Picking` already has) or hidden far rooms.
  - **One string per room is a third of the size** of one flag per field (1290 B against 4009 B for 50 rooms),
    and saving and reading either takes a millisecond or two. Save size is not a concern at this scale: 1000
    explored rooms would be about 26 KB.
  - The first sector on desktop and the phone loads about twice as slowly as later ones (class loading and first
    use of the level code), and the shader warm-up after it takes 140–165 ms on desktop. Both belong in a loading
    screen, not in a frame.

## Consequences
Approved by the developer 2026-12-14 (the Phase 3 task list in `../IMPLEMENTATION_PLAN.md` follows them):
1. **Budgets for Phase 3** (the exit gate's "budgets of spike S3-08"):
   - generating a 20-room sector: under 2 ms on the phone (measured 0.2–0.9 ms);
   - loading on approach: no frame over budget, by spreading a sector over frames (at most about 4 ms of loading a
     frame on the phone, about five rooms);
   - a save after 50 explored rooms: under 4 KB (measured 1.3 KB);
   - render calls in a room on the phone: S3-07's 250, which needs view culling.
2. **View culling comes before streaming:** a new task (I3-405) skips models outside the camera's view in the world
   pass and its shadow pass, using model bounds.
3. **`kit.procgen`** takes the prototype's shape: integer grid, one `RandomXS128` per sector from mixed seeds,
   modules in random order and four turns, deepest socket for the boss, golden layout hashes in tests (a hash
   change fails unless `VERSION` changes), and rules (room count, module weights, specials) from JSON instead of
   constants.
4. **Room state in saves uses layout B:** one world flag per changed room holding its doors, props and loot bits;
   the world seed, generator version and generated sectors in the save's header.
5. **Room modules describe themselves:** footprint and sockets come from the glTF (a root `room` node's properties
   and the `socket` nodes) rather than a separate `modules.json`, so Blender is the one source; the add-on writes
   them.
6. The spike's code is not merged. `demos/spike-s3-08` stays until the developer decides, as with S3-07.
