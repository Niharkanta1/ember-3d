# F3-030 — `kit.ai`: perception, state machines and swarm movement

- Status: Implemented (I3-360, 2026-12-06; approved under the developer's standing approval of 2026-12-04, open
  questions taken as proposed)
- Phase: 2
- Module / package: `kits/kit-gameplay`:
  - `dev.ember3d.kit.ai` (new): senses, brains, swarm steering;
  - `dev.ember3d.kit.common`: `Intent`, the small component through which feature packages hand each other what an
    actor wants to do (ADR3-007);
  - `kit.character` and `kit.combat`: read `Intent` (and the twin-stick control writes it).
- Depends on: F3-008, F3-023 (collision queries), F3-025 (flow fields), F3-028 (motor), F3-029 (weapons), ADR3-007;
  GD3-001 (chaser, shooter, spreader); spike S3-07 (60 enemies on one flow field)
- Tasks: I3-360

## Goal
GD3-001's enemies notice the player when they can see it, remember where it was for a while, run at it as a swarm
around walls without piling into one another, and switch between a few behaviours (wait, chase, keep distance and
shoot, stand and fire patterns). `kit.ai` gives the parts: perception, a tiny state machine, and flow-field swarm
steering. It drives the same motor and weapon as the player through `kit.common`'s `Intent`, because feature packages
may not use each other.

## Scope
### `kit.common`: `Intent`
- **`Intent`** (component): what an actor wants this step, written by AI or input and read by the kits that act:
  `moveX`, `moveZ` (length 0-1), `faceX`, `faceZ` (zero: face the motion), `aimX`, `aimZ`, `firing`, `dodge` (a
  one-step request, cleared by whoever acts on it).
- `kit.character`: `CharacterSystem` copies an entity's `Intent` move, face and dodge into its `CharacterMotor`
  before moving it (and clears `dodge`). `TwinStickControlSystem` writes into the `Intent` when the entity has one
  (move, face, aim, firing, dodge), otherwise into the motor as before.
- `kit.combat`: `WeaponSystem` copies an entity's `Intent` aim and firing into its `Weapon`. So a player entity with
  an `Intent` needs no per-frame wiring of the control to the weapon (F3-029, risk 4 of F3-028).

### `kit.ai`
- **`Senses`** (component) and **`PerceptionSystem(world, collision)`** (`FIXED`):
  - Tuning: `range` 12 m, `fieldOfView` 360° (centred on the entity's facing), `eyeHeight` 1 m, `mask` (layers that
    block sight; all), `memorySeconds` 3, `interval` 0.1 s (how often it looks; entities are spread over the interval).
  - Each look picks the nearest living entity of another team (`Team`, living `Health`) within range and the field
    of view whose centre is in line of sight: a ray at eye height that meets no wall first. Walls are colliders without
    `Mover` or `Health`, as for projectiles (F3-029); other actors do not block sight.
  - State: `target` (the entity seen, or remembered, or `World.NONE`), `seeing`, `lastX`, `lastZ` (where it was last
    seen), `sinceSeen` (seconds), `aware` (seeing, or seen within `memorySeconds`). A remembered target that dies is
    forgotten.
- **`Brain`** (component), **`AiState`** (interface) and **`BrainSystem(world)`** (`FIXED`):
  - `Brain.state` names the current state; `change(name)` asks for another; `stateTime` counts seconds in the state.
  - `AiState`: `enter(entity, world)`, `update(entity, world, delta)` returning the next state's name (or null to
    stay), `exit(entity, world)`. States are shared by all entities and keep per-entity data in components.
  - `BrainSystem.state(name, state)` registers a state. An unknown state name is logged once per name; the entity
    does nothing until it changes. The first update of a brain enters its state.
- **`Swarm`** (component) and **`SwarmSystem(world, collision, grid)`** (`FIXED`, after the brains):
  - Tuning: `active` true, `stopDistance` 0.8 m (stop moving when this close to the target), `separation` 1 m (radius
    to keep from other swarmers) and `separationWeight` 1.5, `directDistance` 3 m (closer than this and in sight, go
    straight at the target instead of following the field).
  - An active swarmer whose `Senses` are aware of a target moves towards that target's **current** position along a
    `FlowField` shared by every swarmer hunting the same target (the field follows the target as it moves between
    cells), plus a push away from swarmers (with colliders) within `separation`. It stops within `stopDistance` of a
    target it sees. It writes `Intent.move`, and `Intent.face` towards the target while seeing it. Without a target,
    or when inactive, it writes zero move (an inactive swarmer leaves `Intent.face` to its brain).
  - The fields are built over the game's `NavGrid` (F3-025) and dropped when their target dies.
- **`AiKit.register(registry)`**: registers `Senses`, `Brain` and `Swarm`; `CommonKit.register` adds `Intent`.

## Non-goals
- Behaviour trees, utility AI, squads, cover (Phase 6), hearing and noise.
- Built-in archetype states: GD3-001's chaser, shooter and spreader are a few lines of `AiState` each in the game or
  `demo-arena` (the worked example writes them as a test).
