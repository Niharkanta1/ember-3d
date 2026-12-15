# F3-058 — The map editor

- Status: Implemented (2026-12-16; built without a separate review, as the developer asked on 2026-12-16 to complete
  all the specs of the phase)
- Phase: 4b (ADR3-013)
- Module / package: `ember-devtools` (`devtools`, `devtools.internal.editor`); additions to `ember-core`
  (`ember.scene3d`, `ember.app`); `games/ember-shooter`
- Depends on: F3-055 (editor base), F3-056 (prefab editor), F3-057 (map files)
- Task: I3-640

## Goal
Make a map in the running game: choose a base, place prefabs, models, spawn points and markers, change them one or
several at a time with undo, save the map file, and play it with one click.

## Scope
- **Open and new:** the Open panel lists maps. "New map" takes a name and an optional base. Nothing is written until
  Save.
- **The base** is shown, but cannot be selected or changed. It can be exchanged, or taken away, with undo.
- **Place panel:** a filtered list of prefabs and models, and buttons for a spawn point and a marker. After a click on
  one, the object follows the mouse over a level plane (height 0, changeable) in the move step; each left click puts
  one down; Esc, or choosing an object in the list, stops.
- **Select:** a click selects one object; Shift + click adds or removes one; Ctrl + A selects all. The Map panel lists
  every object and selects in the same way.
- **Several at once:** move and rotate turn the group around the last selected object; scale changes each in place.
  Ctrl + D duplicates and Del deletes the selection.
- **Object panel** for the last selected object: name, kind and asset, position, rotation, scale, collider, overrides,
  and the game's own properties.
  - **Overrides** show the prefab's components as the prefab editor does: what the map sets is bright, the prefab's own
    values are greyed; "Reset to default" goes back to the prefab's value.
  - **Models, spawn points and markers** can be given components.
- **Problems:** the whole map is checked by the game's own `LevelLoader` after each change, and the list is shown.
- **Save** (Ctrl + S): writes the map file, and for a new map a manifest entry. The questions about unsaved changes and
  files changed on disk are those of F3-056.
- **Play** (F5 or the toolbar): saves, then starts the map in the game's own scene. F2 comes back to the same map, view
  and undo history.
- **Hot reload:** a scene that fails to take over a changed file no longer ends a dev run (F3-057, risk 2).

## Non-goals
- Room size, sockets and room checks (F3-059).
- Selecting with a rectangle, groups, parents, layers, copying between maps.
- Placing on top of other things: objects go on the plane and are moved from there.
- Changing what is in the base, or converting glTF levels to maps.
- Renaming or deleting map files. Editing lists and objects in the game's own properties: they are shown and kept.
- Playing a map in games that do not offer a scene for it. Only Ember Shooter gets one here.
- A map scene with Ember Shooter's doors, keys, loot, stations, minimap or saves.

## User-facing behaviour
1. In an Ember Shooter dev run press F2, "New map", name `yard-fight`, base `room.yard`.
2. Pick `prefab.crate` in the Place panel and click five times in the yard. Esc.
3. Shift + click three of them, press E and turn the group by 45°. Ctrl + D, W, move the copies away.
4. Select one crate and set `Health.max` to 30 in the Object panel.
5. Place a spawn point with the tag `player`, and `prefab.spawner`.
6. F5: the map is saved, the player stands at the spawn point, and the spawner's enemies attack. F2 goes back.

## API sketch
Games that want Play give the dev tools a scene. One new method in `DevTools`, one in `LevelLoader`:

```java
// DevTools: as wrap(game), and the editor's Play starts the scene that mapScene makes for a map's ID
public static ApplicationListener wrap(EmberGame game, Function<String, Scene> mapScene);

// LevelLoader: loads a map from data that is not an asset (yet), as PrefabLibrary.spawnData does for prefabs
public Level loadData(World world, String name, JsonValue map);
```

```java
// Ember Shooter's dev launcher
DesktopLauncher.launch(options, setup, game -> DevTools.wrap(game, ShooterGame::mapScene));
```

In `devtools.internal.editor`, all internal:

