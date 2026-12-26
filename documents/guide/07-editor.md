# 07 — Making levels in the editor

This chapter builds a small house with a lock, a key and a guard, plays it on the desktop and on a phone, and then shows
where to go for dungeons, landscapes, light, effects and shaders. No file is edited by hand. You need the project from
[chapter 00](00-getting-started.md) and nothing else; [chapter 04](04-making-a-game.md) helps with the code of a game.

Each part of the editor has a page of its own in [`editor/`](editor/README.md) with all its keys and fields. This
chapter ties them together and does not repeat them.

> **Status:** written for Phase 7 (G3-7) from the delivered editor and `demo-editor`. The house of sections 2 to 5 was
> built, saved and played by a script that moves the pointer and presses the keys (`EditorChecks`, part `guide`), which
> set the player down at each place instead of walking. No person has followed the steps yet, and the script did not
> send this house to a phone. The developer has not read the chapter yet (*take the best default for any approvals*,
> 2026-12-23).

## 1. What to make where

| You want | Make | Page |
|---|---|---|
| Houses, caves, anything of equal pieces | A **tile map** | [Tiles](editor/tiles.md) |
| Rooms and corridors, new ones with each number | A **dungeon** | [Dungeons](editor/dungeons.md) |
| Hills, paths, water, woods | A **terrain** | [Terrain](editor/terrain.md) |
| A level to try out before anything is modelled | **Greybox shapes** | [Greybox](editor/greybox.md) |
| The finished game for players: an .exe or an APK | An **export** | [Export](editor/export.md) |
| A thing that is used often: a lamp, an enemy | A **prefab** | [Prefabs](editor/prefabs.md) |
| Where all of these stand together | A **map** | [Scene view](editor/scene-view.md) |

The game loads maps. A map holds objects, and names the tile map, terrain and environment that belong to it.

`demo-editor` has one level of each kind: **The House**, **The Crypt** and **The Valley**. Play them first:
```powershell
.\gradlew.bat :demos:demo-editor:desktop:run
```

## 2. Open the project
```powershell
.\gradlew.bat editor "-Pgame=demo-editor"
```
Without `-Pgame` you get a list of all games and demos ([Projects](editor/projects.md)). The start map, `map.house`,
opens in the **Scene**.

| Place | What is there |
|---|---|
| Middle | **Scene**; the **Game** beside it while you play |
| Left | **Hierarchy** and **Map**, below them **Open** with everything you can open or make |
| Right | **Object** and **Place** |
| Below | **Log**, **Asset browser**, **Build** |

Five things to know before you start:
- **Middle mouse** turns the view, with **Shift** it pans, the wheel zooms. **Home** shows everything.
- **Keys go to the panel under the mouse.** If a key does nothing, move the mouse into the Scene.
- **F3** finds every command by name. The line at the bottom says what the mouse does now.
- **Ctrl + Z** takes back every change, **Ctrl + S** saves.
- A layout that went wrong comes back with *Window > Reset layout*.

More: [Panels, keys and search](editor/workspace.md).

## 3. Build the house

**The map**
1. In **Open**, press **New map**. Type `first-house`, leave **base** at *(none)* and press **Create**.
2. Go to the **Map** tab at the left. Beside *Environment*, press **Change** and choose `env.house`: an evening light.

**The tiles**
1. In **Open**, press **New tile map**. Type `first-house`, keep the set `tileset.stone` and press **Create**. It opens
   in a tab of its own, and is put into your map.
2. With the mouse over the scene, press **7** on the number pad: you look down from above. *View > Look from above*
   does the same.
3. **Lawn:** at the right choose the tool **Rectangle** and the group **grass**. Drag over 10 by 10 cells. Press
   **Home**.
4. **Two rooms:** choose the tool **Room** and the group **floor**. Drag over 3 by 3 cells in the lawn, then over the
   3 by 3 cells right beside them. The wall between is shared.
5. **Doors:** go to the tab **Pieces** and choose `door`. Click the lower wall of the left room, then the wall between
   the rooms.
6. **A window:** choose `window` and click the lower wall of the right room.
7. Press **Ctrl + S**, then **Tab**. You are back in the map, and the house is in it. Press **Home**.

![Two rooms with doors and a window on a lawn, from above](editor/img/first-house-tiles.png)

You placed cells; walls, posts and corners came by themselves, and so do the colliders. If something looks wrong, press
Ctrl + Z and try again: each stroke is one step.

## 4. Put things into it
Press **Snap** in the toolbar first. Things then go to steps of half a metre, which makes them fit the doors.

1. **Where the player starts:** go to the **Place** tab at the right. The box beside **Spawn point** says `player`;
   press the button and click on the lawn below the house. **Esc** ends placing.
