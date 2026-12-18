# F3-090 — Hand-made places on generated ground

- Status: Draft at template depth 2026-12-18, written with the rest of Phase 5b's specs (F3-076 to F3-094) for one
  review by the developer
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