- Path smoothing for individuals (`PathFinder`, F3-025, is there for games that want it), avoidance of moving
  obstacles other than swarm separation.
- AI at lower rates far from the camera: a follow-up if S3-03's question (30 animated enemies on the emulator) needs
  it.

## User-facing behaviour
Enemies stand until they see the player, then pour towards it around walls, spreading out instead of stacking; they
keep looking where they last saw it for a few seconds after it disappears behind a wall.

## API sketch
```java
package dev.ember3d.kit.common;
@PublicApi public final class Intent {
    public float moveX, moveZ, faceX, faceZ, aimX, aimZ;
    public boolean firing, dodge;
}

package dev.ember3d.kit.ai;
@PublicApi public final class Senses {
    public float range = 12f, fieldOfView = 360f, eyeHeight = 1f, memorySeconds = 3f, interval = 0.1f;
    public int mask = ~0;
    // state
    public int target = World.NONE;
    public boolean seeing, aware;
    public float lastX, lastZ, sinceSeen;
}
@PublicApi public final class PerceptionSystem extends EntitySystem {   // FIXED
    public PerceptionSystem(World world, Collision collision);
}
@PublicApi public final class Brain {
    public String state = "";
    public float stateTime;
    public void change(String state);
}
@PublicApi public interface AiState {
    default void enter(int entity, World world) { }
    String update(int entity, World world, float delta);   // the next state, or null to stay
    default void exit(int entity, World world) { }
}
@PublicApi public final class BrainSystem extends EntitySystem {        // FIXED
    public BrainSystem(World world);
    public BrainSystem state(String name, AiState state);
}
@PublicApi public final class Swarm {
    public boolean active = true;
    public float stopDistance = 0.8f, separation = 1f, separationWeight = 1.5f, directDistance = 3f;
}
@PublicApi public final class SwarmSystem extends EntitySystem {        // FIXED
    public SwarmSystem(World world, Collision collision, NavGrid grid);
    public int fields();                                       // flow fields kept, one per living hunted target
}
@PublicApi public final class AiKit { public static void register(ComponentRegistry registry); }
```

