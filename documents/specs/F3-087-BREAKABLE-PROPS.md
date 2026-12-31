# F3-087 — Breakable props

- Status: Implemented 2026-12-19 (I3-910); the phone's rounds are in F3-094 (2026-12-25); 10 breaks in one
  frame were not measured by themselves
- Phase: 5b
- Module / package: `kit-physics` (`kit.physics`); `kit-gameplay` (`kit.common` health, `kit.procgen` world state)
- Depends on: F3-060 (rigid bodies, sleep), F3-084 (shots push bodies), F3-040 (world persistence), F3-079 (scattered
  props)
- Tasks: I3-910

## Goal
Make props the place's weapons (GD3-002 pillar 1): **props from prefabs with mass, friction and health** that shots
and walking push, that **break into a few pieces that fade out**, and that **stay broken** in an area the player has
visited.

## Scope
- **A prop** is a prefab with a dynamic `RigidBody` (mass or density, friction, bounce), a `Model`, `Health`
  (`kit.common`) and `Breakable`:
  - `pieces`: a list of piece prefabs (2–6), each with a local offset and a share of the push;
  - `breakSpeed`: an impact speed above which it breaks by itself (a crate falling off a cliff), 0 for never;
  - `breakEffect` and `breakSound`: a particle effect and a sound id;
  - `drops`: an optional loot table (F3-046) rolled on breaking.
