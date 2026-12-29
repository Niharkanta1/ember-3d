# 03 — Procedural worlds

This chapter covers what Phase 3 delivers: rooms authored in Blender as modules, a seeded generator that lays them out
in sectors, streaming that loads and unloads rooms around the player, a world that is saved and resumed, rooms with
fights, doors and keys, and a map that reveals what has been seen. It follows `demo-world`, the Phase 3 exit demo, where
all of it runs together.

> Status: approved by the developer at the Phase 3 gate (G3-3, 2026-12-15). Written from the delivered code,
> `demo-world`, the Blender add-on and their tests.

Conventions from chapters 01 and 02 still hold: Y is up, units are metres, angles are degrees, an entity's forward is
its `Transform`'s +Z, and gameplay is planar on the XZ ground plane.

## 1. What you get in Phase 3
- **Room modules** (`ember.scene3d`): a glTF room describes itself — its footprint in grid cells, its role and its
  sockets (doorways) — and `RoomModules` reads that once per asset.
- **View culling** (`ember.render`): models outside the camera's view are skipped in the world pass and the shadow
  pass. It is on by default (`EngineConfig.viewCulling`).
- **The Blender add-on** (`tools/blender-addon`): an "Ember" panel to mark prefabs, spawn points, colliders, rooms and
  sockets, edit component fields, check the scene and export it; with live link, saving in Blender reloads the room in
  the running game.
- **Procedural generation** (`kits/kit-gameplay`, package `kit.procgen`):
  - `ProcgenRules` and `SectorGenerator`: a sector's room layout from a world seed and rules in JSON;
  - `WorldStreamer`: generates sectors as the player approaches and loads rooms within a per-frame budget;
  - `WorldState`: what changed in the world (rooms cleared, doors opened, props destroyed, keys taken), kept in the
    world flags and therefore in the save;
  - `Rooms`: fights that shut the doors and open them when cleared, locked doors and keys, the safe room;
  - `WorldMap` and `MinimapWidget`: a corner map and a full map of the rooms seen so far.
- **`demo-world`**: a world generated from a seed, explored across sessions, with ten Blender-authored rooms.

## 2. Running demo-world
From the repository root:

```powershell
.\gradlew.bat :demos:demo-world:desktop:run
```

