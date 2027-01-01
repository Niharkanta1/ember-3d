# 02 — Collision, combat and AI

This chapter covers what Phase 2 delivers: collision on the ground plane, grid navigation and flow fields, skeletal
animation, twin-stick controls, and the gameplay kits for characters, combat and enemy AI, with particles and sound
placed in the world. It follows `demo-arena`, the Phase 2 exit demo, where all of it runs together.

> Status: approved by the developer at the Phase 2 gate (G3-2, 2026-12-14). Written from
> the delivered code, `demo-arena` and its tests.

Conventions from chapter 01 still hold: Y is up, units are metres, angles are degrees, and an entity's forward is its
`Transform`'s +Z. Gameplay in this phase is **planar**: shapes, moves and shots live on the XZ ground plane, with a
height range so a low wall can stop a walker but not a shot.

## 1. What you get in Phase 2
- **Planar collision** (`ember.collision`): circles, boxes and convex polygons on the ground plane; movers that slide
  along walls; rays, circle casts and overlaps; triggers; layers and masks.
- **Navigation** (`ember.navgrid`): a grid built from the colliders, A\* paths, and flow fields that many agents
  share.
- **Animation** (`ember.animation`): glTF clips played with cross-fades by an `Animator` component. Characters made
  of many mesh parts are merged into one when they load, so a character costs a few draw calls.
- **Twin-stick controls** (`ember.input.TwinStick`): move and aim from keyboard and mouse, a gamepad, or two touch
  sticks.
- **Kits** (`kits/kit-gameplay`):
  - `kit.character`: top-down movement, dodge and knockback;
  - `kit.common`: health, damage, hit and hurt boxes, teams, hit flash, and the `Intent` that connects them;
  - `kit.combat`: weapons, fire patterns and pooled projectiles;
  - `kit.ai`: sight with a memory, small state machines and swarm steering.
- **Particles** (`ember.particles`) and **positional sound** (`ember.audio`).
- **`demo-arena`**: one hand-made arena, the player against endless waves of three enemy types.

Not yet: rooms, doors and the generated world (Phase 3), menus and saves for the game (later phases), physics with
stacking or slopes (collision here is planar on purpose, ADR3-005).

## 2. Running demo-arena
```powershell
.\run-desktop.bat demo-arena
```
```powershell
.\run-phone.bat demo-arena
```
```powershell
.\run-emulator.bat demo-arena
```
The scripts build the demo first. Or run Gradle directly:
```powershell
.\gradlew.bat :demos:demo-arena:desktop:run
```
The first wave walks in through the four gates three seconds after the start. Each wave is bigger; the caption shows
the wave, enemies left, health and kills. When the player falls, the arena starts over.

| | Keyboard and mouse | Gamepad | Touch |
|---|---|---|---|
| Move | WASD | left stick | floating stick, left half |
| Aim | mouse (or the arrow keys) | right stick | aim stick, right half |
| Fire | left button | right trigger | aim stick pushed past half |
| Dodge | Space | left trigger or A | Dodge button |
| Pause | Esc or P | Start | "II" button |
| Restart | R | | |

In dev builds, G draws the navigation grid's blocked cells and the flow field towards the player in the debug
overlay, F3 shows the overlay (frame time, render calls) and F1 the dev tools.

The enemies:
- **chaser** (red outline, small): runs at the player and hits on contact;
- **shooter** (orange outline): stops about 6 m away and fires bursts of three slow shots;
- **spreader** (purple outline, large): stands where it came in and fires a turning ring of eight shots.

Every character is the same KayKit dummy model; the outline colour and the size tell them apart. The player has a
blue outline.

## 3. Planar collision
### Colliders and movers
A `Collider` is a shape on the ground plane, placed at its entity's world position, turned by its yaw and scaled by
its X and Z scale:
```json
"Collider": { "shape": "BOX", "halfX": 2, "halfZ": 0.25 }
```

| Field | Default | Use |
|---|---|---|
| `shape` | `CIRCLE` | `CIRCLE`, `BOX` or `POLYGON` |
| `radius` | 0.5 | circle radius; scaled by the larger of X and Z scale |
| `halfX`, `halfZ` | 0.5 | box half sizes along the entity's local X and Z |
| `points` | — | polygon corners `x0, z0, x1, z1, ...`, convex, either winding |
| `offsetX`, `offsetZ` | 0 | shape offset in the entity's local frame |
| `minY`, `maxY` | 0, 2 | the height range above the entity's world Y (not scaled) |
| `layer` | 0 | this collider's layer, 0-31 |
| `mask` | all | the layers it meets |
| `trigger` | false | triggers never block; they report what enters and leaves |

