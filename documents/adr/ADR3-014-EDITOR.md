# ADR3-014: The editor stays inside the game's dev build; tiles and terrain are files of their own

- Status: Proposed (2026-12-22)
- Date: 2026-12-22
- Builds on: ADR3-003 (amendments 1 and 2), ADR3-013. Requirements: `EDITOR_REQUIREMENTS.md`

## Context
- Phase 7 builds the full editor: a professional workspace, a tile builder, a dungeon builder and a terrain builder.
- ADR3-003 left one decision to this phase: a standalone application is made "only if the in-game editor is not
  enough", with its own SRS.
- Phase 4b's editor works inside the game: F2, Dear ImGui panels, ImGuizmo handles. Its panels are loose, its maps are
  flat lists, its prefabs are single entities, and each undo step holds a whole map.
- Tiles and terrain need data that a list of objects does not suit: 10 000 cells, or 263 000 heights.

## Decision
### 1. Where the editor runs
**Inside each game's desktop dev build,** in `ember-devtools`, as now. A run option opens the editor at once, without
playing first, so that it feels like a program of its own. No standalone application is built.

### 2. The workspace
Dear ImGui's docking, from the registered imgui-java 1.92.7.1. The scene is drawn in the middle, by the game's own
renderer. Spike S3-12 confirms docking, thumbnails and text at high display scales before the first spec.

### 3. Files
- **A map stays the thing a game loads.** It names its tile maps and its terrain, each a file of its own.
- **Tile sets and tile maps are JSON,** a terrain's heights and weights are binary with a version, and its settings
  are JSON.
- **One writer for each file,** as in ADR3-013. Blender writes glTF; the editor writes the rest.
- Maps get parents and prefabs get children. Files made before keep loading.

### 4. What games need at run time
- **`ember-core`** loads and draws tile maps and terrain, since `LevelLoader` must load a map with either.
- **Collision, physics and navmeshes** for them follow the present ways: the planar colliders in the core, bodies in
  `ember-physics`, input for navmeshes in `ember-nav`.
- **The dungeon generator** is in `kit.procgen`, beside the sector generator, which is not changed.
- **Phase 5b's generated ground** stays as it is.

### 5. Generated dungeons are ordinary maps
The dungeon builder turns a layout into tiles and objects. Afterwards nothing remembers that they were generated,
except the seed and rules kept for another try. The same generator can be called while a game runs.

### 6. Undo
A step holds only what changed: fields, cells, or the block of heights a stroke touched.

## Alternatives
1. **A standalone application that loads games.** It starts without the game and survives the game's crash. But it must
   load each game's compiled classes, registry, shaders and scenes, keep two processes in step for play mode, and be
   packaged. The gain is small while each game's dev build already starts in seconds.
2. **A desktop toolkit (Swing, JavaFX) with the game's view inside it.** It has better text and menus, but a new
   dependency, and mixing its window with LWJGL's is fragile, on macOS above all.
3. **An existing editor** (Godot, Unity, Tiled, TrenchBroom) with an exporter. Much is free, but no Ember prefab,
   component or shader is shown there, and the formats belong to others.
4. **Tiles and terrain as map objects.** No new files, but maps of many megabytes that git cannot compare.
5. **Terrain as glTF from the editor.** One format, but heights, layers and densities are lost, and it cannot be
   edited again.

## Consequences
- **No download and no new dependency.**
- **`ember-core` grows** by two packages, for tiles and terrain. Neither is a genre word.
- **Prefabs change** for every game: spawning, pooling and saving must handle children. That task comes early.
- **A game that does not start has no editor.** The run option skips the game's first scene, which removes the commonest
  cause.
- The question of a standalone application is closed. It is opened again only by a new ADR.

## Risks
- **Docking in imgui-java** has not been used here. S3-12 tries it first; without it, panels keep fixed places.
- **Tiles and terrain on the phone.** S3-13 measures before their formats are fixed.
- **Size.** Sixteen tasks, two spikes and a guide chapter. The tile step is useful alone, so the phase can
  pause after it.

## Impacted specifications
`EDITOR_REQUIREMENTS.md`, `ROADMAP.md`, `IMPLEMENTATION_PLAN.md`, `TECHNICAL_DECISIONS.md`, `ARCHITECTURE.md`,
`VISION.md`, F3-003 (prefabs), F3-055 to F3-059. New specs F3-102 to F3-117.
