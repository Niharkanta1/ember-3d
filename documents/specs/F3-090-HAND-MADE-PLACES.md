# F3-090 — Hand-made places on generated ground

- Status: Implemented 2026-12-20 (I3-940); the phone's hash of the heights (criterion 2) and pictures of the demo's
  places and the editor (criteria 1 and 3, seen) are still to be made
- Phase: 5b
- Module / package: `kit-gameplay` (`kit.procgen`); `ember-devtools` (the map editor); `ember-core` (`ember.scene3d`
  map files)
- Depends on: F3-057 (map files), F3-058 (map editor), F3-059 (rooms in the editor), F3-063 (moving platforms),
  F3-078 (ground), F3-079 (scattering), F3-086 (no floor over another)
- Tasks: I3-940

## Goal
Set **hand-made places** into the generated ground for what a generator does badly (GD3-002): the boss's arena, the
safe place, jump passages with moving platforms, ruins with ramps. Made in the map editor, they are flattened or
shaped into the ground where they stand, kept out of scattering, and checked so that no floor lies above another.

## Scope
- **A place** is a map file (F3-057) with a **footprint** (its bounds in plan, in plan cells of 32 m or smaller in
  metres) and **ground rules** in the map's header:
  - `ground: "flatten"` (to the place's base height, with a blended rim of `rim` metres), `"keep"` (the generated
    ground stays; the place sits on it, its objects dropped onto the ground at load), or `"carve"` (the place brings
    its own floor; the ground is lowered under it by `depth`);
  - `gates`: which sides connect, at which offsets, so the plan's paths and gates meet them;
  - `role` (for the generator: `boss`, `safe`, `passage`, any game tag) and `weight`.
- **The generator** (`SectorGenerator`) uses places as room modules with their roles (F3-059 already made maps usable
  as rooms in the editor); `areas.json` names which places may appear and where (special places by role as today).
- **Building:** `GroundBuilder` (F3-078) asks the place's ground rule while making heights, so the change is part of
  the heights (the same on every device; covered by the heights' fixed hashes with a place in them); scattering and
  cover (F3-079, F3-080) skip the footprint; the place's map objects are loaded on top as a step of the area's build
  (moving platforms, ramps, props, spawns, triggers).
- **The editor** (`ember-devtools`): opening a place shows it **on sample ground** made from a seed and theme the
  designer picks (a dropdown), with its ground rule applied, and the footprint and gates drawn; a **Check** button runs
  the checks below; places save as map files.
- **Checks** (in the editor and when the game loads a place):
  1. no floor above another (F3-086's rule: walkable surfaces overlapping in plan by more than a cell at heights more
     than 2 m apart);
  2. every gate reaches every other on foot (F3-079's walk check over the place's own grid on the sample ground);
  3. moving platforms' paths stay within the footprint.

## Non-goals
- Editing the generated ground by hand (sculpting).
- Places that span two plan cells' worth of different themes (a place takes its area's theme for colours).

## User-facing behaviour
The boss's arena is a flattened ring with pillars and barrels; the safe place sits on a levelled terrace; jump passages
with moving platforms cross gaps; all appear in generated sectors among the natural areas.

## API sketch
```java
// kit.procgen
@PublicApi public final class PlaceRules {                  // read from a map file's header
    public enum Ground { FLATTEN, KEEP, CARVE }
    public Ground ground; public float rim; public float depth; public float baseHeight;
    public List<PlaceGate> gates; public String role; public float weight;
    public static PlaceRules read(MapFile map);
}
@PublicApi public final class PlaceChecks {
    public enum Failure { NONE, FLOOR_OVER_FLOOR, GATE_UNREACHABLE, PLATFORM_OUTSIDE }
    public Failure check(MapFile place, AreaGround sample, CheckReport report);
}
// GroundRule learns places
public int heightMm(AreaPlan area, int ix, int iz);          // AreaPlan now carries its place, if any
```
The editor's additions are panels and buttons, not public API.

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** make a map in the editor, set its ground rule and gates in the header panel, save; list it in
  `areas.json`.
- **Names:** "place", "footprint", "flatten", "carve", "rim" as GD3-002 and common level-design words.
- **Units and conventions:** metres; gates by side (`north`, `east`, `south`, `west`) and offset in metres.
- **Per-frame calls:** none.
- **Cost:** checks are flood fills over the place's grid (named; editor and load only).
- **Internal state:** none.
- **Misuse:** a place larger than its declared footprint → error at load naming the object outside; a gate off the
  footprint's edge → error naming the gate.

