# 05 — Physics and platformers

This chapter shows how the two Phase 5 demos are made: bodies, joints and moving platforms, a character that walks,
jumps and climbs on them, the cameras that follow it, its animation, and the sky, fog and weather around it. It assumes
a game of your own (chapter 04) and maps from the editor (chapter 04b).

> Status: approved by the developer (G3-5, 2026-12-18). Written from the delivered code, F3-060 to F3-074, and the two
> demos `demo-platformer25d` and `demo-platformer3d`. Every example below is taken from them. Both demos were played
> through by scripts and checked by pictures on desktop and on a phone; nobody has played them through by hand yet.

Conventions from the earlier chapters still hold: Y is up, units are metres, seconds, kilograms and degrees, and an
entity's forward is its `Transform`'s +Z.

## 1. What you get in Phase 5
- **`ember-physics`** (Jolt through xJolt, ADR3-005): static, kinematic and dynamic bodies; boxes, balls, capsules,
  hulls and meshes; triggers; rays, casts and overlaps; joints; platforms that follow a path. No xJolt type appears in
  its API.
- **`kits/kit-physics`:** the bridge between the character kit and the physics module, and the camera's probe.
- **`kit.character`** (`kits/kit-gameplay`): a capsule character for any camera, and abilities that each work alone:
  `Jump` (coyote time, buffering, variable height, jumps in the air), `WallMoves`, `LedgeGrab`.
- **Cameras** (`ember.camera`): `FollowCamera` behind the character, `SideCamera` from the side.
- **Animation** (`ember.animation`): blending, layers by bone mask, root motion, events, and a state machine in a JSON
  file.
- **Environment** (`ember.render`, `ember.particles`): a sky, ambient light from the sky and the ground, fog in the
  sky's colour and fog that lies low, softer shadows, a round shadow under a character, weather and dust around the camera,
  wind, flicker and light cones, all set per level in a file.
- **Two demos** that share one module, `demos/platformer-common`.

**Android:** a game that uses `ember-physics` needs **minSdk 29** (Android 10). The build sets it and adds the R8 rules.

## 2. Running the demos
```powershell
.\gradlew.bat :demos:demo-platformer25d:desktop:run
```
```powershell
.\gradlew.bat :demos:demo-platformer3d:desktop:run
```
`run` is the dev build. To change the level, open the demo in the editor (`gradlew editor -Pgame=demo-platformer3d`);
F5 plays it there. On a phone, build the release
(`:demos:demo-platformer3d:android:assembleRelease`) and install it; the release is what was measured (section 14).

| | Side view (`25d`) | Third person (`3d`) | Gamepad | Touch |
|---|---|---|---|---|
| Run | A, D or arrows | W A S D | left stick | stick, left |
| Camera | — | mouse | right stick | drag, right half |
| Jump | Space | Space | A | button |
| Let go, drop through | S | Ctrl | B | stick down; in 3D a button while hanging |
| Call a lift | E | E | X | button, shown when near |
| Pause | Escape | Escape | Start | button, top |

**The side view, "Ember Run":** one level of 250 m in four parts (meadow, works, shaft, ridge) with six checkpoints and
43 coins, four of them hidden. **The third person, the valley:** a valley of 80 × 80 m with a brook, a ruin and a tower;
five crystals open the gate at the top of the tower.

## 3. How the demos are laid out
```
demos/
  platformer-common/core      what both share: rules, hero, screens, all assets, and the scripts that made them
    src/main/java/dev/ember3d/demo/platformer/
      component/   Checkpoint, Coin, Crystal, CrystalGate, Goal, Hazard, LiftCall, SpringPad, ...
      rules/       LevelRun: hearts, checkpoints, pickups, lifts; PropReset after a fall
      hero/        HeroEffects: dust, sounds
      scene/       PlatformerGame, TitleScene, LevelScene
      ui/          LevelHud, SettingsMenu, GameSettings
    src/testFixtures/   HeadlessLevel: a level without a window, for both demos' tests
  demo-platformer25d/core     Platformer25dDemo, SideViewScene
  demo-platformer3d/core      Platformer3dDemo, ValleyScene, BoardEasingSystem
```
A demo is small: its setup class names the game, its map and its input file, and its scene adds the camera.
`LevelScene` does the rest, and has a few hooks for the demo: `addCamera`, `followHero`, `updateLevel` and
`menuChanged`.

