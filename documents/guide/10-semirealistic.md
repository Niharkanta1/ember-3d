# 10 — Semirealistic games on the desktop

This chapter is about the second look of the engine: light that behaves like light, materials made of pictures, and
weapons one can look at from close by. It also covers what a third-person shooter needs: a camera over the shoulder, a
body that aims, and cover for the player. The worked examples are `demo-tps` and `demo-fps-hd`.

You need rendering ([chapter 01](01-rendering-and-cameras.md)), the editor ([chapter 07](07-editor.md)) and, for the
shooters, [chapter 07b](07b-first-person.md).

> **Status:** written for Phase 10 (G3-10) from the delivered code and demos, 2026-12-25. Scripts have played both
> demos; how they play by hand has not been judged yet. **Not reviewed by the developer yet.**

![The Dry Dock in the evening](../specs/F3-164-dock.jpg)

## 1. Play them first
```powershell
.\gradlew.bat :demos:demo-tps:desktop:run
```
```powershell
.\gradlew.bat :demos:demo-fps-hd:desktop:run
```

| Do | `demo-tps`, over the shoulder | `demo-fps-hd`, through the eyes |
|---|---|---|
| Walk, look | WASD, mouse | WASD, mouse |
| Aim, shoot | Right button, left button | Right button, left button |
| Cover | Space; hold it to run to the next one | — |
| Vault, jump | V | Space |
| Crouch, reload | C, R | C, R |
| Weapons | Q, or 1 to 3 | Q, or 1 to 3; T looks at the one in hand |
| Other | E other shoulder, G grenade, Shift runs | The rifle's sight is chosen before the start |
| Menu | Esc | Esc |
| Developer tools | F1 | F1 |

`demo-fps-hd` is the level of `demo-fps` with the same rules and the same soldiers. Side by side, from five places:

![The Depot, low-poly and semirealistic](../specs/F3-165-side-by-side.jpg)

## 2. Switch it on
```java
config.qualityTier = QualityTier.SEMIREALISTIC;
```
That is all the code it needs. The rest is in the environment, the materials and the map. Everything here works on the
desktop; on a phone use `LOW_POLY`, which draws the same files more simply.

**How much it draws** is the graphics level, `LOW`, `MEDIUM` or `HIGH`. Each value can also be set by itself:
```java
renderer.setGraphicsLevel(GraphicsLevel.HIGH);
GraphicsSettings s = renderer.graphics();
s.samples = 2;                                  // smooth edges
renderer.setGraphicsLevel(GraphicsLevel.HIGH);  // takes over what was changed
```
`DockGraphics` of `demo-tps` is a whole graphics menu made of this, which can be used while playing.

## 3. Light
All of it is in the environment file, and the editor has a panel for it
([Environment](editor/environment.md)). From [`dock.env.json`](../../demos/fps-common/core/assets/environments/dock.env.json):
```json
"sky": { "picture": "texture.late_sky" },
"sun": { "yaw": 118, "pitch": 11, "color": "#ffbe84", "intensity": 4.2 },
"shadows": { "distance": 110, "softness": 1 },
"occlusion": { "radius": 0.6, "strength": 1 },
"toneMap": "filmic",
"exposure": { "automatic": true, "min": -1.2, "max": 1.6 }
```

| Part | What it does | Remember |
|---|---|---|
| `sky.picture` | A `.hdr` picture; the shade gets its light and metal reflects it | `ambient` then does nothing |
| `exposure` | How bright the picture is, in stops; `automatic` gets used to dark and light | Set `min` and `max`, or a white sky makes the yard black |
| `toneMap` | How light above white becomes a colour | `neutral` keeps colours, `filmic` has more contrast |
| `occlusion` | Darker corners | `radius` about as large as the things in a room |
| `shadows` | Up to four maps for the sun | `distance` as far as one can see, not farther |
| `litFog`, `clouds`, `moon`, `stars` | Fog that lamps shine into; the night | See the editor's page |

