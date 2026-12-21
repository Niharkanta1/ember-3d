# 05b — A physics shooter on generated ground

This chapter shows how Tumble Valley is made: a top-down shooter on ground made from a seed, with grass, trees and
water, props that break and explode, enemies that fall as ragdolls, hand-made places set into the ground, and a boss.
It assumes chapters 03 (procedural worlds), 04 (making a game) and 05 (physics).

> Status: approved by the developer (G3-5b, 2026-12-20). Written from the delivered code, F3-075 to F3-094, the game
> `games/tumble-valley` and the demos `demo-ground` and `proto-heights`. Every example below is taken from them. The
> game was played through by scripts on desktop and on the phone (the walk, three fights, the boss, standing still).
> Sections 4, 8, 11, 15, 16 and 17 were changed on 2026-12-21 for the phone rounds and the fixes after them (F3-094);
> those changes are not reviewed yet, and the fixes are not measured on the phone yet.

Conventions from the earlier chapters still hold: Y is up, units are metres, seconds, kilograms and degrees.

## 1. What you get in Phase 5b
- **Generated ground** (`kit.procgen`): areas of 32 m cells with heights from a seed, themes by depth, paths between
  gates kept smooth, water below a level, a coloured mesh and a height-field body, all made in steps of about 1 ms
  while the player walks.
- **Scattering and checks** (`kit.procgen`): props and items placed by rules from data, and checks that every gate is
  reached on foot and nothing stands inside anything else; an area that fails is made again.
- **Ground cover** (`ember.render`, `kit.procgen`): grass as instanced tufts and trees with trunk bodies, by graphics
  level; a see-through window around the player.
- **Places** (`kit.procgen`, the map editor): hand-made maps with a header that sets them into the ground.
- **Physics for the shooter** (`kits/kit-physics`): shots, hits and senses by rays; aiming over heights; breakable
  props; explosions; falling into pits.
- **`ember-physics` additions:** `HEIGHT_FIELD` and `CYLINDER` shapes, `Water`, and the `Ragdoll` component.
- **Path finding over heights** (`ember.navgrid`, `kit.ai`): cells with heights, linked by ramps and drops.
- **Graphics levels** (`ember.render`): Low, Medium and High, each with its render scale, shadows, grass and ragdolls.
- **The game** `games/tumble-valley`, and two demos: `demo-ground` (the ground and its parts, one key each) and
  `proto-heights` (aiming and jumping seen from above).

## 2. Running the game and the demos
```powershell
.\gradlew.bat :games:tumble-valley:desktop:run
```
```powershell
.\gradlew.bat :demos:demo-ground:desktop:run
```
`run` is the dev build. The game's dev build takes options after `--args`:

| Option | What it does |
|---|---|
| `--seed 7` | the valley of that seed (the title's New game picks one) |
| `--play` | straight into the valley, no title |
| `--walk` | a scripted walk from the safe place to the arena |
| `--run walk\|fights\|boss\|still` | a scripted budget run (section 15) |
| `--level low\|medium\|high` | the graphics level for this run only |
| `--exit` | quits when the script ends |

Controls: WASD moves, the mouse aims and the left button fires, Space jumps, Q or the right button switches weapons
(1 to 4 pick one), E uses, M or Tab shows the map, Escape pauses. A gamepad and touch (a floating move stick and an aim
stick that fires) work too; the input file is `input.json`.

In `demo-ground`: N a new seed, T trees, V the see-through window, F water, L the graphics level, X fires, G the
shots, H the hunters (who fall as ragdolls), M measures, R resets, C drops through a board.

## 3. How the game is laid out
```
games/tumble-valley/core/src/main/java/dev/ember3d/games/tumble/
  TumbleGame, TumbleComponents   the game's setup and its components
  world/    ValleyData (reads the data), ValleyWorld (ground, streaming, state), ValleyEdges, AreaVisits, ValleyRoute
  player/   ValleyPlayer, PlayerAim, PlayerAimSystem, LandingMarkerSystem, PlayerStats, Upgrades
  camera/   ValleyCamera, GroundFollowCamera
  weapon/   ValleyCombat, Arsenal, TumbleWeapons, WeaponKind, Grenade
  enemy/    ValleyEnemies, AreaFights, EnemyBrains, EnemyRagdolls, GateBarriers, LobberAim, BruiserCharge, ...
  boss/     ForemanFight, ForemanSystem, BarrelRack, ArenaGate
  item/     TumbleItems, ItemEffects, AreaRewards, Shield
  save/     ValleySave, ValleyState
  ui/       ValleyHud, SettingsMenu, UpgradeStation, MenuPanel
  scene/    TitleScene, ValleyScene, PauseOverlay, and the scripted runs (DevRun, *Pilot, BudgetMeter, BudgetRuns)
core/assets/
  themes/ scatter/ cover/ places/ world/   the valley
  enemies/ boss/ weapons/ items/ loot/ explosions/ ragdolls/ prefabs/
```
**Only `scene` puts the features together**, and `world` uses none of the others. `TumbleArchitectureTest` checks it,
along with the engine's rules: no `internal` package, no `Gdx.files` (the launchers write the budget runs' file).

