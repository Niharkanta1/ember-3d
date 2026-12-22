# 04b — The map and prefab editor

This chapter makes a prefab and a room inside the running game, plays them, and puts the room into a generated world.
It assumes levels and prefabs (chapter 01), room modules (chapter 03) and a game of your own or Ember Shooter
(chapter 04).

> Status: approved by the developer (G3-4b, 2026-12-16). Written from the delivered code, F3-055 to
> F3-059, and Ember Shooter. The steps were run on desktop by a script that moves the pointer and presses keys; nobody
> has used the editor by hand yet. A map room was also played in a generated sector on a phone.

## 1. What you get
- **An editor in the desktop dev build** of every game that uses the dev tools. F2 opens it on top of the running game,
  and F2 goes back. Since I3-1100 the same editor also runs in a program of its own ([Projects](editor/projects.md)).
- **Prefabs:** make, change and save them, with a live preview.
- **Maps** (`maps/<name>.map.json`): place prefabs, models, spawn points and markers, over a glTF level or over nothing,
  and play the map with F5.
- **Rooms:** a map with a size and door sockets works as a module of the world generator, beside glTF rooms.

Release builds and Android builds do not contain the editor. They do load maps, which are ordinary assets.

**What to make where:** shapes, materials and animation stay in Blender. Use the editor for putting finished things
together. A glTF level can be opened to look at and to try moves, but is not saved; use it as the base of a map.

## 2. Opening it and getting around
```powershell
.\gradlew.bat :games:ember-shooter:desktop:run --args="--slot 3 --seed 7 --fresh"
```
`--fresh` overwrites save slot 3. When the run has started, press **F2**. The game stops where it is. Choose something
in the **Open** panel on the right: a prefab, a map, or a model or room to look at.

| Input | Does |
|---|---|
| Right mouse + move | Look around |
| Right mouse + W A S D, Q E | Fly; Q is down, E is up |
| Middle mouse, with Shift, wheel | Turn round what you look at, pan, zoom |
| F, Home | Show the selection, show everything |
| Click, Shift + click | Select one object, add or remove one |
| G, R, S | Move, rotate, scale with the mouse; X, Y, Z and numbers make it exact |
| Ctrl, held meanwhile | Switches snapping on (or off) |
| Ctrl + Z, Ctrl + Y | Undo, redo (Ctrl + Shift + Z too) |
| Ctrl + S | Save the prefab or map |
| Shift + D, A, X | Maps: duplicate, select all, delete |
| Ctrl + G, Ctrl + P, Alt + P | Maps: group, set and clear the parent ([Hierarchy](editor/hierarchy.md)) |
| Ctrl + C, X, V | Maps: copy, cut, paste, also to another map |
| Esc | Maps: stop placing |
| F5 | Maps: save and play |
| F2 | Back to the game |

These are Blender's keys; [The scene view](editor/scene-view.md) has all of them. The toolbar has the handles, axes,
grid and shapes as buttons, and the snap steps: 0.5 m, 15° and 0.1 at first. If unsaved changes would be
lost, the editor asks first. In the editor program several files stay open as tabs, keys can be changed, and the letters
work only with the mouse over the scene ([The workspace](editor/workspace.md)).

The panels can be moved by their titles. On a small window, Open and Place overlap at first.

## 3. A prefab
1. Open `prefab.crate` in the Open panel. Press **New prefab**, type `crate-heavy` and tick *Copy of prefab.crate*. The
   ID will be `prefab.crate-heavy`. Without the tick the new prefab starts empty.
2. The Components panel lists every component with its fields. Set `Health.max` to 8.
3. Press S and move the mouse to scale the crate up, or change `Transform.scale`.
4. Ctrl + S. This writes `prefabs/crate-heavy.json` and adds one line to `manifest.json`. Hot reload takes the new
   prefab over, so the running game can spawn it at once.