```java
private static final PlatformerGame GAME = new PlatformerGame(NAME, "Ember Run",
        "Reach the flag on the ridge, and find the four hidden coins", "map.side-level", "input.side-view",
        List.of(RebindMenu.axis("move", "left", "Run left"), ... ),
        false, Platformer25dDemo::mapScene);
```

**Keep what only one game uses out of the shared part.** The valley's "Drop" button was once switched in
`LevelScene`, and the side view, whose input file has no such button, ended as its level started.
`ValleyScene.updateLevel` does it now, and `InputFilesTest` checks the buttons of both files.

## 4. Physics in a scene
```java
physics = new Physics(world(), context.assets(), context.events());
PhysicsCharacters characters = new PhysicsCharacters(physics);
world().addSystem(new CharacterControlsSystem(world(), context.input(), context.renderer().camera()));
world().addSystem(new CharacterControllerSystem(world(), context.events(), characters));
world().addSystem(new GroundShadowSystem(world(), characters));
world().addSystem(new PhysicsSystem(world(), physics));   // steps it in FIXED, frees it when the scene ends
world().addSystem(new CharacterAnimationSystem(world(), context.events()));
world().addSystem(new AnimationStatesSystem(world(), context.assets(), context.events()));
Level level = new LevelLoader(context.assets(), context.prefabs()).load(world(), map);
physics.makeBodies();
```
This is `LevelScene`, shortened. `makeBodies` makes the bodies of the level at once rather than in the first step.

**Every entity with a `RigidBody` and a `Transform` gets a body.** What it does depends on its type:

| Type | Moves | Example in the demos |
|---|---|---|
| `STATIC` (default) | never; call `refresh` after moving it | ground, walls, posts |
| `KINEMATIC` | where its `Transform` or a `PathMover` puts it; pushes and carries | lifts, the ferry, the wheel |
| `DYNAMIC` | by gravity, forces and other bodies; writes its `Transform` | crates, barrels, balls, doors, bridge planks |

```json
"RigidBody": { "type": "DYNAMIC", "shape": "BOX", "mass": 45, "friction": 0.35, "lockRotation": true }
```
That is the crate (`prefabs/crate.json`). `lockRotation` keeps it upright, so it slides when pushed and does not tip.
A box is one metre unless `halfExtents` says otherwise, times the `Transform`'s scale.

- **Shapes:** `BOX`, `SPHERE`, `CAPSULE`, `HULL` (up to 256 corners), `HULLS` and `MESH` (static only). The wheel is
  `"body": "hulls"` in the map; a level's own glTF ground is a mesh.
- **Mass:** `mass` in kilograms, or `density` (500 wood, 1000 water, 2500 stone).
- **Layers:** `layer` 0–31 and `mask`; both bodies must agree.
- **One-way boards:** `"RigidBody.oneWay": true` can be jumped up through and stood on; the drop button lets the hero
  fall through.
- **Triggers:** `"RigidBody.trigger": true` is a zone, not a body. It sends `TriggerEntered` and `TriggerExited`.

**Bodies at rest fall asleep** and cost little until something touches them.

