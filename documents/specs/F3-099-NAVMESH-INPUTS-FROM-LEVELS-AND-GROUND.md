# F3-099 — Navmesh inputs from levels, maps and generated ground

- Status: Implemented 2026-12-21 (I3-1040), measured on desktop only; approved by the developer 2026-12-21 with the
  rest of Phase 6's specs (F3-095 to F3-101), every proposal as written. Where the code differs from the text below,
  the implementation notes at the end say so
- Phase: 6
- Module / package: `ember-nav` (`ember.nav`: levels and maps); `kit-nav` (new; `dev.ember3d.kit.nav`: generated
  ground); `tools/asset-tools` (baking)
- Depends on: F3-095, F3-098, F3-021 (level loading), F3-057 (maps), F3-078 (generated ground), F3-090 (places)
- Tasks: I3-1040

## Goal
Make navmesh input from what games already have, without hand-written triangle lists: **glTF levels and maps**
(their floors, walls and props, marked by custom properties), and **generated ground** (`kit.procgen`'s areas, their
places and scattered props). Hand-made levels can be **baked** to a file by the asset tools and read at loading.

## Scope
- **Level and map properties** (glTF `extras` and map object fields, as `collider` and `prefab` today): `nav` with
  `walk` (default for nodes with a `collider`), `block` (cut out), `ignore` (left out: grass, small clutter), or an
  area name (`water`, `door`, a game's own); `navLink` on an empty node with children `start` and `end` and
  properties `kind`, `bothWays`, `radius`, `id`. Nodes without a collider and without `nav` are left out.
  The words are documented with the other level words (F3-062's word list).
- **`NavLevelInput`** (`ember.nav`): fills a `NavInput` from a loaded `Level` or `MapFile` and the models' geometry
  (`ModelGeometry`), with each node's world transform; also a `NavTileSource` over the same input, for tiled meshes.
  Reads only `ember-core` types (rule 8).
- **Baking** (`tools/asset-tools`, desktop only): a Gradle task `bakeNavMeshes` builds the meshes named in a game's
  `nav/bake.json` (level id, settings) and writes `<level>.navmesh` beside the level, with the settings' hash; the
  manifest lists them as binary assets. A game reads the bytes through `ember.assets` and calls `NavMeshBytes.read`; if
  the hash differs (the level changed), the log says so and the game may build at loading instead.
- **Generated ground** (`kit-nav`, `GroundNavSource`): a `NavTileSource` over `kit.procgen`'s `Ground`: a tile is the
  area's heights (`addHeights`, the area's sample spacing), its water below the wading depth as `WATER` and deeper as
  `NONE` (F3-082's depths), the places set into it (F3-090: their boxes and ramps as triangles, their props from the
  place's data), and scattered props with bodies as `NONE` volumes from their scatter radius (the same radius the grid's
  `NavObstacle`s use). Tiles are the ground's areas (32 m), so a tile is ready when its area is made (F3-078) and the
  streamer (F3-098) follows the ground's streaming.
- **`kit-nav` module:** `api project(':kits:kit-gameplay')`, `api project(':ember-nav')`; module check entry
  `':kits:kit-nav': [':ember-core', ':ember-nav', ':kits:kit-gameplay']` (rule 8); games and demos may use it.

## Non-goals
- Inputs from `ember-physics` bodies: neither `ember-nav` nor `kit-nav` may see physics (rule 8). A game with physics
  adds its static shapes' triangles itself (a few lines, shown in the guide), or uses the level and ground sources,
  which already hold the same shapes.
- Changing `kit.procgen`'s grid builder (`GroundNavBuilder`, `GroundNav`): both stay; a game may have both a grid and a
  navmesh over the same ground.
- An editor view of the navmesh (Phase 7); until then the dev tools' debug drawing shows it in play.

## User-facing behaviour
A level made in Blender with the Ember add-on gets a navmesh without extra work: floors with colliders are walked,
walls block, nodes marked `nav: water` cost more, and empty nodes with `navLink` give jumps and ladders. On
generated ground the mesh follows the terrain, wades shallow water, avoids deep water and goes round props.

## API sketch
```java
// dev.ember3d.nav
@PublicApi public final class NavLevelInput implements NavTileSource {
    public NavLevelInput(Assets assets);
    /** Adds the level's nodes as the {@code nav} words say; returns the triangles added. Not per frame. */
    public int add(Level level, NavInput out);
    public int add(MapFile map, Level base, NavInput out);
    public boolean tileInput(int tileX, int tileZ, NavInput out);   // over what add() collected
    public void setTiling(NavMeshSettings settings, BoundingBox bounds);
}

// dev.ember3d.kit.nav (kit-nav)
@PublicApi public final class GroundNavSource implements NavTileSource {
    public GroundNavSource(Ground ground, NavMeshSettings settings);
    public float wadingDepth = 0.6f;                      // deeper water is not walked (F3-082)
    public boolean tileInput(int tileX, int tileZ, NavInput out);   // false until the area is made
}
```
`nav/bake.json`:
```json
{ "meshes": [ { "level": "levels/tower.gltf", "settings": { "cellSize": 0.25, "tileSize": 0 } } ] }
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** `levelInput.add(level, input); mesh = builder.build(input);` or `new NavStreamer(mesh, new
  GroundNavSource(ground, settings), builds)`.
- **Names:** "level", "map", "ground", "source" as in the engine's other loaders.
- **Units and conventions:** world space, metres; tiles aligned to the ground's areas.
- **Per-frame calls:** none; sources are called by the worker or at loading. `GroundNavSource.tileInput` runs on the
  nav worker and reads the ground's area data, which must not change while read: it copies the heights first on
  the main thread when the area is made (F3-098's request carries the copy).
- **Cost:** `add` walks the level's geometry once; baking is offline.
- **Internal state:** no geometry arrays are handed out.
- **Misuse:** an unknown `nav` word → a `LevelException` naming the node and the words allowed; a `navLink` without
  `start` or `end` → the same; a baked mesh with another hash → a warning and `null` from the game's helper.

## Data model
The words `nav` and `navLink` in node extras and map objects; `nav/bake.json`; `.navmesh` files (F3-095's format).

## Dependencies
`ember-nav`: `ember.scene3d`, `ember.assets` (geometry), F3-095. `kit-nav`: `kit.procgen`, `ember-nav`.
`tools/asset-tools`: `ember-nav` at build time only.

## Lifecycle/resource ownership
Sources hold references to the level or ground they read and live as long as the mesh they feed.

## Error handling
As in the API review.

## Performance considerations
`add` for a 100 × 100 m level at most 50 ms on the phone (at loading); a ground tile's input at most 2 ms of main
thread time to copy, the rest on the worker. A baked 100 × 100 m mesh read in at most 100 ms (F3-095).

## Worked example
```java
NavInput input = new NavInput();
new NavLevelInput(assets).add(level, input);
NavMesh mesh = new NavMeshBuilder(settings).build(input);
```
In Blender: a node `Ledge.Link` with `navLink: true`, `kind: drop`, children `start` and `end`.

## Acceptance criteria
1. The demo's level (F3-101) built from its glTF gives a walkable mesh on every floor with a collider, none inside
   blocks, water areas where marked, and its three links.
2. Baked and read, the level's mesh equals the one built at loading; changing a node changes the hash and the warning
   shows.
3. On Tumble Valley's seed 7 sector, the ground source gives tiles whose mesh reaches every gate of every area from
   the others, as `GroundNavBuilderTest` does for the grid, and keeps out of deep water.
4. The module check refuses `kit-nav` depending on `ember-physics`.

## Tests
`NavLevelInputTest` (1, words, errors), `NavBakeTest` (2), `GroundNavSourceTest` (3), the module check (4).

## Risks/open questions
1. **Shared data across threads:** the ground's areas are made on the main thread in steps; the source must copy an
   area's heights before the worker reads them (as stated). Places and props are copied the same way.
2. **Binary assets:** if `ember.assets` has no binary asset type, a small one is added in this task (named in the
   plan; rule 10 allows it there).

## Implementation notes (I3-1040, 2026-12-21)
- `NavLevelInput`, the level word `nav` (registered by `NavKit`, so the Blender add-on and the map editor know it from
  the component schema) and the property `navLink`; `NavBake` with the Gradle task `bakeNavMeshes`; the module `kit-nav`
  with `GroundNavSource`.
- **Closed shapes have no walkable inside.** A box's floor is a floor to a mesh builder, too. `NavInput.addSolid` finds
  the closed convex parts of a mesh (boxes, pillars, wedges) and marks their inside as `NONE`; flat tops stay walkable.
- **What an area's name means:** with a `collider`, or on an open sheet, the mesh is ground of that area; a closed mesh
  without a collider only marks the ground inside it (a pool's box).
- **Links:** the children's names are, or end with, `start` and `end`, since names are unique in a level; the number
  Blender adds to copies (`.001`) does not count. A map object gives `"start": [x, y, z]` and `"end"` in `properties`.
  `kind` is `jump` unless given, `bothWays` false, `radius` 0.5 m, `id` 0.
- **Baked files** carry a hash of their input beside the settings' one (`NavMeshBytes` format 2; files of format 1 are
  refused with a message). `NavMeshBytes.readBaked(bytes, settings, input)` returns null with a warning when the level
  or the settings have changed.
- **Generated ground:** heights are split triangle by triangle into ground, water and deep water, along the diagonal the
  ground is drawn with. Props and trunks are closed by circles of their radius and the agent's.

```java
GroundNavSource source = new GroundNavSource(ground, settings)
        .setProps(groundBuilder)                          // scattered props and trees
        .setPlaces(placeSolids, footprints, maps);        // hand-made places: solids, crates, their maps
NavMesh baked = NavMeshBytes.readBaked(assets.get("nav.tower", byte[].class), settings, input);
```

**Good to know**
- Run `assetManifest` after the first `bakeNavMeshes` of a level: the new file gets the ID `nav.<name>` and the type
  `binary`.
- A game's own areas go into `nav/bake.json` as `"areas": ["mud"]`, in the order the game defines them.
- Prefabs are left out of a level's input. Give them a `MeshObstacle`.
- A prop that is broken or pushed away stays closed until its tile is built again.
- `NavLevelInput` reads entities where they are now: add the level before anything moves, or a baked mesh does not fit.

**Checked**
- `NavLevelInputTest` (criterion 1, with a test level of its own, since F3-101's is not made yet: every floor, blocks,
  a turned block, a pool, a lawn, a ramp, three links, solo and in tiles; maps loaded or not; words, errors, hashes and
  the warning), `NavBakeTest` (2, for a level and a map), `GroundNavSourceTest` (places' words, wading depths, tiles
  built again) and `ValleyNavMeshTest` (3), `ModelAssetsTest` (binary assets, node lists), `ArchitectureTest` of
  `kit-nav`.
- Criterion 3: seed 7's valley has 40 ways between the gates of its areas, all found; 1157 samples of deep water, none
  on the mesh. Both jump passages are walkable round their blocks, as F3-091 has them.
- Criterion 4: with `api project(':ember-physics')` put into `kit-nav`, `verifyModuleDependencies` fails and names it
  (tried by hand, then taken out).
- Desktop: reading the 40 x 40 m test level 0.3 ms, a sheet of 20,000 triangles 2.7 ms; a valley tile's input 0.27 ms
  median, 0.75 ms at the 95th percentile.
- Not checked: the phone's times (F3-101's), and `nav` typed in Blender itself.

**Deviations**
- **Tiles are not the ground's areas.** Areas are centred on multiples of 32 m and tiles count from the origin, so a tile
  lies over up to four areas. It is built with those that are loaded. New: `NavTileSource.version(tileX, tileZ)`, by
  which `NavStreamer` builds a tile again when an area under it comes or goes (`Ground.versionAt`).
- **`wadingDepth` is 0.9 m, not 0.6 m:** `AreaChecks` promises ways through an area only down to `MAX_WADE`; 0.6 m would
  cut some.
- `tileInput` runs on the main thread, as F3-098 has it, so nothing is shared with the worker.
- `GroundNavSource.setProps` and `setPlaces` added: the ground alone does not know its props, nor a place's solids. With
  `PhysicsPlaceSolids` a game passes in the physics' boxes without `kit-nav` seeing physics.
- Added: `NavInput.addSolid` and `hash`, `NavMeshSettings.read`, `NavLevelInput.clear`; in `ember-core` the asset type
  `binary` (`byte[]`; risk 2), `ModelNode` (nodes that make no entity, such as a link's ends) and `Level.world()`.
- `tools/asset-tools` now depends on `ember-core` and `ember-nav`, with libGDX's headless backend: the baker loads a
  level as a game does.
- No links are made for the jumps in hand-made places; a place's map has no level to read them from yet.
