# F3-057 — Map files

- Status: Implemented 2026-12-15 (approved by the developer the same day, with both suggestions of risk 4)
- Phase: 4b (ADR3-013)
- Module / package: `ember-core` (`ember.scene3d`); `tools/asset-tools`
- Depends on: ADR3-013, F3-021 (level loading), F3-003 (prefabs), F3-023 (colliders), F3-007 (asset tool)
- Task: I3-630

## Goal
A map is a JSON file that lists placed objects, on top of an optional glTF base made in Blender. `LevelLoader.load`
takes its ID like that of a glTF level and returns the same `Level`, with the same checks and messages. The map editor
(F3-058) will write these files; they can also be written by hand.

## Scope
- **The format,** version 1: a base, and objects with a name, a pose and one of: a prefab, a spawn point, a model, or
  nothing (a plain marker). Component values, a collider and the game's own properties can be added.
- **Loading** through the existing `LevelLoader.load`, with a placement, strict or not.
- **Checks:** everything a glTF node is checked for, and the mistakes hand-written JSON brings: unknown keys, a missing
  name, two kinds at once, a wrong number of values.
- **The asset tool** gives `maps/yard.map.json` the ID `map.yard`, type `json`.

## Non-goals
- The map editor, and opening maps in today's editor (F3-058). Its Open panel does not list maps yet.
- Maps as room modules for the generator (F3-059). `RoomModules` still reads glTF only.
- Parents and groups: each object has its own place in the map.
- Changing, hiding or removing things of the base, or a map as the base of another map.
- Converting existing levels. glTF levels and rooms keep working unchanged.
- Migrations. Version 1 is the only one; a later version brings them when it is needed.

## User-facing behaviour
1. Write `maps/yard.map.json` in the game's assets folder.
2. Run the asset tool, or add the manifest line by hand: `map.yard`, type `json`.
3. Load it as any level: `new LevelLoader(assets, prefabs).load(world(), "map.yard")`.
4. A mistake stops a strict loader with all problems at once, each with the map and the object's name.
5. In a dev run, saving the file reloads the asset. A scene that handles `onAssetReloaded` for its level ID, as
   `demo-empty` does, shows the change at once.

## API sketch
No new public type and no new method. `LevelLoader.load` accepts one more kind of asset; only its parameter's name and
the Javadoc change:

```java
/** A level is a glTF model asset (F3-021) or a map, a JSON asset (F3-057). */
public Level load(World world, String levelAssetId);
public Level load(World world, String levelAssetId, Matrix4 placement);
```

Inside the package:

```java
/** Reads a map's JSON into objects and collects problems. No entities, no GL. */
final class MapFile {
    static final int VERSION = 1;
    static MapFile read(String id, JsonValue root, List<String> problems);
    String base();                // null for none
    List<MapObject> objects();    // in file order
}
```

- **One path for both formats:** the part of `LevelLoader` that makes an entity from a node's pose and `Properties` is
  split off, and map objects go through it too. Overrides, colliders, names and `LevelNode` then cannot differ.
- **Which format it is:** the manifest type. `json` is a map; everything else goes the glTF way as today.

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** one call, the same as for a glTF level.
- **Names:** `position`, `rotation`, `scale`, `prefab`, `spawn`, `model`, `collider` as in prefabs and glTF
  properties. `set` holds `Component.field` values; `properties` holds the game's own keys.
- **Units and conventions:** Y up, metres, degrees as `[yaw, pitch, roll]`, as in prefab files.
- **Per-frame calls:** none. Loading allocates, as today.
- **Cost:** grows with the number of objects; `load` already says so.
- **Internal state:** the loaded JSON is read, never changed or handed out.
- **Misuse:** see "Error handling".

## Data model
```json
{
  "version": 1,
  "base": "level.yard",
  "objects": [
    { "name": "crate-1", "prefab": "prefab.crate", "position": [3, 0, -2], "rotation": [45, 0, 0],
      "set": { "Health.max": 30 } },
    { "name": "start", "spawn": "player", "position": [0, 0, 4] },
    { "name": "shelf", "model": "model.rack", "position": [-5, 0, 1], "scale": 0.3, "collider": "box" },
    { "name": "exit", "position": [0, 0, -8], "properties": { "trigger": "leave" } }
  ]
}
```

