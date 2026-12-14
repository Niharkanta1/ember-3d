# F3-037 — Blender add-on

- Status: Implemented (2026-12-14); approved by the developer 2026-12-14
- Phase: 3
- Module / package: `tools/blender-addon` (Python, runs inside Blender; a Gradle project only for its opt-in checks);
  sample scenes in `assets-src/blender/`
- Depends on: ADR3-003 amendment 1 (Blender add-on before the editor), ADR3-006 (levels and rooms from Blender),
  F3-003 (component schema), F3-021 (level node properties), F3-023 (level colliders), F3-035 (room modules)
- Task: I3-410

## Goal
Author levels and room modules in Blender without typing custom properties by hand. An "Ember" panel marks objects,
checks the scene against the engine's own rules and exports glTF in one click, so what Blender writes is exactly what
`LevelLoader` and `RoomModules` accept, and a mistake shows in Blender with the object's name instead of at load time.

## Scope
- **Blender versions:** a Blender extension (`blender_manifest.toml`), which needs Blender 4.2 or later. It is tested
  on the installed 5.3.1 only; 4.2 is the declared minimum because the APIs used (custom properties, panels, the glTF
  exporter's options, `save_post` handlers) are unchanged since then. It installs with "Install from Disk" from a zip
  that a Gradle task builds.
- **Custom properties are the only state.** The panel reads and writes the object's own custom properties (the keys
  F3-021, F3-023 and F3-035 define). Nothing is stored in add-on property groups, so a file edited by hand, by script
  or without the add-on means the same thing, and export writes exactly what the panel shows.
- **The panel** (3D view sidebar, tab "Ember"), on the active object:
  - **Marker**, one of: none, prefab, spawn point, room, socket. Choosing one sets its key and removes the keys of
    the others (a node is one thing):
    - prefab: `prefab` from a list of the manifest's IDs that start with `prefab.` (any manifest ID may be typed);
    - spawn point: `spawn` tag;
    - room: `room` role, `width`, `depth` (1–16), `weight` (> 0, default 1), `tags`;
    - socket: `socket` tag, `width` in metres (0 = unspecified), and a read-only line with the cell and side it sits on
      (or why it is on none), plus **Snap to edge**: moves and turns the object to the nearest outer edge middle of
      the room's footprint, facing out.
  - **Collision:** `collider` (none, box, circle) and `trigger` (adds `"Collider.trigger": true`, F3-023), and `hidden`.
  - **Components:** add a component from the schema's list, then edit its fields with widgets by kind; each field is
    a `Component.field` custom property. Fields equal to their default are not written. Remove removes its keys.
  - **Check** and **Export** buttons and the problem list (below).
- **Values by kind** (`ComponentSchema` kinds, written as glTF `extras` the loader already reads): `int`, `long` →
  integer; `float`, `double` → float; `boolean`; `string`; `enum` → a list of the schema's values, stored as the name;
  `color` → a colour picker stored as `"#RRGGBBAA"`; `vector2`, `vector3` → float arrays; `rotation` → three floats,
  Euler degrees `[yaw, pitch, roll]`; `rectangle`, `floats` → float arrays; `stringMap` and `params` → a JSON text
  field. A value the add-on cannot show as a widget (typed by hand) is shown as text and checked.
- **Project settings** (add-on preferences, so one Blender serves one game at a time):
  - the game's assets folder (`core/assets`), where `manifest.json` is read and exports go;
  - the schema file, default `<game>/android/build/generated/ember-component-schema.json` (written by the existing
    `emberComponentSchema` task); without it, the Components section is disabled and checks skip component fields,
    with a warning naming the Gradle task.
  - The manifest and schema are re-read when the panel's **Reload** is pressed or the file's time changes.
- **Scene settings** (stored in the `.blend` as scene custom properties under `ember_`, never exported): export path
  relative to the assets folder (for example `rooms/room-cross.gltf`), what to export (the whole scene or one
  collection), the grid cell size (default 12 m), and live link on or off.
- **Checks** collect every problem with the object's name, as errors (the engine would refuse the file: export is
  blocked) or warnings (export goes ahead):
  - errors, mirroring `LevelLoader` (F3-021, F3-023): unknown prefab (not in the manifest), unknown component or field,
    a value of the wrong type, an enum value not in the list, `collider` not `box` or `circle`, an empty `spawn` tag;
  - errors, mirroring `RoomModules` (F3-035), when the scene has a room node: one room node only, `room`, `width`,
    `depth`, `weight` valid, every socket on the middle of an outer cell edge (5 cm) and facing out (10°), no empty
    socket tag, no two sockets on one edge;
  - warnings: the export path is not in the manifest (the game cannot load it until it is added); no schema file;
    a socket but no room node; a prefab or spawn node with a mesh that has modifiers (the mesh is a placeholder).
  - Two objects with one name cannot happen in Blender; F3-021's duplicate check is not needed.
