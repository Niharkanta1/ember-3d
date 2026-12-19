# F3-082 — Water areas

- Status: Implemented 2026-12-19 (I3-870); approved by the developer 2026-12-18 with the rest of Phase 5b's specs (F3-076 to F3-094), every
  proposal as written
- Phase: 5b
- Module / package: `ember-physics` (`ember.physics`); `kit-gameplay` (`kit.character`); `kit-physics`; drawn with
  `ember.water` (F3-016)
- Depends on: F3-060 (rigid bodies), F3-064 (capsule characters), F3-016 (the water shader), F3-078 (ground with a
  water level); spike S3-11
- Tasks: I3-870

## Goal
Make water a part of the engine instead of a spike's own code: **a water area with a level**, in which bodies float
and slow down, characters wade slower and do not step into deep water, drawn with the engine's water shader. S3-11
showed it works; here it moves into the physics step and the character kit.

## Scope
- **`Water` component** (`ember.physics`): an axis-aligned box in the entity's space (`halfExtents`, centred on the
  Transform's position), its top is the **level**; `density` (1000 for water), `drag` (linear and angular, per second),
  `flow` (an optional current, m/s), `deep` (the depth from which characters do not step in; default 0.9 m).
  - Generated areas make one per area at the theme's water level, the size of the area (F3-078); maps can place one
    (`"Water": { ... }` in a map object).
- **Bodies in water:** in every physics step, each dynamic body whose bounds meet a water area gets Jolt's buoyancy
  impulse (`ApplyBuoyancyImpulse`: lift by the submerged volume, drag, the flow), inside the step, not once a frame as
  in S3-11. Bodies that float at rest still fall asleep (asleep bodies are skipped until something wakes them).
- **Characters** (`kit.character`, through the `CharacterBackend` seam): the backend reports the water depth at the
  feet (`waterDepth(entity)`); `CharacterController` slows by `wadeSlowdown` (to half at 0.6 m, S3-11) and refuses a
  step that would end deeper than the water's `deep` (S3-11: never deeper than 0.68 m in 5 walks at deep water).
  Jumping out of shallow water works; swimming is a non-goal.
- **Queries:** `Physics.waterAt(x, y, z, WaterHit out)` gives the level, depth and flow at a point (for the AI, the
  scattering, effects such as splashes).
- **Events:** `EnteredWater(entity, speed)` and `LeftWater(entity)` for characters and dynamic bodies, for splashes and
  sounds, published after the step (as F3-061's hits).
- **Drawing:** a helper that makes the water's model (a flat quad the size of the box at its level, `ember.water`
  material) for a `Water` entity, so a game or a map only places the component.

## Non-goals
- Swimming, diving, drowning (a game can deal damage from `waterDepth`).
- Waves that move bodies; rivers along a path (a `flow` per area is enough for now).
- Water that is not a box (lakes are boxes cut by the ground, which hides the rest).

## User-facing behaviour
Crates and barrels pushed into a pond float, bob and come to rest; the player wades slower in shallow water and stops
at the edge of deep water; splashes and sounds on entering.

## API sketch
```java
// ember.physics
@PublicApi public final class Water {               // component
    public final Vector3 halfExtents = new Vector3(16f, 2f, 16f);
    public float density = 1000f;
    public float linearDrag = 0.6f;
    public float angularDrag = 0.4f;
    public final Vector3 flow = new Vector3();
    public float deep = 0.9f;
}
@PublicApi public record EnteredWater(int entity, float speed) { }
@PublicApi public record LeftWater(int entity) { }
@PublicApi public final class WaterHit { public int water; public float level; public float depth;
                                          public final Vector3 flow = new Vector3(); }
public final class Physics {
    /** The water at a point, or false; constant time per water area (few per scene). */
    public boolean waterAt(float x, float y, float z, WaterHit out);
}

// kit.character
public interface CharacterBackend {
    /** Depth of water at the character's feet in metres, 0 when dry; default 0. */
    default float waterDepth(int entity) { return 0f; }
    /** The depth from which the character does not step in; default infinity. */
    default float deepWater(int entity) { return Float.POSITIVE_INFINITY; }
}
public final class CharacterController {
    /** Speed factor at 0.6 m of water; 1 at 0, linear between. */
    public float wadeSlowdown = 0.5f;
}
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** add a `Water` component with its size; everything else follows.
- **Names:** "water", "level", "deep", "wade", "flow", common words; events in the style of F3-061.
- **Units and conventions:** metres, kg/m³, m/s; the level is the box's top.
- **Per-frame calls:** `waterAt` (no allocation, `out` parameter); the character's checks each step.
- **Cost:** buoyancy is per body in water per step, inside Jolt; finding bodies in water uses a broad-phase query per
  water area per step.
- **Internal state:** none handed out.
- **Misuse:** a `Water` with a negative size → `IllegalArgumentException` naming the entity; a `Water` on an entity
  with a `RigidBody` → error (water is not a body).

## Data model
The `Water` component (in prefabs and maps); no save data.

## Dependencies
xJolt 5.3.0.2 (`BodyInterface.ApplyBuoyancyImpulse`); `kit.character` through its seam; `kit-physics` fulfils it.

## Lifecycle/resource ownership
Water areas are registered with the physics scene when their component is added and removed with it; the drawn quad
belongs to the same entity.

## Error handling
As in the API review. A body larger than the water area is still handled (its submerged part).

## Performance considerations
- Phone: 30 bodies in water at once cost at most 0.3 ms a step over the same bodies dry (measured in `demo-ground`).
- No allocation per step.

## Worked example
```json
{ "name": "pond", "position": [12, 1.0, -4],
  "set": { "Water.halfExtents": [6, 1.5, 4], "Water.deep": 0.9 } }
