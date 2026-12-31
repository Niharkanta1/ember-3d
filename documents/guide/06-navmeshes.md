# 06 — Navmeshes

This chapter shows how characters find their way on a navigation mesh: over ramps, stairs and bridges, down ledges, up
ladders, through doors that open and shut, round crates that are pushed about, in crowds, and over generated ground. It
assumes a level from Blender or the map editor (chapters 03 and 04b) and the kit's characters and brains (chapters 02
and 05).

> Status: approved by the developer (G3-6, 2026-12-22). Written from the delivered code, F3-095 to F3-101, and
> the demo `demo-navmesh`. The demo's level and rules are tested without a window; it was tried by clicks and keys on
> desktop and by one round of scripted runs on a phone. Nobody has played it for long by hand yet.

Conventions from the earlier chapters still hold: Y is up, units are metres, seconds and degrees, and an entity's
forward is its `Transform`'s +Z. A point given to the navigation is at the feet.

## 1. Grid or navmesh?
Both are kept, and a game may use both at once, as the demo's "Ground" scene does.

| | Grid (`ember.navgrid`, chapter 02) | Navmesh (`ember-nav`) |
|---|---|---|
| Ground | one height at each place | floors over floors, bridges, stairs, any slope |
| Best for | swarms: one flow field serves all hunters of a player | each character with a goal of its own; levels made by hand |
| Keeping apart | the swarm's own simple rule | a crowd that plans round others |
| Made from | cells you mark, or generated heights | a level's meshes, baked beforehand, or tiles built while playing |
| Garbage | none in a swarm's step | searches and crowds make some |
| Android | the engine's minSdk | **minSdk 24** (Android 7) |

If a flat arena or one open valley full of hunters is all you need, stay with the grid. Take the navmesh for buildings
with floors, for guards and workers with places to go, or for a crowd in narrow places.

**What you get**
- **`ember-nav`:** building, saving and drawing navmeshes; path queries; crowds; doors, obstacles and streamed tiles. It
  is made on recast4j, none of whose types appear in its API.
- **`kits/kit-nav`:** `NavKitBridge` and `NavMeshBackend`, for the kit's walkers and brains on a navmesh, and
  `GroundNavSource`, for generated ground.
- **`kit.ai`** (`kits/kit-gameplay`): `Walker` and `Brains`, which work the same on a grid and on a navmesh.

## 2. Running the demo
```powershell
.\gradlew.bat :demos:demo-navmesh:desktop:run
```
The title offers three scenes; `--args="--scene tower"` (or `crowd`, `ground`) starts one at once.

| Scene | What it shows |
|---|---|
| Tower | A baked level of 100 × 100 m. Six guards patrol and hunt you, four workers go where you send them |
| Crowd | 24, 50 or 64 agents through a doorway of 4 m, from both sides, or all after you |
| Ground | Generated ground, streamed as you walk: 12 red hunters on the grid, 12 blue ones on a navmesh |

| | Desktop | Touch |
|---|---|---|
| Walk | W A S D | stick, left |
| Send workers, pick one | click the ground, click a worker | tap |
| Pick several | drag with the mouse | — ("All workers" picks all) |
| Open or shut a door near you | E | "Door" |
| Change what the overlay draws | V | "View" |
| Next number of agents, new teams | N | "Agents", "Teams" |
| Pause, back to the title | P, Escape | "Title" |

Walk into a crate to push it. The overlay (in the dev build) draws the mesh, its links and the agents' ways.

## 3. Setting up a game
In the game's `core/build.gradle`:
```groovy
implementation project(':ember-nav')
implementation project(':kits:kit-nav')      // for walkers, brains and generated ground
```
In its `ComponentSetup`, beside the kits it uses already:
```java
AiKit.register(registry);
NavKit.register(registry);      // CrowdAgent, MeshObstacle and the level word "nav"
```

## 4. Telling a level where one can walk
A level's nodes say it with the property `nav`: custom properties in Blender, or `properties` of a map object.

| `nav` | Meaning |
|---|---|
| `walk` | Ground where the mesh faces up, a wall where it does not. The default of nodes with a `collider` |
| `block` | Cut out, its top as well |
| `ignore` | Left out, though it has a collider: a door, which opens |
| `water`, `door`, `grass`, or an area of your own | Ground of that area. A closed box without a collider only marks the ground inside it: a pool |

Nodes with neither `nav` nor `collider` are left out. So are prefabs: give those a `MeshObstacle` (section 9).

