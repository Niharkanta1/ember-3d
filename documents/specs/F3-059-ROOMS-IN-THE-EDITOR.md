# F3-059 — Rooms in the editor

- Status: Implemented (2026-12-16; built without a separate review, as the developer asked on 2026-12-16 to complete
  all the specs of the phase)
- Phase: 4b (ADR3-013)
- Module / package: `ember-core` (`ember.scene3d`), `ember-devtools` (`devtools`, `devtools.internal.editor`),
  `games/ember-shooter`; `kits/kit-gameplay` (`kit.procgen`) in tests and documentation only
- Depends on: F3-035 (room modules), F3-038 (generator), F3-039 (streaming), F3-057 (map files), F3-058 (map editor)
- Task: I3-650

## Goal
Make a map into a room for the world generator: give it a role, a size in cells and door sockets in the map editor, see
F3-035's checks while working, and use the saved map as a module beside the glTF ones.

## Scope
- **`RoomModules` reads maps.** The rules are those of glTF rooms: one object with the property `room` (and `width`,
  `depth`, `weight`, `tags`), and one object per door with the property `socket` (and `width`). They are ordinary map
  objects with `properties`; the map format does not change.
- **The base counts.** A map on a room's glTF file is a room too, with the base's role, size and sockets. A room object
  in the map replaces the base's room node, so a variant can have another role, weight or tags.
- **The generator** takes map IDs in its rules' `modules`, in any mix with glTF rooms, and streams them.
- **The Room section of the Map panel:** "Make this a room", role, width, depth, weight and tags, all with undo.
- **Door sockets:** placed from the same section. A socket goes to the middle of the nearest outer cell edge and points
  out of the room, when it is placed or moved. When the room's size changes, sockets stay on their side.
- **In the world:** the room's cells as lines on the floor, and each socket as an arrow out of the room with its
  opening.
- **Checks:** `RoomModules`' problems are listed with the map's other problems after each change. A map with them can be
  saved but not played, as before.
- **The game tells the editor its cell size.**

## Non-goals
- Adding a room to the game's rules from the editor: one line in the rules file, which also changes every seed's world.
- Starting a generated sector from the editor. Play starts the room alone.
- Moving or removing sockets of a glTF base. They are the base's; choose another base or none.
- Building walls with openings. Walls are models or prefabs that are placed like everything else.
- Adding a map room to Ember Shooter itself: it would change its worlds and saves, so that is the developer's decision.
- Changes to the Blender add-on.

## User-facing behaviour
1. New map `den`, no base. Floor and walls are placed as models or prefabs.
2. "Make this a room", role `normal`, width 1, depth 1. The cell is drawn, 12 × 12 m in Ember Shooter.
3. "Door socket", then click near two walls. The sockets sit in the middle of those edges.
4. Two sockets on one edge, or a socket's tag left empty: the problem is listed as text.
5. Save. `"map.den"` is added to `modules` in `world/rules.json`. A new world has the room in its sectors.

## API sketch
```java
// RoomModules: get("map.den") works as get("room.hall") does. New, for tools:
/** Reads a room from map data that is not an asset (yet); the same checks and messages, nothing is cached. */
public RoomModule read(String name, JsonValue map);

// RoomGrid: what RoomModules and the editor both need
/**
 * The outer cell edge of a footprint whose middle is nearest to a point, as cell x, cell z and side in
 * {@code outEdge}. Returns the distance in metres.
 */
public static float nearestEdge(float x, float z, int width, int depth, float cellSize, int[] outEdge);
```

`DevTools.wrap(game, mapScene)` of F3-058 gets its second setting, so both move into one small class before anything
else uses the old form:

```java
/** What a game tells the editor about itself. All optional. */
public final class EditorOptions {
    public Function<String, Scene> mapScene;   // plays a map (F3-058)
    public float roomCell;                     // the world generator's cell size in metres; 0: no rooms
}

public static ApplicationListener wrap(EmberGame game, EditorOptions options);
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** nothing new for a game that uses rooms: the map's ID goes into the rules.
- **Names:** `read` beside `get`: `get` caches by ID. `nearestEdge` belongs to the grid's other arithmetic.
- **Units and conventions:** metres and cells as in `RoomGrid`; the origin is the centre of cell (0, 0).
- **Per-frame calls:** `nearestEdge` allocates nothing. `read` is for tools, after a change.
- **Cost:** reading is proportional to the objects and nodes; `nearestEdge` to the cells, at most 16 × 16.
- **Internal state:** given JSON is only read. `outEdge` belongs to the caller.
- **Misuse:** a map that is no room throws `RoomModuleException` naming what is missing. A width or depth below 1 and an
  `outEdge` shorter than 3 throw.

## Data model
```json
{ "name": "room", "properties": { "room": "normal", "width": 1, "depth": 1, "weight": 0.7, "tags": "small" } },
{ "name": "door-1", "position": [0, 0, 6], "properties": { "socket": "door", "width": 2 } }
```
- `weight` 1 and empty `tags` are left out, and so is a socket's `width` 0.
- Where a problem is in the base, the message names the base's node; otherwise the map's object.
- Mistakes in the map file itself are problems of the room too: a socket the loader would skip must not be missed.

## Dependencies
None new, no download.

## Lifecycle/resource ownership
- `RoomModules` caches a map room like a glTF one, until `invalidate` or `clear`.
- The editor's room checks keep nothing between changes.

## Error handling
- **Not a room** is no problem for a map without a room object, a base room or sockets. With sockets it is.
- **The base is missing or not loaded:** `RoomModules` reports it as a problem of the room.
- **Two room objects in the map** are a problem, as in glTF. One in the map and one in the base are not.
- **No cell size from the game:** the Room section says so and offers nothing.
- **A room size that is not valid** is listed; sockets are not moved until it is valid.

## Performance considerations
- A room map streams in as a glTF room does: F3-057 measured 7% more loading time for 200 objects.
- The editor's check of a 200 object map stays under F3-058's 20 ms together with the room checks.

## Worked example
```java
RoomModules modules = new RoomModules(context.assets(), 12f);
RoomModule den = modules.get("map.den");                 // role "normal", 1 x 1, two sockets
SectorGenerator generator = new SectorGenerator(rules, modules);   // rules list "room.safe", "map.den", ...
```

## Acceptance criteria
1. `RoomModules.get` gives the same module for a map as for a glTF room with the same properties and sockets.
2. A map on a room base is a room; a room object in the map replaces the base's role, size, weight and tags.
3. Every check of F3-035 reports on maps, naming the object.
4. A generator with map and glTF modules places both, joins their sockets, and streams a map room with its objects at the
   right place and turn.
5. In the editor a map becomes a room, its settings change with undo, and sockets sit on cell edges after placing,
   moving and resizing.
6. The room's problems are listed while working and go away when repaired.
7. A room made in the editor plays in a generated sector of Ember Shooter on desktop. (Android: with the phone.)
8. Worlds of glTF rooms are unchanged: the golden tests pass as they are.

## Tests
- **Headless, `ember-core`:** `RoomModulesTest` (map rooms, base, replaced room node, problems, hot data);
  `RoomGridTest` (`nearestEdge`).
- **Headless, `kit-gameplay`:** none new unless the generator needs a change.
- **Headless, `ember-devtools`:** `MapRoomTest` (settings to JSON and back, snapping of placed, moved and resized).
- **Headless, `games/ember-shooter`:** `MapRoomSectorTest`: the real rules with one more module, a map; the sector has it,
  the room streams in with its enemies and its doors.
- **By running it on desktop:** criteria 5 to 7 on a copy of the assets folder, with screenshots.
- **Commands:** `gradlew -q check`, `gradlew -q :games:ember-shooter:android:assembleDebug`,
  `gradlew -q verifyReleaseClasspath`.

## Risks/open questions
1. **A new module changes every seed's world.** Saves made before keep their seed but get other rooms. F3-040 has no
   check for that; to be looked at here and written down.
2. **Decided here, for the developer to look at:** the room's data are ordinary objects of the map, not a new section of
   the file; and `DevTools.wrap`'s second argument becomes `EditorOptions`.

## Implementation notes (2026-12-16)
All the acceptance criteria are met, on desktop and on the phone. Screenshots: `F3-059-room-editor.png`
(a room in the editor) and `F3-059-sector.png` (the same room as part of a generated sector).

**Checked**
- **Tests:** 4 more in `RoomModulesTest`, 1 in `RoomGridTest`, `MapRoomTest` (5) and `MapRoomSectorTest` (1) are new.
  The golden and run tests pass unchanged: the generator, the streamer and the saves needed no change.
- **In Ember Shooter's dev build,** driven by a script on a copy of the assets folder: an empty map was made a room;
  sockets were placed on three edges; a fourth on a taken edge was listed as a problem and deleted; the room was made
  wider and back with undo; crates were placed; the map was saved. Its floor, walls, spawners and spawn point were then
  written into the file by hand.
- **In a generated sector:** `map.den` in the rules of the copy, seed 7. The room was placed next to the safe room and
  joined to it. Walking in shut the doors, its spawners' enemies fought, and the game put a locker in it. F5 in the
  editor played the room alone.
- **Time** to check a room of 219 objects after a change: 4.3 ms the first time, 2.8 ms in the median of 60.

**Deviations**
- **Resizing keeps each socket's side.** The first version moved a door to the nearest edge, which could be another
  wall's.
- **`F3-058`'s `wrap(game, mapScene)` is gone** as planned; `EditorOptions` takes its place.

**Risks**
1. **Adding a room to the rules changes the worlds of all seeds, and saves do not notice.** A save made before keeps
   its seed and its cleared rooms, but the rooms are others. This is so for glTF rooms too (the generator's version
   number covers its code, not its modules). Before players have saves, a check of the module list would be needed.
2. **Saves know a room's objects by their order** (F3-040). Reordering or deleting objects of a map in the rules
   affects old saves as changing a glTF room does.
3. **Ember Shooter has no map room yet.** Which room to add is the developer's decision (risk 1).

**On the phone** (vivo I2011, 2026-12-16, `F3-059-phone.png`)
- A debug build with the same `map.den` added to its rules, seed 7 in slot 3, played with touch events sent by adb. The
  sector had the same rooms around the start as on desktop.
- Walking in shut the doors and started both spawners. The player died once, came back in the safe room, went in again
  and killed both enemies; the doors opened and the game saved (880 bytes).
- 60 FPS, also in the fight. The screenshot taken just after entering shows 49 FPS and one frame of 93 ms, in a debug
  build; it was not looked into.
- The room's sockets and crates were placed in the editor. Its floor, walls, spawners and spawn point were written into
  the file by hand, as noted above.
- Afterwards the phone got back its earlier build and saves (compared, identical). The test room is not in the
  repository's assets.
