# F3-108 — Play mode

- Status: Approved 2026-12-22; **changed 2026-12-22 at the developer's request, the change awaits approval** (see
  "What changed" at the end)
- Phase: 7
- Module / package: `ember-editor`, `ember.assets` (internal), `ember-android` (one hook)
- Depends on: F3-103, F3-107, F3-125
- Tasks: I3-1160 (play beside the scene), I3-1162 (play on a device)
- Requirements: ED-100 to 109, ED-272, EQ-04

## Goal
From an idea to trying it in seconds, with the scene still in sight, on the computer or on a phone.

## Scope: play beside the scene (I3-1160)
- **Two windows:** *Scene* and *Game* are panels of their own. Both can be seen at once, side by side or as tabs, on any
  place of the layout. The Game panel opens when playing starts; the first time it takes the right half of the Scene.
- **Two copies of the project:** the scene has one engine, the played game another, with its own assets, world, sound
  and time. An exception in the played game ends only that copy. Editing goes on while the game runs.
- **Buttons and keys:** *Play map* (F5), *Play game* from its first scene (Shift + F5), *Pause* (Pause), *Step* (`.`
  while the Game panel has the keys), *Stop* (F5 again), and speed from 0.1 to 4 times.
- **What F5 plays:** the project's start map if *Always play the start map* is on, else the map of the tab in front,
  else the last map used, else the start map. The button's tooltip names it.
- **Unsaved maps are played as they are:** the played copy's assets have a layer over the files on disk, so nothing is
  written. A map saved while the game runs does not change the run; *Restart* plays it as it is now.
- **Several scenes:** the Game panel follows the game from scene to scene, while the Scene panel stays on its file. A
  line above the picture names the current scene and those below it on the stack, for example
  `YardScene (map.yard) < TitleScene`. *Edit this map* opens the played map in a tab; it is grey for a scene that was
  not made from a map file.
- **Keys and pointer** go to the panel clicked last, which has a coloured frame. Shift + F1 gives them back to the
  editor. A game that catches the mouse gets it only in its panel, and Shift + F1 frees it.
- **Looking in:** while the Game panel is chosen, the Hierarchy lists the living entities and the Inspector their
  components. Values can be changed; the frame reminds that they are not kept.
- **Copy back:** *Apply to the map* on one component of an entity that came from a map object, as an edit (ED-104).
- **Play from here:** the player's spawn point is moved to where the view looks, for this run only.
- **Sound** comes from the played game only. When it stops, the scene is silent.
- **F2 leaves the games** at the end of this task, once each point of guide chapter 04b works in the program.

## Scope: play on a device (I3-1162)
- **A button with a list** beside Play: every phone and running emulator that `adb devices` shows, with its name,
  Android version and state. The last one chosen is remembered for each project.
- **One click** saves the open files (it says so first, since the phone gets the files on disk), builds the debug app,
  installs it over the old one and starts it. Each step is shown, and can be cancelled.
- **Play map on device** starts the open map at once. `EmberAndroidLauncher` takes the map's ID from the start command,
  in debug builds only. Without a map scene the game starts from its beginning.
- **The device's log** of this app comes into the Log panel, marked with the device's name. *Stop on device* ends the
  app.
- **Never done by the editor:** uninstalling an app (its saves would be lost), starting or wiping an emulator, unlocking
  a phone, changing a phone's settings, downloading SDK parts.

