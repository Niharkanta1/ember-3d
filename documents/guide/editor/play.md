# Playing beside the scene

![A map in the Scene panel, and the same map played in the Game panel](img/play-side-by-side.png)

The game runs in a panel of its own, **Game**, and the **Scene** stays beside it. You can go on editing while it runs.
Both are separate copies of the project: what happens in the game does not change your map, and an error in the game
does not close the scene.

## Try a map
1. Open a map and change something. You need not save it.
2. Press **F5**, or **Play map** in the toolbar. The Game panel opens in the right half of the Scene and has the keys.
3. Play. Press **F5** again, or **Stop**, when you have seen enough.

The map is played as you see it, saved or not; nothing is written to the file. What you change while the game runs, or
save, does not reach the running game: **Restart** plays the map as it is now.

| Button | Key | Does |
|---|---|---|
| **Play map**, **Stop** | **F5** | Plays the map, or stops |
| **Play game** | **Shift + F5** | Plays the whole game from its first scene, with your unsaved changes too |
| **Restart** | | The same again, with the files as they are now |
| **Pause** | **Pause** | Stops the game's time, or lets it go on |
| **Step** | **.** in the Game panel | One step of the simulation, 1/60 s, while paused |
| The slider | | 0.1 to 4 times the normal speed; right click: normal |
| *Game > Play from here* | | The player starts where the middle of the scene looks, for this run only |

*Play from here* needs a spawn point `player` in the map.

**Move the Game panel** like any other: beside the Scene, onto it as a tab, or out of the window's middle. It
opens there the next time.

## Which map F5 plays
Rest the mouse on **Play map**; the *Game* menu names the map too. It is the first of these that there is:
1. the map in front,
2. the map you used last,
3. the project's start map.

With *Game > Always play the start map* it is always the start map. The project remembers this.

## Who has the keys
The panel you clicked last has a coloured frame, and the keyboard: orange for the game, blue for the scene.
- **Shift + F1** gives the keys back to the scene, also when the game has caught the mouse.
- F5, Shift + F5, Pause, F3 and Ctrl + R work in both.
- The panels at the sides belong to the chosen one: **Hierarchy** and **Object** for the scene, **Entities** and
  **Inspector** for the game.

## Several scenes
The line above the picture says where the game is:

`YardScene (map.yard) < TitleScene`

The first is the scene that runs, with the maps it was made from; those behind it wait below it. When the game goes to
another scene, the line follows. The Scene panel stays on the file you edit.

**Edit this map** opens the map that is being played in a tab. A scene that was not made from a map has none, and the
button is grey.

## Look into the running game
![The values of an object of the running game, with the button that takes them into the map](img/play-inspector.png)

1. Click into the Game panel. **Entities** at the left lists what lives in the game now.
2. Click one. The **Inspector** shows its components; change values and watch what happens.
3. The values are gone when the game stops. To keep one component, press **Apply to the map** below it.

*Apply to the map* is there for objects that came from a map. It writes only what differs from the object's prefab, as
one step: **Ctrl + Z** in the scene takes it back. For *Transform* it takes the place where the object is now, which is
handy for things that have fallen into a good place.

## When the game fails
![The message of a failed game beside the scene that is still there](img/play-failed.png)

The run ends, and the Game panel shows the message and the line in your code. The scene, its undo steps and unsaved
changes are untouched. Repair the code, press **Ctrl + R** and play again; **Close** removes the panel.
A crash inside a native library still ends the whole editor; the next start offers what was not saved
([after a crash](saving.md)).

## Good to know
- **Saves** of played games go to `<project>/build/editor/saves`, never to your real ones.
- **Sound** comes only from the game that is played.
- The scene is drawn 15 times a second while only the game is used, and at full speed under the mouse.
- A second copy needs memory while it runs: about 10 MB, and 30 to 35 MB on the graphics card in
  the two projects measured.
- **On a phone or emulator:** the button **On device** beside Play ([its page](play-on-device.md)).

## If something does not work
| You see | Reason and remedy |
|---|---|
| Play map is grey, "no GameProject.mapScene" | The project's class has no `mapScene` ([Projects](projects.md#make-your-own-game-a-project)) |
| Play map is grey | The project has no map yet; *Play game* works |
| "map... has problems" and a list | Repair them; the **Map** panel lists them too |
| Play from here is grey | The map in front has no spawn point `player` |
| The game does not react to keys | Click into its panel: it needs the orange frame |
| G, R or S does nothing in the scene | The game has the keys: Shift + F1, or click the scene |
| A changed map is not in the game | It runs with the map as it was when it started: **Restart** |
