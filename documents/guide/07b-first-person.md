# 07b — A first-person shooter

This chapter goes through the parts that make a shooter out of what the earlier chapters have: eyes, a weapon in the
hand, shots that hit at once, and enemies who take cover and work together. The worked example is `demo-fps`.

You need physics and characters ([chapter 05](05-physics-and-platformers.md)), brains and senses
([chapter 02](02-collision-combat-and-ai.md)) and navmeshes ([chapter 06](06-navmeshes.md)).

> **Status:** written for Phase 7b (G3-7b) from the delivered code and `demo-fps`. The level was played by scripts,
> on the desktop and on a phone; how it plays by hand has not been judged yet. The developer has not read the
> chapter yet (*take best default for any approvals*, 2026-12-23).

![The yard and the hall of the Depot](../specs/F3-131-depot.png)

## 1. Play it first
```powershell
.\gradlew.bat :demos:demo-fps:desktop:run
```

| Do | Keys and mouse | Phone |
|---|---|---|
| Walk, look | WASD, mouse | Stick at the left, a finger at the right |
| Shoot, aim | Left button, right button | Buttons |
| Jump, crouch, reload | Space, C, R | Buttons |
| Change weapon | Q, or 1 to 3 | Button |
| Pause | Esc | Back |
| See cover and squads | F3 | — |

You start in the yard. The switch is upstairs in the hall's office; it opens the gate to the way out. Beside the yard is
a range with targets at 5 to 50 m, which say what each shot did.

The level is a map like those of [chapter 07](07-editor.md), and opens in the editor:
```powershell
.\gradlew.bat editor "-Pgame=demo-fps"
```

## 2. The eyes
A `FirstPersonCamera` looks out of a character. From
[`Eyes`](../../demos/demo-fps/core/src/main/java/dev/ember3d/demo/fps/Eyes.java):
```java
int e = world.create();
camera = world.add(e, new FirstPersonCamera());
world.add(e, new CameraShake());
camera.eyeHeight = 1.55f;
camera.target = world.ref(player);
world.addSystem(new FirstPersonCameraSystem(world, context.renderer().views().main(), context.time(),
        context.input()));
context.input().setMouseCaught(true);
```

- **It turns the player.** The body faces where the camera looks, so walking forward goes there.
- **The player's own model** is left out of the picture and keeps its shadow (`hideTarget`).
- **Stairs** do not jerk: the eye follows softly (`stepSmoothing`). Jumps are not softened.
- **`pitch` up is positive.** `FollowCamera` counts the other way.
- **Aiming:** set `zoom` from 0 to 1; the field of view goes from `fieldOfView` to `zoomFieldOfView`.
- **`aim(eye, direction)`** gives the place and direction of the last frame. Shoot along these.

**Crouching** is a component of the character: `Crouch.height` is the capsule's height then. The camera goes down with
it. Under something low the character stays down until there is room.

## 3. The weapon in the hand
A weapon held 0.4 m before the camera would go into every wall. So it gets a **near layer**, drawn after the world with
a field of view of its own:
```java
context.renderer().setNearLayer(1, 55f);
Model m = world.add(held, new Model("model.held-rifle"));
m.layer = 1;
ViewModel v = world.add(held, new ViewModel());
v.hip.set(0.2f, -0.23f, 0.5f);      // right, up, ahead of the eye, in metres
v.sight.set(0f, -0.086f, 0.2f);     // while aiming
v.muzzle.set(0f, 0.025f, 0.62f);    // in the model's own space
world.addSystem(viewModels);        // after the camera's system
```

The game moves two numbers, both from 0 to 1: `aimed` brings it to the sight, `lowered` takes it down, for example to
reload. Sway, bob and the kick of a shot come by themselves; call `kick()` for each shot.

`viewModels.muzzle(held, out)` gives the place in the **world** where one sees the muzzle. Start flashes and tracers
there.

Call `setNearLayer(-1, 55f)` when the scene ends. The layer belongs to the renderer, not to the scene.

## 4. Shots that hit at once
The same `Weapon` as in chapter 02, with one more switch:
```java
weapon.hitscan = true;
weapon.damage = 26;
weapon.spread = 0.5f;           // degrees, in a cone
weapon.falloffStart = 15f;      // metres; full damage up to here
weapon.falloffEnd = 45f;
weapon.falloffDamage = 0.5f;    // half from there on
```
```java
camera.aim(eye, ahead);
there.set(ahead).scl(100f).add(eye);
weapons.fireAt(player, eye, there);
```

- **Heads:** `HitParts` divides a character by height above its feet, each part with a factor.
- **`Ammo`** counts rounds and reloads. Set `reload = true` to ask for it; `reloadLeft` is above 0 while it lasts.
- **`Recoil`** widens the spread with each shot and sends `Recoiled`. Hand that to the camera and the weapon:
  ```java
  context.events().on(Recoiled.class, r -> {
      camera.kick(r.up(), r.right());
      viewModel.kick();
  });
  ```
