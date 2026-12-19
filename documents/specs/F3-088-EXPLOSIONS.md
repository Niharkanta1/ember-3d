# F3-088 — Explosions

- Status: Implemented 2026-12-19 (I3-920); the phone run (criterion 5) and the ragdolls (criterion 3, I3-930) are
  still to come
- Phase: 5b
- Module / package: `kit-physics` (`kit.physics`); `kit-gameplay` (`kit.common`)
- Depends on: F3-061 (overlaps, rays), F3-084 (pushes, knockback), F3-087 (breakable props), F3-031 (particles),
  F3-032 (positional sound), F3-019 (camera shake)
- Tasks: I3-920

## Goal
Explosions that throw the place about (GD3-002): **a push for every body in a radius that falls off with distance,
cover checked by a ray, barrels setting each other off, and damage to characters**, with the effects that make them
read well.

## Scope
- **`Explosion`** (a request, not a component): centre, `radius`, `push` (newton-seconds at the centre), `upward`
  (share of the push turned up, default 0.3), `damage` (at the centre), `falloff` (linear by default, or quadratic),
  `owner` and team, `mask`, `effect`, `sound`, `shake`.
- **What it does, in one step:**
  1. finds bodies and characters within `radius` (`overlapSphere`);
  2. for each, a ray from the centre to its centre (and to its top for characters) checks **cover**: if static ground or
     a wall is hit first, the push and damage are cut to `coverShare` (default 0.25);
  3. **pushes** dynamic bodies by an impulse at their centre of mass, scaled by falloff and cover, plus the upward
     share; characters get knockback (F3-084) the same way and leave the ground;
  4. **damages** `Health` by falloff and cover (props too, so explosions break crates, F3-087);
  5. publishes `Exploded` and a `Noise` (F3-085) as loud as `radius × 4`;
  6. plays its particle effect, positional sound and camera shake by distance to the camera.
- **Explosive props** (`Explosive` component on a barrel prefab): when its `Health` reaches 0 it explodes with its own
  values after `fuse` seconds (default 0.15, so chains ripple instead of all in one frame); it also explodes when it
  breaks by impact (F3-087). Barrels set each other off through this.
- **Throwing enemies:** an enemy killed by an explosion is handed to a ragdoll (F3-089) with the explosion's push.
- **Limits:** at most `maxPerFrame` explosions are resolved in one frame (default 4 on the phone); the rest wait a frame
  (a chain of 10 barrels takes three frames more).

## Non-goals
- Craters in the ground, burning, smoke that hides the view.
- Damage through walls (cover cuts it).

## User-facing behaviour
A shot barrel bursts with a flash, a boom and a shake; crates and enemies nearby fly away from it, less behind cover;
neighbouring barrels go off one after another.

## API sketch
```java
// kit-physics
@PublicApi public final class Explosion {                 // reusable request
    public final Vector3 centre = new Vector3();
    public float radius = 5f; public float push = 400f; public float upward = 0.3f; public float damage = 60f;
    public Falloff falloff = Falloff.LINEAR; public float coverShare = 0.25f;
    public int owner = World.NONE; public int mask = ~0; public String effect; public String sound; public float shake = 0.4f;
    public enum Falloff { LINEAR, QUADRATIC }
}
@PublicApi public final class Explosions extends BaseSystem {     // FIXED, after the physics step's hits
    public Explosions(World world, Physics physics, EventBus events, Effects effects, int maxPerFrame);
    /** Queues an explosion for this frame (copied); resolved in order. */
    public void explode(Explosion explosion);
}
@PublicApi public final class Explosive { public float fuse = 0.15f; public String explosion; }   // component; explosion: a data id
@PublicApi public record Exploded(float x, float y, float z, float radius, int owner, int bodiesPushed) { }
```
`Effects` is a small interface for particles, sound and shake, fulfilled by the game's existing objects.

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** an `Explosive` barrel prefab and the `Explosions` system; a weapon's grenade calls `explode`.
- **Names:** "explosion", "push", "cover", "fuse", "falloff" as in common use.
- **Units and conventions:** metres, newton-seconds, health points; falloff of 1 at the centre, 0 at the radius.
- **Per-frame calls:** `explode` copies the request into a pool (no allocation once warm).
- **Cost:** one overlap and one or two rays per body in the radius; bounded by `maxPerFrame`.
- **Internal state:** requests are copied; the caller may reuse its `Explosion`.
- **Misuse:** a radius of 0 or less → `IllegalArgumentException`; an `Explosive` naming an unknown explosion data id →
  error at load naming the prefab.

## Data model
`explosions/*.explosion.json` (named values, so barrels and grenades share them); `Explosive` component; events.

## Dependencies
`kit-physics` → `ember-physics`; `kit.common` (health, noise); particles, sound and camera from `ember-core` through
`Effects`.

## Lifecycle/resource ownership
Requests are pooled by the system; effects are owned by the particle and sound systems as today.

## Error handling
As in the API review.