**The file**

| Key | Meaning |
|---|---|
| `version` | required, 1 |
| `base` | optional: the ID of a `model` asset, loaded first as a glTF level |
| `objects` | required, may be empty |

**An object**

| Key | Meaning |
|---|---|
| `name` | required, unique in the map and its base; `Level.find` uses it |
| `position` | `[x, y, z]`, default `[0, 0, 0]` |
| `rotation` | `[yaw, pitch, roll]`, default `[0, 0, 0]` |
| `scale` | `[x, y, z]` or one number for all three, above 0, default 1 |
| `prefab` | spawns this prefab; its own turn and scale are combined with the object's |
| `spawn` | a spawn point with this tag |
| `model` | draws this whole model |
| `collider` | `"box"` or `"circle"`, not with `prefab` |
| `set` | `Component.field` values: overrides of a prefab, or components to add and set |
| `properties` | the game's own keys, for its systems (`trigger`, `station`, ...) |

- **At most one** of `prefab`, `spawn` and `model`. An object with none is an entity with a `Transform` and what `set`,
  `collider` and `properties` give it. A lamp without a model is one with `"set": { "PointLight.range": 6 }`.
- **Entities:** the base's first, then the objects in file order. Each gets a `Transform`, a `LevelNode` and its name.
- **`LevelNode`** holds the map's ID as `level`, the object's name as `node`, and as `properties` the same flat text a
  glTF node with these properties would have: `prefab`, `spawn` and `collider`, the `set` values and the game's own
  keys. Game code that reads it, such as Ember Shooter's search for `prefab.heart`, works for both. Entities of the
  base keep the base's ID there, and `Level.asset()` is the map's ID.
- **Colliders** of a model object come from the box around all its meshes in its first pose, and follow F3-023's rules
  for scale. Without a model it is a box of 1 m, as for an empty glTF node.

## Dependencies
None new, no download.

## Lifecycle/resource ownership
- The map's JSON is an asset like a prefab and belongs to its manifest group. The base, the prefabs and their models
  must be loaded too, as for glTF levels. The loader loads no asset itself.
- Entities belong to the world. `Level.unload()` destroys the base's and the map's together.

## Error handling
- **Not a level:** an ID that is missing or not loaded, or is neither a model nor JSON, is an
  `IllegalArgumentException` with the ID, as today.
- **A file that is not a map** (no `objects` list, no `version`, or a version this engine does not know) is a
  `LevelException`, also when the loader is not strict, because there is nothing to load.
- **Problems with the base or an object** are collected. A strict loader removes what it made and throws them all in one
  `LevelException`; another logs them, keeps the rest and lists them in `Level.problems()`.

| Mistake | Message (after `map.yard, object "crate-1": `) |
|---|---|
| a typing mistake in a key | `unknown key "postion"`, with the known keys |
| two kinds | `has both "prefab" and "model"; use one` |
| a wrong pose | `"position" must be [x, y, z]` |
| scale 0 or less | `"scale" must be above 0` |
| a model that is not in the manifest or not loaded | `model "model.rak" is not in the asset manifest` |
| an unknown prefab, component or field, or a wrong value | the message glTF levels give |
| a prefab with a collider | `"collider" is not used with "prefab"; set Collider fields instead` |
| `set` without a component | `"max": write Component.field` |
| a property that has its own key | `"spawn" in "properties" belongs to the object itself` |
| the name exists | `another object has the same name`, or `the base has a node with this name` |

- **An object without a name** is named by its place: `map.yard, object 3: "name" is required`.
- **When an object is skipped:** without a usable name, pose or kind it is left out. A bad `set` value
  leaves out all of that object's `set` values, and a bad collider only the collider; a prefab with a bad `set` value is
  not spawned. All as for glTF levels.

## Performance considerations
- Loading a map of 200 prefab objects should take no more than 10% longer than a glTF level with the same 200 nodes,
  measured on desktop.
- Nothing runs after loading. glTF levels take the same path as before, plus one look at the manifest type.

## Worked example
```java
Level level = new LevelLoader(context.assets(), context.prefabs()).load(world(), "map.yard");
int start = level.spawnPoints("player", new IntArray()).first();
int crate = level.find("crate-1");
assertThat(world().get(crate, Health.class).max).isEqualTo(30);
```