The title offers **Continue** (when there is a save: its seed and rooms visited), **New world** (a random seed) and
**Quit**. In the world: WASD or the left stick moves, the mouse, the arrow keys or the right stick aims, the left button or right trigger
fires, Space dodges, **M** (or Tab, or the gamepad's Back, or the on-screen Map button) opens the full map, Esc or P
pauses. On a phone the touch layout adds Dodge, Map and pause buttons; the full map has a **Close map** button.

Each sector's middle room is a safe room. Entering a room with spawners starts a fight: its doors shut, enemies
appear, and the doors open when the last one is down. One room per sector holds a key; the boss room, deepest in the
sector, stays locked until the key is taken. Barrels and crates break. Hearts heal. After a death the player returns
to the sector's safe room; cleared rooms stay cleared.

Saves happen when a fight is won, a key is taken, the game is paused, every 60 seconds, and when the app is
suspended or closed. Saves go to `~/.ember3d/demo-world` on desktop and the app's private `saves` folder on Android.

Dev options (desktop dev launcher; on Android debug builds the intent extras of the same names):

| Option | Effect |
|---|---|
| `--seed <n>` | New world (or the title's New world) uses this seed |
| `--fresh` | Start a new world at once, without the title |
| `--continue` | Take the title's Continue at once |
| `--map` | Open the full map a second after the world starts |
| `--walk <rooms>` | Walk through that many rooms by script and show the measurements (section 11) |

```powershell
.\gradlew.bat :demos:demo-world:desktop:run --args="--seed 7 --fresh"
```

On Android, `run-emulator.bat demo-world` and `run-phone.bat demo-world` install and start the debug build.

![The title](../specs/F3-043-desktop-title.png)
![A fight](../specs/F3-043-desktop-fight.png)

## 3. Room modules
A room module is an ordinary level glTF (chapter 01's `LevelLoader` builds it) with two kinds of marker nodes that
describe it to the generator.

### The grid
A world is a grid of square cells; the game chooses the cell size (`demo-world` uses 12 m). Cell (i, j) is centred at
(i × cell, 0, j × cell). A room covers a rectangle of whole cells, 1 to 16 a side (`RoomModules.MAX_CELLS`). The four
sides are numbered as in `RoomGrid`: `PLUS_Z` 0, `PLUS_X` 1, `MINUS_Z` 2, `MINUS_X` 3.

### Authoring rules
- **The room node:** one empty named anything, at the **centre of the room's first cell**, with custom properties:
  - `room`: the role (`normal`, `safe`, `boss`, `treasure`, … — the rules decide what a role means);
  - `width` and `depth`: the footprint in cells along +X and +Z;
  - `weight` (optional, > 0, default 1): how often the generator picks it;
  - `tags` (optional).
- **Sockets:** one empty per doorway, on the **middle of an outer cell edge**, its +Z pointing **out** of the room,
  with `socket` = a tag (`door`) and optional `width` in metres. A socket must be within 5 cm of an edge middle
  (`SOCKET_TOLERANCE`) and face out within 10° (`SOCKET_ANGLE`); two sockets on one edge are refused.
- **Everything else** is level content: meshes with `collider` = `box` or `circle`, prefab markers (`prefab` =
  `prefab.crate`, with `Component.field` overrides), spawn points, lights.
- **Walls:** leave a gap at every socket; the generator closes unused sockets with a cap piece and puts a door piece
  in used ones (section 6), so the room itself has no doors.
- **The room's pivot is the first cell's centre**, not the room's centre: a 2 × 1 hall spreads from (0, 0) along +X.

```java
RoomModules modules = new RoomModules(context.assets(), 12f);
RoomModule hall = modules.get("room.hall");      // role "normal", 2 x 1 cells, its sockets
RoomSocket west = hall.socketAt(0, 0, RoomGrid.MINUS_X);
```

`RoomModules.get` throws `RoomModuleException` with every problem it found (a missing room node, a socket off its
edge with the distance and the nearest edge, a bad width) — the same checks the Blender add-on runs before export.

### In Blender
Blender is +Z up and glTF +Y up; the exporter turns Blender (x, y, z) into glTF (x, z, −y). So in Blender cell
(i, j) is centred at (i × cell, −j × cell, 0), a footprint spreads along +X and −Y, and a socket faces out when its
local −Y axis points out of the room. The add-on's panel and **Snap to edge** do this conversion; you do not need to.

## 4. The Blender add-on
### Install
```powershell
.\gradlew.bat :tools:blender-addon:addonZip
```
writes `tools/blender-addon/build/ember_tools-<version>.zip`. In Blender (4.2 or later; tested on 5.3.1) use
Edit › Preferences › Get Extensions › Install from Disk. In the add-on's preferences set:
- the game's **assets folder** (`<game>/core/assets`): the manifest is read from it and exports go into it;
- the **component schema** file, written by the game's Gradle task (`emberComponentSchema`, or `worldSchema` in
  `demo-world`). Without it the Components section is off and checks skip component fields, with a warning.

### The panel
The 3D view's sidebar gets an **Ember** tab for the active object:
- **Marker**: none, prefab (pick from the manifest's `prefab.*` IDs), spawn point (a tag), room (role, width, depth,
  weight, tags) or socket (tag, width, and a line saying which cell and side it sits on, or why it is on none).
  **Snap to edge** moves and turns a socket onto the nearest outer edge middle, facing out.
- **Collision**: `collider` none, box or circle; trigger; hidden.
- **Components**: add a component from the schema, then edit its fields; each field is a `Component.field` custom
  property, written when added (remove it with its × button).
- **Check**, **Export** and the problem list. Scene settings (export path relative to the assets folder, whole scene
  or one collection, cell size, live link) are stored in the `.blend`.

Custom properties are the add-on's only state: a file edited by hand or by script means the same thing.

### Checks and export
Check lists every problem by object name. **Errors** block export — they are what the engine would refuse: an unknown
prefab, component, field or enum value, a value of the wrong type, a bad `collider`, and the room-module rules of
section 3. **Warnings** do not: an export path not in the manifest yet, no schema file, a socket without a room node.

Export writes glTF separate (`.gltf`, `.bin`, textures beside it), +Y up, custom properties as extras, punctual lights
(in Blender's RAW units: a light's Power is the engine's intensity), modifiers applied, no cameras. Files are copied
over the old ones, so a running game's asset watcher sees a change, not a deletion.

### Live link
With live link on, every save of the `.blend` runs check and export. A dev build with the asset watcher reloads the
model; the game rebuilds what it loaded from it (`demo-empty` reloads its level, see `EmptyScene.onAssetReloaded`).

### Rooms from a script
`demo-world`'s ten rooms are built by `assets-src/blender/world_rooms.py` with the add-on's own functions, so they can
be regenerated:

```powershell
.\gradlew.bat :demos:demo-world:core:worldRooms -Pblender="D:/path/to/blender.exe"
```

The add-on's own tests, sample scenes and the engine loading their exports run with
`gradlew :tools:blender-addon:blenderCheck -Pblender=...`; neither task is part of `gradlew check`.

## 5. Generating sectors
### Rules
The rules are a JSON asset. `demo-world`'s `world/rules.json`:

```json
{ "version": 1, "grid": 8, "rooms": [16, 22],
  "modules": ["room.safe", "room.cross", "room.corridor", "room.corner", "room.tee", "room.hall", "room.yard",
              "room.nook", "room.boss", "room.treasure"],
  "specials": [
    { "role": "boss", "place": "deepest", "lock": "key.boss" },
    { "role": "treasure", "place": "leaf" } ],
  "pieces": { "door": "prefab.door", "locked": "prefab.locked", "cap": "prefab.cap", "exit": "prefab.exit" } }
```

- `grid`: a sector is grid × grid cells (3 to 32).
- `rooms`: the range the room count is drawn from, special rooms included.
- `modules`: the room modules (manifest IDs). Their roles decide their use: `safe` (key `safe`, default `"safe"`) for
  the sector's middle room, `normal` (key `fill`) for the rest, and any special role.
- `edgeTag` (default `"door"`): the socket tag used for doorways between sectors.
- `specials`: rooms placed after the rest, each with a role, a placement (`deepest`: the room farthest from the safe
  room, `leaf`: a room with one door, `random`) and an optional `lock` — the door to it is locked and a key with that
  tag is placed elsewhere in the sector. A locked special's module must have exactly one socket.
- `pieces` (optional): the prefabs put at sockets — `door` between two rooms, `locked` for a locked door, `cap` on an
  unused socket, `exit` on a doorway to the next sector.

`ProcgenRules.parse(json, source)` lists every problem with the file's name, as the other loaders do.

### The generator
```java
ProcgenRules rules = ProcgenRules.parse(context.assets().get("world.rules", JsonValue.class), "world.rules");
SectorGenerator generator = new SectorGenerator(rules, new RoomModules(context.assets(), 12f));
SectorLayout layout = generator.generate(worldSeed, 0, 0);
```

A sector's layout depends only on the world seed, the sector's coordinates and `SectorGenerator.VERSION`, through
one `RandomXS128` per sector (`sectorSeed`), and the generator uses integer arithmetic only, so the same seed gives
the same world on every device. Each sector has one exit cell on each side, chosen from the seed of the edge, so
neighbouring sectors agree on where they join.

A `SectorLayout` holds its rooms (module, cell, quarter turns, role, depth from the safe room), the connections
between sockets (with their lock), the exits to neighbouring sectors, the capped sockets and the keys. `hash()` is a
digest of all of it; golden tests pin it, so a change to the generator that changes worlds is seen at once (and
needs a `VERSION` step — section 8).

Generation is cheap: about 0.04 ms a sector on desktop on average. A sector that cannot be completed is retried with
the next attempt number (up to `MAX_ATTEMPTS`, 16); over 4,000 sectors in the tests almost all were done at the first.

## 6. Streaming
`WorldStreamer` generates sectors and loads rooms around a point (the player), unloads far ones and places the
pieces at sockets:

```java
RoomBuilder builder = new LevelRoomBuilder(new LevelLoader(context.assets(), context.prefabs()),
        context.prefabs(), rules);
WorldStreamer streamer = new WorldStreamer(world(), context.events(), generator, state.seed(), builder,
        StreamSettings.defaults(12f));
streamer.prime(x, z);      // at the start or after a teleport: everything near, now, without a budget

// each frame
streamer.update(playerX, playerZ);
```

`StreamSettings.defaults(cell)`: rooms load within 4 cells and unload beyond 6, two sectors' layouts are kept, and
the frame budget is 4 ms. Each `update` unloads far rooms, generates at most one missing sector, then loads the
nearest wanted rooms until the budget is spent. A room is built over several frames, in steps of about 1 ms, always at
least one step a frame, so loading never stalls (F3-176).

`RoomBuilder` is the seam between the kit and the game: `buildRoom` builds a room's entities at a placement and
`buildPiece` a door, cap or exit. `LevelRoomBuilder` does it with `LevelLoader` and the rules' piece prefabs; a game
can wrap it (`demo-world`'s `TimedRoomBuilder` times each room).

Events: `SectorGenerated(layout)`, `RoomLoaded(layout, room, entities)` and `RoomUnloading(layout, room, entities)`.
Listen to `RoomLoaded` to add things to a room's entities (`demo-world` finds its hearts there). Layouts are matched
by identity: use `streamer.layout(sx, sz)`, not a layout generated elsewhere.

`streamer.sectorX(x)` and `sectorZ(z)` give the sector of a world position; sector 0 spans −½ cell to grid − ½
cells, since cell centres sit at multiples of the cell size.

## 7. Rooms, fights, doors and keys
`Rooms` runs the world's rules for rooms:

```java
Rooms rooms = new Rooms(world(), context.events(), streamer, state, context.prefabs(),
        RoomsSettings.defaults("prefab.key"));

// each frame
rooms.update(player, delta);
```

- **Entering** a room (1.5 m inside its edge) publishes `RoomEntered` and marks it visited.
- **Fights:** a room whose spawners wait for `Rooms.FIGHT` (`"room.fight"`) starts its fight on entry: the doors
  close, the spawners start, `RoomFightStarted` is published. When every spawner is done and every enemy it spawned is
  dead, the room is cleared (`RoomCleared`), the doors open and stay open. A room without such spawners is cleared on
  entry. In a room prefab or marker:

  ```json
  { "Spawner": { "prefab": "prefab.chaser", "waitFor": "room.fight", "total": 1, "burst": 1, "maxAlive": 1,
                 "interval": 0.5, "delay": 0.4 } }
  ```
- **Doors** are the rules' `door` pieces with a `Door` component: they slide down into the floor to open (their
  collider stops blocking once it is below the walkers' height range) and up to close. A door opens when the player
  comes within 2.5 m, unless a fight holds it shut.
- **Locked doors** (`locked` piece) publish `DoorLocked` once per approach until the sector's key is taken; the key
  prefab is spawned in its room, and walking over it publishes `KeyTaken`. `DoorOpened` is published when any door
  opens.
- **Deaths:** call `rooms.abortFight()`; a fight in progress is reset (`RoomFightAborted`), its doors open, and
  `safeRoomPosition(sx, sz, out)` gives where to put the player back.

`RoomsSettings` holds the player's team, the enter inset, the door opening distance, the key pickup distance and the
key prefab.

## 8. Persistence
`WorldState` keeps what changed, in the world flags (`context.flags()`), which the game puts in its save:

```java
WorldState state = new WorldState(world(), context.events(), context.flags());

// a new world
context.flags().clear();
state.begin(seed);

// a loaded world
context.flags().load(slotData);
if (state.resume() == WorldState.Resume.ROOMS_RESET) { /* the save came from an older generator */ }
```

- One flag per changed room (seen, visited, cleared; opened sockets; removed props), one per opened door between
  sectors, one per key taken, and the seed and generator version (`WorldState.SEED`, `GENERATOR`). Nothing about an
  untouched room is stored; a save after 50 rooms is about 3 KB.
- Changes are applied when a room loads: cleared rooms have no fight, opened doors are open, removed props are not
  built (props are identified by their node order in the room's glTF).
- Call `state.capture()` just before writing the save, to record props destroyed since the last one.
- **Generator versions:** a save from an older `VERSION` is resumed with its seed, but its room flags are reset
  (`ROOMS_RESET`), since the same seed now makes different rooms. A save from a newer version throws
  `ProcgenException`; `demo-world` returns to the title with a notice.

`demo-world`'s save (`WorldSave`) adds the player's sector and the rooms visited, and writes the slot with a summary
the title shows:

```java
state.capture();
SaveData data = new SaveData();
flags.save(data);
data.set("demo.sx", sx);
data.set("demo.sz", sz);
saves.save(0, new SlotMeta("world", playSeconds, "Seed 7, 16 rooms visited"), data);
```

Set `EngineConfig.saveFolder`: without it the engine keeps saves in memory only, and nothing survives a restart. Use
`context.saves().setSuspendSave(...)` so the world is saved when Android suspends the app or the desktop window
closes.

## 9. The map
```java
WorldMap map = new WorldMap(context.events(), streamer, state, context.flags());
MinimapWidget minimap = new MinimapWidget(map, ui().skin(), MapStyle.defaults(ui()));

// each frame
minimap.setPlayer(x, z, yawDegrees);
```

- Rooms appear when seen: visited rooms filled, rooms next to them as outlines, cleared rooms lighter; the safe,
  boss and treasure rooms and the key are marked; an open door is a gap, a closed one a bar, a locked one red, an exit
  blue. The map's caches are rebuilt only after `RoomEntered`, `RoomCleared`, `DoorOpened` or `KeyTaken`; drawing
  allocates nothing.
- The widget is a corner map (120 dp, 9 cells, following the player) until `setFull(true)`: then it is a full map
  you drag to pan and pinch or wheel to zoom (`setZoom`, `pan`). It takes touches only in full mode.
- Where the full map goes is the game's choice. `demo-world` moves the widget into a full-screen table, pauses time,
  and adds a **Close map** button — on a phone the full map covers the on-screen buttons, so it needs its own way out.

![The full map of a resumed world](../specs/F3-043-desktop-resumed-map.png)

## 10. Putting it together: demo-world's scene
`WorldScene.enter` in order:
1. the systems from `demo-arena` (movement, collision, combat, AI, animation, particles, sound);
2. rules, generator, `WorldState` — begun or resumed;
3. `LevelRoomBuilder`, `WorldStreamer`, `Rooms`, `WorldMap`;
4. the player at the safe room's position, the camera, the event listeners, `streamer.prime`;
5. warm-ups: projectile pools, and every enemy and pickup spawned once out of sight so their shaders compile before
   the first fight;
6. the HUD and `setSuspendSave`.

Each frame: input (map, pause), `streamer.update`, `rooms.update`, `nav.update`, deaths (props break at once, enemies
leave a body for 1.5 s, the player respawns at the safe room after 2.5 s), hearts, the minimap, autosave.

Enemies walk round crates, pillars and shut doors (F3-177): `RoomNav` keeps a `NavGrid` of 56 x 56 m around the player.
A loaded room's floor is open but for its solid colliders; a broken barrel and an open door open their cells again.
```java
nav = new RoomNav(world(), context.events(), 12f, 56f, 0.5f);   // room cell, side and cell, in metres
world().addSystem(new SwarmSystem(world(), collision, nav.grid()).spreadFields());
...
streamer.prime(x, z);
nav.updateAll(x, z);
...
nav.update(x, z);                                               // each frame, after streamer and rooms
```
Create it before the first room loads. Take a side of twice the longest room and 8 m more: an enemy outside the grid
finds no way. Things put into a room after it was loaded are walked into, unless a `RoomLoaded` handler puts them there.

## 11. Budgets and measuring
`--walk <rooms>` walks the player by script, room after room through the doors, at 9 m/s, killing each fight's
enemies after 2 s and breaking barrels; it then shows the results in the caption (and stores them in the saves'
global data under `demo.walk`, for reading off a phone). Numbers from room 10 on are reported apart from the first
rooms, while code and shaders warm up. Measured with seed 7, 15 rooms (debug builds on Android):

| | Desktop | Emulator API 23 | Phone (developer's) |
|---|---|---|---|
| Layout digest | `1dd4a16df641ac75` | the same | the same |
| Generation, average / worst | 0.21 / 0.85 ms | 0.14 / 0.27 ms | 3.0 / 5.7 ms |
| Room build, average / worst | 0.3 / 0.5 ms | 0.5 / 1.7 ms | 3.3 / 7.4 ms |
| Streaming, worst frame | 1.4 ms | 2.8 ms | 10.2 ms |
| Render calls, most | 133 | 133 | 162 |
| Save | 1.5 KB | 1.5 KB | 1.5 KB |

The budgets from spike S3-08: generation under 2 ms a sector, a save after 50 rooms under 4 KB, under 250 render
calls in a room, no frame over budget while crossing a sector edge. View culling keeps a sector at about 140 render
calls instead of 534.

## 12. Known limits
- **Frame drops on the phone.** The phone's engine time is already about 13–16 ms a frame; a sector's generation
  (3–9 ms there), a room build (up to 7 ms) or a save (up to 30 ms) on top of it misses vsync, and that frame shows at
  30 fps. Generation is over its 2 ms budget on the phone. Deferred, with the options in F3-043 (risk 6): spread a
  room's build over frames, generate on a background thread (needs an ADR), move the save's write off the frame, and
  measure a release build.
- **Enemies stay in their fight**: they find ways round what stands in a room, not through several rooms (section 10).
- **No typed seed on the title:** the skin has no text field; use `--seed` or the `seed` intent extra.
- **The world is flat and planar:** rooms are on one level; no stairs between floors.
- **Room content is static:** a room module's props, spawners and lights are fixed in the glTF; variety comes from the
  layout, turns and module weights.
- **One player, one save slot** in `demo-world` (the engine has more slots).
