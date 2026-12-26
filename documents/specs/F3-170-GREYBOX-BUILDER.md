# F3-170 — The greybox builder

- Status: Approved 2026-12-26 with the proposed answers; I3-1257 to 1259 implemented 2026-12-26 (not reviewed by the developer
  yet), I3-1258 and I3-1259 not begun
- Phase: 7 (added after its gate, at the developer's request of 2026-12-26)
- Module / package: `ember-core` (new `ember.shapes`, `ember.scene3d`), `ember-devtools`, `ember-editor`; bridges in
  `ember-nav`; a page for it in the guide
- Depends on: F3-057 (map files), F3-062 (physics in levels), F3-104 (groups), F3-107 (scene view), F3-159 (joined
  models); F3-169 for snapping shapes to each other
- Tasks: I3-1257 (shapes in files and games), I3-1258 (drawing and changing shapes), I3-1259 (editing faces, replacing)
- Requirements: ED-290 to ED-299; they are in `EDITOR_REQUIREMENTS.md`, section 5.15

## Goal
A level can be blocked out in the editor in minutes, walked through at once, and given its final look later: rooms, walls
with doors, stairs, ramps, platforms, as Unity's ProBuilder does it. **Greyboxing** is this: the measures and the way through a
level are tried with plain shapes before anybody models anything.

## A decision this changes
`EDITOR_REQUIREMENTS.md`, section 3, puts modelling out of the editor: "The editor is for putting worlds together, not for
modelling", and guide chapter 04b says "shapes stay in Blender". **With the approval, both change to:** simple level
shapes (this spec) are made in the editor; characters, props, UVs by hand, rigging and animation stay in Blender. ADR3-014 gets an
amendment.

**What tiles do already:** the tile builder (F3-110) makes houses and dungeons on a grid of 2 m from finished pieces. The
greybox has no grid of its own, needs no pieces, and is for any size and angle. Both work in one map.

**Requirements**
| ID | Requirement | Priority |
|---|---|---|
| ED-290 | Boxes, ramps, stairs, cylinders, arches and prisms are drawn in the scene with the mouse, in metres | Must |
| ED-291 | A room is drawn in one go: floor, walls and, if wanted, ceiling | Must |
| ED-292 | Walls get openings for doors and windows, which move with the wall and can be moved in it | Must |
| ED-293 | A shape's measures can be changed later, by handles and by numbers | Must |
| ED-294 | Faces, edges and corners can be moved; faces are pulled out, inset, cut and deleted | Must |
| ED-295 | Shapes are solid for physics, planar collision and navmeshes without another step | Must |
| ED-296 | Faces have materials; greybox materials show metres | Must |
| ED-297 | Shapes are ordinary objects of the map: groups, components, copies, undo | Must |
| ED-298 | A shape is replaced by a model or prefab at its place, or written as glTF for Blender | Must |
| ED-299 | The player's measures are at hand: how high it steps and jumps, how wide it is | Should |

## Scope
### 1. Shapes in maps and games (I3-1257)
- **A shape is an object of the map** with the key `shape`, beside `prefab`, `model`, `spawn`. Everything maps do for objects works for it:
  name, pose, parent, groups, `set` for components, hiding, locking, copies between maps, undo, git (one line each).
- **Kinds with measures:** `box`, `ramp`, `stairs`, `cylinder`, `arch`, `prism` (an outline with a height) and `wall` (a box
  with openings).
- **`mesh`:** corners and faces, for what was edited freely.
- **In a game** `LevelLoader` makes a model of each shape and marks it as `fixed`, so the engine joins those that share a
  material (F3-159). A shape with a component that moves it, such as `PathMover`, is not joined.
- **Solid without a step:** boxes for `box`, `wall` and `stairs`, triangles for the others, through `LevelWord.applySolid` as
  tiles do. A shape that moves gets a hull. Planar games get the outline. `"collider": "none"` makes it air; **`"seen": false`** leaves an invisible
  wall.
- **Navmesh:** ground or wall by its slope, like a model.
- **Texture coordinates** are laid out in metres from the sides, so any material fits any size without stretching; a face can shift, turn
  and scale it.

### 2. Drawing and changing (I3-1258)
- **The panel *Greybox*** (*Window* menu) with the tools, the material and the measures. *Shift + A* lists the shapes too.
- **Draw a shape:** choose it, drag its base on any surface, let go, move for the height, click. Numbers can be typed for
  each: `4`, `Tab`, `6`, `Tab`, `3`. On a wall it is drawn out of the wall.
- **Room:** the same drag makes a floor and four walls as a group, with thickness and height from the panel.
- **Outline:** click the corners of a shape on the ground, close it, pull the height: a prism, or a room with walls along the outline.
- **Opening:** choose *Door* (1 x 2.1 m at first) or *Window* and click on a wall; drag it along the wall. A prefab can be named, which is
  placed in it.
- **Handles on every side** change a shape's measures; the opposite side stays. With **Snap** in steps, with *Collide* (F3-169) up to
  the next thing. Corners of walls that meet stay together when a room's wall is moved.
- **Measures are shown** at the shape while it is drawn or changed, always in metres.
- **Greybox materials,** built in: `ember.greybox.floor`, `.wall`, `.cover`, `.climb`, `.danger`, `.goal`, a colour each, with lines at 1 m and
  fine ones at 0.25 m. They cost no more than any other.

### 3. Editing faces, and what comes after (I3-1259)
- **Tab** opens the selected shape for editing, and closes it, as in the other builders. Inside: **1, 2, 3** choose corners,
  edges or faces, as in Blender; click, Shift + click and **B** select; **G, R, S** move, with everything they can do outside.
- **E** pulls faces out, **I** insets them, **K** cuts all round (loop cut), **X** deletes, **F** fills between edges, **M** merges corners,
  *Split*, *Flip*, *Smooth or flat* in the panel. **A shape with measures turns into a `mesh`** with the first such change; the editor says
  so once, and undo brings the measures back.
- **Material of a face:** drag a material from the asset browser onto it, Alt + drag for the whole shape.
- **Replace with...:** the selected shapes give way to a model or prefab: same place and turn, size fitted or kept, name and children kept.
- **Write as glTF:** the selection becomes `models/<name>.gltf` with its materials, to be worked on in Blender; the shapes are hidden and
  stay as the solid part, or are replaced by it.
- **What is left:** the Map panel says how many greybox shapes there are, and selects them.

## Non-goals
- Cutting shapes with each other (union, difference). It makes broken meshes in every tool that has it; openings, cuts and
  outlines cover what levels need.
- Bevels, subdivision surfaces, sculpting, UVs by hand, vertex colours, bones: Blender.
- Editing models that come from glTF. A greybox `mesh` is only made here.
- Making or changing shapes while playing. `ember.shapes` makes models from code, so a game can place them; that is all.
- Shapes inside prefab files, for now (question 4).

## User-facing behaviour
1. *New map* `arena`. In *Greybox* choose **Room**, drag 12 x 8 m, height 3. Press **F5**: the player stands in it.
2. **Door** on the north wall. **Stairs** from the floor to a **Box** of 1.5 m. F5: it can be climbed, and guards find the way.
3. The player's jump is 1.0 m, so a line 1.0 m above the ground shows while a box is pulled up. The gallery becomes 0.9 m.
4. Tab on a wall, 3, choose a face, I, E: an alcove.
5. Weeks later: the crates' boxes are selected, **Replace with...** `prefab.crate`. The room is written as glTF for Blender.

## API sketch
```java
package dev.ember3d.shapes;

/** A simple solid for levels: its measures or its faces. Never changes; every change gives a new one. */
@PublicApi public final class LevelShape {
    public static LevelShape box(float width, float height, float depth);
    public static LevelShape ramp(float width, float height, float depth);
    public static LevelShape stairs(float width, float height, float depth, int steps);
    public static LevelShape cylinder(float radius, float height, int sides);
    public static LevelShape arch(float width, float height, float depth, float thickness, int parts);
    public static LevelShape prism(float[] outline, float height);          // x, z pairs, no crossing
    public static LevelShape wall(float width, float height, float depth, List<Opening> openings);
    public static LevelShape read(JsonValue json, String where, List<String> problems);

    @PublicApi public record Opening(float x, float y, float width, float height, String prefab) { }

    public LevelShape withMaterial(String material);
    /** Makes the model under this ID, as {@link Assets#createModel} does; the caller unloads it. */
    public void createModel(Assets assets, String id);
    public SolidParts solids();
    public BoundingBox bounds(BoundingBox out);
}
```
Inside the editor: `ShapeMesh` (corners, faces and edges with the operations *extrude, inset, cut, fill, merge, delete*; no window, no GL),
`ShapeTool` (drawing), `ShapeEditor` (Tab), `GreyboxPanel`, `ShapeExport` (glTF).

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** maps load their shapes; a game calls nothing. From code: `LevelShape.box(4, 1, 2).createModel(assets, "model.step")`.
- **Names:** width, height and depth are along X, Y, Z. *Shape*, not *brush*, which is a painting tool here.
- **Units and conventions:** metres; **the origin is in the middle of the base**, as imports have it; faces counter-clockwise from outside.
- **Per-frame calls:** none in games.
- **Cost:** `createModel` and `solids` work through all faces; for loading, not for a frame.
- **Internal state:** never changes; arrays are copied in and out.
- **Misuse:** measures of 0 or below, an outline that crosses itself, an opening outside its wall: a problem that names the map, the object and the
  number, as all map files give.

## Data model
Map version **6**; maps of versions 1 to 5 read as before and are written as 6 only when they hold a shape.
```json
{ "name": "wall-north", "shape": { "kind": "wall", "size": [12, 3, 0.2], "material": "ember.greybox.wall",
    "openings": [ { "at": [2, 0], "size": [1, 2.1], "prefab": "prefab.door" } ] }, "position": [0, 0, -4] },
{ "name": "lift", "shape": { "kind": "box", "size": [2, 0.2, 2] }, "set": { "PathMover.speed": 1 }, "position": [3, 0, 0] },
{ "name": "rock", "shape": { "kind": "mesh", "points": [0,0,0, 2,0,0, 2,0,2, 0,0,2, 1,1.4,1],
    "faces": [[3,2,1,0], [0,1,4], [1,2,4], [2,3,4], [3,0,4]], "materials": ["ember.greybox.cover"], "of": [0,0,0,0,0] } }
```
An older engine says "unknown version 6" and does not load half a level. The Blender add-on, `map.schema` checks, room modules
(F3-059), hand-made places (F3-090) and `asset-tools` read the new key or refuse it with its name; each is looked at in I3-1257.

## Dependencies
None new. Triangles of outlines and faces: libGDX's `EarClippingTriangulator`. `ember.shapes` uses `ember.assets` and `ember.data`;
`ember.scene3d` uses it, as it uses `ember.tiles`. All of it is Android-safe (API 23).

## Lifecycle/resource ownership
The level owns the models of its shapes and unloads them when it is released, as with tiles. Shapes with the same measures and material share one model.
In the editor a changed shape gets a new model and the old one goes after the frame.

## Error handling
- A mesh with holes is allowed (a floor alone is one) and solid by its triangles; the panel says so. A face with crossing edges or less than 1 mm² is
  not made; the tool stays as it was.
- An operation that cannot be done says why in the status line and leaves no step.
- An opening's prefab that is gone: the opening stays, with a problem in the Map panel.
- A shape larger than 2 km or with more than 5,000 faces is refused with its name.

## Performance considerations
Low-poly tier, a greybox level of 500 shapes with 6 materials:
- On the phone: at most 60 draw calls in view and 1 ms of CPU a frame; loading at most 1 s.
- In the editor: a side dragged in a map of 5,000 objects shows within 16 ms; drawing likewise.
- `ShapeMesh` operations on 1,000 faces: at most 5 ms.
- Whether F3-159's joining works on `LOW_POLY` as needed is **measured first** in I3-1257, before the file format is fixed. If not, shapes are merged in
  cells at loading, as tiles are.

## Worked example
The arena of "User-facing behaviour" as a file is the map of the demo: `demo-editor` gets `map.greybox`, built by a script through the editor, with a room, a
door, stairs, a gallery, a lift and an alcove. It is walked through by a test and by a guard on the navmesh.

## Acceptance criteria
1. The arena is built with the mouse alone in under 5 minutes, and by the scripted check, saved, and played with F5.
2. It plays the same on the phone; walls stop shots and walkers; the guard climbs the stairs; the lift carries the player.
3. The same works in a game with planar collision and without physics.
4. Every kind, with every measure at its least and largest, makes a closed mesh with its faces outward.
5. 10,000 random operations on random shapes leave no broken mesh: every edge has at most two faces, no face without area, and undo brings back the
   same bytes.
6. A shape changed by its handles keeps the opposite side in place, to 1 mm.
7. Replacing and writing as glTF keep place, turn and size; Blender 5.3.1 opens the file, and it comes back through the import.
8. Maps of versions 1 to 5 load and save as before, byte for byte.
9. The budgets above hold on the development PC and the developer's phone.
10. The guide has a page `editor/greybox.md` with pictures; chapter 04b, `scene-view.md` and `assets.md` point to it.

## Tests
- `LevelShapeTest`: each kind's mesh, solids and texture coordinates; reading, problems; a golden file for desktop and phone.
- `MapFileTest`, `LevelLoaderTest`: version 6, sharing and releasing models; `NavLevelInputShapesTest`.
- `ShapeMeshTest`: each operation, and criterion 5.
- `GreyboxPlayTest` in `demo-editor`: criterion 2 without a window.
- `EditorChecks`, part `greybox`: criterion 1 by scripted mouse, with pictures for the guide.
- By hand: the developer builds a room of their own before I3-1259 begins.

## Risks and open questions
1. **Shapes as objects of the map, or a file of their own as tiles have?** *Proposed:* objects. Parents, components, undo and git then work at
   once, and a lift is a shape with `PathMover`. The price is map version 6.
2. **How far should free editing go?** It is the largest and least certain part. *Proposed:* I3-1257 and I3-1258 first; they give a full greybox with
   measures. The developer tries them, and the list for I3-1259 is confirmed after that.
3. **`E`, `I`, `K`, `F`, `M`, 1 to 3** mean something else outside Tab. *Proposed:* accept it: tiles and terrain do the same, and these are Blender's keys.
   Blender's loop cut is Ctrl + R, which reloads the project here, so **K**.
4. **Shapes in prefabs** (a lift with its rails, a doorway used ten times)? *Proposed:* later; it changes the prefab format. *Write as glTF* covers it
   until then.
5. **Greybox in release builds:** *Proposed:* allowed, with a line in the log of a dev build that says how many are left.
6. **Which game proves it?** *Proposed:* a map in `demo-editor`, no new demo.

## Implementation notes

### I3-1257: shapes in maps and games (2026-12-26)
**Measured first** (question of "Performance considerations"): 500 boxes on `LOW_POLY`, PC, each with a model of its own.
F3-159's joining works there, so shapes are not merged by code of their own.

| | Draw calls, median / most |
|---|---|
| Not joined | 501 |
| Joined, six materials (a level of 60 m) | 79 / 96 |
| Joined, one shared material (60 m) | 29 / 33 |

**So the six greybox materials are one.** `ember.greybox` is built in, material and shader; `ember.greybox.floor` and the other
five are colours in the corners of the mesh. Six real materials would have missed the limit of 60.

**What there is**
- `ember.shapes`: `LevelShape` (public; from code or a file), `ShapeFaces`, `WallCells`. The origin is in the middle of the base;
  ramps and stairs rise towards -Z, as those of tiles do.
- Maps of version 6: the keys `shape` and `seen`; `"collider": "none"` makes air. The editor writes version 6 only for maps that have a
  shape; others keep theirs.
- `Assets.createModel(id, List<MeshData>)`: one mesh with a part for each material. `MeshData.material` names it.
- Equal shapes of a level share a model. The models go with the level, or with the scene.
- `Level.shape(entity)` and `Level.isAir(entity)`. The navmesh reads shapes without the word `nav`; `nav` still says otherwise.
- A moving body of boxes or triangles gets hulls, at most 64 (`RigidBody.shape BOXES` was only for static ones).
- The editor opens, shows, moves, copies and saves shapes, and names their kind and measures. Drawing them is I3-1258.
- `demo-editor` has `map.greybox`, written by hand for now; I3-1258 builds it through the editor.

**Phone** (RMX3461, release build, 500 different shapes on 60 x 60 m, the camera looking across; the same level without them
for comparison)

| | Limit | Measured |
|---|---|---|
| Draw calls, median / most | 60 | 8 / 17 |
| Loading the map | 1 s | 0.21 to 0.27 s, and 0.12 to 0.14 s for joining |
| CPU a frame for drawing them | 1 ms | about 0.9 ms (sampled) |
| CPU a frame in all, more than without them | - | about 1.6 ms |
| Frames over 20 ms | - | 2.2 % (without shapes 1.3 to 1.8 %) |

The rest of the 1.6 ms is mostly the fixed steps with 500 static bodies, which any 500 solid objects cost. A debug build is slower: 0.84 to
0.95 s for loading and 11 % of the frames over 20 ms.

**Deviations and decisions**
- **A lift** needs `"set": { "RigidBody.type": "KINEMATIC", "PathMover.by": [0, 3, 0] }`: `PathMover` moves only kinematic bodies.
- **A moving shape of triangles** (ramp, cylinder, arch, prism, mesh) is one hull, so the way through a moving arch is closed.
- **Planar colliders are simple:** an arch is two legs and a lintel, stairs and ramps are a box, a `mesh` is the outline round it.
- **What stands in an opening** is an object beside the wall, a child of it only when the wall can move. Its prefab keeps its own scale.
- **Shapes in hand-made places** (F3-090) are refused by name, as they are in prefabs (question 4).
- **The play test** is in two places: `GreyboxPlayTest` in `ember-physics` (walls, shots, stairs, ramp, lift) and
  `GreyboxWaysTest` in `demo-editor` (played to its goal upstairs; the guard's round).
- **A flat shot at a wall with openings** (planar collision) hits an entity below the wall, `solid n`, not the wall itself.
- **The golden file** was compared on the PC only. The shapes use `StrictMath`, whose results do not depend on the machine.

**Tests** (2026-12-26): `gradlew check assembleDebug` without a failure, 3,524 tests; the editor checks `greybox`, `collide`, `tiles`,
`assets` and `terrain` all passed.

### I3-1258, drawing and changing shapes (2026-12-26)
**What there is:** `ShapeTool` (drawing, pure), `ShapeSides` (dots), `RoomCorners`, `LevelShapeLines`, `GreyboxSettings`, `Greybox` (the
panel). Settings are kept in the workspace file.

**Deviations and decisions**
- Drawing has a grid of its own (0.25 m), apart from the step for moving objects.
- A box that gets a door or window becomes a wall. Prisms have dots for their top and base only.
- What the player climbs and jumps is typed in the panel, not read from a prefab.
- The demo map stays written by hand; the editor check draws a room, a door, a window, stairs and a box of its own.
- The Object panel has *seen* and *solid* for shapes, which settles the unclear *none* of `collider`.

### I3-1259, editing faces, replacing, glTF (2026-12-26)
The developer asked to go on without waiting, so the list of operations was built as proposed, not confirmed first.

**What there is:** `ShapeMesh` (operations, pure), `ShapeEditor` (Tab), `ShapeFinish` (replace, glTF), `LevelShape.toMesh()`. New keys have a
context of their own, `Context.SHAPE`.

**Measured:** 10,000 random operations leave no broken mesh (at most two faces at an edge, none without area, readable by
the game). One operation on 1,588 faces takes 2.5 ms (limit 5 ms on 1,000).

**Deviations and decisions**
- Smooth and flat faces were left out: `LevelShape` has only flat ones.
- Faces that a move leaves bent fall into triangles, so they stay as they are seen.
- Operations that would leave a broken mesh are refused with the reason in the log.
- The glTF file has its data within it, and colours like the greybox materials; it has no pictures.

**Tests:** `ShapeToolTest`, `ShapeMeshTest`, `ShapeFinishTest`, `KeyTableTest`; the editor check `greybox` draws and edits with real mouse and
key events.

**Found by the full editor run (2026-12-26):** undoing with Ctrl + Z what placed the selected object, while the panel *Greybox* was seen, ended
the open project: for one frame the selection still named the object. `ShapeFinish.shapes` leaves such objects out. `ShapeFinishTest` and the
check `greybox` (which fails without the repair) do the same steps, also with the shape's faces open.