**Rooms** need a reflection probe each, or they shine as if they stood outside
([Reflections](editor/reflections.md)). Drag its box to the walls. Make the margin about as wide as a door is deep.

**Lamps:** up to 256 in view. `castsShadows` is only for those that matter; at `HIGH` eight spot lights and two point
lights have shadows at once. Put a lamp's light outside its model, or the model shades it.

**What the game adds** to the brightness, such as a player's setting, goes on top each frame:
```java
renderer.environment().values().stops += graphics.stops();
```

## 4. Materials made of pictures
A surface is three pictures: colour, normal, and one for occlusion, roughness and metal. Drop the folder of a set on the
editor's asset browser and it becomes a material ([Materials](editor/materials.md)). The demos' own surfaces are made by
script, without a download:
```powershell
.\gradlew.bat makeSurfaces
```

- **By place** (`metres`) the picture is laid by where a wall stands, so blocks of any size fit together. Most of the
  Depot is one block model, scaled.
- **`ember.surface_worn`** shows a second set through a mask: rust under paint.
- **Marks** such as bullet holes and puddles are decals with a material:
  ```java
  DecalStyle hole = DecalStyle.ofMaterial("material.bullet_hole").setSize(0.09f).setLifetime(60f, 4f);
  renderer.decals().spawn(hole, x, y, z, normalX, normalY, normalZ, degrees);
  ```
- **Packed pictures** (`.ktx`) are made by `gradlew packTextures` and are not in the repository. Without them the game
  starts more slowly and looks the same.

## 5. Large levels
- `Model.fixed` on everything that never moves: the engine joins such models into few draw calls.
- `DetailLevels` gives simpler models for far away; the editor makes them ([Assets](editor/assets.md)).
- What stands behind walls is not drawn. Nothing has to be set for it.

The Dry Dock has 640 objects, the Depot 505. Both are made by a script (`make_dock.py`, `make_depot.py`), open in the
editor and may be changed there.

## 6. The camera over the shoulder
```java
ShoulderCamera rig = world.add(eye, new ShoulderCamera());
rig.target = world.ref(player);
rig.probeMask = 1;                 // the level; no soldier pushes the camera
world.addSystem(new ShoulderCameraSystem(world, camera, time, input, new PhysicsCameraProbe(physics)));
```
`rig.aim` from 0 to 1 brings it closer, `rig.side` is the shoulder.

**The cross is not where the gun is.** The camera looks past the character, so a shot from the muzzle along the camera's
direction misses. `ShoulderAim` finds the point under the cross and whether the muzzle can reach it:
```java
aim.update(rig, player, chest, muzzle, weapon.mask);
weapons.fireAt(player, aim.gun, aim.point);
```
When `aim.blocked` is true the barrel meets something nearer. Show the player where, as the demo's red mark does.

## 7. A body that aims and stands
Three components make clips fit the world. Their systems run after the animation.

| Component | What it does |
|---|---|
| `AimBody` | Bends spine and arms so that the weapon points along the aim; also holds it while running |
| `FootIk` | Puts the feet on stairs and slopes |
| `Limbs` with `LimbIk` | Any arm or leg that has to reach a point or follow a bone, such as a second hand on a rifle |

```java
LimbIk arm = new LimbIk("upperarm.l", "lowerarm.l", "hand.l");
arm.of = "hold.l";                 // follows this bone of the weapon
```

## 8. Cover for the player
`CoverMover` on the player and two systems, `CoverControlsSystem` and `CoverMoverSystem`. The places are those that the
soldiers use ([chapter 07b](07b-first-person.md), section 5), so nothing has to be placed by hand.

- **Ask before each shot:** `mover.mayFire(aim)` is false while hidden, and when the shot would end in the cover.
- **Blind fire:** `mover.blindGun(place)` gives where the weapon is held round the corner. How widely it spreads is up to
  the weapon.
