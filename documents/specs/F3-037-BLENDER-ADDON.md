# F3-037 — Blender add-on

- Status: Outline (2026-12-14); expanded to template depth when I3-410 starts
- Phase: 3
- Module / package: `tools/blender-addon` (Python, runs inside Blender); sample scenes in `assets-src/`
- Depends on: ADR3-003 amendment 1 (tools before the editor), ADR3-006 (content), F3-003 (component schema),
  F3-021 (level node properties), F3-023 (colliders), F3-035 (room modules)
- Task: I3-410

## Goal
Author levels and room modules in Blender without typing custom properties by hand: an "Ember" panel marks objects,
checks the scene against the engine's rules and exports glTF in one click, so what Blender writes is exactly what
`LevelLoader` and `RoomModules` accept.

## Proposed scope
- **The "Ember" panel** (3D view sidebar) on the selected object:
  - mark it as a prefab (a list of prefab IDs from the game's assets), a spawn point (tag), a trigger, hidden, or a
    collider (box or circle);
  - mark the room node (role, width, depth, weight, tags) and socket nodes (tag, width), with a "snap to edge" button
    that moves a socket to the nearest outer cell edge and turns it to face out (F3-035's rules);
  - edit `Component.field` values with field lists and types read from the game's `ComponentSchema.json` (F3-003),
    so Blender, JSON prefabs and the game agree.
- **Checks** before export, listed in the panel with the object's name: F3-021's node rules (unknown prefab or field,
  wrong value type, duplicate names) and F3-035's room rules (one room node, sockets on outer edge middles facing
  out, no two on one edge, footprint 1–16).
- **One-click export** to the game's assets folder with the settings Ember needs (glTF separate or embedded, +Y up,
  custom properties, punctual lights, selected collection).
- **Optional live link:** export on save; the running dev build hot-reloads the file (it already watches assets).
- **Settings:** the game's folder (to find `ComponentSchema.json`, prefabs and the export target) and the grid cell
  size.

## Owns / uses
- **Owns:** the add-on and its sample scenes; the "Blender" section of the guide chapter.
- **Uses:** the property names and rules of F3-021 and F3-035 (it writes them, never new ones); `ComponentSchema.json`
  as F3-003 writes it.

## Non-goals
- Modelling help, materials authoring beyond F3-011's names, animation tools.
- A Blender-side generator preview (procgen runs in the game).
- Shipping the add-on with games.

## Tests (proposed)
- Blender is installed on the development machine (5.3.1, from Steam). Tests run it headless
  (`blender --background --python`) over sample scenes in `assets-src/`: mark, check, export, then the exported files
  load in `ember-core` tests through `LevelLoader` and `RoomModules` with the same result as the hand-written test
  rooms.
- Checks: one sample scene per rule, each reporting its problem.

## Open questions
1. Lowest Blender version supported: 4.2 LTS (the add-on API used is stable since 4.2) or only the installed 5.x?
2. How the Gradle build runs the headless Blender tests: an opt-in task (`-Pblender=<path>`) so machines without
   Blender still build, or a required step on this machine?
3. Blender's extension format (`blender_manifest.toml`, 4.2+) or a classic add-on zip?
