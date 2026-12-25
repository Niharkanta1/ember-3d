# ADR3-014: The editor is a program of the engine that loads games; tiles and terrain are files of their own

- Status: Accepted (the developer's answers, 2026-12-22)
- Date: 2026-12-22
- Amends: ADR3-013 (where the editor runs). Builds on: ADR3-003. Requirements: `EDITOR_REQUIREMENTS.md`

## Context
- Phase 7 builds the full editor: a professional workspace, a tile builder, a dungeon builder and a terrain builder.
- ADR3-003 left one decision to this phase: a standalone application is made "only if the in-game editor is not
  enough", with its own SRS.
- Phase 4b's editor works inside the game: F2, Dear ImGui panels, ImGuizmo handles. Its panels are loose, its maps are
  flat lists, its prefabs are single entities, and each undo step holds a whole map.
- Tiles and terrain need data that a list of objects does not suit: 10 000 cells, or 263 000 heights.

## Decision
### 1. Where the editor runs
**A desktop program of the engine,** in the new module `ember-editor`, which opens a game or a demo as a project (the
developer: "editor will be part of the engine, it will load the game or demos").
- **A project tells the editor** its name, assets, components and how it plays a map: what `EditorOptions` and the
  game's `ComponentSetup` say today, found by the editor instead of handed over by the game's launcher.
- **Its code runs in the editor's process,** so that the view shows what the game shows, and play mode can be paused and
  looked into. *First choice:* the engine, the kits and their native libraries belong to the editor, and only the
  project's own classes get a class loader, thrown away when the code changes. *Fallback:* the editor starts itself
  again with the project's classes. S3-12 decides.
- **Phase 4b's code moves** from `ember-devtools` to `ember-editor`. F2 in the games goes once the program does all it
  does; the F1 panels stay.

### 2. The workspace
Dear ImGui's docking, from the registered imgui-java 1.92.7.1, and its node editor for the shader graph. The scene is
drawn in the middle by the engine's own renderer. S3-12 confirms docking, thumbnails and text at high display scales.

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

### 7. Shader graphs
A graph writes an ordinary shader asset of ADR3-011, so games and Android builds know nothing of graphs. This takes up
ADR3-011's third alternative.

### 8. Sample assets
The developer's Synty pack is used for the demo. It and what is made from it stay out of git, since the repository is
public and the licence keeps source files within the team.

## Alternatives
1. **Inside each game's dev build, as in Phase 4b** (proposed first). Nothing to load, but no single program for all
   games, and a game that does not start has no editor. The developer chose otherwise.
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
- **A clone without the Synty pack** builds and passes its tests, but the demo's levels need the pack.
- **FBX and OBJ** must become glTF; the developer's Blender does it.

## Risks
- **Loading a project's code** has not been done here; S3-12 tries both ways first.
- **Docking in imgui-java** has not been used here. S3-12 tries it first; without it, panels keep fixed places.
- **Tiles and terrain on the phone.** S3-13 measures before their formats are fixed.
- **Size.** Twenty-three tasks, two spikes and a guide chapter. The tile step is useful alone, so the phase can
  pause after it.

## Impacted specifications
`EDITOR_REQUIREMENTS.md`, `ROADMAP.md`, `IMPLEMENTATION_PLAN.md`, `TECHNICAL_DECISIONS.md`, `ARCHITECTURE.md`,
`VISION.md`, F3-003 (prefabs), F3-055 to F3-059. New specs F3-102 to F3-124.

## Amendment (the developer, 2026-12-26)
Simple level shapes are made in the editor (F3-170): boxes, ramps, stairs, walls with openings, and faces that can be
pulled and cut, to try a level's measures before anything is modelled. Unity's ProBuilder is the example. It replaces "no modelling in
the editor" for these shapes only; characters, props, UVs by hand, rigging and animation stay in Blender.