- **Export:** Blender's glTF exporter with fixed options: glTF separate (`.gltf` + `.bin`, textures beside it), +Y up,
  custom properties (`export_extras`), punctual lights, modifiers applied, the chosen scene or collection only, no
  cameras, no animation unless the scene has actions. Then "Exported rooms/room-cross.gltf (12 nodes)" in the status
  bar. Export runs the checks first and stops on errors.
- **Live link:** when on, every save of the `.blend` runs check and export (`bpy.app.handlers.save_post`); errors are
  reported and nothing is written. The running dev build reloads the changed model asset with its existing asset
  watcher. Rebuilding a loaded level's entities on reload is the game's step; `demo-empty` gets that step (a level
  reload when its model asset changes) so the link can be seen working.
- **Coordinates in Blender:** glTF is +Y up, Blender +Z up, and the exporter converts glTF (x, y, z) from Blender
  (x, z, −y). So F3-035's grid in Blender is: cell (i, j) centred at Blender (i × cell, −j × cell, 0), the footprint
  spreading along +X and −Y; a socket faces out when its local −Y axis points out of the room. The panel and Snap to
  edge do this conversion, so authors do not need to; the guide states it.
- **Sample scenes:** `assets-src/blender/sample_scenes.py` builds the test scenes with the add-on's own functions (a
  level like `demo-empty`'s room, F3-035's cross and hall rooms, and one scene per error); the checks below run them.
- **Build:** `tools/blender-addon` is a Gradle project with tasks:
  - `addonZip`: the installable zip in `build/`;
  - `blenderCheck` (opt-in, `-Pblender=<path to blender.exe>` or `BLENDER` in the environment): runs Blender headless
    with the Python tests, exports the sample scenes into `build/export/`, then runs `ember-core`'s
    `BlenderExportTest` on them. Without a Blender path the task says so and does nothing; `gradlew check` does not
    depend on it, so machines without Blender still build.

## Non-goals
- Modelling help, material authoring beyond F3-011's names, animation tools.
- Previewing a prefab's model in Blender (the node stays the author's placeholder).
- A generator preview or anything procgen does at run time (F3-038).
- Editing the manifest from Blender (the check warns; the developer adds the entry).
- Shipping the add-on with games; supporting Blender versions before 4.2.

## User-facing behaviour
1. Install the zip once; in its preferences, set the game's assets folder.
2. Build a room: an empty at the origin, marker "room", role `normal`, width 2, depth 1. Add empties for doors,
   marker "socket", tag `door`, press Snap to edge; the line shows "cell 1, 0, side +X".
3. Pick a crate: select a cube, marker "prefab", choose `prefab.crate`; add component `Health`, set `max` 30.
4. Press Export (or save with live link on): the problems list is empty, the status bar says what was written, and
   the running game shows the change.
5. Move a socket off its edge: Check lists `socket-2: not on the middle of an outer cell edge (nearest: cell 1, 0,
   side +X, 0.40 m away)` and Export refuses to write.

## API sketch
The add-on's "API" is the files it writes and the panel; its Python modules are internal. Layout:

```
tools/blender-addon/
  build.gradle                       addonZip, blenderCheck
  ember_tools/                       the extension (zipped as is)
    blender_manifest.toml            id "ember_tools", blender_version_min "4.2.0"
    __init__.py                      register / unregister
    preferences.py                   assets folder, schema file
    project.py                       Project: manifest IDs, schema; reloads when files change      (no bpy)
    properties.py                    marker keys, value conversion by kind                         (no bpy)
    checks.py                        check(nodes, project, cell) -> list[Problem]                  (no bpy)
    grid.py                          F3-035's grid in glTF space, Blender<->glTF axes, snapping    (no bpy)
    scene.py                         Blender objects -> plain node records (name, props, matrix, mesh, modifiers)
    panel.py                         the "Ember" panel and its operators
    export.py                        check + glTF export; the save_post live link
  tests/
    run_tests.py                     entry for blender --background --python; runs unittest, exports samples
    test_checks.py, test_grid.py, test_properties.py
assets-src/blender/sample_scenes.py  builds the sample scenes
ember-core/src/test/java/dev/ember3d/scene3d/BlenderExportTest.java   skipped unless -Dember.blenderExport=<dir>
```