2. **A lamp:** with the mouse in the scene, press **Shift + A**, type `prefab.lamp`, choose it, and click beside the
   front door. **Esc**.
3. **The goal:** in the same way `prefab.beacon`, into the middle of the right room.
4. **The key:** `prefab.key`, on the lawn to the right of the house.
5. **The gate:** `prefab.gate`, into the doorway between the rooms. It stands across: press **R**, **Y**, type `90`,
   **Enter**. *Turn, about Y, by 90 degrees*: the same keys as in Blender, also with **G** to move and **S** to scale.

**Tell the game what they are.** The editor does not know what a lock is; this game reads it from *Properties for the
game*, at the end of the **Object** tab. Click an object in the **Hierarchy**, type the property's name, press **Add**,
then type its value and press **Enter**.

| Object | Property | Value |
|---|---|---|
| `gate-1` | `lock` | `key.house` |
| `key-1` | `key` | `key.house` |
| `beacon-1` | `goal` | `Home at last` |

![The key in the Object panel, with its property](editor/img/first-house-key.png)

Other games know other properties, or use components instead ([Inspector](editor/inspector.md)).

## 5. Play it
1. Press **F5**. The **Game** opens beside the Scene and has the keyboard; its frame is orange.
2. Walk with **W A S D**. Go to the gate: *Locked*. Fetch the key, come back, and the gate sinks into the floor.
3. At the beacon the game says *Home at last*. Press **F5** again to stop.

![The played house beside the scene, at the goal](editor/img/first-house-won.png)

F5 plays what you see, saved or not. What you change while the game runs is in the next run: press **Restart**. If the
gate sits badly, move it in the Scene and press Restart; you never leave the editor.
More, also about looking into the running game: [Playing](editor/play.md).

**A guard**
1. **Shift + A**, `prefab.guard`, on the lawn behind the house. **Esc**.
2. In the **Place** tab, write `round` over `player` and press **Spawn point**. Click two or three places on the lawn:
   the guard walks from one to the next. **Esc**.
3. **F5**. If the guard sees you and catches you, you are back at the start.

This game builds the walkable surface when it loads a map. In larger maps bake it: **Ctrl + S**, *Window > Navigation*,
**Build**, look at the blue surface, try a way with **Test a way**, then **Bake**
([Navigation](editor/navigation.md), and [chapter 06](06-navmeshes.md) for what it means).