## 5. Bodies in a map
In a map from the editor, an object gets a body by a word and its settings by `set`:
```json
{"name": "works-board", "model": "model.block-wood", "scale": [3.0, 0.16, 3.0], "body": "box",
 "set": {"RigidBody.oneWay": true}, "position": [...]}
```
`body` is one of `box`, `sphere`, `capsule`, `hull`, `hulls` and `mesh`. An object without a model is a marker; a
`RigidBody.…` setting in its `set` gives it a body, a box of one metre times its scale, which is not drawn. The valley's
borders, the brook's hazard zones and the trees' trunks are made so.
```json
{"name": "brook-1", "scale": [8, 2, 8.0],
 "set": {"RigidBody.trigger": true, "Hazard.damage": 1, "Hazard.returnsToBank": true}, "position": [...]}
```
The game's rules answer the trigger's events. From `LevelRun`:
```java
events.on(TriggerEntered.class, e -> entered(e.trigger(), e.entity()));
events.on(TriggerExited.class, e -> left(e.trigger(), e.entity()));
```
**Water** is a box, too, and its top is the level (the ground hides what it covers):
```json
{"name": "pond", "position": [12, 1.0, -4], "set": {"Water.halfExtents": [6, 1.5, 4], "Water.deep": 0.9}}
```
Bodies lighter than water float and come to rest; characters wade at half speed from 0.6 m on and do not step in deeper
than `deep`. `Water.flow` is a current that carries bodies along. One system draws all of it, with a material of the
shader `ember.water`:
```java
world().addSystem(new WaterSurfaces(world(), context.assets(), "material.water"));
```
Generated ground (`PhysicsGround`) makes its own water; see `demo-ground`, key F.

Press **Shapes** in the editor to see the outlines of all bodies (chapter 04b).

## 6. Joints, lifts and moving platforms
**A door** is a dynamic body held to a static post by a hinge. The axis is up unless set; `min` and `max` are degrees,
and `spring` brings it back, in swings per second:
```json
{"name": "works-door", "model": "model.block-wood", "scale": [0.1, 2.3, 2.2], "body": "box",
 "set": {"RigidBody.type": "DYNAMIC", "RigidBody.mass": 25, "Joint.to": "works-door-post",
         "Joint.anchor": [0, 0, -0.5], "Joint.min": -100, "Joint.max": 100, "Joint.spring": 0.4}}
```
`anchor` is in the object's own space, with its scale: −0.5 is the edge of the door.

**The hanging bridge** is ten planks, each hinged to the one before (`Joint.to`) about X, the first to a post. An
object with no model holds the last plank to the other post: `"set": {"Joint.body": "bridge-10", "Joint.to":
"bridge-north", "Joint.axis": [1, 0, 0]}`. `Joint.friction` keeps the planks from swinging for long.

The other joint types are `FIXED`, `SLIDER` and `DISTANCE` (a rod, or a rope with `min` 0).

**A platform** is a kinematic body with a `PathMover`:

| What | Settings |
|---|---|
| Up and down by 6 m, on call | `"PathMover.by": [0, 6, 0], "PathMover.speed": 2.5, "PathMover.onCall": true, "PathMover.running": false` |
| Along points, waiting 1.5 s at each | `"PathMover.path": "works-ferry-way", "PathMover.speed": 2.8, "PathMover.wait": 1.5` |
| A turning wheel | `"PathMover.spin": [0, 0, -35]` |

The points are objects with `"PathPoint.path": "works-ferry-way", "PathPoint.order": 1`, and so on. At the end of the
way a mover goes back (`BACK_AND_FORTH`, the default), round again (`LOOP`) or stays (`ONCE`), and sends
`PathMoverArrived`.

A lift on call starts when the game sets `running`; `LevelRun` does it when the hero is in the lift's `LiftCall` zone
and presses "call". The crystal gate is the same: a steel block with `"by": [0, 2.7, 0]` that runs once all crystals are
there.

**A character on a platform** is carried and turned by it, and keeps the platform's speed when it jumps off
(`CharacterController.keepPlatformSpeed`).

## 7. Asking the world
```java
if (physics.raycast(from, direction, 50f, mask, ignore, hit)) {        // the first body on the way
    physics.addImpulseAt(hit.entity, push.x, push.y, push.z, hit.point.x, hit.point.y, hit.point.z);
}
int n = physics.overlapSphere(centre, 2f, mask, found);                  // the bodies in a ball
```
Also `sphereCast`, `boxCast`, `overlapBox`, `overlapCapsule`, and `inside(trigger, out)` for what is in a zone. `mask`
selects layers (bit `1 << layer`); `ignore` is an entity to leave out, or `World.NONE`. Rays and overlaps make no
garbage; casts of shapes about 400 bytes each.

**Events** come after the step, on the game's thread: `TriggerEntered`, `TriggerExited`, `BodiesHit` (where and how hard
two bodies met), `EnteredWater` (with the speed, for a splash), `LeftWater` and `PathMoverArrived`. `physics.waterAt(x, y,
z, out)` tells the level, depth and current at a point.