- **Legs behind a crate:** `HitParts.coveredBelow` lets no shot count below that height while leaning out.
- **Soldiers who throw:** set `CoverUser.grenadeAfter` and `grenades`; the game throws when `wantsThrow` is true.

> **Everybody waits behind cover and nothing happens?** Two sides that both hide can wait for ever. The demo's scripted
> player moves on after 25 seconds behind the same cover.

## 9. Weapons close to the eye
The near layer and `ViewModel` are those of chapter 07b. New are the sights, and hands that work.

- **`ViewSight`** has three kinds: `IRON`, `DOT` and `SCOPE`. The dot stays on the target while the weapon sways, and the
  scope draws a second, enlarged picture, only while one aims.
- **Shoot along the sight, not along the camera:** `viewModels.aim(held, from, direction)`.
- **Shoot after the camera has moved.** `PlayerView` of `demo-fps-hd` is a system of the phase `LATE`, added after camera
  and sights. The shot then goes where the dot is in the same picture.
- **`ReloadSteps`** reloads in steps: magazine out, magazine in, bolt. Interrupted, it goes on where it was. Each step
  sends `ReloadStep`, to which the clip and the sound belong.
- **Place it by eye:** open a weapon's prefab in the editor and choose *Look through the sight*
  ([Prefabs](editor/prefabs.md)).

## 10. What it costs
RTX 4070, 2560 x 1440, `HIGH`. Limits: 99 of 100 frames within 16.7 ms.

| Run | Median | 99% within | Longest frame |
|---|---|---|---|
| `demo-tps`, camera flight | 5.2 ms | 7.0 ms | 8.0 ms |
| `demo-tps`, a whole game | 6.2 ms | 8.1 ms | 22.7 ms |
| `demo-fps-hd`, fight | 3.2 ms | 4.4 ms | 6.3 ms |
| `demo-fps-hd`, through the scope | 3.5 ms | 4.4 ms | 4.9 ms |

At `LOW` the camera flight takes 2.1 ms. The Dry Dock needs about 0.8 GB on the graphics card.

The parts, each measured by itself: occlusion about 1 ms, four samples 0.9 ms, lit fog 1 ms, shadows 0.6 ms, 60 lamps
0.2 ms, a scope 0.5 ms. Start with the graphics level; then take away samples, occlusion and lit fog, in this order.

Measure your own game the same way:
```powershell
bash tools/dev-scripts/desktop-budgets.sh demo-fps-hd 2560x1440 HIGH range fight walk
```

> **A long frame when something fades or fires for the first time?** Its shader is made at that moment. Show it once while
> loading and call `renderer.materials().warmUp(world)`.

## 11. If something does not work

| What you see | Why |
|---|---|
| Rooms are as bright as the yard | No probe, or its box does not reach the walls |
| Everything outside is too dark | The automatic exposure looks at the sky: raise `exposure.min` |
| A brightness setting does nothing | The level's `exposure` wins: add to `environment().values().stops` each frame |
| Nothing glows | The lamp is not brighter than white: strength 5 or more |
| Shots go beside the cross, near things most | Fired along the camera: use `ShoulderAim`, or `ViewModelSystem.aim` |
| A lamp has no shadow | Too many want one, or its light is inside its own model |
| The menu does not hear the keys | The input file needs a context `ui`, and the game `input.pushContext("ui")` |

## 12. Known limits
- **Desktop only.** A low poly game can ask for the parts that a phone can draw, one by one: see
  [What a low poly game and a phone show](editor/environment.md#what-a-low-poly-game-and-a-phone-show).
- **People, weapons and level parts are made by script** in Blender: armoured, without faces. Bought or downloaded models
  can take their place in the prefabs.
- **One model for each weapon and sight.** Sights are not put on while playing.
- **Reflections** come from the sky and from probes. A mirror shows no people.
- **Not measured on AMD or Intel** in these demos.