## 4. The valley from a seed
`ValleyWorld` owns the ground for a scene. Shortened from its constructor:
```java
rule = data.rule(seed);
builder = new GroundBuilder(assets, rule, ground, new PhysicsGround(physics), GROUND_MATERIAL);
builder.prepare(PREPARED);                                   // pool slots made behind the loading screen
LevelLoader places = new LevelLoader(assets, prefabs);
for (PlaceRules place : rule.places().list()) {
    places.prepare(place.id);                                // the places' maps are read now, not while playing
}
builder.setPlaces(PlaceSpawner.of(places), null);
builder.setScattering(new Scatterer(footprints), spawner);
builder.setCover(cover, spawner);
streamer = new WorldStreamer(world, events, data.generator(), seed, builder, streaming(detail.areasDrawn()));
layout = data.generator().generate(seed, SECTOR_X, SECTOR_Z);
```
The sector is a grid of 4 × 4 cells of 32 m. `world/rules.json` asks the generator for 8 or 9 rooms, which with the
places' footprints gives 10 to 14 areas, and names the specials every seed has:
```json
"specials": [ { "role": "boss", "place": "deepest" }, { "role": "steps", "place": "random" },
              { "role": "blocks", "place": "random" }, { "role": "ruin", "place": "leaf" } ]
```
**Themes by depth** from the safe room are set in `world/areas.json` (`"themes": {"byDepth": [[id, from, to]]}`):
forest at depth 0–1, quarry at 2, ruins at 3 and deeper. A theme is a small file:
```json
{ "roughness": 0.7, "terraceHeight": 2.0, "waterLevel": -0.5,
  "colours": { "low": "#5f8a3c", "high": "#8fb35a", "slope": "#6d6a4a", "cliff": "#5c5548",
               "path": "#b49b6c", "shore": "#a59a72" },
  "props": "scatter.forest", "grass": "cover.forest", "trees": "cover.forest" }
```
That is `themes/forest.theme.json`. The heights are whole millimetres from integer noise, so a seed makes the same
ground on every device: seed 7 hashes to `632f9f4032f14ccc` on desktop (`ValleyWorld.hash()`; the phone's hash is
part of the phone rounds).

**Streaming.** `valley.prime(x, z)` makes everything near (x, z) at once, behind the loading screen; after that the
streamer makes and drops areas around the player in steps. Each step (heights, mesh, upload, collision, scatter,
cover, places) stops after about 1 ms (`GroundBuilder.STEP_BUDGET_MILLIS`) at the end of a row; the budget for any
step is 2 ms on the phone. A pool slot made while playing creates a GL mesh, which took 4 to 6 ms in one step, so
**prepare slots for every area size you use**: `builder.prepare(areas, samplesX, samplesZ)`.

The collision is one height field a step. `PhysicsGround` adds each with `physics.makeBodiesUnsorted()` and calls
`makeBodies()` once, in the last step: that call also sorts the physics' search, which it used to do for every field.

**One sector, with walls.** The generator gives every sector exits on all four sides, and the streamer makes the
neighbouring sectors' areas near the player as a larger world would. `ValleyEdges` puts four invisible walls at the
sector's bounds, so those areas are seen but not entered.

