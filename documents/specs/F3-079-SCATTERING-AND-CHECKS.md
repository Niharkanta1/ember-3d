# F3-079 — Scattering and the checks

- Status: Implemented 2026-12-18 (I3-850); one bare-ground check step of 2.2 ms on the phone accepted by the
  developer 2026-12-19
- Phase: 5b
- Module / package: `kit-gameplay` (`kit.procgen`)
- Depends on: F3-078 (generated ground), F3-046 (loot tables, for items); spikes S3-10 and S3-11
- Tasks: I3-850

## Goal
Strew each generated area with props and items by **rules from data**, set at rest on the ground, the same on every
device; keep the way between the gates free; and **check** every area before it is used: each gate reached on foot, no
prop inside another, every item reachable. An area that fails is made again with the next number from the seed.

## Scope
- **Scatter rules** (`scatter/<id>.scatter.json`, named by a theme), a list of entries, each with:
  - `prefab` (or a weighted list of prefabs), `count` (min–max per area, or per 100 m²), `spacing` (metres to any
    other scattered object), `slope` (max degrees; round props 2°, barrels 5°, boxes 30°, as S3-10 found),
    `near` (optional: `cliff`, `water`, `gate`, `path`, `group:<tag>` with a distance), `away` (the same, kept away),
    `groups` (size min–max and spread, for barrels that like groups), `turn` (random yaw, or facing the nearest
    cliff for crates at walls), `layer` (`prop` or `item`).
  - Items: entries with `loot` (a loot table, F3-046) instead of a prefab, `near: detour` (a place off the path that
    the walk check reaches, GD3-002's "items lie where a detour leads").
- **Placement**, integer-seeded per area from `SectorGenerator.sectorSeed` and the room index, so it is the same in any
  load order: candidates on a jittered lattice of 1.2 m (S3-10's spacing); each entry takes candidates in a seeded
  order and keeps those that pass its rules; positions are snapped to millimetres; the height comes from `Ground`.
  - **At rest:** a prop's bottom is set on the ground under its footprint (the lowest of four corners, then lifted by
    1 cm), turned to the ground's slope only if its entry says `align: true`; round props only where the ground is
    within 2° of flat.
  - **The way kept free:** no prop within the path's 3 m and its shoulder, nor within 3 m of a gate.
  - Spread over frames: 10 props a step (S3-10), part of the area's staged build after the ground (F3-078).
- **The checks**, on the area's own walkability grid of 0.5 m cells made from the ground (slope ≤ 45° and no step over
  0.4 m between cells is walkable; water deeper than 0.9 m is not, F3-082) minus scattered props' footprints:
  1. every gate reaches every other gate (flood fill);
  2. no two scattered objects overlap (footprint circles, plus height for stacked ones);
  3. every item is reached from a gate;
  4. no prop stands on a cliff edge it would fall off (its footprint on one walkable level).
  - **A failed area** is planned again with `attempt + 1` (the heights stay; scattering uses the new attempt's seed)
    up to 8 attempts; the 9th failure is a `ProcgenException` naming the sector, room and check, which a test of many
    seeds must never see. The attempt number is part of the area's identity for saving (F3-093).
- **Debug view** (dev mode): the walkability grid, the path band and failed checks drawn over the area (`ember.debug`).

## Non-goals
- Grass and trees (F3-080), which are scattered by their own, cheaper lattice; they are checked here only as obstacles
  where their trunks have collision.
- Physics after placement: props are dynamic bodies that fall asleep (F3-060's sleep settings); placement makes sure
  they start at rest.
- Hand-made places (F3-090), which are carved out of the scatter area before it runs.

## User-facing behaviour
Each area has props in groups and at walls, items off the path behind a detour, and a free way between its gates. No
crate sits inside another or rolls away when the area appears.

## API sketch
```java
// kit.procgen
@PublicApi public final class ScatterRules {          // from data
    public static ScatterRules parse(JsonValue json, String source);
    public int entryCount();
    public ScatterEntry entry(int index);
}

@PublicApi public record Scattered(String prefab, String loot, float x, float y, float z, float yawDegrees,
                                   float radius, String layer) { }

@PublicApi public final class Scatterer {
    public Scatterer(PrefabFootprints footprints);    // radius and height of each prefab, read once from prefabs
    /** Plans the objects of one area into {@code out}; seeded, no entities made. Linear in candidates. */
    public void plan(AreaGround ground, ScatterRules rules, long seed, Array<Scattered> out);
}

@PublicApi public final class AreaChecks {
    public enum Failure { NONE, GATE_UNREACHABLE, OVERLAP, ITEM_UNREACHABLE, PROP_ON_EDGE }
    /** Checks one area as planned; fills {@code report} with what failed, if anything. */
    public Failure check(AreaGround ground, Array<Scattered> planned, CheckReport report);
}

/** Spawns planned objects ten a step; part of GroundBuilder's staged build. */
@PublicApi public interface ScatterSpawner {
    int spawn(World world, Scattered object);         // the game's prefab spawn; kit-physics sets bodies at rest
}
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** a theme names its scatter file; `GroundBuilder` plans, checks and spawns; the game only supplies the
  spawner (usually `PrefabLibrary.spawn`).
- **Names:** "scatter", "check", "footprint", "attempt" as GD3-002.
- **Units and conventions:** metres, degrees; yaw 0 faces +Z.
- **Per-frame calls:** spawning steps (10 objects); planning and checks run in the area's build steps.
- **Cost:** `plan` is linear in candidates times entries (about 700 candidates, 10 entries); `check` is a flood fill
  of the area's grid (about 4,200 cells): both bounded and named in the Javadoc; both split into steps if they exceed
  2 ms on the phone.
- **Internal state:** `Scattered` is an immutable record; the planner reuses its candidate arrays.
- **Misuse:** a prefab in a rule that does not exist → `ProcgenException` at load naming file and entry; an entry with
  `slope` over 90 or a negative count → the same, naming the field.

## Data model
`scatter/*.scatter.json`; footprints read from each prefab's `RigidBody` (box half extents or radius); nothing saved
beyond what F3-093 saves (taken items and broken props by area and object index).

## Dependencies
`kit.procgen` → `kit.common`, `ember-core` (`ember.data`, `ember.ecs`). Loot tables through a small interface so that
`kit.procgen` does not depend on `kit.inventory` (`ARCHITECTURE.md` rule 7): `LootRoller`, fulfilled by the game.

## Lifecycle/resource ownership
Scattered entities belong to the area and are destroyed with it by the streamer. Planned arrays are reused per area.

## Error handling
Data errors at load (`ProcgenException`); a 9th failed attempt throws; a spawn that fails (missing prefab at runtime)
logs and skips that object.

## Performance considerations
- Phone: planning, checking and spawning, each step at most 2 ms; 100 props in 10 steps (S3-10: 25 props took 2.9 ms
  median, 7 worst, hence 10).
- Desktop: an area's whole scatter and check under 2 ms.
- Props at rest: 95% asleep 3 s after their area, none moved more than 0.5 m (S3-10's criteria).

## Worked example
```json
{ "entries": [
  { "prefab": "prefab.barrel", "count": [4, 8], "groups": { "size": [2, 4], "spread": 1.2 }, "slope": 5,
    "spacing": 1.0, "near": { "cliff": 6 } },
  { "prefab": "prefab.crate", "count": [6, 10], "slope": 30, "spacing": 1.2, "near": { "cliff": 1.5 },
    "turn": "face-cliff" },
  { "loot": "loot.area-common", "count": [1, 2], "near": { "detour": 8 }, "layer": "item" } ] }
```

## Implementation notes (I3-850, 2026-12-18)
**What is where**
- `kit.procgen`: `ScatterRules` and `ScatterEntry` (data), `PrefabFootprints` (radius, height and lift of a prefab),
  `Scatterer` (the plan; `Scatterer.seed(worldSeed, plan, attempt)`), `Scattered` (one planned object), `AreaChecks`
  with `CheckReport`, `ScatterSpawner`, `LootRoller` and `PrefabScatterSpawner` (spawns by `PrefabLibrary`, sets the
  yaw, rolls items), `ScatterDebugView` (dev overlay), and the package-private `AreaFields` (distance fields to cliff,
  water, gate and path). `AreaGround` gained `attempt()`, `heightAtLocal` and an arc-tangent-free slope test.
- `GroundBuilder.setScattering(scatterer, spawner)` reads each theme's `"props"` JSON asset at once; an area's build
  gains the steps "fields", "ground check", "plan", "check" and "spawn" between the collision and the entity, and
  `scatteredOf(area)` returns its planned objects.
- `kit-physics`: `PhysicsFootprints` reads footprints from each prefab's `RigidBody` and `Transform.scale`.
- `demos/demo-ground`: crate, barrel (a cylinder) and supply prefabs, a scatter file per theme, the debug view of the
  area the player is in, and the scatter steps in "Measure".

**Decided on the way**
- Every part runs within the builder's step budget (1 ms): fields and the checks a row or 512 flood samples at a time,
  the plan a candidate (with its group) at a time, spawning up to 10 objects. Where the deadlines fall does not change
  the plan (`GroundBuilderTest`). The slope tests compare the squared gradient with the squared tangent: the arc
  tangent per sample made the first phone run's parts 4 to 12 ms.
- Items are only placed on samples the gates reach over the bare ground (the ground check keeps them): without that,
  some seeds put every attempt's item on a terrace cut off by a step and failed all nine attempts.
- Planning is deterministic in integers where it matters: positions in millimetres, `StrictMath` for the few sines and
  the yaw; `face-cliff` turns towards the nearest cliff sample within 4 m (the distance field's gradient misled near
  ridges between two cliffs).
- Props keep 2 m plus their radius from samples flagged as path (the flag covers the core and part of the shoulder),
  and everything keeps 3 m plus its radius from a gate's middle.

**Checked**
- `ScatterRulesTest` 5, `ScattererTest` 8 (the plan of 20 areas hashes to a fixed value), `AreaChecksTest` 7,
  `ManySeedsTest` 1, `GroundBuilderTest` 13 (4 new), `PhysicsFootprintsTest` 4, `demo-ground` `ScatterRestTest` 1.
- `ManySeedsTest`: 1,000 seeds, 11,065 areas; 132 (1.2 %) needed a second attempt, none more than a third; the bare
  ground's check never failed. About 6 s on the desktop, in parallel.
- Rest (criterion 4, `ScatterRestTest`, the demo's data, two sectors with Jolt): 262 props, all asleep after 3 s, the
  most any moved 0.29 m.
- Desktop pictures by script: barrels in groups near terraces, crates at the walls, the quarry's stacks; the debug view
  shows unwalkable ground, the path, ground the gates do not reach, the gates, props and items.
- Phone (release, three rounds of 27 areas at 8 m/s, 1154 to 1206 steps a round): worst scatter steps fields 1.29 to
  1.59, ground check 1.25 to 2.20, plan 1.15 to 1.49, check 1.04 to 1.13, spawn 1.26 to 1.49 ms; median frame 19.5 to
  19.6 ms with steps against 19.5 to 19.7 without. The ground's own steps are as in F3-078 (collision up to 3.46 ms).
  Before the budgets and the slope test the same run had scatter steps of 2.1 to 11.9 ms.

**Deviations**
- Criterion 5: one ground-check step of 2.20 ms in three rounds (all other scatter steps under 1.6 ms); its parts are
  far shorter than that, so it is likely the phone pausing the app, as with F3-078's heights steps. Accepted by the
  developer 2026-12-19.
- `Scattered` has a `layer` enum instead of a string, and an `index` (the object's number in its area, for F3-093).
- `align` is not read (unknown fields are errors): no prop turns to the slope; flat enough ground is chosen instead.
- Overlap is of footprint circles only; nothing is stacked yet, so there is no height test.
- Shapes made from a model (`HULL`, `HULLS`, `MESH`) have no sizes in the prefab: `PhysicsFootprints.set` gives them.
  The demo's barrel is a `CYLINDER` for that reason.
- `PrefabScatterSpawner` also takes the footprints, to lift an item's rolled prefab by its own lift.
- Spawning is up to 10 objects a step, fewer when the budget runs out (on the phone about 4).
- Criterion 3's cases: a prop over a gate (blocks it), two items in one place, an item on ground too steep to walk, a
  prop on a cliff.

## Acceptance criteria
1. The same seed gives the same objects at the same millimetres in any load order; a hash test of 20 areas fixes it.
2. Over 1,000 seeds × 12 areas: no area needs more than 8 attempts; at most 5% need a second.
3. Every check fails on a hand-made bad case (a prop across the path, two crates in one place, an item on an island).
4. Props of an area: 95% asleep after 3 s, none moved more than 0.5 m, with the theme's rules (S3-10).
5. No step over 2 ms on the phone (release, three rounds, 20 areas).
6. No prop on the path or within 3 m of a gate.

## Tests
`ScatterRulesTest` (parsing and errors), `ScattererTest` (fixed hashes, spacing, slopes, groups, near/away, path kept
free), `AreaChecksTest` (each failure), `ManySeedsTest` (1,000 seeds, attempts), the rest test in `demo-ground` with
physics (`kit-physics`).

## Risks/open questions
1. **Retries change the scatter but not the heights.** If the ground itself fails (a gate cut off by a cliff), only the
   rule can fix it: the walk check of the heights alone runs first, and a failure of it is a bug in F3-078's paths,
   reported by `ManySeedsTest`.
2. **Detours** need a notion of "off the path but reachable": the first version takes walkable cells 6–12 m from the
   path, reached by flood fill; tuned in play.