```java
// a chaser: waits, then runs at what it sees; its Hitbox hurts on contact (kit.common)
brains.state("wait", (e, w, dt) -> w.get(e, Senses.class).aware ? "chase" : null)
      .state("chase", new AiState() {
          public void enter(int e, World w) { w.get(e, Swarm.class).active = true; }
          public String update(int e, World w, float dt) { return w.get(e, Senses.class).aware ? null : "wait"; }
          public void exit(int e, World w) { w.get(e, Swarm.class).active = false; }
      });
// systems, in order
world().addSystem(new PerceptionSystem(world(), collision));
world().addSystem(brains);
world().addSystem(new SwarmSystem(world(), collision, grid));
world().addSystem(new CharacterSystem(world(), context.events(), collision));   // reads Intent
world().addSystem(new WeaponSystem(world(), projectiles));                    // reads Intent
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** `Senses`, `Swarm`, `Intent` and a `CharacterMotor` on an enemy make a chaser with no code; a `Brain`
  and a few lambdas switch behaviours.
- **Names:** senses, brain, state, swarm, intent: plain words; nothing from the genre list.
- **Units and conventions:** metres, seconds, degrees; directions (x, z).
- **Per-frame calls:** none from the game. The systems allocate nothing per step after warm-up (an allocation test
  runs 60 swarmers with senses and brains); a new target's flow field is created once.
- **Cost:** perception is a ray per looker per `interval` (plus a re-cast past each actor in the way); swarm steering
  is one overlap query per swarmer per step and one flow-field rebuild per target cell change (0.12 ms on 64 × 64,
  F3-025).
- **Internal state:** flow fields per target and the brains' entered-state records stay in the systems.
- **Misuse:** unknown state names log once; negative tuning counts as 0; a swarmer outside the grid does not move.

## Data model
Prefabs: `"Senses": { "range": 14 }`, `"Swarm": { "stopDistance": 1.2 }`, `"Brain": { "state": "wait" }`,
`"Intent": {}`. State fields are ignored defaults.

## Dependencies
- `kit.ai` uses `kit.common`, `ember.collision`, `ember.navgrid`, `ember.ecs`, `ember.data`, `ember.core` and libGDX
  math. `kit.character` and `kit.combat` gain a use of `kit.common.Intent` (allowed: common only).
- No new libraries.

## Lifecycle/resource ownership
- `SwarmSystem` keeps one `FlowField` per hunted target (normally the player), dropped when the target dies.
- `BrainSystem` remembers which state each brain has entered, dropped when the entity dies or loses its brain.

## Error handling
See "Misuse". A state that throws propagates (a game bug; the world's system runner reports it).

## Performance considerations
S3-07 ran 60 enemies on one flow field at 0.014 ms a step with its own code. `AiBenchmarkTest` runs 60 swarmers with
senses (looking every 0.1 s) hunting a moving player in a walled 32 × 32 m room on a 64 × 64 grid, and asserts under
0.5 ms per step on desktop (best of five batches).

## Worked example
`AiWorkedExampleTest`: GD3-001's three archetypes as `AiState`s in a room with a wall between them and the player:
- the chaser waits until it sees the player, then swarms around the wall and reaches it;
- the shooter keeps 6 m away (its swarm stops at 6 m) and fires bursts while it sees the player;
- the spreader stands still and fires a spinning ring while aware.

## Acceptance criteria
1. `Intent` drives a motor (move, face, dodge once) and a weapon (aim, firing); a twin-stick control on an entity with
   an `Intent` writes it.
2. Perception sees the nearest living entity of another team in range, field of view and line of sight; walls block
   sight, other actors do not; it looks every `interval`.
3. Memory: after sight is lost the target stays (`aware`, `lastX`, `lastZ`) for `memorySeconds`, then is dropped; a
   dead target is dropped at once.
4. Brains enter their state on the first update, change on a returned name or `change()`, call exit and enter, count
   `stateTime`, and log an unknown state once.
5. Swarm: an aware swarmer reaches its target around a wall along the shared flow field, stops at `stopDistance`, goes
   straight when close and in sight, keeps `separation` from other swarmers, faces the target while seeing it, and
   stands when unaware or inactive.
6. The systems allocate nothing per step after warm-up; 60 swarmers cost under 0.5 ms per step on desktop.
7. The registers let prefabs create the new components; the kit's architecture rules pass.

## Tests
- `IntentTest` (`kit.character`, the motor reading it), `WeaponSystemTest.anIntentAimsAndFiresTheWeapon` and
  `TwinStickControlTest.withAnIntentTheControlWritesItInstead`: criterion 1.
- `PerceptionSystemTest`: criteria 2-3. `BrainSystemTest`: criterion 4. `SwarmSystemTest`: criterion 5.
- `AiAllocationTest` and `AiBenchmarkTest`: criterion 6. `AiKitTest` and `ArchitectureTest`: criterion 7.
- `AiWorkedExampleTest`: the worked example.

## Risks/open questions
1. Proposed: `Intent` lives in `kit.common` as the one shared hand-over between feature packages (ADR3-007's "small
   component interfaces"). Taken as proposed.
2. Proposed: swarmers hunt the target's current position (not the last seen one) while aware: simple and good for a
   swarm; a sneaking game would follow `lastX`, `lastZ` in its own state. Taken as proposed.
3. Risk: sight is checked to the target's centre only; a target half behind a corner may be missed. Acceptable for
   GD3-001's open arenas.

## Implementation notes (2026-12-06, I3-360)
- **Code:**
  - `kit.common`: `Intent`; `CommonKit.register` adds it. `CharacterSystem`, `TwinStickControlSystem` and
    `WeaponSystem` read or write it as described above.
  - `kit.ai`: `Senses`, `PerceptionSystem`, `Brain`, `AiState`, `BrainSystem`, `Swarm`, `SwarmSystem`, `AiKit`.
- **Tests (all headless, `kit-gameplay`, 24 new):**
  - `IntentTest` (1), plus one new test each in `WeaponSystemTest` and `TwinStickControlTest`: criterion 1.
  - `PerceptionSystemTest` (6): criteria 2-3. `BrainSystemTest` (4): criterion 4. `SwarmSystemTest` (5): criterion 5.
  - `AiAllocationTest` (1): 60 swarmers with two-state brains hunting a player circling behind a wall, 0 bytes over
    1 000 steps after a warmed measuring pass.
  - `AiBenchmarkTest` (1): 60 swarmers in a walled 32 x 32 m room with two inner walls on a 64 x 64 grid, the player
    walking a square: **0.077 ms per step** for perception and swarm steering, 0.098 ms for the whole fixed step with
    motors and collision (best of five batches, development machine), against the 0.5 ms limit.
  - `AiKitTest` (1) and the existing `ArchitectureTest`: criterion 7. `AiWorkedExampleTest` (3): the worked example.
- **Not checked on screen:** the first run with models and a player is `demo-arena` (I3-390).
- **Deviations:**
  - A swarmer stops at `stopDistance` only from a target it sees; one that only remembers its target keeps following
    the field (otherwise a shooter could halt 6 m away behind a wall). Separation applies only to swarmers that are
    hunting (active and aware).
  - Flow fields are kept until their target dies (not dropped when unhunted for a step): a swarm that loses the
    player for a moment reuses its field. `SwarmSystem.fields()` was added for tests and tools.
  - A `Brain.change()` called from inside a state's `update` wins over the name `update` returns; setting
    `Brain.state` directly also switches state (exit and enter run at the next step).
  - Lookers' first looks are spread over `interval` by entity id, so a new enemy may take up to one interval to
    notice anything.
  - The worked example's spreader fires while aware (as specified); its ring geometry is covered by
    `WeaponSystemTest`.
