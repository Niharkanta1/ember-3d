# F3-084 — Shooter movement, shots and hits on physics

- Status: Draft at template depth 2026-12-18, written with the rest of Phase 5b's specs (F3-076 to F3-094) for one
  review by the developer
- Phase: 5b
- Module / package: `kit-gameplay` (`kit.combat`, `kit.common`, `kit.character`); `kit-physics`
- Depends on: F3-028 (top-down movement), F3-029 (weapons, projectiles, hits), F3-061 (physics queries, zones, hits),
  F3-064 and F3-065 (capsule character, jumps), F3-075 (the heights prototype and the developer's finding)
- Tasks: I3-880

## Goal
Make the shooter's systems that use the flat `ember.collision` today work on `ember-physics` in 3D: the player's
movement with jumps and falls, projectiles that fly up and down and are checked by rays, hits and knockback that push
bodies, and trigger zones. Aiming over heights is taken from the prototype (F3-075) as the developer judged it.

## Scope
- **Seams, not copies** (`ARCHITECTURE.md` rule 8, as `CharacterBackend`): `kit.combat` and `kit.common` get small
  interfaces for what they ask of collision; `kit-physics` fulfils them on `Physics`, and the existing `ember.collision`
  versions stay for Ember Shooter, whose tests must pass unchanged.
  - `ShotQueries` (`kit.combat`): `raycast(from, direction, distance, mask, ignore, out)` and
    `sphereCast(from, radius, direction, distance, mask, ignore, out)`, giving entity, point and normal in 3D.
  - `HitQueries` (`kit.common`): `overlaps(a, b)` and `overlapSphere(centre, radius, mask, out)` for hitboxes.
  - `TriggerQueries` (`kit.common`): `inside(trigger, out)`.
- **Projectiles in 3D:** `ProjectileSystem.fire` gains a 3D direction (`dirX, dirY, dirZ`); the 2D form stays and fires
  level. Each projectile is a moving point (or small sphere when `radius > 0`) checked along its way every step, as
  today; gravity per weapon (`Weapon.gravity`, 0 by default) for lobbed shots. `ProjectileImpact` gains `normalY`.
- **Knockback and pushes:** a hit on a dynamic body (a prop) gives it an impulse at the hit point along the shot
  (`Weapon.push`, newton-seconds); a hit on a character gives it knockback as today, now with an upward part on
  explosions (F3-088).
- **Aiming over heights** (`kit-physics`, from F3-075): `HeightAim` combines what the developer kept after playing the
  prototype:
  - the pointer aims at what is under it; on a target, at the part of it the gun can see (chest, head, hips, knees);
  - a stick aims level, and a target in sight within 12° of the aim and 20 m is aimed at on its own height, up or down,
    in every mode (the developer: "if there is line of sight they can shoot");
  - targets are found among entities with a `kit.common` team other than the shooter's, standing (not down).
  - Which of the prototype's three modes is the default is the developer's call (criterion 7 of F3-075); the spec
    proposes "under the pointer, sticks snap over heights" (mode 3).
- **The player's movement:** the top-down mode of `kit.character` on the capsule (F3-064), with Phase 5's jump
  (coyote time, buffer, variable height; no double jump by default). Dropping to a lower floor is allowed; only
  leaving the world kills.
- **Falls:** `FallOut` component and `FallOutSystem` (`kit.character`): feet below the current area's `killHeight`
  (or in a `Pit` trigger zone) cost `fallDamage` health (`kit.common`) and put the player back at the last safe ground
  after `returnDelay`; safe ground is recorded every 0.25 s while grounded on walkable ground away from edges (the
  prototype's rule). Enemies that fall out are removed (no damage events).
- **Trigger zones:** `kit.common`'s triggers run on physics zones (F3-061) through `TriggerQueries`.

## Non-goals
- Explosions (F3-088), breaking (F3-087), ragdolls (F3-089).
- Enemy senses and movement (F3-085).
- Changing Ember Shooter or `ember.collision`.

## User-facing behaviour
In a physics game the player runs, jumps and drops between heights, shoots up and down at what can be seen, pushes
crates with shots, and returns to safe ground after falling into a pit, losing some health.

## API sketch
```java
// kit.combat
@PublicApi public interface ShotQueries {
    boolean raycast(Vector3 from, Vector3 direction, float distance, int mask, int ignore, ShotHit out);
    boolean sphereCast(Vector3 from, float radius, Vector3 direction, float distance, int mask, int ignore, ShotHit out);
    void push(int entity, Vector3 impulse, Vector3 at);            // no-op where bodies do not move
}
@PublicApi public final class ShotHit { public int entity; public final Vector3 point = new Vector3();
                                        public final Vector3 normal = new Vector3(); public float distance; }
public final class ProjectileSystem {
    public ProjectileSystem(World world, Time time, PrefabLibrary prefabs, EventBus events, ShotQueries queries, ...);
    public int fire(Weapon weapon, int owner, float x, float y, float z, float dirX, float dirY, float dirZ);
}
public final class Weapon { public float gravity; public float push; /* ... */ }
public record ProjectileImpact(int projectile, int target, float x, float y, float z,
                               float normalX, float normalY, float normalZ) { }

// kit.common
@PublicApi public interface HitQueries { boolean overlaps(int a, int b);
                                         int overlapSphere(Vector3 centre, float radius, int mask, IntArray out); }
@PublicApi public interface TriggerQueries { int inside(int trigger, IntArray out); }

// kit.character
@PublicApi public final class FallOut { public float killHeight = -8f; public float fallDamage = 10f;
                                        public float returnDelay = 0.5f; }
@PublicApi public final class FallOutSystem extends IteratingSystem { /* UPDATE */ }

// kit-physics
@PublicApi public final class PhysicsShots implements ShotQueries { public PhysicsShots(Physics physics); }
@PublicApi public final class PhysicsHits implements HitQueries, TriggerQueries { public PhysicsHits(Physics p); }
@PublicApi public final class HeightAim {
    public HeightAim(World world, Physics physics);
    /** Writes where a shooter at {@code gun} aims for this frame's input; returns the target drawn to, or NONE. */
    public int aim(int shooter, Vector3 gun, Ray pointer, float stickX, float stickZ, AimMode mode, Vector3 outPoint);
}
```
The current constructors taking `Collision` stay and wrap it in a flat `ShotQueries` (`CollisionShots`), so Ember
Shooter compiles unchanged.

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** a physics game constructs `ProjectileSystem` with `new PhysicsShots(physics)`; the rest is as today.
- **Names:** "shot", "hit", "push", "fall out", "kill height" as in common use; `raycast`/`sphereCast` as `Physics`.
- **Units and conventions:** metres, seconds, newton-seconds for `push`; direction length 1 (normalised by `fire`).
- **Per-frame calls:** the queries (no allocation, `out` parameters); `HeightAim.aim` once a frame per shooter.
- **Cost:** `HeightAim` checks up to 4 rays per candidate target within range; candidates come from a list of standing
  targets (linear, small).
- **Internal state:** none handed out.
- **Misuse:** a zero direction → the existing message; `push` on a static body → ignored; a game that uses both
  collision kinds for one system → not possible (one `ShotQueries` per system).

## Data model
`Weapon` gains `gravity` and `push` (prefab fields, defaults 0); `FallOut` component.

## Dependencies
`kit.combat` and `kit.common` stay on `ember-core`; `kit-physics` → `ember-physics`.

## Lifecycle/resource ownership
Unchanged: projectiles are pooled by `ProjectileSystem`; the backends hold no entities.

## Error handling
As today; `FallOutSystem` logs in dev mode when no safe ground was ever recorded and uses the spawn point.

## Performance considerations
- 200 projectiles in flight on the phone: at most 0.6 ms a step for their rays (measured in `demo-ground`).
- `HeightAim`: at most 0.1 ms a frame with 24 targets in range.
- No allocation per step.

## Worked example
```java
ShotQueries shots = new PhysicsShots(physics);
world.addSystem(new ProjectileSystem(world, time, prefabs, events, shots, ...));
int target = heightAim.aim(player, gun, input.pointerRay(ray), stickX, stickZ, AimMode.UNDER_POINTER_AND_SNAP, aimAt);
weaponSystem.fireAt(player, gun, aimAt);
```

## Acceptance criteria
1. F3-075's `UpAndDownTest` cases pass against `HeightAim` and `ProjectileSystem` on physics: a target on the floor hit
   from the terrace, a target on the terrace hit from below over the lip.
2. A shot at 300 m/s does not pass through a wall; a sphere shot meets a thin pole.
3. A crate hit by a shot with `push` moves along the shot; a static wall does not.
4. A player falling into a pit loses `fallDamage` and is back on safe ground after `returnDelay`; dropping 4 m to a
   lower floor costs nothing.
5. Ember Shooter's tests all pass unchanged; its game runs as before.
6. Budgets above met on the phone.

## Tests
`PhysicsShotsTest`, `PhysicsHitsTest`, `HeightAimTest` (the prototype's cases), `FallOutSystemTest` (pit, drop,
no safe ground), `ProjectileSystem3dTest` (gravity, 3D impacts) with a fake `ShotQueries`; Ember Shooter's suite.

## Risks/open questions
1. **The default aim mode** is the developer's choice (F3-075 criterion 7); mode 3 is proposed.
2. **Targets standing back from a ledge** cannot be hit from below (F3-075's finding); level design (F3-090, F3-091)
   keeps targets near edges or gives ramps.
