# ADR3-013: The map and prefab editor comes before Phase 5; maps are JSON files

- Status: Accepted (the developer, 2026-12-15)
- Date: 2026-12-15
- Amends: ADR3-003 (when the editor is built), ADR3-006 (what the editor writes)
- Amended 2026-12-20 (the developer): the rest of the editor is now Phase 7, right after the navmeshes (Phase 6)
  and before the FPS, the RPG and Phases 8 to 10, with tile, dungeon and terrain builders (`ROADMAP.md`); "Phase 11" below means Phase 7.
- Amended 2026-12-22 by ADR3-014: the editor becomes a program of the engine that loads games and demos.

## Context
- The developer wants a map and prefab editor before more scenes are made (2026-12-15). ADR3-003 puts the editor in
  the last phase, Phase 11.
- ADR3-003's reason to wait was a stable runtime. The parts this editor needs now exist: prefabs and the component
  registry (F3-003), level loading (F3-021), picking (F3-020), room modules (F3-035) and hot reload (F3-006).
- The dev tools can select an entity and change its fields while the game runs, and copy it as prefab JSON. They
  cannot move things with the mouse, undo, create, place, delete or save.
- ADR3-006 says the editor writes the same formats as Blender (glTF with `extras`). Two tools writing one glTF file
  overwrite each other: the next export from Blender, or the next run of `world_rooms.py`, would remove everything
  placed in the editor.

## Decision
### 1. When
A new **Phase 4b, the map and prefab editor**, comes between Phases 4 and 5. Phase 11 keeps the rest of the editor
(asset import, a material and shader editor, tools for later genres). No other phase is renumbered.

### 2. Where
The editor runs **inside the game's desktop dev build**, in `ember-devtools`, as ADR3-003 amendment 1 decided. It is
never in release or Android builds. A standalone application is still a Phase 11 decision.

### 3. Maps
- **A map is a JSON file** that lists placed objects. It may name one glTF model as its **base**: the floor, walls and
  lights made in Blender.
- **Each file has one writer.** Blender writes glTF and the editor writes maps and prefabs. The editor shows the base
  but never changes it, so a new export from Blender keeps everything placed in the editor.
- **Games load both the same way:** `LevelLoader.load` takes a glTF level or a map and returns the same `Level`.
  Existing glTF levels and rooms keep working unchanged.
- **Map files** are `maps/<name>.map.json` with the ID `map.<name>` and the manifest type `json`. The manifest type
  `map` already means a Tiled map and is left alone.

A sketch of the format; its spec (F3-057) settles the details:

```json
{
  "version": 1,
  "base": "level.yard",
  "objects": [
    { "name": "crate-1", "prefab": "prefab.crate", "position": [3, 0, -2], "rotation": [45, 0, 0],
      "set": { "Health.max": 30 } },
    { "name": "start", "spawn": "player", "position": [0, 0, 4] },
    { "name": "shelf", "model": "model.rack", "position": [-5, 0, 1], "collider": "box" }
  ]
}
```

Position is in metres, rotation is `[yaw, pitch, roll]` in degrees, and `set` holds `Component.field` overrides, as in
prefabs and glTF levels.

### 4. Prefabs
Prefab files keep their format (F3-003). The editor writes only the values that differ from a component's default, as
"Copy as prefab JSON" does.

## Alternatives
1. **Write glTF from the editor:** one format, but the two tools overwrite each other, and changing node data inside a
   file that also holds geometry is easy to get wrong.
2. **A standalone editor now:** a tidier window, but it must load each game's components, shaders and assets itself
   before it can show what the game shows.
3. **Improve the Blender add-on instead:** less new code, but no real prefab preview, no prefab editing and no quick
   change between editing and playing.
4. **Keep the editor in Phase 11:** Phases 5 to 10 would be built with scripts and Blender only.

## Consequences
- **Phase 5 starts later,** by the length of Phase 4b.
- **Two level formats to load.** `LevelLoader` needs tests that a map and a glTF level with the same objects create
  the same entities.
- **The Blender add-on stays** for geometry, and for levels made entirely in Blender.
- **No new library.** Move, rotate and scale handles come from ImGuizmo, which is already inside the registered
  imgui-java 1.92.7.1.

## Risks
- **The editor can grow without end.** Each Phase 4b task has its own spec, and the exit gate is one room built and
  played, not a list of features.
- **Objects made by game code** (a gun in a character's hand, generated rooms) do not appear in the editor, because it
  shows data, not a running game.

## Impacted specifications
`ROADMAP.md`, `IMPLEMENTATION_PLAN.md`, `TECHNICAL_DECISIONS.md`, `ARCHITECTURE.md`, `VISION.md`, `README.md`,
ADR3-003 and ADR3-006. New specs F3-055 to F3-059.