## Acceptance criteria
1. A map and a glTF level with the same objects (a prefab with an override, a spawn point, a marker with its own
   properties) create the same entities: components, pose, name and `LevelNode.properties` (compared as JSON).
2. A map with a base has the base's entities and its own. `find`, `spawnPoints`, `unload` and a placement work across
   both.
3. Model objects draw the whole model, with a collider around it, also when turned or scaled.
4. Every mistake in the table above is reported with the map's ID and the object's name. A strict loader leaves the
   world as it was; a loader that is not strict loads the rest.
5. All existing glTF level and room tests pass unchanged.
6. The asset tool gives `maps/yard.map.json` the ID `map.yard`, type `json`, group `global`. A Tiled `maps/*.tmx` stays
   as it is.
7. The Android build works, and release builds can load maps.

## Tests
- **Headless, `ember-core`:** `MapFileTest` (defaults, one number as scale, each mistake, versions, unknown keys) and
  `MapLevelTest` (criteria 1 to 4 on a small test map next to `level-test.gltf`). `LevelLoaderTest`, `RoomModuleTest`
  and `RoomModulesTest` stay as they are.
- **Headless, `asset-tools`:** one case in `AssetToolsTest`.
- **By running it on desktop:** a map of Ember Shooter's prefabs on one of its rooms, on a copy of the assets folder,
  with a screenshot and the load time.
- **Commands:** `gradlew -q check`, `gradlew -q :games:ember-shooter:android:assembleDebug`,
  `gradlew -q verifyReleaseClasspath`.

## Risks/open questions
1. **Splitting `LevelLoader`** touches code every game uses. The existing tests must pass without a change.
2. **A new export of the base can bring a name the map already uses.** The map then fails in dev runs with a clear
   message; renaming one of the two fixes it.
3. **Prefab migrations do not reach maps:** when a game renames a component's field, `set` values in maps must be
   changed by hand. The loader names each one. Levels from Blender have this today.
4. **Decided by the developer (2026-12-15):**
   - A map cannot change, hide or remove what is in its base. A crate that should differ per map belongs in the map,
     and the base holds floor, walls and lights.
   - Unknown keys in an object are errors, and the game's own keys go under `properties`. That catches typing mistakes,
     but is stricter than glTF levels, where any key is allowed.

## Implementation notes (2026-12-15)
All the acceptance criteria are met, except that no release build was run with a map (risk 1). Screenshot:
`F3-057-map.png`, a map on Ember Shooter's yard room.

**Checked**
- **Tests:** `MapFileTest` (6) and `MapLevelTest` (9) are new. `LevelLoaderTest` and the room tests pass unchanged.
- **In Ember Shooter's dev build,** with a throwaway scene outside the repository and a copy of the assets folder:
  - the real asset tool gave `maps/yard.map.json` the ID `map.yard`, type `json`;
  - the map's 14 objects appeared on the room's 38 entities: turned, tilted and scaled prefabs, a model, a lamp;
  - a changed scale showed after saving the file, without a restart;
  - a file saved with three mistakes gave all three, each with its object's name.
- **Loading time** for 200 crates with one override each, median of 200 loads after 300 to warm up: map 0.565 ms, glTF
  0.527 ms, 7% longer (goal: at most 10%). Measured in one run.

**Deviations**
- **`Component.field` keys under `properties` are a mistake too** (`belongs in "set"`), because they would do nothing.
- **An unknown key, or a wrong one in `properties`, is reported but does not leave the object out** when the loader is
  not strict.

**Risks**
1. **Maps in a release build were not run.** The Android build passes, and loading uses nothing from the dev tools.
2. **Saving a map with a mistake can end a dev run.** A scene that loads its level again in `onAssetReloaded` with a
   strict loader, as `demo-empty` does, gets the `LevelException` there, and nothing catches it. The throwaway scene
   above caught it itself. glTF levels do the same, but mistakes are likelier in files written by hand. Hot reload could
   log it and wait for the next save, as it does for a scene restart that fails; not changed here, because it is
   outside this spec.
   **Fixed with F3-058:** hot reload logs the mistake and restarts the scene, and tries again after the next save.