## 5. Scattering and the checks
A theme's props are rules in a scatter file (`scatter/forest.scatter.json`):
```json
{ "prefab": "prefab.barrel", "count": [4, 8], "groups": { "size": [2, 4], "spread": 1.2 }, "slope": 5,
  "spacing": 1.0, "near": { "cliff": 6 }, "tag": "barrels" },
{ "prefab": "prefab.crate", "count": [6, 10], "slope": 20, "spacing": 1.2, "near": { "cliff": 1.5 },
  "turn": "face-cliff" },
{ "prefab": "prefab.plank-pile", "count": [1, 2], "slope": 10, "spacing": 2.0, "near": { "group:barrels": 4 } },
{ "loot": "loot.area-common", "count": [1, 2], "near": { "detour": 8 } }
```
`slope` is the steepest ground in degrees; `near` places by distance to a cliff, a path, water, a detour or another
group's tag; `turn` faces the prop. Round props go only on flat ground, so they do not roll away.

The checks run on each area before anything is spawned: every gate reached on foot from every other, no prop inside
another, items reachable. An area that fails is scattered again with the next number from the seed (up to a set
number of attempts), so a seed still makes the same valley.

## 6. Grass, trees and the see-through window
A cover file names grass kinds and tree kinds (`cover/forest.cover.json`):
```json
"grass": [ { "kind": "tall", "model": "model.tuft-tall", "material": "material.grass", "density": 2.5,
             "meadow": 0.55, "slope": 30, "tints": [2, 3, 4], "size": [0.8, 1.2] }, ... ],
"trees": [ { "kind": "canopy", "model": "model.tree-canopy", "trunk": "prefab.trunk-canopy", "spacing": 9.6,
             "jungle": 0.62, "slope": 25, "scale": [0.9, 1.2], "canopy": 3.5 }, ... ]
```
Grass is drawn as instanced tufts with a small record each (place, size, turn, tint) and waves and fades in the
`ember.grass` shader. The graphics level sets how dense it is, how far it reaches and how many kinds are drawn
(section 14). The game sets the fade on the grass material from the level:
```java
context.renderer().materials().get("material.grass")
        .set("fadeStart", graphics.grassFadeEnd * GRASS_FADE_START)
        .set("fadeEnd", graphics.grassFadeEnd);
```
A tree's `trunk` is a prefab with a static body; bushes have none and can be walked through.

**The see-through window** opens trees and other objects between the camera and the player:
```java
SeeThroughWindow window = context.renderer().seeThrough().setEnabled(true);
window.setStyle(SeeThroughWindow.Style.DITHERED).setMask(SeeThroughWindow.SOFT_MASK);
```
`DITHERED` removes a pattern of pixels and needs no blending; `CUT` gives a hard edge; `SMOOTH` fades and blends, and
is drawn as dithered at levels without `smoothSeeThrough` (Low and Medium), because blending every tree cost a phone
about 20 ms.

## 7. Water
A theme's `waterLevel` floods the ground below it; `PhysicsGround` makes the water areas. Characters wade slower and do
not step into water deeper than they can stand in; bodies get lift and drag inside the physics step, so barrels
float. `EnteredWater` and `LeftWater` tell the game. The water is drawn by one system, as in chapter 05:
```java
world().addSystem(new WaterSurfaces(world(), context.assets(), "material.water"));
```

## 8. Places set into the ground
A place is a map from the editor whose header says how it sits in the ground (`places/foreman-arena.map.json`):
```json
"place": { "ground": "flatten", "rim": 8, "footprint": [64, 32], "role": "boss", "theme": "ruins",
           "gates": [ { "side": "south", "offset": 16 } ] }
```
- `ground`: `flatten` levels the ground under it, `keep` leaves it, `carve` cuts it down; `rim` is the width in metres
  over which the ground blends back.
- `footprint` in metres (cells of 32 m), `gates` at the middle of cell edges, `role` as the rules name it.
- Scatter and cover stay out of the footprint. The place's objects are made last, a few a step
  (`LevelLoader.begin`, chapter 04b, section 4): made all at once, the arena's 40 objects were part of a step of up to
  10.5 ms on the phone. Boxes and floors come before the loose props that stand on them.

The game's five places are the safe start, two jump passages, a ramped ruin and the Foreman's arena. `PlaceChecks`
refuses a floor over another floor, a gate that cannot be reached by steps of 0.4 m or only through deep water, and
platforms that leave the footprint. In the map editor a place shows on sample ground, with a Check button.

**Keep a walkable way round any jump.** The jump passages keep one, because `PlaceChecks` refuses gates reached only
by jumping; `ValleyWorldTest` crosses each passage through its middle with jumps.

