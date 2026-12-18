# F3-085 — Senses and swarm movement on physics

- Status: Draft at template depth 2026-12-18, written with the rest of Phase 5b's specs (F3-076 to F3-094) for one
  review by the developer
- Phase: 5b
- Module / package: `kit-gameplay` (`kit.ai`); `kit-physics`
- Depends on: F3-030 (perception, state machines, swarm), F3-064 (capsule characters), F3-084 (the seams), F3-086
  (paths over heights)
- Tasks: I3-890

## Goal
Let enemies see, hear and move as a swarm on uneven ground: **sight by rays over heights** (a ledge's lip hides an
enemy as it hides a target from the player), hearing of shots and explosions, and **swarm movement of enemies as
capsule characters** that follow paths over heights, keep apart, and do not walk off cliffs unless their path drops
there.

## Scope
- **A seam for the senses** (`kit.ai`): `SenseQueries` with `lineOfSight(from, to, mask, ignore)` and
  `overlapSphere(centre, radius, mask, out)`; `kit-physics` fulfils it (`PhysicsSenses`); the flat version
  (`CollisionSenses`) stays for Ember Shooter.
- **Sight** (`PerceptionSystem`): as today (range, cone, memory), with eyes at `Senses.eyeHeight` above the feet and the
  target's parts tried in turn (chest, head), as F3-075's `HeightSnap`: an enemy sees the player if a ray reaches any
  of them. Height difference does not shorten the range; sight up steep cliffs is blocked by the ground itself.
- **Hearing:** `Noise` events (`kit.common`: position, loudness in metres) from shots, explosions and breaking props
  wake enemies within the loudness, through walls; the swarm turns towards the noise.
- **Swarm movement on capsules** (`SwarmSystem`): today it sets velocities on a flat grid; here it writes the
  `CharacterController`'s move input instead, so enemies are moved by the capsule (slopes, steps, gravity) like the
  player. It follows the paths of F3-086 (heights, ramps, drops); separation from neighbours by `overlapSphere` at the
  enemy's height only (enemies on a terrace above do not push those below).
- **Edges:** an enemy does not step off an edge higher than `Senses.maxDrop` (default 1.5 m) unless its path's next link
  is a drop it may take (F3-086); the check uses the ground under the next step (`Ground.heightAt`, F3-078, through a
  small `GroundProbe` interface so that `kit.ai` does not depend on `kit.procgen`).
- **Jumps:** an enemy whose path link is a jump up (F3-086, at most its jump height) triggers its `Jump`
  (`kit.character`).

## Non-goals
- Cover, squads, behaviour trees (Phase 6).
- Flying enemies (a later enemy kind would move by its own rule).
- Navmeshes (Phase 6).

## User-facing behaviour
Enemies on a terrace see the player below if nothing is in the way, and lose sight behind a lip; they hear shots and
come; they run up ramps, drop down short ledges, jump onto low steps, and spread out instead of piling up.

## API sketch
```java
// kit.ai
@PublicApi public interface SenseQueries {
    boolean lineOfSight(Vector3 from, Vector3 to, int mask, int ignore);
    int overlapSphere(Vector3 centre, float radius, int mask, IntArray out);
}
@PublicApi public interface GroundProbe { float heightAt(float x, float z); }   // NaN if unknown
public final class Senses { public float eyeHeight = 1.5f; public float maxDrop = 1.5f; public float hearing = 1f; /* … */ }
public final class PerceptionSystem { public PerceptionSystem(World world, SenseQueries queries); }
public final class SwarmSystem { public SwarmSystem(World world, SenseQueries queries, HeightPaths paths, GroundProbe ground); }

// kit.common
@PublicApi public record Noise(float x, float y, float z, float loudness, int source) { }

// kit-physics
@PublicApi public final class PhysicsSenses implements SenseQueries { public PhysicsSenses(Physics physics); }
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** construct the two systems with `PhysicsSenses`, the paths (F3-086) and the ground; enemy prefabs
  carry `Senses`, `Swarm`, a capsule and a `CharacterController`.
- **Names:** "senses", "line of sight", "noise", "drop", as F3-030 and common use.
- **Units and conventions:** metres; loudness as a hearing distance in metres.
- **Per-frame calls:** perception (staggered over frames as today), swarm movement; no allocation.
- **Cost:** sight is up to 2 rays per enemy per sight update (every 0.2 s, staggered); separation one overlap per enemy
  per step.
- **Internal state:** none handed out.
- **Misuse:** an enemy with `Swarm` but no `CharacterController` in a physics game → dev-mode error naming the entity
  and prefab.

## Data model
`Senses` gains `eyeHeight`, `maxDrop`, `hearing`; `Noise` event. No save data.

## Dependencies
`kit.ai` → `kit.common`, `kit.character` (the move input; `ARCHITECTURE.md` table: `kit.ai` may depend on `kit.common`
only today, so this adds `kit.character` to its row; the alternative is a small `MoveInput` interface in `kit.common`,
see risk 1); `kit-physics` → `ember-physics`.

## Lifecycle/resource ownership
Unchanged.

## Error handling
As in the API review.

## Performance considerations
Phone: 24 enemies (GD3-002's limit) sensing and moving at most 1.5 ms a frame together (sight, separation, path
following; the capsules' own cost is in F3-064's budget). Measured in `demo-ground` and in the game (F3-094).

## Worked example
```java
SenseQueries senses = new PhysicsSenses(physics);
world.addSystem(new PerceptionSystem(world, senses));
world.addSystem(new SwarmSystem(world, senses, heightPaths, ground::heightAt));
events.publish(new Noise(x, y, z, 25f, player));   // a shot
```

## Acceptance criteria
1. An enemy on the terrace sees the player below in the open and not behind the lip (the prototype's place).
2. A shot within an enemy's hearing turns it towards the noise through a wall.
3. 24 enemies follow the player over ramps, drops of up to 1.5 m and jumps onto 1 m steps without falling off cliffs,
   none stuck for more than 2 s in a 5-minute scripted run.
4. Enemies on two heights do not push each other.
5. Ember Shooter's AI tests pass unchanged.
6. The phone budget above.

## Tests
`PhysicsSensesTest`, `PerceptionHeightsTest`, `HearingTest`, `SwarmOnCapsulesTest` (the scripted run headless with
physics), Ember Shooter's suite.

## Risks/open questions
1. **`kit.ai` → `kit.character`:** writing the move input needs the controller. Proposed: a `MoveInput` interface in
   `kit.common` that `CharacterController` implements, so the package table does not change. The developer picks.
2. **Many capsules** may cost more than the flat movers on the phone; if 24 do not fit, the far ones move on the flat
   grid without capsules until near (a level of detail for enemies).
