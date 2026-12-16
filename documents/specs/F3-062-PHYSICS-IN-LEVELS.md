# F3-062 — Physics in levels and maps

- Status: Implemented (I3-720, 2026-12-16); approved by the developer 2026-12-16
- Phase: 5
- Module / package: `ember-core` (`ember.scene3d`, `ember.data`, `ember.assets`), `ember-physics`, `ember-devtools`,
  `tools/blender-addon`, `demos/demo-physics`
- Depends on: F3-060, F3-061 (physics), F3-021 (levels), F3-057 (maps), F3-055 to F3-058 (editor), F3-037 (Blender
  add-on); F3-023's `collider` property as the model
- Tasks: I3-720

## Goal
A level made in Blender or in the map editor is solid without code: one word on a wall, a hill or a table gives it a
body that fits its mesh. The editor shows these bodies and changes them.

## Scope
Already there since F3-060: `RigidBody` in prefabs, and `RigidBody.field` values on level nodes and map objects. But
each size must be typed in, a node's own mesh cannot be the ground, and nothing shows the shapes. New:
- **`body`,** a word on a level node or a map object: `box`, `sphere`, `capsule`, `hull`, `hulls` or `mesh`. It adds a
  `RigidBody` that fits the mesh, as `collider` does for planar collision.
- **Meshes and hulls of one node** of a model, so each part of a level has its own body.
- **`HULLS`,** a new shape: one hull around each mesh node of a model, together one body. A table keeps the room under
  it. This answers F3-060's question 2.
- **Shapes in the debug drawing,** in the editor and in the running game (desktop dev builds).
- **The editor:** `body` on map objects; "Fit to model" for a prefab's `RigidBody`.
- **The Blender add-on:** `body` beside "Collision", checked before export.
- **Loading:** a call that makes a level's bodies at once, and a scene that stays sorted when rooms arrive one by one.
- **`demo-physics`:** a second scene with a level, a map over it and props, which opens and plays in the editor.

## Non-goals
- Planar colliders: `collider`, `Collider` and their drawing stay as they are. A node may have both words.
- Joints and paths for platforms (F3-063); the character (F3-064).
- Simulating inside the editor: its world has no systems. Play (F5) does it.
- Cutting a hollow mesh into hulls by itself: the parts are nodes made in Blender.
- Other parts than hulls in one body; different friction or layers for parts of one body.
- Height fields for generated land: `vertices` and `indices` do that today.
- Drawing shapes on Android, and drawing which bodies are awake.

## User-facing behaviour
**In Blender or any glTF file,** as custom properties of a node:
```text
Ground     body = mesh
Wall.001   body = box
Table      body = hull    RigidBody.type = DYNAMIC    RigidBody.density = 400
Cliff      body = mesh    hidden = true               (a simple mesh that is only for collision)
Doorway    body = box     hidden = true               RigidBody.trigger = true
```
**In a map:**
```json
{ "name": "table-1", "model": "model.table", "position": [2, 0, 1], "body": "hulls",
  "set": { "RigidBody.type": "DYNAMIC" } }
```
**In a prefab** the fields stay as they are; new are `"shape": "HULLS"` and `"node"`:
```json
"RigidBody": { "type": "DYNAMIC", "shape": "HULLS", "model": "model.table" }
```

| `body` | Shape | Fits |
|---|---|---|
| `box` | `BOX` | the mesh's bounds |
| `sphere` | `SPHERE` | the largest half of the bounds |
| `capsule` | `CAPSULE` along Y | the bounds' height and larger half width |
| `hull` | `HULL` | all points of the node, or of the whole model for a map object |
| `hulls` | `HULLS` | one hull for each mesh node of a map object's model; on a glTF node the same as `hull` |
| `mesh` | `MESH`, static only | the triangles |

- **A body made by `body` is static** unless `RigidBody.type` says otherwise. `RigidBody.field` values come after the
  word and win.
- **Without a mesh** (a marker, an empty node) `box`, `sphere` and `capsule` fit a cube of 1 m, as `collider` does. The
  others are a problem, named by the loader.
- **On a prefab node `body` is not used,** as `collider` is not: the prefab has its own `RigidBody`. A map says so as a
  problem.
- **A game without physics** has no `body`: a map names it as an unknown key; in glTF it is one of the game's own
  properties, as every key the engine does not know.
- **In the editor** "Shapes (C)" shows planar colliders and bodies: static ones grey, kinematic blue, dynamic green,
  triggers as today. An object whose body cannot be made says why in its panel.
- **"Fit to model"** in the prefab panel offers the same words and writes the fields they give.

