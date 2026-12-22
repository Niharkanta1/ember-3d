# Projects: open, play and change a game in the editor

## Start
```powershell
.\gradlew.bat editor
```
The start page lists the games and the demos of the repository, the last opened first. Click one. To open one at once,
name its folder:
```powershell
.\gradlew.bat editor -Pgame=demo-physics
```
If the project's code has changed since it was last built, the editor builds it first; the **Build** panel shows
Gradle's words. Otherwise it opens in less than a second.

**A project opens in the Scene,** with the file you had in front last time, else its start map, else its first map. The
game itself does not run until you press **F2** or play a map with **F5**. A project without a map shows an empty scene:
choose something in the **Open** panel, or make a map with **New map** there.

![A map of demo-physics played in the Game panel](img/projects-playing.png)

## The window
| Panel | What it does |
|---|---|
| **Game** | The running game. Click into it to give it the keyboard; the mouse is the game's while it is over the picture |
| **Entities**, **Inspector** | What lives in the game's world, and its components with values you can change; nothing of it is saved |
| **Time** | Pause, single steps and slow motion |
| **Build** | What Gradle said last |
| **Log** | What the engine and the game say; assets, objects and files in it can be clicked |
| *Window* menu | More: frame times, events, assets, camera, lighting, shaders, animation, debug drawing |

How to arrange them, work with several files, search and change keys is in [The workspace](workspace.md).

## Keys
| Key | Does |
|---|---|
| **Ctrl + R** | Takes over changed Java code, or starts a stopped game again |
| **F2** | Opens the map and prefab editor over the game, and goes back to the game |
| **F5** | Plays the open map (while editing it) |
| **Ctrl + S** | Saves the open map or prefab |
| **F3** | Finds commands, objects and assets |

Everything about editing maps and prefabs is in [chapter 04b](../04b-map-and-prefab-editor.md). It works here as it does
in a game, with its panels docked at the sides.

![The same map being edited: its objects at the left, the handles in the middle](img/projects-editing.png)

## Change code while the editor is open
1. Change and save a Java file of the game in your IDE.
2. Press **Ctrl + R**. The old game goes on while Gradle builds.
3. The game starts again with the new code.

What stays: the open maps and prefabs with their changes and undo steps, the selection, and the camera. If you were
editing, the editor is open again. What does not stay: the state of the running game, and moves tried in a glTF level.

If the code does not compile, the game keeps its last classes and the Build panel shows the error.

Changed models, textures, maps, prefabs and shaders need no Ctrl + R: they are taken over when their file is saved, as
in a dev build. **Changes in the engine or a kit** (`ember-*`, `kits/`) need the editor closed and started again.

## When the game fails
An exception in the game ends the game, not the editor. The Game panel shows what happened and the line in your code:

![An error in a scene's update, with its line, and the map that is kept](img/projects-error.png)

Repair it and press Ctrl + R. The open map is kept with its undo steps, also when it was not saved. A crash inside a
native library still closes the editor; the next start offers what was not saved ([after a crash](saving.md)).

- **Quit** in a game's own menu does not close the editor. The game starts again with the map editor open over it.
- **Saves:** games run here save to `<project>/build/editor/saves`. The saves of your real games are never touched.
- **Closing** the window or the project asks first when a map or prefab has changes.

## A new game
*Project > New game...* asks for a folder, a title and a Java package, runs `newGame` and opens the result. The same
from the command line is in [chapter 04](../04-making-a-game.md).

## Make your own game a project
`newGame` writes both parts. An older game needs them once.

`project.json` in the game's folder:
```json
{
  "version": 1,
  "name": "My Game",
  "core": ":games:my-game:core",
  "project": "com.example.mygame.MyProject"
}
```
`"assets"` is only needed if they are not in `core/assets`; it is relative to the game's folder.
`"startMap": "map.yard"` names the map the project opens with; *Set as start map* in the
[Open panel](workspace.md#the-open-panel) writes it.

The class it names, in the game's core:
```java
public final class MyProject implements GameProject {

    @Override
    public EngineConfig config(boolean devMode) {
        return MyGame.config(devMode);
    }

    @Override
    public Scene mapScene(String map) {
        return new MapScene(map);     // plays a map with F5; leave it out if the game has no maps
    }

    @Override
    public float roomCell() {
        return 12f;                   // only with a generated world: the cell size of its rooms
    }
}
```
It needs a constructor without arguments. If a hand-made place's **Check** should count its objects, also answer
`service(PlaceSolids.class)`.

Games stay as they are: the class is not used in release or Android builds.

## If something does not work
| You see | Reason and remedy |
|---|---|
| A game is missing on the start page | It has no `project.json`. One with a mistake is named in red below the list |
| "There is no class ..." | `"project"` in `project.json` has another name than the class |
| "The build failed" | Read the Build panel; repair the code; Ctrl + R |
| "the game has no map ... (startMap)" in the log | The start map was renamed or deleted elsewhere. Right click another map in **Open** > *Set as start map* |
| F2 does nothing | The game is changing scenes or shows none; try again |
| "This game has no scene for maps" | Its project class has no `mapScene` |
| Keys do nothing in the game | Click into the Game panel |