## 9. Aiming from above
The camera looks down at an angle, so "where the mouse is" is ambiguous over heights. `HeightAim` answers it:
```java
aiming = new PlayerAimSystem(world(), context.input(), new HeightAim(world(), physics), combat.weapons(), aim);
aiming.mode = settings.aim;
```
| `AimMode` | Pointer | Stick |
|---|---|---|
| `LEVEL` | on the plane at the gun's height, unless over a target | level from the gun |
| `UNDER_POINTER` | at the ground or target under it | level from the gun |
| `UNDER_POINTER_AND_SNAP` (default) | as above | to the target nearest its way, on any height |

The player chooses it under Settings, "aim heights". The helpers that make heights readable: a round shadow under
characters, the landing marker (`LandingMarkerSystem`) where a jump will land, and the camera following the ground
(`GroundFollowCamera`). Try them in `proto-heights` first.

## 10. Shots, senses and paths over heights
`kits/kit-physics` puts the kit's shots, hits, triggers and senses on physics: shots are moving points checked by rays,
sight is a ray over the heights, hearing is a radius (an explosion is loud, `Explosions.LOUDNESS`). The game's
`ValleyCombat` builds them for a scene.

**Paths.** Each cell of the nav grid has a height and links to its neighbours by ramp or drop (`LinkKind`); a drop is
one way. `GroundNav` builds the grid from the generated ground near the player, in parts, and the swarm follows a flow
field over it. One floor at a time: `FloorCheck` refuses a floor above another. Navmeshes come in Phase 6, beside this
grid, which stays.

**Pits.** A `Pit` zone and `FallOutSystem` cost health and put the player back on the last safe ground.

