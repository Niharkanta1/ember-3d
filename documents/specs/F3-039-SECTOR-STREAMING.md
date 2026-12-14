# F3-039 — Sector streaming

- Status: Outline (2026-12-14); expanded to template depth when I3-430 starts
- Phase: 3
- Module / package: `kit-gameplay` (`kit.procgen`); `ember-core` (`ember.scene3d`) if loading needs a new hook
- Depends on: F3-021 (level loading), F3-035 (room modules), F3-036 (view culling), F3-038 (generator), spike S3-08
  (loading is the cost: 57 ms a sector on the phone)
- Task: I3-430

## Goal
Keep the world around the player loaded without hitches: sectors are generated when approached, their rooms loaded
a few at a time within a per-frame budget, and far sectors unloaded, so a world can grow without long loads or
dropped frames.

## Proposed scope
- **`WorldStreamer`** (a system): from the player's position, keeps the current sector and its neighbours generated;
  loads rooms nearest first, within a per-frame time budget (about 4 ms on the phone, S3-08); unloads sectors beyond a
  distance, keeping their layouts (cheap) so returning is a load, not a generation.
- **Pieces at sockets:** door, locked door, cap and exit prefabs (named in the rules) placed with `RoomGrid.socketPose`
  for each connection, cap and exit.
- **Events:** sector generated, room loaded, room unloaded, so persistence (F3-040) applies room changes and games
  spawn enemies when a room loads.
- **Measured** on the phone: no frame over budget while walking across sectors.

## Owns / uses
- **Owns:** which sectors and rooms are loaded; the entities of loaded rooms and socket pieces; the load budget.
- **Uses:** `SectorLayout` (F3-038); `LevelLoader` and `RoomGrid` (F3-021, F3-035).
- **Used by:** F3-040 (apply changes on room load), F3-041 (doors are the socket pieces), F3-042 (what is loaded vs
  only known).

## Non-goals
- Loading on a background thread (GL resources and the world are single-threaded; assets are already loaded).
- Level of detail for far rooms.

## Open questions
1. Unit of loading: whole rooms (simple, S3-08's room cost is 1–3 ms on the phone) or parts of rooms?
2. Unload distance and how many sectors stay generated in memory.
3. Do the room modules' asset groups stay loaded all game (tens of files), or load per sector?