![A prefab's components](../specs/F3-056-components.png)

- **Grey fields** have their default and are not in the file. Changing one puts it there; right click and
  *Reset to default* takes it out.
- **Add component** lists every component registered in the game, your own included (chapter 01). Nothing else is needed
  for a component of yours to appear.
- **Asset fields** have a `...` button with the matching IDs. Animation clips are listed from the model.
- **Problem:** an impossible value is shown in red with the same message the game would give, and cannot be saved.
- **Children:** a prefab can hold several entities, see [Prefabs with children](editor/prefabs.md).
- **Move has no meaning** for a prefab itself, since whoever spawns it gives the position. It works for its children.
- **The first save of a hand-written file reflows it,** so its first diff is bigger than your change.

## 4. A map
1. Press **New map**, type `arena`, and choose a base or *none*. The base is a glTF level that is loaded first, and
   whose objects cannot be changed here.
2. In the **Place** panel choose `prefab.crate` and click in the view, once per crate. `height, m` sets the plane the
   clicks land on. Esc stops.
3. Place a **Spawn point** with the tag `player`, and two `prefab.spawner`.
4. Click an object and use the handles, or type numbers in the **Object** panel. Several selected objects are moved,
   turned and scaled together, as one undo step.
5. Press **F5**. The map is saved and started in the game.

![A map in the editor](../specs/F3-058-map-editor.png)

**Four kinds of objects**

| Kind | For |
|---|---|
| Prefab | Nearly everything. Its file stays the single place to change all of them |
| Model | Scenery without a prefab; give it a `box` or `circle` collider in the Object panel |
| Spawn point | A place with a tag, found with `level.spawnPoints("player", ...)` |
| Marker | Anything else: a light, a trigger, a room's settings |

- **Overrides:** the Object panel shows the prefab's components. A field changed there belongs to this one object and is
  saved in its `set`; resetting it goes back to the prefab's value. It can also be
  [applied to the prefab](editor/prefabs.md).
- **Properties for the game** are keys of your own, read by your systems from `LevelNode`.
- **Problems** are listed at the top of the Map panel, each with the object's name. Play needs a map without problems.

**The file** is small and can be edited by hand or merged in git, one object to a line:
```json
{
  "version": 1,
  "base": "room.yard",
  "objects": [
    { "name": "crate-1", "prefab": "prefab.crate", "position": [3, 0, -2], "rotation": [45, 0, 0],
      "set": { "Health.max": 30 } },
    { "name": "start", "spawn": "player", "position": [0, 0, 4] },
    { "name": "lamp", "position": [0, 3, 0], "set": { "PointLight.range": 6 } }
  ]
}
```
`rotation` is yaw, pitch and roll in degrees. The full list of keys is in F3-057. When the file changes on disk, the
open map follows, as a step you can undo; with unsaved changes it asks whose to keep
([more](editor/saving.md)).

**In your game** a map loads like a glTF level, with the same `LevelLoader`:
```java
Level level = new LevelLoader(context.assets(), context.prefabs()).load(world(), "map.arena");
int start = level.spawnPoints("player", new IntArray()).first();
```
`load` makes everything at once, which suits a loading screen. To set a map into a world that is being played, make it
over several frames (F3-094):
```java
loader.prepare("map.camp");                                      // behind the loading screen: reads the file
LevelLoading loading = loader.begin(world(), "map.camp", placement);
// every frame, until it returns true; then loading.level() is the level
boolean loaded = loading.step(System.nanoTime() + 1_000_000L, entities);
```
The world goes on between the steps, so the order matters: plain objects come first, then prefabs in the file's order,
and last, all in one step, every object with values of its own under `set` (movers and joints, which look for others of
their level). List a stack of loose props from the bottom up, and give a loose prop that stands on a mover a value of
its own.

## 5. Play in your own game
The editor does not know how your game starts a level, so the game's project class tells it (`mapScene` and `roomCell`,
see [Projects](editor/projects.md)). The editor program finds that class by itself. For F2 in the game, the dev launcher
hands it over, where a generated game has `DevTools::wrap`:
```java
game -> DevTools.wrap(game, new MyProject())
```
Without it everything works except Play and rooms.