## 11. Props that break and explode
A barrel (`prefabs/barrel.json`):
```json
"RigidBody": { "type": "DYNAMIC", "shape": "CYLINDER", "radius": 0.37, "height": 1.0, "offset": [0, 0.5, 0],
               "hitSpeed": 9 },
"Health": { "max": 2, "invulnerableSeconds": 0 },
"Hurtbox": {},
"Breakable": { "breakSpeed": 9, "pieces": ["prefab.stave", "prefab.stave", "prefab.stave"],
               "pieceOffsets": [0.2, 0.3, 0, -0.1, 0.3, 0.2, -0.1, 0.3, -0.2], "breakEffect": "ember.dust" },
"Explosive": { "explosion": "explosion.barrel", "fuse": 0.15 }
```
- **Breaking:** at zero health, or hit faster than `breakSpeed`, the prop is swapped for its pieces, which fade out
  (their material uses `ember.dissolve`) and are capped by `PieceSettings.maxPieces`, the oldest first. `drops` names
  a loot table. `PropBroken` is sent, and a visited area keeps broken props broken (the world's flags).
- **Exploding:** an `Explosive` sets off its explosion after `fuse`; barrels set each other off.
```json
{ "radius": 5, "push": 450, "upward": 0.35, "damage": 70, "effect": "effect.blast", "shake": 0.5 }
```
That is `explosions/barrel.explosion.json`. The push falls off with distance, and cover is checked by a ray. Register
all files under `explosion.` with `explosions.defineAll(assets)`; `Exploded` is sent.

**Compile the pieces' shaders while loading.** The dissolve variant was first compiled at the first break, a frame of
66 ms. `WarmUpFrames` draws pieces with `material.debris`, and one of everything else that appears later, behind the
loading screen (section 15).

## 12. Ragdolls
A ragdoll file names capsule parts by bone (`ragdolls/kaykit.ragdoll.json`):
```json
{ "bone": "head", "parent": "chest", "radius": 0.32, "length": 0.55, "mass": 0.08, "swing": 35, "twist": [-40, 40],
  "fast": true }
```
`swing` and `twist` are the joint's limits in degrees; `fast` marks small, quick parts, checked along their path so
they do not go through the ground; `apart` lists pairs that may pass through each other. When an enemy dies, `EnemyRagdolls` takes its living parts away and adds:
```java
Ragdoll r = world.add(e, new Ragdoll());
r.data = DATA;                                   // "ragdoll.kaykit"
r.push.set(k).scl(PUSH_PER_METRE);               // the killing hit's knockback
r.pushAt.set(t.position).add(0f, CHEST * 2.2667f * t.scale.y, 0f);
```
The ragdoll takes over the model's pose of that frame with each bone's speed. It ends after `life` (4 s), or when it
falls asleep, and sends `RagdollEnded`; past the level's `ragdolls` (3 on Low and Medium, 6 on High) the oldest ends
first. A model without a bone the file names gets no ragdoll: the error is logged and `RagdollEnded` is sent with
`frozen` false, and the game decides what to do instead (Tumble Valley removes the enemy).

## 13. Enemies, the boss, weapons and items
All of it is data:
- `enemies/*.json`: the Scuttler (swarms and bites), the Lobber (climbs to higher ground and lobs bombs that can be
  shot) and the Bruiser (armoured in front, charges, shoves props, is stunned by blasts). Each has a cost; an area's
  fight brings enemies up to a budget by theme and depth (`world/fights.json`), out of sight, and closes the gates.
- `boss/foreman.json`: the Foreman in its arena, opened by barrels rolled from its racks, hurt only from above (the
  lifts) or from behind.
- `weapons/*.json`: the Blaster, Scatter, Lobber and Rail, found as areas of depth 1, 2 and 3 are cleared.
- `items/items.json`, `loot/loot.json`, `upgrades.json`: 8 items, loot tables and six upgrades bought at the safe
  place's station.

**A barrier must stand where the ground is not made yet.** A fight's barriers stand just outside its gates; when a
fight started before the ground there was made, a barrier got a height that is not a number and no body.
`GateBarriers` now uses the gate's height there. Ask the ground's height with `Float.isNaN` in mind.

## 14. Graphics levels
| | Low | Medium | High |
|---|---|---|---|
| Render scale | 0.6 | 0.75 | 1.0 |
| Shadow map, distance | 1024, 25 m | 2048, 40 m | 2048, 60 m |
| Grass density, fade, kinds | 0.35, 14 m, 1 | 0.5, 18 m, 2 | 1.0, 35 m, all |
| Ragdolls at once | 3 | 3 | 6 |
| Areas drawn | 3 | 5 | 9 |
| Instanced shadows, smooth see-through | no | no | yes |

`GraphicsSettings.of(level)` gives the values; the renderer holds the live ones (`renderer().graphics()`), and a game
reads them when it builds: `ValleyWorld.Detail.of(graphics)` for grass and areas. The player picks the level in
Settings; the game starts at the device's default level, and on a phone at 75% resolution.

## 15. Testing and measuring
**Without a window.** The game's tests build the valley headless: 40 seeds give 10 to 14 areas with all five places
and three themes; seed 7's hash is pinned; the scripted walk reaches the arena on three seeds; each jump passage is
jumped; 24 enemies make no per-frame garbage; the fights, the boss, the save and the scripted runs each have tests.

**Scripted runs** (F3-094) put the salvager through the game and measure it:
```powershell
.\gradlew.bat :games:tumble-valley:desktop:run --args="--seed 7 --run boss --level medium --exit"
```
| Run | What it does |
|---|---|
| `walk` | from the safe place to the arena |
| `fights` | three fights with up to 24 enemies at once, every weapon in turn |
| `boss` | the barrels, then the lift, until the Foreman falls |
| `still` | 30 s behind a tree in the densest forest |

Each run writes four lines (the summary, the frames with the slowest five, the details, the budgets met or missed) to
the log and to `budget-runs.txt`. On a phone, `games/tumble-valley/dev/phone-budgets.sh` installs the profile build and collects the
rounds into `specs/F3-094-runs/`.

**The budgets** (Medium, on the phone): frame median 16.7 ms, at most 1% over 20 ms and none over 50 ms; physics
median 3.5 ms; each area step 2 ms; 150 moving bodies, 3 ragdolls and 24 enemies at once; 250 draw calls; memory
growing at most 5 MB in 10 minutes; a save in 5 ms and loading in 50 ms.

**Desktop (seed 7, Medium):** every budget met in the walk, still and boss runs (the boss's worst frame 34 ms, every
area step within 2 ms, a save of about 880 bytes in 0.6 ms). What the tasks measured on the phone: 24
enemies 0.35–0.41 ms a step, 200 shots 0.57–0.71 ms, 30 bodies in water 0.07 ms; the swarm's longest path step about
2 ms; 60 fps at every level after the render scale and the cheaper ground shader.

**The phone (seed 7, 21 rounds, 2026-12-21), before the fixes below:**

| Medium, three rounds each | Walk | Fights | Boss | Still |
|---|---|---|---|---|
| Frame median, ms | 16.6–16.7 | 16.8 | 16.9 | 16.6 |
| Frames over 20 ms | 2.4–3.1% | 7.4–9.8% | 8.0–9.6% | 0.4–0.6% |
| Worst frame, ms | 27–39 | 55–70 | 71–72 | 22–23 |
| Physics median, ms | 0.59–0.66 | 0.82–0.93 | 0.55–0.63 | 0.61 |
| Slowest area step, ms | 1.44–1.75 | 6.8–9.8 | 1.7–2.6 | 2.4 |
| Draw calls at most | 39 | 62 | 64 | 34 |

Ten minutes of fights ended with 45 MB less memory in use than at the start. Physics, draw calls, saving and memory
were well within their budgets; the frame times, the worst frame and the area step were not. The full table is in
F3-094.

**Read the frame times with care.** The time between two frames varies with the display: a frame of 20.8 ms followed
by one of 12.5 ms shows both pictures on time. The ten-minute run had 8.5% of its frames over 20 ms, yet fell only
about 27 of 37,942 frames short of 60 a second. So the `frames` line also counts the 60 Hz frames missed and gives each
frame's own work, from `context.lastFrameWorkMillis()`: that is the time you can do something about.

**Ask what the slowest frames were made of.** The same line lists the five slowest, each with its time in the run, its
game logic, physics, area step and drawing, what was alive, and whether the heap was collected. On desktop, the boss
run's said at once where to look:
```
at 0.8 s 33 ms (work 32.8: logic 25.3 with physics 7.4 and heights 0.1, drawing 7.6; ... enemies 1 from 0);
at 0.8 s 30 ms (work 29.5: logic 4.5 with physics 0.9 and cover 0.3, drawing 25.0; ... enemies 1)
```
The Foreman appears (`enemies 1 from 0`) and is made; one frame later it and what came with it are drawn for the first
time. Water, grass, instanced trees and particles were compiled while playing too, one tree variant in 52 ms.

**Draw one of everything behind the loading screen.** `WarmUpFrames` stops the game's time, spawns every prefab but the
player around the start, with pieces, a barrier, water, a tuft of grass, every tree and a blast's particles, draws two
frames under a black cover, and takes it all away:
```java
context.time().setPaused(true);                                   // no physics body is made for them
for (String id : context.assets().ids()) {
    if (id.startsWith("prefab.") && !id.equals("prefab.player")) {
        things.add(context.prefabs().spawn(world, id, x, y, z));   // in the camera's view, or nothing is drawn
    }
}
context.renderer().materials().warmUp(world);                     // then two frames, then destroy them
```
On desktop the boss run's worst frame went from 33 to 14 ms, and no shader is compiled after the loading.

What finding the misses taught:
- **Time a slow step by its parts.** The ground's "upload" was not the upload but a GL mesh made while playing.
- **Leave the first frame out.** Its time is the loading before it; a 650 ms "frame" was that.
- **Warm up what appears later** (pieces, effects), not only what is in the scene at the start, and by drawing it:
  compiling alone misses instanced models, grass and particles.
- **Split work by time, not by kind.** "Make the place" was one step because it was one call. Reading its map was about
  half of it, so that moved behind the loading screen as well.

## 16. A checklist
1. The ground first: a theme and a seed in `demo-ground`; walk it.
2. Scatter rules, then the checks over many seeds in a test.
3. Cover and water; choose the levels' grass values on the phone.
4. Places in the editor, with Check; a walkable way round every jump.
5. Aiming in `proto-heights`, then shots, enemies and their paths.
6. Props, explosions and ragdolls; draw one of each behind the loading screen.
7. Prepare pool slots for every area size; scripted runs on desktop, then the phone in a profile build.

## 17. Known limits
- **The fixes of F3-094** are measured on desktop only; the phone's rounds after them are still to be made, and the
  limits by graphics level are written then.
- **One sector.** The neighbouring sectors are made and drawn but walled off.
- **One floor at a time** for paths: no floor above another in an area, until Phase 6's navmeshes.
- **Ragdolls** need the KayKit skeleton's bone names or a ragdoll file of their own.
- **The scripted runs** pause when their window is minimised or loses focus; keep it in front.
- **The physics module needs Android 10** (minSdk 29).