The demo's shallow pool is a flat blue box with `"nav": "water"`, its deep one has `"nav": "block"`. A slope steeper
than the settings allow is left out by itself, and so is a ledge higher than a step.

**Links** join two places that no walk joins: an empty node with `navLink` and two children whose names end in `start`
and `end`.

| Property | Values | Default |
|---|---|---|
| `kind` | `jump`, `drop`, `ladder`, `door`, `custom` | `jump` |
| `bothWays` | true, false | false |
| `radius` | metres | 0.5 |
| `id` | a number of your own, given back in events | 0 |

The demo's ledge of 1 m has a `drop` link, so agents go down there and use the ramp to come up. Its ladder is one link
with `bothWays`. A map object gives both ends as properties instead: `"start": [0, 3, 0]`, `"end": [2, 0, 0]`.

## 5. Baking
The editor makes meshes too, without writing this file by hand: see [Navigation](editor/navigation.md).

`nav/bake.json` in the game's assets names the levels and the walker the mesh is for:
```json
{ "meshes": [
  { "level": "levels/tower.gltf",
    "settings": { "cellSize": 0.25, "cellHeight": 0.2, "agentRadius": 0.4, "agentHeight": 1.8, "agentClimb": 0.4,
                  "agentMaxSlope": 35, "tileSize": 32 } }
] }
```
```powershell
.\gradlew.bat bakeNavMeshes -Pgame=demo-navmesh
```
This writes `levels/tower.navmesh` beside the level. **The first time**, run `assetManifest` after it as well: the file
gets the ID `nav.tower`.

| Setting | What to know |
|---|---|
| `agentRadius`, `agentHeight` | The mesh keeps this far from walls and out of low places. One mesh serves one size of walker |
| `agentClimb` | The highest step. Characters must climb it, too |
| `agentMaxSlope` | Keep it a little under what your characters manage |
| `cellSize` | Smaller is more exact and slower to build. A half to a third of the radius is a good start |
| `tileSize` | 0 makes one piece. Crates, streaming and rebuilding need tiles: 32 m |

The mesh ends about 0.8 to 0.9 m inside an edge of the floor with these settings, more than the radius of 0.4 m, so make
doors and bridges wide enough: the narrowest door in the demo is 3 m.

**Loading it** takes a few milliseconds:
```java
Level level = new LevelLoader(context.assets(), context.prefabs()).load(world(), "level.tower");
NavMeshSettings settings = NavMeshSettings.read(
        context.assets().get("nav.bake", JsonValue.class).get("meshes").child.get("settings"));
NavInput input = new NavInput();
NavLevelInput source = new NavLevelInput(context.assets());
source.add(level, input);                                  // before anything in the level moves
NavMesh mesh = NavMeshBytes.readBaked(context.assets().get("nav.tower", byte[].class), settings, input);
if (mesh == null) {                                        // the level or the settings have changed since
    mesh = new NavMeshBuilder(settings).build(input);
}
```
`readBaked` compares the bytes with the level and answers null, with a warning, when they do not belong together. The
game then still works but loads longer, so bake again. A test that asks for a baked mesh finds this out for you:
`TowerPathsTest.theBakedMeshIsOfThisLevel`.

The scene disposes the builds (section 9) and the mesh in its `exit()`. The
`CrowdSystem` lets go of the crowd by itself.

## 6. Asking for a way
```java
NavQuery query = new NavQuery(mesh);
NavFilter filter = new NavFilter();
filter.setCost(NavAreas.WATER, 3f);              // a metre of water costs as much as three on dry ground
NavMeshPath path = new NavMeshPath();            // keep all four, and use them again
Vector3 corner = new Vector3();

if (query.findPath(from, to, filter, path)) {
    for (int i = 0; i < path.size(); i++) {
        path.corner(i, corner);
        NavCornerKind kind = path.kind(i);       // WALK, or the kind of a link that begins or ends here
    }
}
```
- **`path.partial()`** is true when the goal cannot be reached: the way then ends as near to it as one can get. A result
  of true alone does not mean that one arrives.
- **`filter.excludeAreas = 1 << NavAreas.WATER`** forbids an area; `includeLinks` chooses kinds of links.
- Other questions: `nearest` (the point of the mesh nearest to a position), `raycast` (a straight walk, stopped by
  walls), `randomPoint` and `randomPointAround`, and `moveAlongSurface`.