## 8. The hero
```json
{
 "version": 1,
 "components": {
  "Transform": { "scale": [0.75, 0.75, 0.75] },
  "Model": { "asset": "model.hero" },
  "Animator": {},
  "AnimationStates": { "states": "asm.hero" },
  "CharacterAnimation": {},
  "CapsuleBody": { "radius": 0.4667, "height": 2.2667 },
  "CharacterController": { "speed": 5 },
  "CharacterControls": { "moveAxis": "move" },
  "Jump": { "height": 1.8, "airJumps": 1 },
  "WallMoves": { "mask": 4 },
  "LedgeGrab": {},
  "GroundShadow": {}
 }
}
```
That is the whole hero of both demos (`prefabs/hero.json`). Each part can be left out: without `WallMoves` it does not
slide down walls, without `LedgeGrab` it does not hang.

**`CapsuleBody`** is the body: it walks up ground up to `maxSlope` (50°) and slides down steeper ground; takes steps up
to `stepHeight` (0.35 m); and pushes dynamic bodies up to `pushMass` (80 kg). The crate weighs 45 kg. The capsule's
size is before the `Transform`'s scale.

**`CharacterController`** moves it. Its defaults are a starting point for a platformer:

| Field | Default | |
|---|---|---|
| `speed` | 5 m/s | at full stick, also up and down slopes |
| `acceleration`, `deceleration` | 40, 50 m/s² | 0 changes the speed at once |
| `airAcceleration` | 18 m/s² | steering in the air |
| `gravity`, `maxFall` | 25 m/s², 25 m/s | more than the earth's 9.81 feels better in games |
| `turnSpeed` | 720 °/s | |

**`CharacterControls`** reads the `move` axis of the input file and turns it by the camera. In a side view
`sideAxis` is the way right goes in the world. Code can also steer it with `addMotion`, which `SideViewScene` uses to
keep the hero on the line z = 0 when something pushes it off:
```java
float off = world().get(hero, Transform.class).position.z;
world().get(hero, CharacterController.class).addMotion(0f, 0f, -off * Math.min(1f, LINE_PULL * delta));
```

## 9. Jumping, walls and ledges
| `Jump` | Default | |
|---|---|---|
| `height`, `minHeight` | 1.6 m, 0.6 m | the button held, and let go at once |
| `airJumps`, `airHeight` | 0, 1.3 m | the hero has one; landing, a ledge and a wall give them back |
| `coyote` | 0.1 s | still jumps as from the ground after walking off an edge |
| `buffer` | 0.12 s | a press this early still counts |
| `fallGravity` | 1.5 | gravity is stronger on the way down |

| `WallMoves` | Default | |
|---|---|---|
| `slide`, `slideSpeed` | on, 2.5 m/s | falls slower while it pushes towards a wall |
| `jump`, `jumpHeight`, `jumpAway` | on, 1.6 m, 5 m/s | jumps off a wall |
| `lock` | 0.15 s | after a wall jump it cannot steer back at once |
| `mask` | all layers | the hero's `4` is layer 2: only the walls made for it |

| `LedgeGrab` | Default | |
|---|---|---|
| `reach` | 0.45 m | how far in front a wall may be |
| `hang` | 1.45 m | the edge's height above the feet while hanging |
| `climbSeconds` | 0.5 s | from hanging to standing on top |

While hanging, pushing forward again or jump climbs; pulling back or the drop action lets go, and a jump with or
right after that jumps off. The ledge may move and turn, and carries the hero with it.

**Check the jumps of a level in a test,** not only by playing. `LevelTest` in the side view checks every jump of the
main way with 0.4 m to spare.

## 10. Cameras
**From the side** (`SideViewScene`):
```java
camera = world().add(world().create(), new SideCamera());
camera.distance = 12f;
camera.bounds = new Rectangle(-17.5f, -6f, 249f, 55f);   // never looks beyond the level, along X and up
world().addSystem(new SideCameraSystem(world(), context.renderer().camera(), context.time()));
...
camera.target = world().ref(hero);
world().get(hero, CharacterControls.class).sideAxis.set(camera.axis);
```
It looks ahead in the way the hero runs (`lookAhead` 2.5 m) and follows up and down more slowly than along.