- **Taking damage:** shots and explosions damage `Health` (as any target); hits from bodies above `breakSpeed`
  (F3-061's hit events with their impulse) damage by `impactDamage` per m/s over it. At 0 health the prop breaks.
- **Breaking:** the prop's entity is destroyed and its pieces are spawned at its pose, each with the prop's velocity
  plus its share of the last hit's push, spun a little; the effect and sound play; drops spawn.
- **Pieces:** small dynamic bodies on the `DEBRIS` layer, which the player's and enemies' capsules ignore (pillar 2:
  debris does not stop the player) and shots pass through; they **fade out** after `pieceLife` (default 4 s) with the
  dissolve effect (F3-016) and are removed; at most `maxPieces` at once (default 60 on the phone), the oldest removed
  first.
- **Walking pushes:** the capsule character pushes dynamic props it walks into with `pushStrength` (F3-064 has
  `CharacterController.pushes`; this task sets defaults so crates slide and barrels roll).
- **Saving:** a broken prop is recorded in the area's state by its scatter index (or map object id) and its area's
  attempt (F3-079), so a visited area keeps it broken and puts the rest back where they were placed (GD3-002 risk 3).
  Taken drops stay taken.

## Non-goals
- Real fracture (cutting meshes); pieces are hand-made models.
- Props that burn, chain fire.
- Saving the exact place of moved props.

## User-facing behaviour
Shooting a crate pushes it and, after a few hits, breaks it into planks that tumble and fade; a barrel knocked off a
cliff bursts on landing; the player runs through the debris; coming back later, broken props are still gone.

## API sketch
```java
// kit-physics
@PublicApi public final class Breakable {                 // component
    public Array<Piece> pieces = new Array<>();
    public float breakSpeed;                               // m/s, 0 never
    public float impactDamage = 4f;                        // health per m/s over breakSpeed
    public String breakEffect; public String breakSound; public String drops;
    public static final class Piece { public String prefab; public final Vector3 offset = new Vector3(); public float push = 1f; }
}
@PublicApi public final class PropBreakSystem extends BaseSystem {       // UPDATE, after HealthSystem
    public PropBreakSystem(World world, Physics physics, PrefabLibrary prefabs, EventBus events, PieceSettings settings);
}
@PublicApi public final class PieceSettings { public int maxPieces = 60; public float pieceLife = 4f; public float fade = 0.8f; }
@PublicApi public record PropBroken(int entity, String prefab, float x, float y, float z, String areaKey, int index) { }
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** add `Health` and `Breakable` to a prop prefab and the system to the world.
- **Names:** "break", "piece", "debris", common words.
- **Units and conventions:** metres, m/s, newton-seconds.
- **Per-frame calls:** the system reacts to health and hit events; pieces' timers each frame; no allocation once pieces
  are pooled.
- **Cost:** spawning pieces is per break (bounded by `pieces`); a pool keeps piece entities' components.
- **Internal state:** none handed out.
- **Misuse:** a piece prefab without a dynamic body → error at load naming the prop and piece; `Breakable` without
  `Health` and `breakSpeed` 0 → dev-mode warning ("can never break").

## Data model
Prefab fields above; `PropBroken` event; the area state (F3-040) gains a set of broken indices per area key.

## Dependencies
`kit-physics` → `ember-physics`, `kit.common` (health, loot through an interface); particles and sound from
`ember-core`.

## Lifecycle/resource ownership
Pieces are pooled and destroyed when they fade or their area unloads; a prop's drops belong to the area.

## Error handling
As in the API review; a missing effect or sound is skipped with a dev-mode warning.

## Performance considerations
- 150 moving bodies at once on the phone (GD3-002), pieces included: the physics step at most 2.5 ms (S3-09: 150 props
  2.1–2.2 ms median).
- A break spawns its pieces in the same frame; 10 breaks in one frame (an explosion) at most 2 ms on the phone.
- No allocation after pools are warm.

## Worked example
```json
{ "id": "prefab.crate", "components": {
  "Model": { "asset": "model.crate" },
  "RigidBody": { "type": "DYNAMIC", "shape": "BOX", "halfExtents": [0.4, 0.4, 0.4], "density": 400 },
  "Health": { "max": 30 },
  "Breakable": { "breakSpeed": 9, "breakEffect": "fx.splinters", "breakSound": "sfx.crate-break",
                 "drops": "loot.crate",
                 "pieces": [ { "prefab": "prefab.plank", "offset": [0.2, 0.1, 0] },
                             { "prefab": "prefab.plank", "offset": [-0.2, 0.1, 0] },
                             { "prefab": "prefab.plank-short", "offset": [0, 0.3, 0.2] } ] } } }
```

## Acceptance criteria
1. A crate takes shots, moves with each, and breaks at 0 health into its pieces, which fly with the last hit's push.
2. A barrel falling 6 m breaks on landing; one set down gently does not.
3. Pieces do not stop the player's capsule or shots; they fade out after their life; never more than `maxPieces`.
4. Leaving an area and coming back (unload and load, and a save and load), broken props stay broken and the others are
   back at their places; taken drops are gone.
5. Phone budgets above.

## Tests
`PropBreakSystemTest` (damage, impact breaking, pieces, push), `PieceFadeTest` (life, cap, pool), `BrokenPropsSaveTest`
(area state round trip through F3-040's save), the 150-body budget in `demo-ground`.

## Risks/open questions
1. **Pieces on the `DEBRIS` layer** need a layer the capsules ignore; if `ember-physics`' layer table has no free slot,
   the task adds one (internal).
2. **Breaking by impact** depends on F3-061's hit impulses being reliable for resting contact (no false breaks when a
   heap settles); `breakSpeed` is checked against the speed before contact, not the impulse.

## Implementation notes (I3-910, 2026-12-19)
**What is where**
- `kit.physics`: `Breakable` (component), `PropBreakSystem` (`UPDATE`; listens to `Died`, `Damaged` and `BodiesHit`;
  `breakProp(entity)` for code and I3-920's explosions), `PieceSettings` (`DEBRIS` layer 30 and `withoutDebris(mask)`),
  `PropBroken` (event) and `PhysicsKit` (registers `Breakable` for prefabs).
- `ember-core` (`ember.data`): a new field kind, lists of strings (`String[]`), read from a JSON list, written to the
  component schema as `"strings"` and copied on prefab reset.
- `demos/demo-ground`: crates (3 health, 40 kg so walking pushes them, drop a supply) and barrels (2 health, break on
  striking at over 9 m/s) break into planks, chips and staves on `material.debris` (`ember.dissolve`); the player, the
  hunters and the gun leave the debris layer out of their masks; an in-memory `WorldState` keeps broken props broken in
  areas that load again; "Break" breaks the ten nearest props at once and the caption shows what the breaks and the
  physics step cost (`StepTimer` around `PhysicsSystem`).

**Decided on the way**
- Breaks are queued and done at the next flush of the events: components added while a system runs are queued, and
  the pieces' layer, velocity and fade must be set as they are made. Pieces made ahead (`PieceSettings.warm`) are made
  at a flush for the same reason.
- Pieces are kept per prefab for reuse by the system itself, not `EntityPool`: a used piece only loses its body and
  model and gets the same instances back. `EntityPool` detached and reset every component by reflection; warm, ten
  breaks on desktop went from 0.31 to 0.044 ms.
- Persistence needs no new state: `WorldState` (F3-040) already records which entities of a loaded area were destroyed,
  by their index in the area's list, which is the same for a seed and attempt; a broken prop is a destroyed one.
- A strike's push for the pieces is the normal times half the speed over `breakSpeed`; a shot's push is in the prop's
  velocity already (`PhysicsShots` pushes it) plus the `Damaged` knockback.

**Checked**
- `PropBreakSystemTest` 6 (shots move a crate and break it into pieces that fly with the push; a barrel falling 6 m
  breaks and one set down does not; a strike costs health by the speed over the limit; pieces stop neither a capsule
  nor a shot; a piece prefab without a dynamic body is an error naming prop and piece; the string list reads),
  `PieceFadeTest` 4 (dissolve at the end of life, the cap with the oldest first, reuse, pieces made ahead),
  `StringListFieldTest` 3, `demo-ground` `BrokenPropsSaveTest` 1 (10 props of 3 areas broken: still broken after an
  unload and load and after a save into a new world, 100 bytes; the others back in place to 1 mm), `ScatterRestTest`
  (props now breakable) still passes.
- Desktop pictures by script: crates and barrels before, their pieces flying and on the grass, the dissolve's glowing
  edge, all gone after 4 s with the crates' supplies left. Caption after ten breaks: 60 pieces (the cap), the physics
  step's worst 0.46 ms with 233 bodies; ten breaks 1.44 ms in a cold run (0.044 ms warm in a test loop).

**Deviations**
- Criterion 5 (the phone's budgets) is not measured: no phone in this session. "Break" in `demo-ground` shows both
  numbers. With `maxPieces` 60 the demo does not reach 150 moving bodies by breaking alone.
- Pieces are `pieces` (prefab IDs), `pieceOffsets` (three numbers each) and `piecePushes`, not a list of objects: prefab
  data has no lists of objects, and a list of strings was the smallest addition.
- `PropBreakSystem` takes the `HealthSystem` (it damages props that strike things); `PropBroken` has the prop's name
  and piece count, not an area key and index, since `WorldState` keeps broken props by itself.
- Walking pushes come from `CapsuleBody.pushMass` (80 kg) as before: the demo's crates weigh 40 kg instead of a new
  default.
- Drops are rolled through `kit.procgen`'s `LootRoller`; a drop not taken is not kept when its area unloads.
- A prop's `Health.destroyOnDeath` must stay false (a warning says so): the prop is needed until its pieces are made.
- Pieces do not go when their area unloads; they fade out after their life.
- Full build 2026-12-19: 1996 JVM tests, 1991 passed and 5 skipped; `demo-ground`'s Android release build made.