**A player without physics.** `moveAlongSurface` slides a point along the mesh and its edges, so the mesh itself is the
wall. The demo's `SurfacePlayer` is little more than this:
```java
if (query.nearest(position, filter, point)) {
    target.set(position).add(wishX * speed * delta, 0f, wishZ * speed * delta);
    if (query.moveAlongSurface(point, target, filter, moved)) {
        position.set(moved.position);
    }
}
```
The mesh lies a few centimetres to some decimetres above or below the floor that is drawn. The demo looks up the height
of the level's own floor (`LevelFloors`); a game with physics asks that instead.

**Many searches at once:** hand them to a `NavPathRequests`, which spreads them over frames and gives the same ways.

## 7. Characters with brains
A guard is a character of chapter 05 with a `Walker`, and a `Brain` that tells it where to go. This is the demo's
`prefabs/guard.json`, shortened:
```json
"CharacterController": { "speed": 3.6 },
"Jump": { "height": 1.4 },
"Intent": {},
"Team": { "id": 2 },
"Senses": { "range": 11, "fieldOfView": 140, "eyeHeight": 1.5, "mask": 1, "interval": 0.2, "memorySeconds": 3 },
"Brain": {},
"Walker": { "speed": 0.55, "arrivalDistance": 1 },
"CrowdAgent": { "mode": "DESIRED_VELOCITY", "radius": 0.4, "maxSpeed": 3.6 }
```
The scene joins the parts, **in this order**:
```java
NavMeshBackend nav = new NavMeshBackend(mesh, NavQuery.DEFAULT_NODES, new NavCrowd(mesh));
nav.filter(0).setCost(NavAreas.WATER, 3f);

BrainSystem brains = new BrainSystem(world);
brains.state("patrol", Brains.patrol(1.5f, "hunt", gate, bridge, tower))
        .state("hunt", Brains.hunt("patrol"));
world.addSystem(new PerceptionSystem(world, collision));
world.addSystem(brains);
NavKitBridge.addSystems(world, events, nav);     // walkers, crowd, crowd walkers
world.addSystem(new CharacterControllerSystem(world, events, characters));
```
The guard starts with `world.get(guard, Brain.class).state = "patrol"`. It is sent about by hand like this:
```java
Walker walker = world.get(worker, Walker.class);
walker.goTo(point);              // or follow(entity), or stop()
```
and `walker.state` says what became of it: `ARRIVED`, `NO_WAY`, or still on the way.

- **What is seen needs a `Team` of another number and `Health`.** Without them guards walk past the player.
- **`Walker.speed`** is a share of the character's speed: 0.55 lets guards stroll.
- **Without the `CrowdAgent`** a walker finds its way alone and does not keep off others.
- **On a grid** the same prefab and brains work with `new WalkerSystem(world, new GridNavBackend(new PathFinder(grid)),
  events)` instead of the bridge, and without the `CrowdAgent`.

**Links.** A walker jumps and drops by itself; its `Jump` must reach. At a ladder, a door or a `custom` link it stands
and sends an event, and the game does the rest:
```java
events.on(WalkerAtLink.class, e -> {
    if (e.kind() == WayKind.LADDER) {
        climb(e.entity(), e.start(), e.end());   // moves it to the end in the steps that follow
    }
});
```
When it stands at the other end it walks on. The demo's `LadderClimb` is such a climb. It runs after the
`CharacterControllerSystem`, or gravity pulls the walker down again. At a door open it and call `walker.finishLink()`.

## 8. Crowds without characters
For figures that need no character of their own the crowd moves the entities itself:
```java
NavCrowd crowd = new NavCrowd(mesh, 64, 0.6f);          // at most 64 agents, none wider than 0.6 m
world.addSystem(new CrowdSystem(world, crowd, events));

int agent = prefabs.spawn(world, "prefab.crowd-agent", x, y, z);   // Transform, Model, CrowdAgent
crowd.setTarget(agent, gate);
events.on(CrowdArrived.class, e -> sendBack(e.entity()));
```
- **Set a moving target now and then, not each step.** The demo does it every 20 steps, the agents in turn.
- **Give a group places of its own.** Fifty agents do not fit on one point: use a point for each, or a larger
  `arrivalDistance`.
- **Start them at slightly uneven distances.** Two neighbours exactly equally far off have no fixed order, so such a
  crowd does not repeat exactly.
- **`CrowdNoWay`** tells that a target cannot be reached; the agent goes as near as it can.
- Links are crossed by sliding along them, in a time set with `setLinkTime`. To do it yourself, set `handleLinks` to
  false and answer `CrowdLinkReached`.