## API sketch
```java
// Happy path, in a scene's enter(): nothing new but the last line, which is optional
Physics physics = new Physics(world(), context.assets(), context.events());
world().addSystem(new PhysicsSystem(world(), physics));
new LevelLoader(context.assets(), context.prefabs()).load(world(), "level.yard");
physics.makeBodies();                  // now, while loading, and not in the first step

// ember-physics
@PublicApi public final class Physics implements Disposable {
    /** Makes the bodies of all RigidBody components added since the last step. The next step would do it too. */
    public void makeBodies();
}
@PublicApi public final class RigidBody {
    public enum Shape { BOX, SPHERE, CAPSULE, HULL, HULLS, MESH }
    /** HULL and MESH: only this node of the model, in the node's own space; null takes the whole model. */
    public String node;
}

// ember.assets
@PublicApi public final class ModelGeometry {
    /** The meshes of one node, without its children, in the node's own space. */
    public static ModelGeometry read(Assets assets, String modelId, String node);
    /** One geometry for each node with a mesh, in the model's space. */
    public static List<ModelGeometry> readNodes(Assets assets, String modelId);
}

// ember.data: how a module outside the core adds a word and a drawing. PhysicsComponents calls both.
@PublicApi public final class ComponentRegistry {
    public ComponentRegistry registerLevelWord(LevelWord word);
    public <T> ComponentRegistry registerDrawing(Class<T> component, ComponentDrawing<T> drawing);
}
/** A property of level nodes and map objects that makes a component from the mesh, such as {@code body}. */
@PublicApi public interface LevelWord {
    String key();                                             // "body"
    List<String> values();                                    // "box", "sphere", ...
    /** Adds the component; returns null, or why it cannot. */
    String apply(World world, int entity, MeshRef mesh, String value);
}
/** The mesh of a node or object; model and bounds are null without one, node is null for a whole model. */
@PublicApi public record MeshRef(String model, String node, BoundingBox bounds) { }
/** Draws a component's outline in dev builds; returns null, or why there is nothing to draw. */
@PublicApi public interface ComponentDrawing<T> {
    String draw(World world, int entity, T component, Assets assets, DebugOverlay debug);
}
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** one word in the level, no code. `makeBodies` is optional.
- **Names:** `body` beside `collider`; the words are the names of `RigidBody.Shape` in lower case. `LevelWord` and
  `ComponentDrawing` are for engine modules and games with their own collision, not for everyday use.
- **Units and conventions:** metres, Y up; shapes are in the node's own space, and the entity's scale applies as before.
- **Per-frame calls:** none new in a game. The drawing runs each frame in dev builds and keeps what it read.
- **Cost:** `makeBodies`, `ModelGeometry.read` and `readNodes` take time with the size of the meshes, and say so.
- **Internal state:** geometry is copied, as today.
- **Misuse:** see "Error handling".

## Data model
- **glTF and maps:** `body` (text). The map's version stays 1: old maps have no such key, and a map with it is refused
  by older engines with "unknown key". `LevelNode.properties` contains it, as it does `collider`.
- **`RigidBody`** gains `node` and the shape `HULLS`.
- **Component schema:** a new part, `"levelWords": { "body": ["box", ...] }`, written when there are any. The Blender
  add-on reads it.

## How it works
- **The registry carries the words,** as every loader already has it through `PrefabLibrary`: the game's, the editor's
  and the one that builds generated rooms. So the core does not need to know physics, and no caller changes.
- **`collider` stays built in.** Moving it onto `LevelWord` would change code that works for no gain.
- **Order on a node:** component from the word, then the `Component.field` values, as with `collider`.
- **Shared shapes:** hulls and meshes of the same model, node and scale are one shape in the library, as today. A room
  module used ten times pays once.
- **Drawing from the component,** not from the library: the editor's world has no `Physics`. A static body that was
  moved without `refresh` is therefore drawn where it would be, not where it is.
  - Boxes, spheres and capsules are drawn directly.
  - Hulls need the library, whose shape gives its triangles back. Only edges between faces that differ are drawn.
  - Of a mesh only its border and its edges sharper than 15 degrees are drawn, the longest 4000 at most. The overlay
    holds 20 000 lines, and the ground of one level could fill it.
  - Lines are read once for each shape and dropped when assets are reloaded.
- **"Fit to model"** lets the word work on an entity with the prefab's model in a world of its own, and copies the
  fields it set (`shape`, sizes, `offset`, `model`) into the file, as one step of undo. Other fields stay.

**Tried before writing this** (2026-12-16, desktop; the trial code is removed):

| | Result |
|---|---|
| Making a mesh of 2048 / 10 082 / 100 352 triangles | 1.5 / 8 / 82 ms |
| Making a hull of 24 / 100 / 1000 points | 0.06 / 0.6 / 2.7 ms |
| A body of five hulls (a table) | works; volume and centre of mass are right |
| Triangles back from a shape | works: 60 for the table |
| One ray over 2000 static boxes, unsorted / sorted | 17 / 0.2 us |
| Sorting them | 0.25 ms |

**The last two are a gap in F3-060:** the scene is only sorted when 64 or more bodies arrive in one step. A world that
grows room by room, each smaller than that, stays unsorted. From now on static bodies are counted over steps, and the
scene is sorted when 64 have come since the last time.

## Dependencies
No new libraries. `ember.data` uses `ember.debug` and `ember.assets`, which rule 4 of `ARCHITECTURE.md` allows.
`ember-devtools` does not depend on `ember-physics`; it asks the registry.

## Lifecycle/resource ownership
- Bodies end with their entities; `Level.unload` needs nothing new.
- Shared shapes stay until the scene ends, so a streamed world keeps one of each kind it has seen.
- The drawing keeps plain numbers only. Shapes it makes for hulls are released at once.

## Error handling
Problems are collected by the loader with the node's or object's name, as today (strict: thrown together; otherwise
logged and left out):
- an unknown word: `body must be "box", "sphere", "capsule", "hull", "hulls" or "mesh" (was "cube")`;
- `hull`, `hulls` or `mesh` without a mesh;
- `mesh` with `RigidBody.type` `DYNAMIC` or `KINEMATIC`, or with `trigger`. Today this is found when the body is made,
  after loading; the loader cannot check fields it does not know, so it stays a logged error there. The editor shows it
  in the object's panel.

From `RigidBody` (logged once, as today): a `node` the model does not have or one without a mesh, naming the model's
nodes; `node` together with `HULLS` or without `model`; a model with more than 64 mesh nodes for `HULLS`. A flat node
among `HULLS` (no volume) refuses the body and names the node.

`registerLevelWord` refuses a key that is taken, one of the engine's own (`prefab`, `collider`, ...) or one with a dot.

## Performance considerations
On the phone, release build:
- a level with a ground of 10 000 triangles and 200 props: bodies made in at most 150 ms, while loading;
- a room of 40 bodies whose shapes are known, added while playing: at most 4 ms in the one step, sorting included;
- 100 rays over 2000 static bodies that came in groups of 40: at most 0.5 ms.

On desktop: drawing the shapes of 500 bodies at most 1 ms a frame. `LevelBodiesTest` and "Measure" check these.

## Worked example
`demo-physics` gets a second scene, "Yard", changed to with key L and a button:
- a **level** (`level.yard`, glTF): uneven ground as `mesh`, walls as `box`, a ramp as `hull`, a hidden doorway zone;
- a **map** over it (`maps/yard.map.json`): crates, barrels and three tables with `hulls` that crates lie under;
- throwing, the blast and the caption work as in the heap. F2 opens the map in the editor, F5 plays it.

The level is made by a script like the demo's other models, so it needs no Blender file. The Blender add-on is tried by
hand with its own sample.

## Acceptance criteria
1. Each word gives a body that fits: in a glTF level and in a map, for a turned and unevenly scaled node, rays from six
   sides meet it within 1 cm of the mesh (`sphere` and `capsule`: of the shape in the table).
2. `mesh` on a glTF node takes that node only, not its children or neighbours. A ball rolls over the ground of the level
   and does not fall through where two triangles meet.
3. `RigidBody.field` values win over the word. `trigger` on a hidden node makes a zone there.
4. A `HULLS` table stands, has the mass of its parts, tips over when pushed at the edge, and a ball rolls under it.
5. A placed and turned room (`RoomModules`) has its bodies where its meshes are.
6. Every problem under "Error handling" gives its message with the name of the node, object or entity.
7. A game without physics loads every level as before. `collider` and planar collision are unchanged: their tests pass
   untouched.
8. `makeBodies` makes all waiting bodies; a query straight after finds them.
9. Bodies added in groups of 40 are sorted: a ray over 2000 of them costs less than 2 us on desktop.
10. The editor shows the shapes of a prefab and a map, in step with moving, turning, scaling and undo. `body` can be set
    and cleared there, and the saved file loads.
11. "Fit to model" writes the fields for each word; undo takes them back in one step.
12. Shapes are drawn in the running game too, and nothing of it is in a release build.
13. The Blender add-on sets `body`, refuses unknown words and exports it; its tests pass.
14. The demo's yard works on desktop and on the phone, and the budgets hold.
15. `gradlew build` passes; the Android API check too.

## Tests
- `ember-core`: `LevelWordTest` (a word made up for the test: order, problems, taken keys, maps and glTF: 3, 6, 7),
  `ModelGeometryTest` (one node, all nodes), `ComponentSchemaTest` (the new part).
- `ember-physics`: `LevelBodiesTest` (1, 2, 3, 5, 8), `HullsTest` (4), `SortingTest` (9), `BodyDrawingTest` (lines of
  each shape; limits for meshes); more in `LifecycleTest` (levels and `HULLS` do not grow the process).
- `ember-devtools`: `MapEditor` and `PrefabDocument` tests for `body` and "Fit to model" (10, 11), with a made-up word,
  as the module does not know physics.
- `tools/blender-addon`: `test_checks.py`, `test_properties.py` (13).
- By hand: 10, 12, 13 in Blender, 14.

## Risks/open questions
1. **`HULLS` as the only way to several shapes in one body.** **Proposed: yes.** It needs no list in the data, is made
   in Blender where the prop is made, and covers tables, shelves and arches. A list of boxes and capsules can come later
   if a prop needs it.
2. **The two small interfaces in the core** (`LevelWord`, `ComponentDrawing`). **Proposed: yes.** The other ways are to
   let every loader and the editor be told about physics, or to let the dev tools depend on it, which rule 8 and every
   game without physics speak against.
3. **No simulation in the editor.** **Proposed: yes;** Play is one key away. Letting props fall into place while editing
   would be pleasant, but it belongs to a task of its own.
4. **The time for large meshes on the phone** is not known; the table above is the desktop's. If the budget fails, the
   guide gets a limit for collision meshes and the advice to use a simpler hidden one.
5. **Mirrored nodes:** the loader reads a node's scale without its sign today, so a node mirrored in Blender is already
   placed wrongly. This task does not change that; the add-on's checks do not warn about it.

## Implementation notes (2026-12-16)
The three proposals under "Risks/open questions" are approved with the spec. All criteria are met. Screenshots:
`F3-062-yard.png` (the running demo with its bodies drawn: static grey, dynamic green, zones yellow) and
`F3-062-editor.png` (the table's five hulls in the map editor).

**Measured** ("Measure" in the yard; the desktop figures come from a dev build)

| | Desktop | Phone, release (3 runs) | Budget on the phone |
|---|---|---|---|
| Bodies of the yard and 200 props, first / again | 14 / 12 ms | 40 to 42 / 24 ms | 150 ms |
| 40 bodies of known shapes in one step, median / longest | 0.19 / 0.53 ms | 0.42 to 0.45 / 1.2 ms | 4 ms |
| 100 rays over 2000 static bodies in groups of 40 | 0.07 ms | 0.11 to 0.20 ms | 0.5 ms |
| A mesh of 100 352 triangles | 91 ms | 216 ms | |
| Drawing the shapes of 500 bodies | 0.53 ms a frame | | (1 ms on desktop) |

- **Question 4 is answered:** about 2 ms for each 1000 triangles on the phone. A ground of 10 000 is no concern while
  loading; one of 100 000 needs a loading screen or a simpler hidden mesh.
- **Sorting** is worth having: without it the ray over 2000 bodies in groups of 40 costs 16.6 us instead of 0.3 us.
- **No growth:** 400 levels with hulls and drawings left the process 3.0 MB larger, and a one-off run
  four times as long did not grow in step with the number of levels (`LifecycleTest`).

**Checked by running it**
- **The editor,** driven by a script on a copy of the demo's assets: the map's shapes shown; `body` of a table changed to
  `mesh` (the panel says in red why a moving body cannot have it), `none` and `hull`; undone with the button and Ctrl +
  Z; turned; saved; played with F5, where the table with one hull was pushed up by the crate under it. "Fit to model"
  made `prefab.barrel` a capsule, and one undo took it back.
- **Blender 5.3.1:** the add-on's tests and sample scenes (`blenderCheck`), and by hand a cube with `body = hull` and the
  trigger button, exported with the demo's schema. The exported file has the properties.
- **The demo** on desktop and on the phone: throwing, the blast, "Again" (which unloads and loads the level), changing
  between the scenes.

**Deviations**
- `ModelGeometry` also has a public field `node`, and a constructor with it.
- The shape making moved out of `PhysicsScene` into `internal.Shapes`, as the drawing needs it without a scene.
- A value that only the body itself can refuse (`mesh` on a moving body or a zone) is no level problem: the physics
  report it when the body is made, and the editor shows it in the Object panel.
- The classes for the drawing are in a release build, as they belong to `ember-physics`; only the dev tools call them.
- In the dev tools the option is named "Colliders and bodies", in the editor "Shapes (C)".
- The two scenes of the demo share a base class, `ThrowScene`; `HeapScene` was split for it.

**Known limits**
- `body = none` with `RigidBody` values left in `set` still makes a body, a box of one metre, as these values always
  did. The component's X in the Object panel removes them.
- Nobody has used the new parts of the editor by hand yet.