## Performance considerations
- An explosion with 30 bodies in its radius: at most 0.5 ms on the phone (overlap and rays); four in one frame 2 ms.
- The physics step after a big explosion (60 bodies awake) stays within F3-087's 2.5 ms.
- No allocation per explosion once warm.

## Worked example
```json
// explosions/barrel.explosion.json
{ "radius": 5, "push": 450, "upward": 0.35, "damage": 70, "effect": "fx.barrel-blast",
  "sound": "sfx.barrel-blast", "shake": 0.5 }
```

## Acceptance criteria
1. A body at half the radius gets half the push (linear); one behind a wall gets `coverShare` of it.
2. A barrel shot to 0 health explodes after its fuse; a row of five barrels 2 m apart all go off, in order, within
   about a second.
3. An enemy killed by the blast becomes a ragdoll thrown away from the centre (with F3-089).
4. Damage reaches the player only without cover or with `coverShare`.
5. Phone budgets above; never more than `maxPerFrame` resolved in a frame.

## Tests
`ExplosionsTest` (falloff, cover, upward share, damage, events, queue limit), `ExplosiveChainTest`, budget run in
`demo-ground`.

## Risks/open questions
1. **Chains that never end** (barrels respawning): fuses only start from damage, and an exploded barrel is destroyed,
   so a chain ends; tested with 50 barrels.
2. **Players thrown into pits** by blasts: allowed (the place is a weapon), costs a fall (F3-084).

## Implementation notes (I3-920, 2026-12-19)
**What is where**
- `kit.physics`: `Explosion` (request and named values, `parse` for JSON), `Explosions` (`FIXED`, added after the
  `PhysicsSystem`; `explode`, `define`, `defineAll(assets)` for every `explosion.*` JSON asset), `Explosive`
  (component, registered by `PhysicsKit`), `Exploded` (event) and `Effects` (particles, sound and shake; `Effects.of`
  shakes every `CameraShake` by its distance, nothing at four radii).
- `demos/demo-ground`: barrels are `Explosive` with `explosion.barrel` (`explosions/barrel.explosion.json`, radius 5,
  push 450, damage 70) and burst with `effect.blast`; the follow camera has a `CameraShake`; "Break" sets barrels off,
  and the caption counts explosions and the most a step of them cost.

**Decided on the way**
- A fuse lives in the system, not on the prop: the prop may be broken and gone (F3-087) before its fuse ends, so the
  place is kept at lighting and taken again at the blast if the prop is still there, which is then destroyed. The
  system keeps one entity of its own so that it runs while no `Explosive` is left.
- Characters: the push over the capsule's mass is a speed; its upward part is written into the controller's vertical
  speed (so it leaves the ground), and the rest goes out as knockback of that speed for `characterSeconds` (0.4 s),
  through `Damaged` when it is hurt, directly otherwise. A dynamic body's `Damaged` knockback is the speed the push gave
  it, which F3-087's pieces take.
- Cover rays pass dynamic bodies and characters (up to six) and stop at static and kinematic bodies and ground.
- `Explosion.set` copies a request: the system keeps its own pooled copies, in the order set off.

**Checked**
- `ExplosionsTest` 8 (falloff 0.8 and half the push to 1 %, a quarter of it behind a wall; quadratic falloff; the
  upward share turns the push by 45 degrees at 0.5; a character damaged by falloff, thrown up and away; `Exploded`,
  `Noise` of 20 m and the effects; the cover share for a character; a crate broken with its pieces flying away; 10
  explosions resolved 4, 4, 2 in order; misuse named; named values read from assets), `ExplosiveChainTest` 4 (a barrel
  goes off after its fuse with the shooter as owner and is gone; a row of five 3 m apart in order within a second; 50
  barrels end their chain with never more than four in a step; a barrel that breaks by a strike explodes).
- Desktop by script: barrels broken by "Break" set off 8 explosions, with flashes, staves and crates thrown, two figures
  killed; the worst step of explosions 1.41 ms in a cold run. In a test loop, warm: one explosion with 30 bodies in
  reach 0.04 ms, four in a step 0.15 ms (worst 0.26).

**Deviations**
- Criterion 3 (an enemy killed by a blast becomes a ragdoll) waits for F3-089 (I3-930); the blast's push reaches the
  enemy as `Damaged` knockback for it to use.
- Criterion 5 (the phone's budgets) is not measured: no phone in this session.
- `Explosions` takes the `HealthSystem` too, as `PropBreakSystem` does, and is an `EntitySystem`; the limit is per fixed
  step, which is a frame at 60 frames a second.
- There is no team: an explosion hurts everyone in reach, its owner too.
- An unknown explosion ID is an error on the first step the prop is seen, naming it, not when the prefab loads.
- Each explosion makes two small event records (`Exploded`, `Noise`).
- The demo has no blast sound: it has no sound files.
- Full build 2026-12-19: 2008 JVM tests, 2003 passed and 5 skipped; `demo-ground`'s Android release build made.