**Behind the hero** (`ValleyScene`):
```java
camera = world().add(world().create(), new FollowCamera());
camera.distance = 6f;
camera.pitch = 20f;
world().addSystem(new FollowCameraSystem(world(), context.renderer().camera(), context.time(), context.input(),
        new PhysicsCameraProbe(physics)));
context.input().setMouseCaught(true);
```
The player turns it with the mouse, the right stick or a drag on the right half of the screen; it returns behind the
hero by itself after `returnDelay` (1.5 s). **The probe** keeps it out of walls: it moves closer when a body is between
it and the hero, and hides the hero when it gets closer than `hideCloser`. `ember.camera` does not depend on the
physics module; the probe comes from `kit-physics`. Settings for speed, inverted up and down, and returning by itself
are in the demo's settings menu (`GameSettings.apply(camera)`).

**Catch the mouse only while playing.** The valley frees it in menus (`menuChanged`) and when the scene ends. On
Android the call does nothing.

## 11. Animation
The hero's animation is a state machine in `animations/hero.asm.json`, which hot reload takes over while the game
runs:
```json
"parameters": { "speed": "float", "rise": "float", "grounded": "bool", "hang": "bool", "land": "trigger", ... },
"initial": "move",
"states": {
 "move": { "blend": "speed", "clips": [
  { "at": 0, "clip": "Idle" },
  { "at": 1.05, "clip": "Walking_A", "speed": 1.86 },
  { "at": 3.19, "clip": "Running_A", "speed": 0.9 } ] },
 "rise": { "clip": "Jump_Start", "loop": false, "fade": 0.05 },
 "hang": { "clip": "Ledge_Hang", "fade": 0.08 }
},
"transitions": [
 { "from": "*", "to": "hang", "when": "hang" },
 { "from": ["move", "land"], "to": "fall", "when": "!grounded", "after": 0.08 },
 { "from": "rise", "to": "fall", "when": "finished || rise < 0" }
]
```
- **`move`** blends by speed: the `at` values are the speeds at which each clip plays alone, and `speed` matches the
  feet to the ground.
- **Transitions** are tried in order; `*` is any state, `after` waits that long, `finished` is a clip at its end.
- **`CharacterAnimation`** fills the parameters from the character: speed, rise, on the ground, sliding, hanging,
  climbing, and triggers for jumps in the air, wall jumps and landing.

Below the state machine, `Animator` blends clips by weight, plays a second clip on part of the body by bone mask, moves
a character by its clip's root motion, and fires events at marked times exactly once. Clips are stored once per model
and shared by its characters.

## 12. Sky, fog and weather
A level names an environment file; zones can change it on the way (the side view has four, the valley three):
```json
{
  "version": 1,
  "sky": { "top": "#4388d4", "horizon": "#dcebf2", "ground": "#93ab80", "sunSize": 2.5, "sunGlow": 0.7 },
  "sun": { "yaw": 35, "pitch": 46, "color": "#fff0d2", "intensity": 2.2 },
  "ambient": { "sky": "#c4daf2", "ground": "#8f9a70", "intensity": 0.6 },
  "fog": { "color": "sky", "start": 40, "end": 130, "low": { "top": 0.6, "bottom": -1.5, "amount": 0.7, "color": "#e2ecf0" } },
  "shadows": { "softness": 0, "distance": 30 },
  "air": [ { "effect": "ember.leaves", "amount": 60 } ],
  "wind": { "yaw": 60, "speed": 1, "gusts": 0.5 }
}
```
That is `environments/valley.env.json`. `fog.low` is the mist that lies in the brook's hollow. `air` puts dust, leaves,
rain, snow or fireflies in a box around the camera; their number follows the quality tier. The map names the first
file (`"environment": "env.valley"`), and a trigger with `EnvironmentZone.environment` changes it smoothly when the hero
enters, over `blendSeconds` (2.5 s); `LevelRun` switches it, and back when the hero leaves.

