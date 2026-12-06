# F3-028 — `kit.character`: top-down movement and dodge

- Status: Implemented (I3-340, 2026-12-06; approved under the developer's standing approval of 2026-12-04, open
  questions taken as proposed)
- Phase: 2
- Module / package: `kits/kit-gameplay`, `dev.ember3d.kit.character` (new feature package)
- Depends on: F3-008 (`kit.common`: `Health`, `Team`, `Damaged`), F3-023 (planar collision, `Mover`), F3-027
  (`TwinStick`), ADR3-007 (kit feature packages); GD3-001 (controls and combat feel)
- Tasks: I3-340

## Goal
The first game's player runs, turns, dodges and is knocked back on the ground plane, sliding along walls, with the
same code for any input device. `kit.character` gives a top-down character motor that gameplay (or AI) steers with a
wanted direction, and a twin-stick controller that steers it from the player's input. Enemies use the same motor
through `kit.ai` (I3-360).

## Scope
- **`CharacterMotor`** (component): moves an entity with a `Transform` on the plane at the fixed step.
  - Tuning (GD3-001's starting values): `speed` 6 m/s; `acceleration` 60 m/s² (0: instant); `turnSpeed` 720 °/s
    (0: instant); `dodgeDistance` 4 m; `dodgeSeconds` 0.25; `dodgeInvulnerableSeconds` 0.15; `dodgeCooldown` 0.6 s;
    `knockbackSeconds` 0.15; `takesKnockback` true.
  - Control, written by gameplay, AI or the controller and read every step: `moveX`, `moveZ` (the wanted direction
    times the fraction of `speed`; longer than 1 is shortened to 1); `faceX`, `faceZ` (where to face; zero faces the
    direction of motion); `dodge()` asks for a dodge at the next step; `knockback(x, z)` pushes the entity by (x, z)
    metres over `knockbackSeconds`.
  - State the system writes: `velocityX`, `velocityZ`, `yaw` (degrees, 0 = +Z, the `Transform`'s rotation),
    `dodging`, `dodgeLeft`, `cooldownLeft`, `dodges` (a count, for animation and sound to notice a new dodge).
- **`CharacterSystem`** (`FIXED`), created with the world, the event bus and the `Collision` (or null):
  - **Walking:** the velocity moves towards `move × speed` by at most `acceleration × delta`.
  - **Dodging:** a dodge request is taken when not dodging and the cooldown is over (a request otherwise is dropped).
    The direction is the move direction, or the facing when standing still. For `dodgeSeconds` the entity moves at
    `dodgeDistance / dodgeSeconds` along it, ignoring `move`; it leaves the dodge at walking speed along it (at
    most `speed`), eased by `acceleration` as usual. The cooldown counts from the dodge's start. With `Health` (`kit.common`), the entity is
    invulnerable for the first `dodgeInvulnerableSeconds` (it raises `Health.invulnerableLeft`). `DodgeStarted` is
    queued.
  - **Knockback:** `knockback(x, z)` and, with `takesKnockback`, every `Damaged` event aimed at the entity (its
    knockback x and z in metres) add a push spread over `knockbackSeconds`, on top of walking. Pushes add up.
  - **The move:** walking, dodge and knockback are summed and applied through `Collision.move` when the entity has a
    `Mover` and `Collider`, so it slides along walls; otherwise the `Transform` position moves directly.
  - **Turning:** the yaw turns towards the facing (`face`, or the direction of motion when `face` is zero and the
    entity moves faster than 0.1 m/s) by at most `turnSpeed × delta`, the shorter way; the `Transform` rotation is set
    from it (pitch and roll 0). During a dodge it faces the dodge.
- **`TwinStickControl`** (component) and **`TwinStickControlSystem`** (`INPUT` phase, so the motor uses this frame's
  input at the following fixed steps), created with the world and `Input`:
  - Names: `moveAxis` "move", `aimAxis` "aim", `fireAction` "fire", `dodgeAction` "dodge" (`input.json` binds them;
    GD3-001: Space, LT or A, an on-screen button). `viewYaw`, the camera's yaw, set by the game. `aimHeight`
    (1 m): the mouse aims on the plane this high above the entity, where its shots fly.
  - Per controlled entity it keeps a `TwinStick` (F3-027) and each frame:
    - sets the motor's `move` from the move axis;
    - faces the aim while aiming or firing (otherwise the motor faces its motion);
    - asks for a dodge when the dodge action was just pressed;
    - snaps stick aim (`snapCone` 30°, `snapRange` 12 m, `snapStrength` 0.5; strength 0 is off) towards living
      entities of another team: entities with a `Transform` and a `Team` whose id differs from the controlled
      entity's own team (0 when it has none), skipping those with `Health` that is dead.
  - Writes for gameplay (`kit.combat` and the game wire it to a weapon): `aimX`, `aimZ`, `aimPoint`, `aiming`,
    `firing`, `aimSource`.
- **`CharacterKit.register(registry)`**: registers `CharacterMotor` and `TwinStickControl` for prefabs.
- **Events:** `DodgeStarted(int entity, float dirX, float dirZ)`, queued.

## Non-goals
- Weapons and firing (`kit.combat`, I3-350): the controller only reports `firing` and the aim.
- AI steering (`kit.ai`, I3-360): it writes `move` and `face` itself.
- Animation choice (idle, run, dodge clips): the game reads the motor's state; a small animation helper may come with
  `demo-arena`.
- Jumping, heights, slopes, stairs (the ground plane only, ADR3-005); pushing other movers (`kit.ai` separates them).
- Double tap to dodge on touch (GD3-001 lists it next to a button): the button is enough for Phase 2.
- A physics body: there is no mass or friction; knockback is a timed push.

## User-facing behaviour
A player entity with a motor, a mover collider and a twin-stick control runs at 6 m/s, turns smoothly to its aim,
dodges 4 m on Space (or the pad or on-screen button), cannot be hurt in the first 0.15 s of a dodge, and is pushed
back when hit, sliding along walls throughout.

## API sketch
```java
package dev.ember3d.kit.character;

@PublicApi public final class CharacterMotor {
    public float speed = 6f, acceleration = 60f, turnSpeed = 720f;
    public float dodgeDistance = 4f, dodgeSeconds = 0.25f, dodgeInvulnerableSeconds = 0.15f, dodgeCooldown = 0.6f;
    public float knockbackSeconds = 0.15f;
    public boolean takesKnockback = true;
    // control
    public float moveX, moveZ, faceX, faceZ;
    public void dodge();
    public void knockback(float x, float z);
    // state, written by CharacterSystem
    public float velocityX, velocityZ, yaw, dodgeLeft, cooldownLeft;
    public boolean dodging;
    public int dodges;
}

@PublicApi public final class CharacterSystem extends EntitySystem {   // FIXED
    public CharacterSystem(World world, EventBus events, Collision collision);   // collision may be null
}

@PublicApi public final class TwinStickControl {
    public String moveAxis = "move", aimAxis = "aim", fireAction = "fire", dodgeAction = "dodge";
    public float viewYaw, aimHeight = 1f;
    public float snapCone = 30f, snapRange = 12f, snapStrength = 0.5f;
    // written by TwinStickControlSystem
    public float aimX, aimZ = 1f;
    public final Vector3 aimPoint = new Vector3();
    public boolean aiming, firing;
    public TwinStick.AimSource aimSource = TwinStick.AimSource.NONE;
}

@PublicApi public final class TwinStickControlSystem extends EntitySystem {   // INPUT
    public TwinStickControlSystem(World world, Input input);
}

@PublicApi public record DodgeStarted(int entity, float dirX, float dirZ) { }

@PublicApi public final class CharacterKit {
    public static void register(ComponentRegistry registry);
}
```

```java
// a player, in a scene's enter
Collision collision = new Collision(world(), context.events());
int player = world().create();
world().add(player, new Transform());
world().add(player, new Collider()).radius = 0.4f;   // a circle by default
world().add(player, new Mover());
world().add(player, new CharacterMotor());
world().add(player, new TwinStickControl());
world().add(player, new Health());
world().addSystem(new TwinStickControlSystem(world(), context.input()));
world().addSystem(new CharacterSystem(world(), context.events(), collision));
world().addSystem(new CollisionSystem(world(), collision));
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** add the motor, a circle collider with a mover and the control; add the two systems. An AI writes
  `moveX`, `moveZ` instead of the control.
- **Names:** motor, dodge, knockback, face: the genre's common words without naming a genre; `TwinStickControl`
  names the input scheme. No word from the architecture test's genre list.
- **Units and conventions:** metres, seconds, degrees; yaw 0 faces +Z (as `Transform.setRotation`); directions are
  (x, z).
- **Per-frame calls:** none from the game. Both systems allocate nothing per step (an allocation test checks it);
  `DodgeStarted` is a record queued once per dodge.
- **Cost:** one `Collision.move` per motor per step; the controller's snapping walks the entities with a `Team`.
- **Internal state:** the controller's `TwinStick` per entity and the motor's push queue stay private.
- **Misuse:** negative tuning values count as 0; a dodge with zero distance or time does nothing; `move` longer than 1
  is shortened. An entity with a `Mover` but no circle collider fails in `Collision.move` with its message.

## Data model
`CharacterMotor` and `TwinStickControl` from prefabs:

```json
"CharacterMotor": { "speed": 6, "dodgeDistance": 4 },
"TwinStickControl": { "dodgeAction": "dodge" }
```

State fields are ignored defaults in prefabs, as `Mover`'s are.

## Dependencies
- `kit.character` uses `kit.common` (`Health`, `Team`, `Damaged`; ADR3-007 allows only common), `ember.collision`,
  `ember.input` (`Input`, `TwinStick`), `ember.ecs`, `ember.event`, `ember.data` and libGDX math.
- No new libraries.

## Lifecycle/resource ownership
- The motor keeps up to 4 pending knockback pushes in fixed arrays; more are merged into the last.
- `TwinStickControlSystem` keeps a `TwinStick` per controlled entity, created when first seen and dropped when the
  entity dies or loses its control.
- `CharacterSystem` subscribes to `Damaged` with `EventBus.on`, so a scene's exit cancels it.

## Error handling
See "Misuse". Unknown input names throw from `Input` on the first frame, naming the action or axis.

## Performance considerations
Small: one collision move per motor per step, with 61 movers measured cheaply in F3-023. The controller runs for the
player only.

## Worked example
A 10 × 10 m room of four wall boxes with a player (motor, mover, control, health) and a team-2 target: the player
walks into a wall and slides along it, dodges 4 m away from a wall, is knocked back by `HealthSystem.damage`, and its
aim snaps to the target. This is `CharacterSystemTest`'s room; `demo-arena` (I3-390) plays it with models.

## Acceptance criteria
1. Walking: velocity reaches `move × speed` at `acceleration` (instantly with 0); `move` longer than 1 is shortened.
2. Walls: with a `Mover`, the motor slides along a wall instead of passing through it; without one, the
   `Transform` moves directly.
3. Turning: the yaw turns to `face` (or the motion) at `turnSpeed`, the shorter way, and sets the `Transform`
   rotation.
4. Dodge: travels `dodgeDistance` in `dodgeSeconds` along the move direction (or the facing when still), queues one
   `DodgeStarted`, is refused during the cooldown, and makes `Health` invulnerable for `dodgeInvulnerableSeconds`.
5. Knockback: `knockback(x, z)` and `Damaged` events move the entity by (x, z) over `knockbackSeconds`; pushes add;
   `takesKnockback = false` ignores `Damaged`.
6. Control: the move axis drives the motor under `viewYaw`; aiming or firing faces the aim; the dodge action dodges;
   `aimX`, `aimZ`, `aimPoint`, `aiming`, `firing` and `aimSource` follow the `TwinStick`.
7. Snapping: stick aim snaps to the nearest living entity of another team in the cone and range, never to its own
   team or the dead.
8. Both systems allocate nothing per step after warm-up.
9. `CharacterKit.register` lets prefabs create both components; the kit's architecture rules pass.

## Tests
- `CharacterSystemTest` (headless, `kit-gameplay`; a world, `Collision` and the fixed-step loop of `KitTestBase`):
  criteria 1-5.
- `TwinStickControlTest` (headless, `DefaultInput` with its source and a fake pad, a top-down camera's pointer rays):
  criteria 6-7.
- `CharacterAllocationTest`: criterion 8.
- A prefab test and the existing `ArchitectureTest`: criterion 9.
- Feel (speeds, dodge, knockback) is the developer's manual check in `demo-arena` (TEST_PLAN, manual level).

## Risks/open questions
1. Proposed: knockback from `Damaged` is read as metres of displacement (not a velocity), spread over
   `knockbackSeconds`; `kit.combat` sends GD3-001's 0.5-1.5 m. Taken as proposed.
2. Proposed: the controller runs in `INPUT` (the fixed steps of the same frame use its input). Taken as proposed.
3. Proposed: snapping targets are found through `Team`; a game without teams gets no snapping. Taken as proposed.
4. Risk: `kit.combat` cannot read `TwinStickControl` (feature packages only use `kit.common`); the game connects
   `firing` and the aim to a weapon, or `kit.common` gains a small shared interface in I3-350.

## Implementation notes (2026-12-06, I3-340)
- **Code:** `kit.character`: `CharacterMotor`, `CharacterSystem`, `TwinStickControl`, `TwinStickControlSystem`,
  `DodgeStarted`, `CharacterKit`. No engine change.
- **Tests:** `CharacterSystemTest` (5, criteria 1-5), `TwinStickControlTest` (3, criteria 6-7),
  `CharacterAllocationTest` (1, criterion 8: 0 bytes over 1 000 steps of both systems, measured after a warmed
  pass), `CharacterKitTest` (1) and the existing `ArchitectureTest` (criterion 9). `kit-gameplay`'s tests now load
  libGDX's desktop natives at test run time (`gdx-platform` `natives-desktop`, already in the register for
  `ember-core`'s tests), because the control tests update a camera for pointer rays.
- **Not checked:** feel on screen. Speeds, dodge and knockback are checked headless only; the developer's manual
  check comes with `demo-arena` (I3-390), which is where the kit first runs with models.
- **Deviations:** the dodge ends at walking speed (at most `speed`) instead of keeping the dodge's speed, so a dodge
  travels its distance and does not slide on (the spec is corrected). `TwinStickControl` gained `aimHeight` (1 m),
  the mouse's aiming plane above the entity.