Sizes are scaled with the entity: a box with half size 2 on an entity scaled 0.5 is 2 m wide. Prefabs that scale a
model and give it a collider must allow for this (`demo-arena`'s cover blocks do).

Two colliders meet when each one's `mask` has the other's `layer`, and their height ranges overlap.

A `Mover` marks a circle collider that moves by `Collision.move` and slides along what blocks it. After each move it
holds `hit`, `hitEntity` and the normal out of what was hit.

### The collision service
Create one per scene and add its system **after** the systems that move things:
```java
Collision collision = new Collision(world(), context.events());
world().addSystem(new CollisionSystem(world(), collision));
```
- `collision.move(entity, dx, dz)` moves a mover now, sliding along walls, and returns a shared `MoveResult` (valid
  until the next move). Long moves are cut into pieces, so nothing tunnels through a thin wall. `kit.character` makes
  these calls for you (section 8).
- `raycast(x, z, dirX, dirZ, maxDistance, y, mask, hit)` and `circleCast(..., radius, y, mask, hit)` find the first
  collider along a line at height `y`; `RayHit` has the entity, distance, point and normal.
- `overlapCircle(x, z, radius, y, mask, out)`, `overlapPoint(...)` and `overlaps(a, b)` answer "what is here".
- Queries skip triggers unless `setQueryTriggers(true)`.

The `CollisionSystem` re-indexes colliders that were created, moved or changed outside `move`, and queues
`TriggerEntered(trigger, entity)` and `TriggerExited` events. A new collider is seen by queries after the next step;
call `collision.step()` yourself when you need it at once, for example before building a navigation grid.

Nothing allocates per move or query. The grid's cell size (`setCellSize`, 2 m by default) should be about the size
of a typical collider.

### Colliders from levels and in the dev tools
In a Blender level (chapter 01, section 13), a node with the custom property `collider` set to `box` or `circle` gets
a collider sized from its mesh. Properties such as `Collider.layer` or `Collider.trigger` set its fields.

In the dev tools (F1), **Debug draw → Colliders and bodies** draws every collider at its bottom and top height, with triggers
in amber.

## 4. Navigation
### The grid
A `NavGrid` covers the floor with square cells. `NavGridBuilder` blocks every cell where an agent of the given radius
would touch a collider:
```java
NavGrid grid = new NavGrid(48, 48, 0.5f, -12f, -12f);   // cells, cell size, the corner (x, z)
collision.step();                                        // index the walls first
new NavGridBuilder(collision, world()).agentRadius(0.4f).build(grid);
```
Movers and triggers are left out, so the grid is the static layout. Cells are tested at their centre: keep the cell
size at most the agent's diameter. `setWalkable` and `setCost` (1 is open ground, up to 255) let you mark cells by
hand, for example mud that agents avoid.

### Paths and flow fields
For one agent going somewhere, use A\*:
```java
PathFinder finder = new PathFinder(grid);
NavPath path = new NavPath();
if (finder.find(x, z, goalX, goalZ, path)) {
    // walk path.x(i), path.z(i)
}
```
Paths are smoothed (points dropped where the straight line is clear) unless `setSmoothing(false)`.

For many agents going to the same place (a swarm on the player), use a **flow field**: one map of directions that
every agent reads:
```java
FlowField toPlayer = new FlowField(grid);
toPlayer.setGoal(playerX, playerZ);
toPlayer.update();                    // rebuilds only when the goal's cell or the grid changed
toPlayer.direction(x, z, dir);        // dir.x is X, dir.y is Z
```
`distance(x, z)` gives the length of the way in metres, `reachable(x, z)` whether there is one. When the goal's cell
is blocked (a player pressed against a wall stands inside the agents' clearance), the nearest open cells around it
become the goal, so agents still come. `kit.ai`'s swarm steering does all of this for you (section 11).

## 5. Animation
### Playing clips
A skinned glTF model plays its clips with an `Animator` next to its `Model`:
```json
"Animator": { "clip": "Idle" }
```
```java
Animator anim = world().get(enemy, Animator.class);
anim.clip = "Running_A";   // cross-fades from the current pose over anim.fade (0.2 s)
anim.loop = false;         // with a clip that should play once (a death)
anim.restart();            // the same clip again from its start (a second hit)
```
Clip names are Blender's action names. The fields `speed` (negative plays backwards), `fade` and `paused` are read
every frame; `playing`, `time`, `duration` and `finished` are written by the engine. A clip that does not loop holds
its last frame and queues `AnimationFinished(entity, clip)`.

Clips advance with the game's scaled time, so they stop while the game is paused, and only while the model is
drawn. An unknown clip name is logged once. Skinned models may have at most 48 joints.

The engine plays what you ask; choosing the clip is game code. `demo-arena`'s `ActorAnimation` is a small system
that picks it from state:
```java
if (health.dead)            play(a, "Death_A", false, 1f);
else if (motor.dodging)     play(a, "Dodge_Forward", false, 1.6f);
else if (hurtRecently)      play(a, "Hit_A", false, 1.5f);
else if (speed > 0.5f)      play(a, "Running_A", true, 1f);
else                        play(a, "Idle", true, 1f);
```
Set `clip` only when it changes; setting the same name again does not restart it.

### Crowds
Each `Animator` costs CPU time and draw calls; about 100 are a phone's limit. For more, let the engine work the poses
out when the model loads. Name the clips in the manifest, turn `instanced` on and use a `BakedAnimator`:
```json
{ "id": "model.soldier", "path": "models/soldier.glb", "type": "model", "group": "g", "bake": ["Idle", "Walking_A"] }
```
```java
Model m = world.add(unit, new Model("model.soldier"));
m.instanced = true;
world.add(unit, new BakedAnimator("Idle")).time = random.nextFloat();   // not all in step
world.add(unit, new DetailLevels("model.soldier.middle", "model.soldier.far"));
world.get(unit, BakedAnimator.class).play("Attack", false);             // later; finished says when it is over
```
All units with the same model draw in one call per part and level, with shadows on *Medium* and *High*. Clips change at
once: there is no fading, no layers and nothing on bones (put the weapon into the model file). Everything in the list
under "Instancing" in chapter 01 holds too.

### Characters made of many parts
Artists often split a character into many mesh parts with one material; the KayKit dummy has 8. When a glTF model
loads, parts that can be drawn together are merged into one mesh: the same material, the same vertex layout, no
morph targets, and the same skin (or the same node). Rigid parts hung on a joint, such as a helmet, join the skin.
The log says what happened:
```
Merged model parts in models/dummy.glb: 8 parts -> 1
```
Nothing changes in how the model looks or animates. A model with several materials keeps one part per material.

## 6. Twin-stick controls
`TwinStick` turns input into a move direction, an aim direction and a fire flag on the ground plane. It reads names
from `input.json`:
```json
"axes": {
  "move": { "left": ["A", "PAD_LSTICK_LEFT"], "right": ["D", "PAD_LSTICK_RIGHT"],
            "up": ["W", "PAD_LSTICK_UP"], "down": ["S", "PAD_LSTICK_DOWN"] },
  "aim":  { "left": ["LEFT", "PAD_RSTICK_LEFT"], "right": ["RIGHT", "PAD_RSTICK_RIGHT"],
            "up": ["UP", "PAD_RSTICK_UP"], "down": ["DOWN", "PAD_RSTICK_DOWN"] } },
"actions": { "fire": ["MOUSE_LEFT", "PAD_R2"] }
```
and the touch sticks from `touchControls`:
```json
"touchControls": {
  "joystick": { "axis": "move", "mode": "floating" },
  "aimStick": { "axis": "aim", "radius": 60, "deadZone": 0.2, "fire": "fire", "fireAt": 0.5 },
  "buttons": [ { "action": "dodge", "label": "Dodge", "x": 72, "y": 210, "radius": 36 } ] }
```
The aim stick appears where the right thumb lands; pushed past `fireAt` of its radius it also holds `fire`.

**Aim comes from the device used last:** a pushed stick (pad, touch or keys) aims in its direction; moving the mouse
switches to aiming at the mouse's point on the ground. With no aim input, the aim keeps its last direction, or turns
to the move direction while moving (`aimFollowsMove`).

**Directions follow the camera.** Stick up is away from the camera. Set `viewYaw` to the camera's yaw: at yaw 0 the
camera looks along +Z, so screen up is +Z and screen right is -X.

With `kit.character` you do not use `TwinStick` directly: `TwinStickControl` (section 8) wraps it. On its own:
```java
TwinStick stick = new TwinStick(context.input(), "move", "aim", "fire");
// each frame, in UPDATE or INPUT:
stick.update(player.x, 1f, player.z);   // the ground plane the mouse aims on is y = 1
stick.move(move);
stick.aim(aim);
boolean fire = stick.firing();
```
`snapAim(targets, count, cone, range, strength)` pulls a stick's aim towards the nearest target in a cone, which
helps on a pad or a phone; the mouse is never snapped.

## 7. The kits: how they fit together
Register the kits' components in your game's `ComponentSetup`, so prefabs can use them:
```java
public final class MyComponents implements ComponentSetup {
    @Override
    public void register(ComponentRegistry registry) {
        CommonKit.register(registry);
        CharacterKit.register(registry);
        CombatKit.register(registry);
        AiKit.register(registry);
    }
}
```
```java
config.components = new MyComponents();
```

**`Intent` is the wire between deciding and doing.** Whoever decides writes an entity's `Intent`:
- the player's `TwinStickControlSystem`;
- an enemy's brain states and its `SwarmSystem`.

Whoever acts reads it:
- `CharacterSystem` copies move, face and dodge into the `CharacterMotor`;
- `WeaponSystem` reads `firing` and the aim.

So a player and an enemy are the same kind of entity with a different source of intent.

| `Intent` field | Meaning |
|---|---|
| `moveX`, `moveZ` | the wanted direction times the fraction of full speed (length 0-1) |
| `faceX`, `faceZ` | where to face; zero faces the direction of motion |
| `aimX`, `aimZ` | where to aim; zero aims along the facing |
| `firing` | fire while true |
| `dodge` | a one-step request to dodge |

**System order.** `demo-arena` adds them in this order, which is the one to copy:
```java
world().addSystem(new TwinStickControlSystem(world(), context.input()));      // INPUT: the player's intent
world().addSystem(new PerceptionSystem(world(), collision));                   // FIXED: who sees whom
world().addSystem(brains);                                                     // FIXED: enemy states
world().addSystem(new SwarmSystem(world(), collision, grid));                  // FIXED: enemy move intent
world().addSystem(new CharacterSystem(world(), context.events(), collision));  // FIXED: everyone moves
world().addSystem(new WeaponSystem(world(), projectiles));                     // FIXED: weapons fire
world().addSystem(projectiles);                                                // FIXED: shots fly and hit
world().addSystem(new CollisionSystem(world(), collision));                    // FIXED: re-index, triggers
world().addSystem(health);                                                     // FIXED: invulnerability timers
world().addSystem(new HitFlashSystem(world(), context.events()));              // UPDATE: flashes
world().addSystem(new ActorAnimation(world()));                                // UPDATE: picks clips (section 5)
```
Gameplay runs at the fixed step (60 Hz); the frame's input and the flashes run per frame.

## 8. Characters: movement, dodge and knockback
A `CharacterMotor` walks an entity: with a `Mover` and a `Collider` it slides along walls through `Collision.move`;
without them it moves its `Transform` directly.
```json
"CharacterMotor": { "speed": 6, "acceleration": 60, "dodgeDistance": 4, "dodgeSeconds": 0.25 }
```

| Field | Default | Use |
|---|---|---|
| `speed` | 6 | m/s at full move |
| `acceleration` | 60 | m/s² towards the wanted velocity; 0 changes it at once |
| `turnSpeed` | 720 | degrees per second; 0 turns at once |
| `dodgeDistance`, `dodgeSeconds` | 4, 0.25 | the dash |
| `dodgeInvulnerableSeconds` | 0.15 | no damage from the start of a dodge |
| `dodgeCooldown` | 0.6 | seconds from one dodge to the next |
| `knockbackSeconds` | 0.15 | how long a push takes |
| `takesKnockback` | true | whether `Damaged` events push it |

It writes `velocityX/Z`, `yaw`, `dodging`, `dodgeLeft`, `cooldownLeft` and `dodges` (a counter; animation and sound
can notice a new dodge). `DodgeStarted(entity, dirX, dirZ)` is queued when a dodge starts. Dodges go where the entity
moves, or where it faces when standing.

Knockback comes from `Damaged` events (section 9): the hit's knockback, in metres, is added on top of walking.
`motor.knockback(x, z)` pushes by hand.

**The player** adds a `TwinStickControl` (its axis and action names default to `move`, `aim`, `fire` and `dodge`):
```json
"TwinStickControl": {}
```
It writes `aimX/Z`, `aimPoint`, `aiming`, `firing` and `aimSource` every frame, and the entity's `Intent` if it has
one. Set `viewYaw` when your camera turns. Aim snapping is on for sticks (`snapCone` 30°, `snapRange` 12 m,
`snapStrength` 0.5). For the camera to lean where the player aims:
```java
rig.aim.set(control.aimX, 0f, control.aimZ);   // TopDownCamera.aim is a direction
```

## 9. Health, damage and hits
`kit.common` came with Phase 0; Phase 2 puts it on planar colliders.

| Component | Use |
|---|---|
| `Health` | `max` (3), `current` (-1 starts full), `invulnerableSeconds` after a hit (0.5), `damageMultiplier`, `destroyOnDeath`; runtime `dead` |
| `Team` | `id`; damage and sight only cross teams |
| `Hurtbox` | marks the entity's collider as able to be hurt (needs `Health`) |
| `Hitbox` | a collider that hurts on overlap: `damage`, `knockback`, `active`, `activeSeconds`, `destroyOnHit` |
| `HitFlash` | `seconds` (0.1) and `color` (white): flashes the model when damaged |

Damage goes through one door, `HealthSystem.damage(target, amount, source, kx, ky, kz)`. It respects invulnerability
(after a hit, and during a dodge) and queues:
- `Damaged(target, source, amount, healthLeft, knockbackX, knockbackY, knockbackZ)` for every hit that applied;
- `Died(entity, killer)` once, when health reaches 0.

`heal` and `kill` are there too. Listen for the events in your scene:
```java
context.events().on(Damaged.class, e -> { if (e.target() == player) shake.addTrauma(0.45f); });
context.events().on(Died.class, e -> justDied.add(e.entity()));
```
Subscriptions made with `on` end with the scene. Events are delivered after the step that queued them, so handle
deaths in `update`, not inside another system.

**Hit boxes** (melee, contact damage, hazards) need a `HitSystem` after the `CollisionSystem`:
```java
world().addSystem(new HitSystem(world(), health, collision));
```
An active hitbox hurts each overlapping hurtbox of another team once per activation; `restart()` starts a new
activation. Note that movers push each other apart, so two moving bodies touch but rarely overlap. `demo-arena`'s
chasers check the distance instead (section 11).

Use `Despawn.despawn(world, entity)` to remove things: pooled entities go back to their pool, others are destroyed.

## 10. Weapons and projectiles
A `Weapon` says what is fired and how. Starting values are GD3-001's pistol:
```json
"Weapon": {
  "projectile": "prefab.bolt.player", "rate": 6, "speed": 18, "damage": 1, "knockback": 0.6, "range": 18,
  "radius": 0.12, "muzzleHeight": 0.8, "impactDecal": "scorch", "muzzleEffect": "muzzle",
  "impactEffect": "sparks", "fireSound": "sfx.shot", "impactSound": "sfx.hit"
}
```
**Patterns** come from four numbers:

| Field | Default | Use | `demo-arena` |
|---|---|---|---|
| `rate` | 6 | volleys per second | shooter 0.5, spreader 0.67 |
| `burst`, `burstInterval` | 1, 0.08 | shots per volley and the gap | shooter 3 shots, 0.15 s apart |
| `count`, `arc` | 1, 0 | projectiles per shot spread over an arc; 360 is a ring | spreader 8 over 360 |
| `spin` | 0 | degrees added to the aim every shot (spirals) | spreader 15 |
| `spread` | 0 | a random turn per projectile, either way | |

The projectile itself: `speed`, `damage`, `knockback` (metres along the flight), `range`, `radius`, `pierce` (extra
targets it passes through), `mask`, `muzzleDistance` (0.6) and `muzzleHeight` (1). Effects and sounds are names,
all optional.

A projectile prefab is a `Transform` and an instanced `Model`, with **no collider**: the `ProjectileSystem` keeps the
projectiles' state itself and tests them against colliders.
```json
{ "version": 1, "components": {
  "Transform": { "scale": [2, 2, 2] },
  "Model": { "asset": "model.bullet", "material": "material.bolt.player", "instanced": true } } }
```
Set it up once per scene:
```java
ProjectileSystem projectiles = new ProjectileSystem(world(), context.time(), context.prefabs(),
        context.events(), collision, health, context.renderer().decals())
        .decalStyle("scorch", new DecalStyle("texture.scorch").setSize(0.8f).setLifetime(30f, 2f))
        .particles(context.particles())
        .audio(context.audio());
projectiles.warm("prefab.bolt.player", 24);   // pool them before the first shot
```
Every fixed step each projectile moves in pieces of at most 0.25 m. It damages the first hurtbox of another team it
overlaps at its height (the owner is never hit), or ends at a wall with a decal facing out of the wall, or ends at its
range. `ProjectileImpact` is queued at every hit and wall. `projectiles.fire(weapon, owner, x, y, z, dirX, dirZ)`
fires one by hand.

The `WeaponSystem` fires while `firing` (from the `Intent`, or the weapon's own `firing` and `aimX/Z`). A volley,
once started, finishes even if firing stops. `shots` counts what was fired.

## 11. Enemy AI
Three components:
- `Senses`: sight. `PerceptionSystem` looks every `interval` (0.1 s) for the nearest living entity of another team
  within `range` (12 m) and `fieldOfView` (360°), with a clear line of sight at `eyeHeight`. It writes `target`,
  `seeing`, `aware` and where and when it last saw it. `aware` stays true for `memorySeconds` (3 s) after losing
  sight. The target needs a `Team`, `Health` and `Transform`.
- `Brain`: a state machine. `state` names a state registered with the `BrainSystem`; `stateTime` counts seconds in
  it; `change(name)` switches at the next step.
- `Swarm`: steering. While `active` and aware of a target, `SwarmSystem` writes the `Intent` move along a flow field
  shared by every swarmer hunting that target. It goes straight when closer than `directDistance` (3 m) and in
  sight, stops within `stopDistance` (0.8 m) of a target it sees, and keeps `separation` (1 m) from other swarmers.

States are `AiState`s, shared by every entity in them: keep per-entity data in components. A lambda is enough for a
state that only decides when to leave. `demo-arena`'s states, in `EnemyStates`:
```java
brains.state("idle chaser", (e, w, dt) -> w.get(e, Senses.class).aware ? "chase" : null);
brains.state("shoot", new AiState() {
    @Override public void enter(int e, World w) { w.get(e, Swarm.class).active = true; }

    @Override public String update(int e, World w, float dt) {
        Senses s = w.get(e, Senses.class);
        aim(e, w, s);                                  // Intent.aim towards the target
        w.get(e, Intent.class).firing = s.seeing;
        return s.aware ? null : "idle shooter";       // null stays
    }

    @Override public void exit(int e, World w) {
        w.get(e, Swarm.class).active = false;
        w.get(e, Intent.class).firing = false;
    }
});
```
The prefab picks the archetype; most of the behaviour is data:
```json
"Senses": { "range": 30, "memorySeconds": 30 },
"Brain": { "state": "idle shooter" },
"Swarm": { "stopDistance": 6 },
"Weapon": { "projectile": "prefab.bolt.enemy", "rate": 0.5, "burst": 3, "speed": 7 }
```
Three things `demo-arena` learned:
- **Enemies sent at the player should know where it is.** Every gate has a pillar between it and the centre, so a
  newly spawned enemy that only trusted its eyes stood idle. `EnemyStates.alert` sets the new enemy's `Senses` to
  remember the player (`target`, `lastX/Z`, `sinceSeen` 0, `aware`). The flow field then brings it round the cover.
- **Contact damage is a distance check**, not a hitbox: the chase state hurts the target when the two circles are
  within 0.15 m of touching, at most once every 0.8 s.
- **Stop brains when an entity dies.** On `Died` the demo removes `Brain`, `Senses`, `Swarm`, `Weapon`, `Hurtbox`,
  `Collider` and `Mover`, zeroes the `Intent`, plays the death clip and removes the body 1.5 s later.

## 12. Particles
`context.particles()` is a pool of camera-facing quads. Define effects once, then burst them by name:
```java
ParticleEffect sparks = new ParticleEffect()
        .setColors(new Color(1f, 0.85f, 0.4f, 1f), new Color(1f, 0.25f, 0.05f, 0f))
        .setSizes(0.1f, 0.03f).setSpeed(3f, 7f).setLifetime(0.15f, 0.35f);
sparks.count = 7;
sparks.spread = 70f;     // degrees around the burst direction; 180 throws everywhere
sparks.gravity = 10f;
sparks.stretch = 0.03f;  // stretched along the motion
context.particles().define("sparks", sparks);

context.particles().burst("sparks", x, y, z, normalX, 0f, normalZ);
```
Other `ParticleEffect` fields: `texture` (a texture asset; null is a soft round dot), `additive` (true for sparks
and flashes; false is alpha blended, for smoke), `drag`, `randomRotation`, `minSpin`/`maxSpin`. Weapons burst their
`muzzleEffect` and `impactEffect` themselves.

For a steady source on an entity (smoke from a fire), add a `ParticleEmitter` (`effect`, `rate` per second,
`active`, offset and direction) and a `ParticleEmitterSystem(world(), context.particles())`.

Particles move with the game's scaled time, freeze while it is paused and are cleared with the scene's world. Each
texture and blend is one draw call. When the pool is full new particles are dropped and counted in `dropped()`;
`setCapacity` raises it.

### Effects of several emitters
A fire is flames, embers, smoke and a light. Such an effect is a file (`"type": "effect"` in the manifest) with several
**emitters**, each with its own rate, shape, look and forces:
```json
{ "version": 2, "priority": 1, "maxDistance": 40,
  "emitters": [
    { "name": "flames", "loop": true, "rate": 45, "shape": { "type": "cone", "radius": 0.3, "angle": 8 },
      "lifetime": [0.5, 0.9], "speed": [1.1, 1.9],
      "size": { "value": [0.5, 0.8], "curve": [[0, 0.5], [0.3, 1], [1, 0]] },
      "color": { "gradient": [[0, "#ffd27a"], [0.4, "#ff8a2a"], [1, "#40100000"]] },
      "soft": 0.25, "light": { "color": "#ff9040", "intensity": 9, "range": 7, "flicker": 0.3 } },
    { "name": "sparks", "bursts": [[0, 12], [0.5, 6, 10]], "gravity": 9.8, "draw": "stretched",
      "collide": { "with": "ground", "bounce": 0.4 }, "onHit": { "decal": "texture.scorch", "chance": 0.2 } }
  ] }
```
```java
int fire = context.particles().play("effect.campfire", x, y, z);   // 0 when it was not started
context.particles().move(fire, x, y, z);
context.particles().stop(fire);                                    // the last flames burn out

EffectSource torch = world().add(entity, new EffectSource());      // follows the entity, ends with it
torch.effect = "effect.torch";
world().addSystem(new EffectSourceSystem(world(), context.particles()));
```
`burst(name, ...)` plays such a file once too, so a weapon's `impactEffect` may name one.

**A value** is a number, or two for a random one between them (`[1, 2]`). `speed`, `size` and `spin` may be an object
with that `value` and a `curve` it is multiplied with over the particle's life: points `[time from 0 to 1, factor]`.

| Key | What it does |
|---|---|
| `delay`, `length`, `loop` | When it begins, how long it makes particles (1 s), and whether it starts over |
| `rate`, `perMetre`, `bursts` | Particles a second (or a `curve` over the length); for each metre that the source moves; `[seconds, count]` or `[seconds, least, most]` |
| `max` | Most of them at once; worked out from the rate and lifetime when left out |
| `space`, `inherit` | `"source"` carries the particles along with the effect; how much of the source's speed they start with |
| `shape` | `point`, `ball`, `halfBall`, `cone`, `box`, `ring`, `line` or `model`, as a name or an object with `radius`, `angle`, `size`, `length`, `width`, `model`, `from` (`"all"` or `"edge"`) and `spread` in degrees |
| `offset`, `direction` | Where the shape is, and which way its up points |
| `lifetime`, `speed`, `size`, `turn`, `spin` | Of each particle; degrees, and degrees a second |
| `color`, `alpha` | `"#rrggbb"` or `"#rrggbbaa"`, two of them to choose between, or a `gradient`; `alpha` is one more curve on it |
| `gravity`, `drag`, `wind`, `wander` | Pulls down, slows, how much of the wind they take, and how much they stray |
| `turbulence` | `strength`, `scale`, `speed`: a flow that stirs them |
| `swirl` | `speed` in degrees a second round an `axis` through the effect |
| `pull` | `strength` towards `to`; within `end` metres they are gone. Below 0 pushes away |
| `collide` | `with`: `"ground"`, `"plane"` at a `height`, or a name you gave; `then`: `bounce`, `stick` or `die`; `bounce`, `friction`, `radius`, `hits` |
| `onBirth`, `onHit`, `onDeath` | `start` another emitter's bursts there, leave a `decal`, play a `sound`; `chance` |
| `draw` | `facing`, `stretched` along the motion, `flat` on the ground, `upright`, or copies of a `model` |
| `texture`, `sheet`, `blend` | Nothing is a soft dot; `columns`, `rows`, `frames`, `random` or `perSecond`; `"additive"` or `"alpha"` |
| `soft`, `sort`, `lit` | Metres over which it fades in front of what is behind it; the far ones first (for smoke); how much of the scene's light it takes |
| `light` | One point light for the emitter: `color`, `intensity`, `range`, `flicker` |

**The ground** is the scene's terrain. A scene without one has flat ground at the height where the effect was played;
for anything that falls from above say `"with": "plane"` and its `height`. For walls, tell the scene's effects what
they are:
```java
context.particles().collideWith("shapes", new ParticleWalls(collision, Layers.WALL));    // upright collision shapes
context.particles().collideWith("physics", new ParticlePhysics(physics, ~0));            // bodies: a ray each
```
A few particles ask in each frame and the others wait for their turn, so one may turn back a little late, but none
gets through.

**Limits.** The graphics level says how many particles effects may have (`GraphicsSettings.particles`, 2 000 on a
phone), what share of them is made, and how many ask for walls. When it is full, the effect with the lowest `priority`
ends for a more important one. An effect past its `maxDistance` makes nothing until the camera comes near. What is
large costs more than what is many: ten clouds of smoke over the whole screen are slower than a thousand sparks.

A mistake in a file is said with its emitter and key; saved changes show in a running game. `demo-shaders` has a
campfire, a blast, a portal and falling leaves (key E).

Effects, trails and beams are made and tried in the editor: see [its page about effects](editor/effects.md).

### Trails and beams
A trail is a ribbon behind something that moves. Add `new TrailSystem(world, context.particles())` to the scene, then
give an entity one of these components (in code, in a prefab or in a map):

- **`Trail`**: behind the entity, or behind a `bone` of its model, with an `offset`. When the entity is gone, the trail
  stays and fades. `teleport` starts a new one, so a jump leaves no line; this holds for a jump of a parent too.
- **`BladeTrail`**: the surface between `base` and `tip` while `active` is true. Switch it on and off with the
  attack's animation events. A fast swing is drawn as a curve.
- **`Beam`**: from the entity to another one (`target`, which only code can set) or to `end`, a point in the entity's
  own directions.

```java
Trail trail = world.add(rocket, new Trail());
trail.style = "trail.smoke";
context.particles().beam("ember.lightning", from, to, 0.15f);   // a stroke that fades
```

The engine has the styles `ember.trail`, `ember.blade`, `ember.lightning` and `ember.laser`. Your own are files,
`trails/<name>.trail.json`, with the ID `trail.<name>`; `defineTrail(name, new TrailStyle())` makes a simple one in
code.

```json
{ "version": 1, "seconds": 1.6, "pointEvery": 0.25, "width": { "curve": [[0, 0.16], [0.25, 0.5], [1, 0.9]] },
  "color": { "gradient": [[0, "#c8c0b890"], [1, "#80808800"]] }, "blend": "alpha", "soft": 0.3 }
```

| Key | What it does |
|---|---|
| `seconds`, `pointEvery` | how long a point stays; metres between points |
| `width` | a number, `[front, end]` or a curve, in metres; over the trail's age or the beam's length. Blades do not use it |
| `color`, `blend` | a colour that fades out, or a gradient; `additive` (default) or `alpha` |
| `texture`, `repeat`, `flow` | its left side is the front; its length in metres (0: once over the whole trail); how fast it moves along |
| `flat`, `soft` | lies on the ground instead of facing the camera; a soft edge where it meets things |
| `jagged`, `branches`, `shapes` | beams: how far they stray, as a share of their length; smaller ones that leave them (up to 8); new shapes in a second |

An emitter of an effect gives every particle a trail with `"trail": "trail.flame"`, or with the same keys in place.
`"draw": "none"` then shows only the trails.

Good to know:
- **Alpha trails that cross themselves blend wrongly**, because their parts are not sorted. Additive ones do not have
  this problem.
- A trail has at most 64 points. A long one with a small `pointEvery` gets points that are farther apart.
- On the lowest graphics level, trails have half the points, blades are not smoothed and beams have one branch.
- Trails with the same texture, blend and `soft` are one draw call together.
- `demo-shaders` shows all of this (key E twice).

## 13. Sound in the world
```java
context.audio().playAt("sfx.hit", x, y, z);
```
A sound at a position is at full volume within its near distance of the listener and fades to silence at its far
distance (defaults 4 m and 30 m; `setDefaultDistances`, or `setDistances(soundId, near, far)` per sound). It is
panned by the side it is on. The listener follows the camera: the point on the ground it looks at. **Use mono
files**; stereo sounds are not panned.

Limit how many copies of a busy sound play at once in the manifest:
```json
{ "id": "sfx.shot", "path": "sounds/shot.wav", "type": "sound", "group": "global", "maxInstances": 4 }
```
Loops: `loopAt` with `setSoundPosition` and `stop`, or a `SoundEmitter` component (`sound`, `volume`, `pitch`,
`playing`) with a `SoundEmitterSystem(world(), context.audio())`. The loop follows the entity and stops when the
entity or its scene goes.

Weapons play their `fireSound` once per volley at the muzzle (a ring of eight is one sound) and their `impactSound`
where a projectile lands.

## 14. Budgets
S3-07 set the budget for this phase: at most **250 render calls** in the arena on the phone. `demo-arena` measured a
full wave (24 enemies, 100 decals, dev build, overlay on):

| Where | Render calls | Frame | Engine time |
|---|---|---|---|
| Desktop, vsync 180 Hz, 1280 x 720 | 91-93 | 5.6 ms | 0.7 ms |
| `ember-api23` emulator, host GPU | 91 | 17.6 ms (57 fps) | 4.2 ms |
| The developer's phone | 91 | 18-21 ms (47-55 fps) | 18.5 ms |

What costs:
- **Each enemy is two calls:** its colour draw and its outline. Merged parts keep it at that (section 5); unmerged,
  the dummy was 24.
- **Instancing:** floor, walls and every projectile are instanced: one call per model and material.
- **Particles and decals** are one call per texture and blend.
- **On the phone the CPU is the limit, not draw calls.** The likely cost is the 24 animated 41-joint characters,
  whose joint matrices are updated on the CPU every frame. This is not profiled yet.

Gameplay logic is cheap: collision, navigation, AI and projectiles for S3-07's heavier load (60 enemies, 300
projectiles) took about 0.15 ms a step on the emulator.

## 15. Known limits
- Collision is planar: no slopes, stairs or stacking. Pitch and roll of a collider's entity are flattened.
- A collider's height range is not scaled with the entity.
- Navigation cells are tested at their centre; a blocked goal is replaced by open cells only within four cells.
- Flow fields are rebuilt whole when their goal changes cell. That is fine for one player on a 48 x 48 grid. Many
  moving targets on a large grid will need care.
- `Hitbox` needs an overlap, which pushing movers rarely have; use a distance check for contact damage.
- Skinned models may have at most 48 joints (48 joint matrices use 192 of the 256 vertex-shader uniform vectors
  every OpenGL ES 3.0 device has). The joint matrices are updated on the CPU each frame and the vertices are skinned
  in the shader. There is no animation level of detail: a full wave of
  24 enemies takes the phone about 0.3 to 1.1 ms a frame to pose (F3-178).
- Positional sound pans only mono files, and there is no occlusion or reverb.
- `demo-arena`'s touch controls were checked on the phone in F3-027's spike run, not in the arena itself. Its sound
  was not listened to in the development session.