- **`HitscanHit`** comes for everything that is hit, and once at the end of a shot that hits nothing. The hit mark
  listens to it.

> **A shot goes straight through a target?** It has `Health` but no `Hurtbox`. Such things are passed over, for
> projectiles and rays alike. The demo's targets and drums had this mistake first.

## 5. Enemies who take cover
**Places to hide** are found, not placed by hand. A `CoverFinder` looks along the navmesh's edges around a point and
keeps those behind something solid:
```java
cover = new CoverPoints(world, senses, nav);
cover.mask = 1;                       // the layers that hide someone
CoverFinder finder = new CoverFinder(cover);
finder.scan(middle, 20f);
while (!finder.update(64)) { }        // while loading; or a few casts a frame
```
Add places of your own with `cover.add(place, yaw, kind)`.

**The behaviour** is four states for the `BrainSystem`. The strings name the state that follows:
```java
brains.state("cover", Brains.takeCover(cover, squads, "shoot", "search"));
brains.state("flank", Brains.flank(cover, squads, "shoot", "search"));
brains.state("shoot", Brains.peekAndShoot(cover, squads, "cover", "flank", "search"));
brains.state("search", Brains.search(nav, squads, 12f, 7L, "cover", "guard"));
```
Such an enemy needs `Brain`, `Senses`, `Walker`, `Intent`, `CoverUser`, a character and a weapon.
[`soldier.json`](../../demos/demo-fps/core/assets/prefabs/soldier.json) has them all.

**Squads** keep a fight fair. Members share what they see, and only some may shoot or run at once:
```java
squads = new SquadSystem(world, cover);       // before the BrainSystem
world.add(soldier, new SquadMember()).squad = 1;
squads.squad(1).shooters = 2;
```

| To make it harder | To make it easier |
|---|---|
| More `Squad.shooters` | Fewer |
| Shorter `CoverUser.hideSeconds` | Longer `reactSeconds` |
| Smaller `Weapon.spread` | Less `Weapon.damage` |

Change one thing at a time and let a script play, as `DepotFightTest` does: a player who uses cover has to win, and one
who stands in the open has to lose. Play long series, a hundred fights or so: ten or twenty say little. With the demo's
numbers the script won 81 of 130 fights from cover and outlived 3 of 120 in the open. With 8 instead of 7 points of
damage a shot it won only 64 of 160 from cover.

`CoverDebugView.draw(...)` shows places, who holds them, and each squad's roles.

## 6. When someone falls
Take away what makes a character act, then add a `Ragdoll` ([chapter 05b](05b-physics-shooter.md)). Take the
`CapsuleBody` away too. A ragdoll starts from the pose that is drawn, so in a test without a window it never starts, and
the dead stay standing in the way unseen.

## 7. Fingers
Looking with a finger works on the right half of the screen, beside the buttons. Aiming at someone far away with a thumb
is hard, so `Eyes.help` turns the view gently towards an enemy who is within 4 degrees and not behind something. It is
only on for touch. It belongs to the demo, not to the engine: how much help is right depends on the game.

## 8. Light and materials
`ember.toon` brightens surfaces that are seen at a flat angle (`rimStrength`). On characters this gives them an edge. On
floors and walls, seen from inside, it is a bright ring that goes along with the camera. Turn it off for the level:
```json
{ "version": 1, "shader": "ember.toon", "params": { "rimStrength": 0 } }
```

Give the environment a shadow distance that covers what one can see, or the far end of a hall is lit through its roof:
```json
"shadows": { "distance": 90 }
```

## 9. Let a script play it
```powershell
.\gradlew.bat :demos:demo-fps:desktop:run "-Drun=fight"
```
`range` shoots every weapon at every target, `walk` goes from the start to the way out, `fight` does that with the
soldiers. Each writes its frame times to the log. For a phone that is attached and unlocked:
```powershell
.\gradlew.bat :demos:demo-fps:android:assembleDebug
```
```powershell
bash tools/dev-scripts/phone-fps.sh fight
```

## 10. If something does not work

| What you see | Why |
|---|---|
| The weapon goes into walls | Its model is not in the near layer: `Model.layer` and `setNearLayer` must have the same number |
| The weapon lags one frame behind | `ViewModelSystem` was added before the camera's system |
| Shots go through a target | No `Hurtbox`, or the same `Team` |
| Enemies stand in the open | No places: is the finder done, and does `cover.mask` have the layer of the level? |
| Enemies never shoot | They wait for the squad: `shooters` is 0, or they are in no state that ends in `peekAndShoot` |
| A bright ring on the floor | `rimStrength` of the level's material (section 8) |

## 11. Known limits
- **Recoil** is random within limits; there are no patterns to learn.
- **Cover is for standing and crouching** behind something. Nobody leans round corners or vaults over crates.
- **Enemies do not throw** anything and do not open doors that are locked.
- **The scripts are not people.** How it feels to aim and to be shot at has not been judged yet.