```python
# checks.py — pure Python, so it is unit-tested without Blender's UI
@dataclass(frozen=True)
class Node:
    name: str
    props: dict            # the custom properties, as exported to extras
    matrix: tuple          # world matrix in glTF axes, 16 floats, column-major
    has_mesh: bool
    has_modifiers: bool

@dataclass(frozen=True)
class Problem:
    node: str              # "" for the scene
    message: str
    error: bool            # False: warning

def check(nodes: list[Node], project: Project, cell_size: float, export_path: str) -> list[Problem]: ...

# grid.py
def socket_place(x: float, z: float, yaw_deg: float, width: int, depth: int, cell: float) -> Place | Miss
def snap(x: float, z: float, width: int, depth: int, cell: float) -> tuple[float, float, float]   # x, z, yaw
def to_gltf(blender_matrix) -> tuple;  def from_gltf(gltf_matrix) -> tuple
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Names:** marker, prefab, spawn point, room, socket, collider, trigger: the words of F3-021, F3-023 and F3-035;
  "check" and "export" as the buttons say.
- **One source of truth:** the custom properties; the engine's rules are mirrored in `checks.py` and kept honest by
  `BlenderExportTest`, which loads the exported samples with the real `LevelLoader` and `RoomModules`.
- **No new engine API.** The only engine-side additions are a test class and `demo-empty`'s level reload.
- **Defaults:** settings default to what the engine defaults to (cell 12 m only as an initial value; the game's cell
  size is the author's to set).

## Data model
- Written: glTF 2.0 files whose node `extras` are F3-021's flat keys (`prefab`, `spawn`, `hidden`, `collider`,
  `Component.field`), F3-035's (`room`, `width`, `depth`, `weight`, `tags`, `socket`, `width`) and F3-023's
  `Collider.*`. No new keys.
- Read: `manifest.json` (entry IDs) and `ember-component-schema.json` (`version` 1; components, fields, kind,
  default, enum values). An unknown schema `version` disables the Components section with a warning.
- Stored in the `.blend` only: scene keys `ember_export_path`, `ember_export_collection`, `ember_cell_size`,
  `ember_live_link`; the exporter is told to leave scene extras out.

## Dependencies
- Blender 4.2+ and its bundled Python and glTF exporter. No Python packages, no new Java dependency (the register in
  `TECHNICAL_DECISIONS.md` already records the add-on as Blender-only).
- `ember-core` (test only) for `BlenderExportTest`.

## Lifecycle/resource ownership
- `register()` adds the panel, operators, preferences and the `save_post` handler; `unregister()` removes all of them
  (Blender's extension reload must leave nothing behind).
- `Project` caches the manifest and schema per assets folder and re-reads them when their modification time changes.

## Error handling
- Scene problems: the panel's list, also printed by `blenderCheck`. Errors block export; warnings do not.
- Missing or unreadable manifest or schema: a warning in the panel with the path; the panel still edits markers.
- Exporter failure: Blender's message in the status bar; no partial file is left (export to a temporary name in the
  same folder, then replace).

## Performance considerations
- Checks walk every object once (sample scenes: tens of nodes; a large level: hundreds), in Python, on button press or
  save only; the panel's socket line checks one object per redraw.
- Export time is Blender's exporter; nothing is added per frame.

## Worked example
`sample_scenes.py` builds "room-hall": an empty `room` (role `normal`, width 2, depth 1), a 24 × 12 m floor, walls,
sockets `socket-w` at Blender (−6, 0, 0) and `socket-e` at (18, 0, 0) snapped to face out, and a crate prefab with
`Health.max` 30. Export writes `build/export/rooms/room-hall.gltf`. `BlenderExportTest` loads it:
`RoomModules.get("room.hall")` → width 2, depth 1, sockets (0, 0, −X) and (1, 0, +X); `LevelLoader.load` at every
quarter turn → no problems, the crate has `Health.max` 30. The error scenes each give exactly their problem in
Blender, and the same scene exported by the test script without the checks (test only) is refused by the engine with the matching message.

## Acceptance criteria
1. The zip installs in Blender 5.3.1 and the panel works on prefab, spawn, room, socket, collider, trigger, hidden
   and component fields of every kind the schema lists.
2. Custom properties are the only state: a sample scene marked by script without the panel exports the same.
3. Check finds every listed error and warning, with the object name; Export refuses on errors.
4. Snap to edge places sockets that `RoomModules` accepts at every quarter turn.
5. Exported samples load in `BlenderExportTest` through `LevelLoader` and `RoomModules` with the expected result;
   every error scene is also refused by the engine (the checks never pass what the engine refuses).
6. Live link: saving the `.blend` updates `demo-empty` running on desktop without a restart.
7. `gradlew check` still passes on a machine without Blender.

## Tests
- **Python unit tests** (`unittest`, run inside Blender headless): `checks.py` rule by rule; `grid.py` socket places
  and snapping at all sides, against values from `RoomGridTest`; `properties.py` conversion of every kind and default
  omission.
- **Scene tests** (`run_tests.py`): build the sample scenes, check, export, compare the problem lists with expected
  ones.
- **`BlenderExportTest`** (JUnit, `ember-core`, skipped without the export folder): load exported samples; error
  scenes forced out are refused with the matching problem.
- **Manual:** install the zip in Blender 5.3.1, author a room in the UI, live link to `demo-empty` on desktop; a
  screenshot of the panel and the game in the implementation notes.
- Commands: `gradlew -q :tools:blender-addon:blenderCheck -Pblender=<path>` and `gradlew check --continue`.

## Risks/open questions
1. **Mirrored rules drift** from the engine's when a rule changes. Mitigation: `BlenderExportTest` runs every error
   scene through the engine; a rule change in `LevelLoader` or `RoomModules` must update `checks.py` (noted in both
   classes' comments).
2. **The schema lives in an Android build folder** (`emberComponentSchema` is defined in the Android app script).
   Fine for now; a desktop-side task could be added later if a game has no Android module.
3. **Exporter option names** change between Blender versions; `export.py` passes only options that exist in 4.2 and
   5.3, and the scene tests catch a rename on the installed version.
4. **Live link and level rebuild** is shown in `demo-empty` only; a general "reload the level when its asset changes"
   helper may be wanted later (F3-039 reloads rooms on its own terms).

## Implementation notes (2026-12-14, I3-410)
- **Delivered:** `tools/blender-addon/ember_tools/` (the extension: `grid.py`, `properties.py`, `project.py`,
  `checks.py` without bpy; `scene.py`, `preferences.py`, `panel.py`, `export.py`, `__init__.py` with it),
  `tools/blender-addon/tests/` (unit tests, `run_tests.py`, a test game project), `assets-src/blender/sample_scenes.py`
  (3 good samples, 10 error samples), `BlenderExportTest` in `ember-core`, `addonZip` and `blenderCheck` tasks, and
  `demo-empty`'s level reload (`EmptyScene.onAssetReloaded`).
- **Checks run:** `blenderCheck` with Blender 5.3.1: 14 Python unit tests; 13 samples, each with exactly its expected
  errors; `BlenderExportTest` 5 of 5 (levels and rooms load; every error sample is refused by the engine with the
  add-on's problem). The zip passes `blender --command extension validate`. Live link, scripted in Blender 5.3.1's UI
  with a throwaway user folder: two saves, two `Reloaded level.room` in the running `demo-empty`, the moved crate and
  column on screen (`F3-037-live-link.png`); the panel on a prefab node (`F3-037-panel.png`; for that screenshot only
  the script showed the panel in the sidebar's "Item" tab, since the open tab cannot be switched by script).
- **Engine fix found by the samples:** `LevelLoader` took a node's rotation with `Matrix4.getRotation(q, true)`,
  which normalizes rows; a Blender cube scaled (1.5, 0.25, 0.5) and turned 30° came out turned 32.1°. New
  `LevelLoader.rotationOf` divides the columns by the scale first (`LevelLoaderTest`
  `aTurnedUnevenlyScaledPoseKeepsItsRotationAndScale`; the slab sample in `BlenderExportTest`). F3-021's test rooms
  never had scaled, turned nodes.
- **Deviations from the spec:**
  1. **Lights export in Blender's RAW mode** (not in the spec): a light's Power in Blender becomes the engine's
     intensity as is. The default physical mode turned 300 W into intensity 16,305 and washed the room out white;
     `demo-empty`'s own lamp is 25.
  2. **Scene settings** are a registered property group `scene.gltf_ember`, not `ember_*` custom properties: the glTF
     exporter writes scene custom properties to the file's extras but skips names starting with `gltf`.
  3. **Fields are written when added**, even with their default value; "defaults are not written" would have meant
     export changing what the panel shows. Remove a field with its × button.
  4. **Rectangles, string maps and shader parameters** are objects (Blender dictionaries), as `FieldSetter` reads
     them, not float arrays or JSON text; the panel shows them read-only (set by script or by typing in Blender's
     Custom Properties panel).
  5. **An empty spawn tag is a warning**, not an error: `LevelLoader` accepts it.
  6. **Exports are copied over the old files** from a temporary folder outside the assets (buffers first, `.gltf`
     last); renaming over them made the asset watcher report deletions.
  7. The dev scripts' `capture-window.ps1` and `crop.ps1` now accept absolute output paths (found here).
- **Not verified:** Blender 4.2 (only 5.3.1 is installed); every panel button clicked by hand (the panel was driven
  by script and looked at, not clicked through); a socket's line and Snap to Edge in the UI (both are covered by the
  samples, which use the same functions).
- **Full check** (`gradlew check --continue`, twice): 962 tests, 2 failures, both allocation tests unrelated to this
  task: `ParticlesAllocationTest` (752–896 bytes; also fails on commit `0cbeb81` in a clean worktree) and
  `CombatAllocationTest` (960 bytes; fails in this checkout even with every change of this task stashed, passes in a
  clean worktree of `0cbeb81`). Both measure stray allocations and depend on the machine's build state; a follow-up.