## Non-goals
Changing Java code while playing (F3-102's reload ends the run), recording, playing backwards, release builds on the
device, changing values on the device, several played copies at once, several maps in one world.

## Design sketch
```java
final class PlaySession { void start(PlayRequest request); void pause(boolean on); void step(); void stop(); }
/** map is null for the whole game. */
record PlayRequest(String map, Map<String, byte[]> unsaved, Vector3 startAt) {}

final class Adb { List<Device> devices(); void install(Device d, Path apk);
    void start(Device d, String app, String map); }
record Device(String serial, String name, int api, State state) {}   // READY, NOT_ALLOWED, OFFLINE

// ember-android, called only in debug builds:
protected Scene mapScene(String map) { return null; }
```
- `GameHost` stands for one running copy already; the program holds two. Both use **one class loader**, since a native
  library such as Jolt's can be loaded by only one, and Java code must be the same in both.
- The scene copy starts in the editor's own scene; the game's first scene is not entered.
- In `ember.assets` an internal `AssetOverlay` answers reads by path before the disk; only the editor sets it.
- `adb` comes from `ANDROID_HOME` or `sdk.dir` of `local.properties`. Commands get their arguments as a list, not
  through a shell. The app's ID and file name are read from the build's `output-metadata.json`.
- **First step of I3-1160, before the panels:** a trial with Physics and Ember Shooter that runs two copies through ten
  rounds and measures memory, frame time and start. If natives or graphics state cannot be shared, the task stops and
  the developer decides. *Fallback:* one copy, and the Scene panel shows its last picture while the game runs.

## Errors
| What | What the user sees |
|---|---|
| An exception in the played game | The run ends with its message and line; Scene and files are untouched |
| A map with problems | It does not start and the problems are listed |
| No map scene in the project | Play map is grey and says which method is missing; Play game works |
| `adb` not found | The button is grey and names the two places looked at |
| A phone that does not allow this computer | "Allow USB debugging on the phone", and it goes on by itself |
| Android older than 10 (API 29) | The device is grey with the reason |
| The app was signed by another computer | The message, and that only the user can uninstall it, which loses its saves |
| The phone is unplugged | The step that failed; nothing is tried again by itself |

A crash inside a native library still ends the whole editor; recovery (F3-103) brings back unsaved work.

## Performance
- Playing within 3 s of the key and back within 1 s, for the largest map of any project.
- With both panels in view on the developer's computer: the played game at 60 frames a second in Ember Shooter. The
  Scene panel draws at full speed under the pointer and at 15 frames a second otherwise.
- Memory of the second copy is measured and written down for each game; it is given back after Stop.

## Acceptance criteria
1. Ten rounds of F5 for each game with a `mapScene`: view, selection and undo as before, no growing heap or GPU memory.
2. Scene and Game are seen at once; an object is moved and undone in the Scene while the game runs.
3. An unsaved crate is there while playing, and the file on disk is untouched.
4. Paused, one step moves the time by 1/60 s.
5. Keys typed in the Game panel never reach the Scene, and the other way round.
6. An exception thrown by the played game leaves the Scene, its undo steps and unsaved work.
7. From a title to a level and on: the line above the picture names each scene, and *Edit this map* opens the right map.
8. Changed `Health` of an enemy is gone after the run; with *Apply* it is in the map and can be undone.
9. Physics and Ember Shooter are installed and started on the developer's phone by one click; Physics also starts in the
   open map. Saves on the phone are still there afterwards.
10. The steps of chapter 04b all work in the program.

## Tests
`PlaySessionTest` (headless project), `AssetOverlayTest`, `ApplyBackTest`, `WhatToPlayTest`, `AdbTest` (device lists and
errors as recorded text, no phone needed), a scripted run over all games, and one run on the phone.

## Guide pages
`guide/editor/play.md` (playing, both windows, several scenes) and `guide/editor/play-on-device.md` (allowing the
computer on the phone, the list, each message), both with pictures; `workspace.md` updated.

## Risks and open questions
1. Two copies in one process: `Gdx.*` changes hands more often in each frame, and natives have state of their own. The
   trial above answers this first.
2. Graphics memory for two copies of a large game. Measured; the second copy exists only while playing.
3. The first build for Android takes long. Its lines are shown in the Build panel.

## What changed on 2026-12-22 (needs approval)
| Before | Now |
|---|---|
| The game takes the Scene's place | Both windows at once (ED-272 comes here from F3-123, now a Must) |
| The editor's scene waits while playing | A second copy runs, and the scene can be edited |
| The phone: "could" | A Must with its own task, I3-1162 |
| Nothing on several scenes | The scene line, *Edit this map*, the start map |
| Task after I3-1155 | Before I3-1152 |