**On your phone**
1. Allow the computer once on the phone ([how](editor/play-on-device.md#once-for-each-phone-allow-the-computer)).
2. Press the arrow beside **On device...** and choose the phone, then press the button. Everything is saved first; the
   steps are in the **Build** panel.

## 6. Make it better
The house works now. Each of these takes a few minutes:

| Try | How | Page |
|---|---|---|
| A second storey | In the tiles, **Page Up**, then rooms as before. The piece `stairs` last: it opens the floor above | [Tiles](editor/tiles.md) |
| Your own evening | **Map** tab, **Edit** beside the environment: sun, sky, fog, bloom | [Environment](editor/environment.md) |
| A warm room | **Shift + A**, *(point light)* | [Environment](editor/environment.md) |
| A camp fire | **Shift + A**, `prefab.fire`; or a new effect of your own | [Effects](editor/effects.md) |
| Three lamps at once | Click one, **Shift + D**, click; or change several together | [Scene view](editor/scene-view.md) |
| All lamps brighter | Double click `prefab.lamp` in **Open**, change it, save | [Prefabs](editor/prefabs.md) |
| Your own furniture | Drop GLB, FBX or OBJ files on the window | [Assets](editor/assets.md) |

A change to `env.house` or `prefab.lamp` also changes the demo's own house. To keep that as it is, press **New
environment** or **New prefab** while it is open and work on the copy.

**Look at it from all sides:** **Ctrl + Alt + Q** shows four views at once ([Several views](editor/views.md)).

## 7. A dungeon
1. In **Open**, open `dungeon.crypt`. At the right are its rules: how many rooms, which kinds, locks, loops.
2. Press **Next seed** until you like what you see. Every one can be finished.
3. **Pin** a room that shall stay, and go on. **Draw by hand** changes rooms and corridors in the plan;
   the panel then lists what cannot be reached.
4. **F5** walks through it.

**Then choose:**
- Leave it a dungeon: the game makes a new one with each number. **The Crypt** does this with **Another**.
- **Turn into a map...**: one good dungeon becomes a tile map with objects, which you go on editing as in sections 3 and
  4. There is no way back from the map to the rules.

[Dungeons](editor/dungeons.md) has every rule, and the code that makes them in a game.

## 8. A landscape
1. In **Open**, press **New terrain**. 256 by 256 metres with some hills is a good start.
2. **Sculpt** hills, a flat place for a house, a valley for water.
3. **Fill by the rules** gives steep places rock and low ones sand. Paint only what you want different.
4. Draw the **path** next, since grass and trees stay off it. Then **water**, **grass** and **trees**.
5. Watch the counter for phones while you plant.
6. Go to a map with it, place houses and things, press **F5**.

If a path or lake comes later after all, **Clear paths and water** takes the plants off it.
**The Valley** was made this way, with a tile house on the hill. All tools and keys: [Terrain](editor/terrain.md).

## 9. Look: materials, effects, shaders

| Start with | When | Page |
|---|---|---|
| A **material** | Another colour, or glass, or something that glows | [Materials](editor/materials.md) |
| An **effect** | Fire, smoke, sparks, trails, beams. Copy a ready one and change it | [Effects](editor/effects.md) |
| A **shader graph** | No material can do it: water, dissolving, holograms, a filter over the picture | [Shader graph](editor/shader-graph.md) |

A new shader does nothing until something uses it: press **New material with it**, and give that material to a model or
prefab. Effects and trails need their systems in your game's scene; the page has the lines.

## 10. Several maps
Each map opens in a tab, and unsaved ones have a dot. *View > Second map* shows another beside the open one and copies
from it. To lead the player from one map to the next, make an **exit**: first the spawn point there, then the exit here
([Exits](editor/exits.md)). `demo-editor` has no exits; `demo-physics` shows them between its yard and its works.

## 11. Your own game
1. *Project > New game...* makes one with an Android part and opens it.
2. Import your models. Make a tile set of the building pieces: **New tile set**, then **Guess from names...**.
3. Your class of the project needs `mapScene`, so that F5 knows how to play a map
   ([Projects](editor/projects.md#make-your-own-game-a-project)).
4. Properties such as `lock` mean something only if your code reads them. `Locks` and `MapPlay` in
   `demos/demo-editor/core` are short examples to copy.

## 12. Nothing is lost
- A copy of every changed file is made each minute and before each play. After a crash the next start offers them.
- If Git or another program changes an open file, the editor asks: keep yours or take theirs.
- A crash of the game's code ends only the game.

All cases: [Undo, saving and recovery](editor/saving.md). It does not replace Git: commit your maps.

## 13. How large may a level be?
Measured on the developer's desktop and, for the last line, their phone (Android 13, graphics *Medium*):

| | Measured |
|---|---|
| A map of 5 000 objects: a frame in the editor | 10.3 ms |
| The same map: open, save | 0.24 s, 0.06 s |
| A terrain of 512 by 512 metres: a frame in the editor | 12.1 ms |
| From F5 until it plays | 0.42 s |
| The three levels of `demo-editor` on the phone | 16.7 ms a picture (60 a second); 3 of 6 745 took over 20 ms |

What costs most on a phone: many lights with shadows, much smoke in front of the camera, dense grass. The effect and
terrain tabs count along. Try each level on the phone early, not at the end.

## 14. A checklist for a level
1. The **Map** tab lists no problems and no warnings.
2. A spawn point `player`, and the goal can be reached: play it through once.
3. Stairs and doorways: try a way with *Window > Navigation*, if anyone but the player walks there.
4. The mesh is baked again after the last change to walls or ground.
5. Lights and effects looked at in the played game.
6. Played on the phone.
7. Saved with **Ctrl + Shift + S** (all files: a house is a map **and** a tile map) and committed.

## 15. When something goes wrong

| You see | Reason and remedy |
|---|---|
| A key does nothing | The mouse is over another panel, or the game has the keys: **Shift + F1** |
| New tiles are far away or huge in the picture | The view is still where it was: **Home** |
| The gate stays *Locked* with the key | `lock` and `key` need the same value, letter for letter |
| Nothing happens at an object | Its property is on another object, or has another name |
| Play map is grey, or lists problems | [Playing](editor/play.md#if-something-does-not-work) |
| The guard stands still | No spawn points `round`, or they are where nobody can walk |
| The house is dark | No environment in the **Map** tab, or no lamp |
| The game shows an error | The line in the Game panel names your code. Repair it, **Ctrl + R**, F5 |
| The phone is not in the list | [Playing on a phone](editor/play-on-device.md#if-something-does-not-work) |

Every page ends with such a table for its own part.

## 16. Known limits
- **Windows** is the only system the editor was run on.
- **FBX and OBJ need Blender** installed; other files do not.
- **Undo ends** when a file is closed.
- **Post effects** are not drawn on phones at the lower graphics levels; look at the level on the phone.
- **Bent shapes of shader graphs** keep the shadow and outline of the unbent model.
- **Most of the editor has been driven by scripts,** not by people. If a step here does not work as written, that is a
  fault of the editor or of this chapter: tell the developer of the engine.