Since file version 2 an environment can also hold post effects, and areas in a map can have environments of their own,
without triggers: see [the editor's page](editor/environment.md).

**`GroundShadow`** on the hero draws a round shadow straight below it, which shows where a jump lands. In the valley it
matters more than any other aid.

Effects such as the crystal's sparkle are JSON files too (`effects/crystal.effect.json`).

**Compile the shaders of every environment while loading.** Entering the ruin once stopped the game for 460 ms.
`LevelScene.prepareShaders` shows each zone's environment once before play begins.

## 13. Testing without a window
`HeadlessLevel`, from the shared module's test fixtures, loads a map as the scene does and steps it without drawing. A
test then plays like a player:
```java
HeadlessLevel play = new HeadlessLevel("map.valley");
play.run.start();
play.runTo(2, -20);
play.runTo(-9, -22);
play.runTo(-20, -25);
assertThat(play.run.crystals()).isEqualTo(1);
```
What the demos test this way: the whole side level from start to flag (`RunTest`, 88 s of play); each crystal and the
way up the tower (`ValleyLevelTest`); walking over the valley's ground at full speed (`GroundWalkTest`); the camera
never inside a wall (`CameraWalkTest`); hearts, checkpoints and props put back after a fall.

**What tests without a window miss:** they do not run the scenes, their input or their on-screen buttons. Start every
demo that shares changed code before you call it done. The crash in section 3 passed all tests.

**Test the character on every kind of ground you build.** The hero once stuck on the edge of a step after stopping
there; the stairs test only ran up without stopping. `SlopeAndStepTest.itGoesOnFromEveryPlaceOnStairs` now stops every
2 cm on four kinds of stairs.

## 14. Phone budgets
Measured on the developer's phone (Android 13, 2408 × 1080 at 75% resolution), release builds, at 14 places of 6 s
each:

| | Side view | Valley | Budget |
|---|---|---|---|
| Frames | 60 a second; 8 of 18 945 over 20 ms | 60 a second; 5 of 12 154 over 20 ms | 60; 1% over 20 ms |
| Processor | 11.1 ms a frame | 11.7 ms a frame | 8 and 9 ms, **missed** |
| Title to playing | 0.5–0.6 s | 1.4 s | 4 s |
| APK | 18.7 MB | 19.0 MB | 45 MB |

The frame rate holds, but the processor's time per frame is over its budget in both. Of the side view's 11 ms, drawing
takes 7 and the physics step 2. The phone lowers its clock until the work fills the frame, so the number says less
about what is left than it seems. At 100% resolution the side view falls to 40 FPS.

What made the difference:
- **Fewer objects.** Scenery is joined into pieces of 24 m in the side view; the ruin's hall, corridor and tower are
  each drawn as one object, with a box body for each part. Every object is drawn again into the shadow map.
- **Shadows** with `softness` 0 over 30 m. Toon shading has a hard edge in any case.
- **Shaders compiled while loading** (section 12).
- **Water** needs `"blend": "alpha", "depthWrite": false` in its material; without them light cones shine through
  walls.

## 15. A checklist
1. The hero first: a flat floor, `CapsuleBody`, `CharacterController`, `Jump`. Tune the speed and the jump until
   running and jumping feel right.
2. The camera, then the abilities you need, each tried alone.
3. Ground and walls as bodies in the map; check them with G in the editor.
4. Platforms and joints, then props to push.
5. A `HeadlessLevel` test of the whole way, and of every jump with room to spare.
6. Environment files last, then the phone, in a release build.
7. Start every demo or game that shares changed code.

## 16. Known limits
- **Nobody has played either demo through by hand.** The feel of running and jumping, the camera, touch and a gamepad
  are the developer's to judge; what they find may change both demos and the kit's defaults.
- **The processor budget** is missed on the phone in both demos (section 14).
- **F5 in the editor** plays the side level from its start; it cannot start from the camera's place. The editor has not
  been tried with the valley.
- **Swinging doors** in the side view are only passed, not needed.
- **The physics module needs Android 10** (minSdk 29).
- **Whether any place of the valley can trap the hero** was not searched for completely. "Back to the checkpoint" in the
  pause menu always helps.