**On a phone** let the agents plan in turns:
```java
crowd.setPlanEvery(3);          // once, when the crowd is made; nav.crowd() for walkers
```
Each agent then looks for its next corner and its way past the others in every third step only, a third of them in each.
All of them still move in every step. They answer to each other up to two steps (33 ms) later, and in a dense crowd two
may press a little closer together for a moment. The setting goes from 1, every step, to 4. Section 13 has the times.

**Shorter ways.** Two switches of `CrowdAgent`, both off by default, have an agent look for a shorter way as it walks:
- `optimiseOverTime` looks about twice a second through the next part of the way. Switch it on where ways open while
  agents walk, as when crates break: in a test an agent then took the door that had just opened and walked 28 m, not 64.
- `optimiseBySight` walks straight to the next corner where it can see it. In open ground that saves next to nothing
  (0.3% of the metres), since the way found at first is nearly the shortest already.

Both together cost the phone about 0.1 ms a step for 50 agents that plan in turns.

A crowd is for some dozens of agents. For hundreds of hunters take the grid's swarm.

## 9. Doors, crates and other changes
**A door** switches the mesh under it. That takes no building and works at once:
```java
mesh.setEnabled(doorBox, open);
```
In the demo each door has a hidden box `Door.yard.ground` with `"nav": "door"`, which gives the ground under it an area
and thus polygons of its own; without that a switch would take a large piece of ground with it. The door that is drawn
has `"nav": "ignore"`. Agents under way find a new way by themselves.

**A crate** is cut out of the mesh where it stands, and again where it is pushed to:
```json
"MeshObstacle": { "shape": "BOX", "halfSize": [0.5, 0.5, 0.5], "offset": [0, 0.5, 0], "moveThreshold": 0.15 }
```
```java
source.setTiling(settings, null);                       // the level's input, cut into tiles
NavBuilds builds = new NavBuilds(settings);             // builds on a thread of its own; the scene disposes it
world.addSystem(new MeshObstacleSystem(world, mesh, source, builds, events));
```
Its tile is built again behind the game: about 30 ms later on desktop and 0.3 s on the phone. This is for things that
are moved now and then, and it needs a tiled mesh. A thing that moves all the time should be a `CrowdAgent` instead.

## 10. Generated ground
A world that is made while you walk has no level to bake. Its tiles are built around the player:
```java
NavMesh mesh = new NavMesh(settings, worldBounds);      // empty
NavBuilds builds = new NavBuilds(settings);
GroundNavSource source = new GroundNavSource(ground, settings).setProps(groundBuilder).watchProps(world);
NavStreamer streamer = new NavStreamer(mesh, source, builds, events);
// each frame, after the world's own streamer:
source.update(dt);
streamer.update(player.x, player.z);
```
- `settings` is a `NavMeshSettings`; its default values suit the kit's ground and a walker 1.8 m tall.
- `keepRadius` and `dropRadius` say how far tiles are built and when they go; the demo uses 48 and 80 m.
- A mesh has at most 4096 tiles, so `worldBounds` may be about 2 km a side with tiles of 32 m.
- **Send walkers off when their ground is there:** `streamer.ready(x, z)`. The demo sets its teams up when all tiles
  near the player are in.
- Water is `NavAreas.WATER` down to 0.9 m and closed below that.
- **`watchProps`** opens the ground where a crate is smashed, within half a second or so, and closes it where a pushed
  one comes to lie once it has moved 0.5 m. A tile is built again at most every half second, and for things that move
  one tile in half a second altogether, so that a rolling barrel does not keep the builder busy.
- Hand-made places with solids of their own are passed with `setPlaces`; Tumble Valley's test `ValleyNavMeshTest` does.
- **Jumps and drops** over banks and ditches are found if you ask for them:

```java
settings.links = new NavLinkRules();     // null, the default: none are looked for
settings.links.maxDrop = 3f;             // metres down
settings.links.maxJump = 1f;             // metres from rim to rim
settings.links.maxRise = 1f;             // metres up at the far side
```
This works for levels, too; in `nav/bake.json` it is `"links": true` or `"links": { "maxDrop": 4 }`, and the editor
has a switch. Links you set yourself win over found ones. Three things to know:
- **Allow only what your walkers can do.** A leap is about 1.4 m longer than the gap. The demo's hunters jump 1.4 m high
  at 4 m/s, enough for the numbers above; the usual `maxJump` of 2.5 m wants a jump of 2.4 m at 5 m/s.