## Data model
Map file header gains `place` (ground rule, rim, depth, gates, role, weight); `areas.json` names places. Version 2 of
the map format, read with version 1 maps unchanged (a migration that adds no header).

## Dependencies
`kit.procgen` on `ember.scene3d` (map files); the editor on `kit.procgen` for sample ground (`ember-devtools` may use
the kits it edits, as today with prefabs).

## Lifecycle/resource ownership
A place's objects belong to its area and are destroyed with it; moving platforms as F3-063.

## Error handling
Checks fail with `ProcgenException` naming the place, the failure and the cells; the editor shows them in red.

## Performance considerations
Loading a place's objects is part of the area's staged build (at most 2 ms a step on the phone, 10 objects a step).

## Worked example
```json
{ "version": 2, "environment": "env.quarry",
  "place": { "ground": "flatten", "rim": 4, "baseHeight": 0, "role": "boss", "weight": 1,
             "footprint": [32, 32], "gates": [ { "side": "south", "offset": 16 } ] },
  "objects": [ { "name": "pillar-1", "prefab": "prefab.pillar", "position": [8, 0, 8] } ] }
```

## Acceptance criteria
1. A flatten place appears level with a smooth rim in generated ground; a carve place sits in its hollow; a keep
   place's objects rest on the ground.
2. The heights with places hash the same on desktop and the phone.
3. The editor shows a place on sample ground for any seed and theme, and its Check finds a floor over a floor, a cut-off
   gate and a platform outside.
4. Scattering and cover leave the footprint free.
5. Version 1 maps load unchanged.