```

## Acceptance criteria
1. Eight props dropped 1.5 m above deep water float at rest after 6 s, centres within 0.05 m of their floating height,
   moving at most 0.02 m/s over the last second (S3-11); they fall asleep.
2. Five walks straight at deep water: the feet never stand deeper than `deep`; wading at 0.6 m is at half speed.
3. `EnteredWater` and `LeftWater` are published once per entry and exit.
4. A `flow` of 1 m/s carries a floating crate downstream.
5. Same results on desktop and the phone within 0.05 m.

## Tests
`WaterTest` (floating at rest, sleep, flow, events, `waterAt`), `CharacterWaterTest` in `kit-physics` (slowdown, deep
water refused, jumping out), `kit.character` tests with a fake backend for the speed rule.

## Risks/open questions
1. **xJolt's binding of `ApplyBuoyancyImpulse`** is assumed; if it is missing, the impulse is computed in Java inside
   the step listener from the body's bounds (S3-11's way), at a higher cost, and noted.
2. **Characters at the edge of deep water** may slide in on steep shores; the deep check uses the ground under the next
   step, which F3-078's queries give.

## Implementation notes (I3-870, 2026-12-19)
**Built**
- `ember.physics`: `Water`, `WaterHit`, `EnteredWater`, `LeftWater`, `Physics.waterAt` and `waterOver`; `Waters` does the
  work in each step. The editor and the dev tools draw the box. `WaterSurfaces` (a system with a material) draws the
  surface of every water.
- **Lift** comes from `Body.ApplyBuoyancyImpulse`, not from the `BodyInterface`'s, which wakes the body each step. The
  library knows a surface but no sides, so lift and drag count by the part of the body over the water. Where two waters lie
  in one place, one counts.
- **Bobbing is damped by the engine.** The library's drag grows with the square of the speed: props bobbed for over 6 s,
  and fell asleep while still rising, up to 0.12 m off their height. A body's speed up or down is now slowed with
  `linearDrag`, most when it is half under, and a body in water that still moves (0.03 m/s, 0.1 rad/s) stays awake. A
  crate dropped from 1.5 m rests after about 2.4 s.
- `kit.character`: `waterDepth`, `tooDeep`, `wadeSlowdown`. At deep water a character stops, or goes on along the shore if it came at
  an angle. It looks one radius and one step ahead. Out of deep water it can always walk.
- `PhysicsGround` adds one `Water` to each generated area with ground below its theme's level.
- `demo-ground`: water in every world; key F and button "Water" go to the nearest shore and drop eight props in.

**Measured** (RMX3461, release build, 30 bodies, 40 steps in each of 20 rounds, wet and dry in turn; temporary harness,
removed)

| | Dry, falling | In water | Difference |
|---|---|---|---|
| Phone, median step | 0.044 ms | 0.110 ms | 0.067 ms (budget 0.3) |
| Desktop, median step | 0.013 ms | 0.028 ms | 0.015 ms |

With the pond and its props in view the phone stays at 60 fps (16.70 ms a frame). Eight props rest within 2 mm of their
height, asleep, and eight more in a current of 1 m/s drifted as far on the phone as on the desktop, to the millimetre.

**Checked**
- `WaterTest` 9, `WaterSurfacesTest` 1, `CharacterWaterTest` 5, two tests in `ControllerTest`, one in
  `PhysicsGroundTest`. Full build: 1889 JVM tests, 1884 passed and 5 skipped.
- Pictures of the pond in `demo-ground` on the desktop and the phone.

**Deviations**
- `CharacterBackend.tooDeep(entity, feet)` replaces `deepWater(entity)`: the check needs the ground under the next step,
  which only the backend can see.
- `Physics.waterOver` is new; the deep check needs it.
- The drawn surface is an entity of its own that follows the water, not part of the water's entity, which may have a
  model already.
- `LeftWater` is also sent when a body leaps out for a moment. Nothing is sent for an entity that is destroyed.
- Bodies in a current never fall asleep, or a slow current would not carry them.
- Waters are found by going through the list for each awake body, not by a broad-phase query.

**Open**
- A character can still fall or slide from a steep bank into deep water (risk 2); it then walks out where the shore
  allows. There is no swimming.
- The shader's crest foam makes large white patches on small ponds; `demo-ground` turns it off in its material.