```java
/** The open map: base and objects as JSON, each object with a number that never changes. No ImGui, GL or files. */
final class MapDocument {
    record Item(int number, JsonValue json) { }
    record State(String base, List<Item> items) { }      // never changed; every edit makes a new one
    State state();
    JsonValue json();                                    // what Save writes
    String freeName(State state, String wanted);         // "crate-1", "crate-2", ...
    Edit edit(State before, State after, String label);
}

/** Keeps the editor's world equal to the document: only what changed is made again. */
final class MapView {
    void follow(MapDocument.State state);
    int entity(int number);
    int number(int entity);                              // -1 for the base and others
}

/** What is selected, placing, and the Map, Object and Place panels. The Editor keeps undo, saving and the handles. */
final class MapEditor { ... }

/** The layout of a map file. PrefabFiles writes it and its manifest line. */
final class MapFiles { static String text(JsonValue map); }
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** open, place, Ctrl + S, F5. A game adds one method reference for Play.
- **Names:** `loadData` beside `load`, as `spawnData` is beside `spawn`.
- **Units and conventions:** metres, degrees as `[yaw, pitch, roll]`, as in map files.
- **Per-frame calls:** none added to a running game.
- **Cost:** `loadData` is `load`; it grows with the number of objects.
- **Internal state:** `loadData` reads the given JSON and does not keep or change it.
- **Misuse:** null arguments throw, naming the argument. Without a map scene, Play is greyed out and says how to add
  one.

## Data model
- **Map file:** F3-057's format, version 1. Keys keep their order; new keys go in the order of F3-057's table.
  `position`, `rotation` and `scale` are left out at their defaults. Values that keep the prefab's own value are
  removed from `set`; an empty `set` or `properties` is removed.
- **Layout:** one object per line when it fits in 120 characters, otherwise `set` and `properties` go on lines of their
  own. Line endings are kept. The first save reflows a file laid out differently.
- **Numbers** of handles are rounded to 0.001.
- **New names** are the last part of the asset's ID and the first free number: `crate-1`. A duplicate of `crate-7` is
  `crate-8` when that is free.
- **New files** are `maps/<name>.map.json` with the ID `map.<name>`, type `json`, group `global`.

## Dependencies
None new, no download.

## Lifecycle/resource ownership
- The document lives while the map is open, and while it is played. The editor's entities belong to the editor's world
  and are made again from the document when the editor opens.
- **Play ends the waiting scene** and puts the map's scene in its place, as leaving to the title does; in Ember Shooter
  that saves the run. It cannot run on top: all scenes share one event bus, so the waiting run would hear the played
  map's events.
- F2 in the played map opens the editor on top of it as usual, with the map that is still open. F2 again goes on
  playing; F5 starts the map anew.

## Error handling
- **An object the loader cannot make** (unknown prefab, wrong field) is listed with the loader's message, drawn as a
  marker at its place, and can be selected and repaired or deleted. The map can still be saved, because a map under work
  may name things that come later; Play is off until the problems are gone.
- **A file that is not a map, or has mistakes the editor cannot keep** (an object without a name, two with one name, a
  wrong pose) does not open; the message lists them. Nothing is lost by a save that drops them.
- **A file changed on disk, a failed write, no assets folder:** as F3-056.
- **The base or a prefab was changed on disk:** the view is made again from the document; changes and undo stay.
- **The map's scene fails to start:** the engine's error handling applies; the map is saved before.
- **Play waits** until the game has taken over the saved file, at most 5 seconds; without hot reload it says so.
- **A scene throws in `onAssetReloaded`** in a dev run: the problem is logged and the scene restarts. If that fails too,
  it is tried again after the next save, which the engine already does for a failed restart.

## Performance considerations
- A drag moves the selected entities without making them again. Any other change makes only the changed objects again.
- A map of 200 objects on a base opens, and is checked after a change, in under 20 ms on desktop.

## Worked example
```java
MapDocument map = new MapDocument("map.yard", json);
history.run(map.edit(map.state(), map.state().with(crate), "Place crate-1"));
Level level = new LevelLoader(assets, prefabs).loadData(world, "map.yard", map.json());
assertThat(level.find("crate-1")).isNotEqualTo(World.NONE);
history.undo();
```

## Acceptance criteria
1. A new map with a base, prefabs, a model, a spawn point and a marker can be made, saved and opened again with the same
   entities. After a restart it still works.
2. Every change can be undone and redone; undoing everything gives the first JSON back.
3. Several objects can be selected, moved, turned, scaled, duplicated and deleted, each as one step.
4. An override of a prefab's value is saved in `set`, shown bright, and reset to the prefab's value.
5. Saving a map without a change gives a file that loads the same entities. Unknown kinds of values in `properties` are
   kept.
6. Saving changes only the map's file and, for a new one, one line of the manifest.
7. Mistakes are listed with the loader's messages, and the objects can be repaired.
8. Play starts the saved map in Ember Shooter, with the player at the `player` spawn point and working enemies. F2
   returns to the map with its undo history.
9. Saving a broken map while a scene uses it does not end a dev run; the next good save shows it.
10. Release and Android builds contain no editor (`verifyReleaseClasspath`), and the Android build works.

## Tests
- **Headless, `ember-core`:** `MapLevelTest` (`loadData` as `load`, data unchanged); `HotReloadTest` (a scene that throws
  is restarted, and again after a fix).
- **Headless, `ember-devtools`:** `MapDocumentTest` (place, pose, several, names, duplicate, delete, overrides, undo,
  layout, round trip), `MapViewTest` (only changed objects are made again, broken objects, prefab poses);
  `PrefabFilesTest` stays.
- **Headless, `games/ember-shooter`:** `MapSceneTest` if the game's test context can run it, else in the dev run.
- **By running it on desktop:** criteria 1, 3, 4, 8 and 9 on a copy of the assets folder, with screenshots and times.
- **Commands:** `gradlew -q check`, `gradlew -q :games:ember-shooter:android:assembleDebug`,
  `gradlew -q verifyReleaseClasspath`.

## Risks/open questions
1. **Ember Shooter's fight set-up is inside `RunScene`.** Its systems move to a class that both scenes use, so that they
   cannot drift apart; the run must behave as before.
2. **Picking uses boxes.** An object inside a large base mesh is found because the base is left out when picking.
3. **Decided here, for the developer to look at:** Play ends the waiting run (see "Lifecycle"), and a map with problems
   can be saved but not played.

## Implementation notes (2026-12-16)
All the acceptance criteria are met. Screenshots: `F3-058-map-editor.png` (two enemies being turned together) and
`F3-058-play.png` (the same map played).

**Checked**
- **Tests:** `MapDocumentTest` (9), `MapViewTest` (4) and `MapSceneTest` (2) are new, and one test each in
  `MapLevelTest` and `HotReloadTest`. `SliceTest` and the other run tests pass after the fight set-up moved.
- **In Ember Shooter's dev build,** driven by a script on a copy of the assets folder: a new map on `room.yard`;
  a spawn point, a marker, three enemies and a model placed; an enemy duplicated and dragged; two turned together; an
  override and a property; everything deleted and brought back with undo; a wrong prefab ID shown as a problem, saved
  and repaired; save and play; back with F2 to the same undo steps; the game restarted and the map played again.
- **On disk,** one line was added to the manifest and the line before it got a comma; no other file changed.
- **A map broken on disk while it was played** was logged and left an empty scene; the next good save started it again.
  A prefab changed on disk was shown in the open map, and the selection stayed.
- **Times** for 200 prefabs on `room.yard`: opening 4.3 ms the first time, 1.8 ms in the median of 60; checking 2.4 and
  1.4 ms (goal: 20 ms). Measured in one run.

**Deviations**
- **`PrefabFiles` writes the maps too** instead of a new `AssetFiles` class: the code was the same.
- **The dev tools' Objects and Inspector panels are hidden** while a map is open, as the Inspector is for a prefab. The
  Map and Object panels take their place.
- **Ember Shooter's `FightSystems`** holds the systems, the effects and what happens to dead enemies, for both scenes.
- **A played map starts the spawners that wait for a room's fight** at once, because it has no doors to walk through.
- **Adding a component writes its first field** with its default, since a map file can only name fields. A component
  without plain fields cannot be added to a map's object.

**Risks**
1. **Nobody has used it by hand yet.** The script moved a pointer and pressed keys; how it feels needs the developer.
2. **Saving while a broken map is the current scene:** F2 does not open the editor then, because no scene runs. Undo is
   kept, but the file has to be repaired in a text editor first.
3. **On a small window the Open and Place panels overlap** when they are first shown (1280 × 720). They can be moved,
   but their places are not remembered, as with all the dev tools' panels.
4. **Changed by F3-059:** `DevTools.wrap` takes `EditorOptions` with the map scene in it, not the scene function itself.
