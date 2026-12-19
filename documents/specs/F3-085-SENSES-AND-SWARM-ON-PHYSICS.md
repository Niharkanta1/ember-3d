# F3-085 — Senses and swarm movement on physics

- Status: Implemented 2026-12-19 (I3-890); approved by the developer 2026-12-18 with the rest of Phase 5b's specs (F3-076 to F3-094), every
  proposal as written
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

## Implementation notes (I3-890, 2026-12-19)

**Measured on the phone** (RMX3461, release build of `demo-ground`, 24 hunters on a grid of 96 × 96 cells, 479 to 482
steps a round, milliseconds a step; the measuring code is not kept). Budget: 1.5 ms together.

| Round | Player | Sight, median | Swarm, median | Together: median / 95 % / longest |
|---|---|---|---|---|
| 0 | moves | 0.20 | 0.18 | 0.38 / 1.02 / 4.32 |
| 1 | stands | 0.22 | 0.14 | 0.35 / 0.64 / 1.38 |
| 2 | moves | 0.18 | 0.22 | 0.37 / 0.88 / 3.92 |
| 3 | stands | 0.20 | 0.17 | 0.38 / 0.64 / 1.32 |
| 4 | moves | 0.20 | 0.21 | 0.41 / 0.85 / 3.76 |
| 5 | stands | 0.20 | 0.17 | 0.36 / 0.59 / 1.07 |

The longest steps are the flow field's rebuild, up to 3.8 ms, at most twice a second while the player moves: those steps
are over 1.5 ms. The frame stayed at 16.7 ms. The first version took 1.4 to 3.1 ms a step: an overlap query for each
enemy also met the ground's triangles, and the field was rebuilt in every new cell.

**Built**
- `kit.ai`: `SenseQueries`, `GroundProbe`, `CollisionSenses` and `Ledges` (not public); `PerceptionSystem` and
  `SwarmSystem` over `SenseQueries`, next to the constructors with a `Collision`; `Senses.hearing`, `hears`,
  `heardX/Y/Z`, `sinceHeard`; `Swarm.maxDrop`, `jumpHeight`.
- `kit.common`: `Noise`. `kit.combat`: `Weapon.loudness`, which sends one for each shot. `kit-physics`: `PhysicsSenses`.
- `demo-ground`: key H or button "Hunters" sets up 24 enemies; shots bring those that do not see the player. They are on
  a layer of their own, which the camera looks through, or it would move in among them.

**How it works**
- An enemy that hears a noise knows the place, not who made it: it faces it, goes there, and forgets it when there or
  after `memorySeconds`. A target it sees or remembers goes first. Noises of its own team do not count.
- An edge is ground steeper than 51 degrees. It is measured whole along the way, from 0.75 m ahead.
- An enemy beside the grid (pushed, or landed at the foot of an edge) goes back to the nearest cell with a way.
- `SwarmSystem` takes a `NavGrid`; I3-900 gives that grid its heights and links, so this constructor stays.

**Deviations**
- **Paths over one-way drops wait for I3-900.** F3-086 comes after this task in the plan. Until then a path goes where
  the grid is open both ways: ramps and edges of at most the jump height. Enemies do step off edges of up to `maxDrop`
  when they go straight at a target near them.
- `SenseQueries.sees(looker, eye, target, mask)` instead of `lineOfSight(from, to, …)`: it knows which parts to try, so
  the flat version keeps its one ray.
- No `overlapSphere`: neighbours are compared by their positions, which is what brought the cost down. On the plane too.
- No `MoveInput` (risk 1): the swarm already writes `Intent`, which `CharacterController` has read since F3-064. The
  package table does not change.
- `maxDrop` is on `Swarm`, with `jumpHeight`: they are about moving. `Senses.eyeHeight` stays 1 m by default, as Ember
  Shooter uses it; set 1.5 for people on physics.
- A `Swarm` without `Intent` or `CharacterController` is an error in the log, once, naming the entity; it does not stop
  the game, and does not name the prefab, which the world does not know.

**Checked**
- Criterion 1: `PhysicsSensesTest` 5. Criterion 2: `HearingTest` 3 and `SwarmOnCapsulesTest`. Criterion 3: 24 enemies
  for five minutes over a ramp, a 3 m terrace and a 1 m block: no fall of more than 1.6 m, none that knows where to go
  stands still for 2 s; with the limit on drops above. Criterion 4: `SwarmOnCapsulesTest`. Criterion 5: Ember Shooter's
  73 tests and `kit.ai`'s own pass unchanged. `LedgesTest` 4. Full build: 1949 JVM tests, 1944 passed and 5 skipped.
- On the phone: 24 hunters came over the uneven ground and stood round the player; after a burst of shots all 24 had
  heard it.

**Open**
- The flow field's rebuild in one step: I3-900 has to bound it, as its grids are four times as large.
- Enemies do not go round what is not in the grid, such as a crate pushed into their way (F3-086, "dynamic obstacles").