## Tests
`PlaceRulesTest`, `PlaceGroundTest` (flatten, carve, keep, hashes), `PlaceChecksTest`, `MapFileV2Test` (migration),
an editor test for the Check button (headless, as F3-058's).

## Risks/open questions
1. **Places on steep sample ground** may need a large rim; the editor shows how it looks on several seeds so the
   designer can pick a rim.
2. **Map format version 2** is a change to `ember.scene3d`; small and backward compatible.

## Implementation notes (I3-940, 2026-12-20)
**What is where**
- `ember.scene3d` (ember-core): `MapFile` is public (`@PublicApi`), version 2 with an optional `place` object; version
  1 maps read as before, and a `place` in a version 1 map is a problem and left out.
- `kit.procgen`: `PlaceRules` (the header, read and checked; its `RoomModule` with the tag `place`), `PlaceGate`,
  `Places` (the places `areas.json` names in `"places"`), `PlaceChecks` (the three checks), `PlaceSolids` (what the
  objects of a place are, for the checks) and `PlaceSpawner` (loads a place's map with `LevelLoader`). `AreaPlan`
  carries a `Place` (origin, quarter turns, floor); `GroundRule(seed, themes, places)` sets places as the generator
  places their modules and applies flatten or carve to the heights; `GroundRule.placePlan` gives a place alone on
  any cell, for tools. `GroundBuilder.setPlaces` loads the objects as the build's `place` step, after the ground,
  scattering and cover; `GroundBuilder.buildSample` builds one area's ground at once for tools. Scattering and cover
  skip `AreaGround.inPlace`.
- `kit-physics`: `PhysicsPlaceSolids` reads boxes from `RigidBody` (static and kinematic, prefab and `set`) and from
  `"body": "box"` objects, movers from `PathMover.path`/`by`, path points from `PathPoint`.
- `ember-devtools`: the map editor's section "Place on generated ground" (`PlacePanel`): make a map a place, its
  header's settings and gates, sample ground of a seed and theme on the map's own origin, footprint and gates drawn,
  Check with its lines in red. `PlaceSample` holds the logic without ImGui. `EditorOptions.placeSolids`,
  `groundMaterial` and `themePrefix`. `ember-devtools` now depends on `kit-gameplay` (root `build.gradle` and
  `ARCHITECTURE.md`).
- `demos/demo-ground`: four places in `assets/places/`: the arena (flatten, role `arena`, the deepest room of each
  sector, pillars, cover, barrels), the lifts (flatten, a wall across with a lift on each side), the hollow (carve
  1.2 m) and the ruins (keep, wall stubs on the generated ground). `GroundWorldData` reads areas, places and rules
  for the scene and the tests.

**Decided on the way**
- Sides: north is +Z, east +X, south −Z, west −X ("+Z" and the like are read too). A gate's offset runs from the
  footprint's −X corner (north and south) or −Z corner (east and west), and must lie at the middle of a 32 m cell's
  edge (±0.5 m), where the generator's paths meet a room's sides; the mistake lists the offsets that would do.
- The footprint sits in the middle of its whole cells. A map's origin is the footprint's −X, −Z corner, its y = 0 the
  place's floor; the floor is the area's hub height plus `baseHeight`; flatten levels to the floor, carve to the floor
  less `depth`. The rim blends inside the footprint's edge (a smooth step over `rim` metres), so the ground outside a
  place is the same as without it; the heights' `VERSION` stays 1, as heights without places are unchanged.
- A keep place's objects are set each on the ground under it plus its own height.
- The whole place loads in one build step (a place has tens of objects, a few milliseconds on desktop), not ten
  objects a step. (Changed 2026-12-21, F3-094: made in steps within the step budget.)
- `PlaceChecks.check(MapFile, AreaGround)` keeps its own list of problems (`problems()`) rather than a
  `CheckReport`, whose lines are the scatter checks'; `require` throws `ProcgenException` with the place, the failure
  and the cells. `PlaceRules.read(String id, MapFile)` takes the place's ID, which `MapFile` does not hold.
- Floors over floors are `FloorCheck`'s (F3-086), with the generated ground in it as a floor that is solid 1 m
  below its surface, so a wall sunk into the ground leaves no floor under it. Reach walks from the floor nearest the
  first gate's pad, floor to floor at most `AreaChecks.MAX_STEP` (0.4 m) apart, not through water deeper than
  `AreaChecks.MAX_WADE`, riding moving platforms swept every 0.25 m; so a place that passes also passes the build's
  bare-ground walk check (the first demo hollow, 2 m deep, was a pond deeper than wading on ruins ground and the
  build refused it, which `PlaceChecks` had let through with a 0.5 m step and no water).
- Loose props (dynamic bodies) are no walls or floors of a place.
- The game does not run the checks while it plays (`setPlaces(spawner, null)`); `GroundPlacesTest` runs them for
  every place in the demo's data on five seeds. A game may pass `PlaceChecks` to refuse a failing place at build.
- The editor's sample ground stands at cell (3, 5) and is moved so the place's corner is at the map's origin; its
  theme list is the game's `theme.` JSON assets. Without `EditorOptions.placeSolids` the Check sees no objects and
  says so.

**Checked**
- `MapFileV2Test` 3, `MapFileTest` 6, `LevelLoaderTest` 17, `RoomModulesTest`; `PlaceRulesTest` 4 (the worked
  example, 2×1 cells, mistakes, `areas.json`), `PlaceGroundTest` 4 (flatten level with the outside unchanged, carve
  and keep, fixed hashes of heights with places, the generator places and turns places and scattering, grass and
  trees leave the footprint: 68 props and 10,549 tufts beside, none inside), `PlaceChecksTest` 6 (pillars pass; a
  deck is a floor over a floor; a wall cuts the gates off and lifts join them again; a platform out of the footprint,
  a path point out, a path without points; a level place deeper under water than wading; a pit, and `require` names
  the place), `PlaceBuildTest` 3 (the objects load last, keep objects stand on the ground, a failing place stops
  the build with its name), `PhysicsPlaceSolidsTest` 3, `PlaceSampleTest` 4 (headless: a new place is written as
  version 2 and read back, a header mistake is a map problem, a good place passes on three themes and four seeds,
  Check finds the three failures), demo-ground's `GroundPlacesTest` (the four places pass wherever they are set on
  five seeds, an arena in every sector), and its other tests with places in the world.

**Deviations**
- Criterion 2 on the phone and the pictures of criteria 1 and 3 are not made: no phone in this session, and the
  desktop picture harness was lost with the session's scratch folder. The heights' hashes with places are fixed on
  desktop (`PlaceGroundTest`).
- The demo has no hand-made safe place: the camp stays an area of `areas.json`, so the game's start is unchanged.
- The API differs from the sketch as above (`read` with an ID, `check` without a `CheckReport`).
