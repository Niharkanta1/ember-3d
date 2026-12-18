# F3-087 — Breakable props

- Status: Draft at template depth 2026-12-18, written with the rest of Phase 5b's specs (F3-076 to F3-094) for one
  review by the developer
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