- **Look at them** before you trust them: they are drawn in pink (section 11).
- **It costs time where tiles are built:** 57 ms instead of 47 for a tile on the phone, on the thread of its own.

## 11. Seeing what is wrong
```java
if (context.debug().isVisible()) {
    NavMeshDrawing.draw(mesh, context.debug(), true, true);      // areas in colours, links
    CrowdDrawing.draw(crowd, context.debug());                   // ways, velocities, neighbours
}
```

| What you see | Likely cause |
|---|---|
| "is not on the navmesh and stands there until it is" in the log | The entity began beside the mesh, or its tile is not built yet |
| No mesh on a floor | No `nav` or `collider` on its node; it is steeper than `agentMaxSlope`; its triangles face down |
| No way through a door | It is narrower than the mesh's distance from both sides allows, or its ground is switched off |
| A guard sees nothing | The player has no `Health`, or both are in one `Team` |
| A walker stands at a ladder | Nobody answers `WalkerAtLink` |
| A walker jumps short | Its `Jump` is lower or its speed smaller than the link needs |
| "missing or old" at loading | Bake again |

## 12. Testing without a window
The demo keeps what lives in a scene apart from the scene, so tests build it without a window: `TowerPlay`, `CrowdShow`,
`GroundWorld` and `GroundTeams`. `HeadlessDemo` gives them assets, prefabs and a world. Worth copying:
- **A way for every place** (`TowerPathsTest`): each floor can be reached, the steep slope cannot, a shut door sends
  agents round. A level changes often, and this fails before a player notices.
- **Every guard walks its whole round** without being told to by the test.
- **The crowd gets through** in a given time (`CrowdSceneTest`).

## 13. Phone budgets
Measured on the developer's phone (Android 13, profile build), one round of scripted runs; the crowd again on
2026-12-28, three rounds:

| | Phone | Desktop | Budget |
|---|---|---|---|
| Crowd step, 24 agents, planning every 3rd step | 1.1 ms | - | 1 ms, **missed** by a tenth |
| The same, planning every step | 1.6 ms | 0.07 ms | - |
| Crowd step, 50 agents, planning every 3rd step | 1.9 ms | - | 2 ms |
| The same, planning every step | 2.9 ms | 0.09 ms | - |
| A way across the Tower | 0.7 ms, worst 1.7 | 0.05 ms, worst 0.4 | 1 ms, worst 3 |
| Tile taken into the mesh | 0.15 ms | 0.11 ms | 0.5 ms |
| Moved crate in the mesh | 0.28 s, once 1.7 s | 0.03 s | 0.5 s, **missed** once |
| Baked mesh read | 2.5 ms | 7 ms | 100 ms |

Times are medians unless they say otherwise. The game kept 60 frames a second in all scenes, though 1.7 to 3.7% of the
times between two frames were over 20 ms.

**What it means for a game:** plan for about 0.04 ms a step for each crowd agent on such a phone with `setPlanEvery(3)`,
and 0.06 ms without. Leave out of the crowd who does not need it: a walker alone, or the grid's swarm. Your own numbers
come from the demo's scripted runs:
```powershell
.\gradlew.bat :demos:demo-navmesh:desktop:run --args="--run crowd --agents 50 --minutes 2 --exit"
```
On the phone `demos/demo-navmesh/dev/phone-budgets.sh` plays all of them and keeps their lines.

## 14. A checklist
1. Decide: grid, navmesh, or both (section 1).
2. Put `nav` and `navLink` on the level's nodes; bake; look at the mesh with the overlay.
3. A test with a way to every place that matters.
4. One `Walker` sent about by hand, then brains, then a crowd.
5. Doors by `setEnabled`, things that are pushed by `MeshObstacle`.
6. The phone, in a profile build, with as many agents as your fullest scene has.

## 15. Known limits
- **The crowd's step** for 24 agents is a tenth over its budget on the phone (section 13).
- **One size of walker a mesh.** A giant needs a mesh of its own.
- **Ladders and doors are not found by themselves,** only jumps and drops, and those only if asked for (section 10).
- **Crowds do not always repeat exactly,** and searches and crowds make garbage. No collection stopped the game in the
  phone's runs.
- **A felled tree** on generated ground stays closed until its tile is built again; so does every prop without
  `watchProps`.
- **Characters with physics** (chapter 05) have not been tried on a navmesh in a demo or test: both move theirs over
  heights and planar collision.
- **Phone rounds:** the numbers above are from one round, not three.