The scene loads the map in `enter` and adds the player and your systems. Ember Shooter's `MapScene` is an example:
- The player starts at the spawn point `player`, or in the origin, with the pistol. Spawners start at once.
- After a death the map starts again. Esc goes to the title.
- There are no doors, loot, stations or saving.

**Play ends the run** that was waiting under the editor; it does not come back with F2. F2 from a played map opens the
editor again with the map and its undo steps.

![Playing a map](../specs/F3-058-play.png)

## 6. A room for the generated world
A map is a room by the same rules as a glTF room (chapter 03, section 3). The editor writes the properties for you.

1. **New map** `den`, base *none*. Open **Room for the world generator** in the Map panel and press
   **Make this a room**. The blue outline shows the room's cells. The first cell's centre is the origin.
2. Set the role (`normal`), and the width and depth in cells. The weight is how often the room is chosen compared with
   others of its role.
3. Press **Door socket** and click near a wall: the socket jumps to the middle of the nearest cell edge and points out.
   Give the room a socket on every side where a neighbour may be.
4. Build the floor and the walls inside the outline, and **leave each socket's opening free**. The game fills it with a
   door or a cap. In Ember Shooter the opening is 3 m wide, the walls are 0.5 m thick and 2 m high, and the floor's top
   is at height 0.
5. Place crates and `prefab.spawner`. F5 plays the room alone.

![A room in the editor](../specs/F3-059-room-editor.png)

Moving a socket keeps it on an edge, and changing the room's size keeps every socket on its side. Two sockets on one
edge, a room without a role or with an impossible size are listed as problems.

**A glTF base** may already be a room: then its size and sockets count, and you only add things. To change its settings,
make the map a room of its own, which replaces the base's.

**Putting it into the world.** Add the map's ID to `modules` in the rules, `world/rules.json` in Ember Shooter:
```json
"modules": ["room.safe", "room.cross", "map.den"]
```
(with all the other modules, of course). Start a new world. While trying a room out, give it a weight of 50, so that you
meet it soon; put it back afterwards.

![The same room in a generated sector](../specs/F3-059-sector.png)

> **This changes every world.** The same seed gives other rooms once the list of modules changes. A save made before
> keeps its seed and its progress, but its rooms are different ones, and **the game does not notice this**. Do it before
> players have saves. Reordering or deleting objects of a room in use also affects old saves, as for glTF rooms.

Your game also needs its golden tests updated, if it has tests that fix a seed's layout, as Ember Shooter has.

## 7. Working habits
- **Save often, commit often.** In a game with F2, undo is gone when the game is closed or another file is
  opened; the editor program keeps it longer ([more](editor/saving.md)).
- **Change the prefab, not the copies.** Use an override only when one object should differ.
- **Check the manifest line in git** together with the new file; the two belong in one commit.
- **The asset tool** gives a map made by hand its ID, `map.<name>` (chapter 00).

## 8. When something goes wrong

| You see | Why | Do |
|---|---|---|
| F2 does nothing | A release build, or no scene runs | Use `gradlew ...:run`; read the log |
| F2 does nothing after saving a broken map elsewhere | The played map could not start | Repair the file in a text editor; the next good save starts it |
| Play is grey | No `mapScene`, or the map has problems | Section 5; the list in the Map panel |
| "This game has no rooms" | No `roomCell` | Section 5 |
| Enemies do not appear in a played map | The spawner waits for another event than `room.fight` | Look at `Spawner.waitFor` |
| A gap or two walls at a door | The opening does not match the game's door pieces | Section 6, step 4 |
| The room never appears in a world | Not in `modules`, a low weight, or an old save slot | Section 6; start a new world |

## 9. Known limits
- **Objects are picked by their box,** so a click beside a round or hollow thing may select it.
- **No walls tool, no terrain.** Build repeated pieces from duplicates and [groups](editor/hierarchy.md).
- **Panel places are not remembered** between runs.
- **A large map:** opening 200 objects took about 4 to 7 ms on the development PC, and checking them about 3 ms.
- **Desktop only.** A phone plays maps but cannot edit them.
