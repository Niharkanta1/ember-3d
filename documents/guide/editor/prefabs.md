# Prefabs with children

A prefab can hold more than one entity: a lamp with its post and its light, a car with four wheels. In a map it is one
object, and in the game it moves and disappears as one.

![A prefab with a barrel and a light as children](img/prefab-tree.png)

## Build one
1. Open a prefab, or press **New prefab** in the **Open** panel. The **Components** panel shows its entities as a tree;
   the first line is the prefab itself, its **root**.
2. Click the line the new part belongs to and press **Add child** for an empty entity, or **Add prefab** to put another
   prefab there.
3. Type its **name**, then press **Add component** for what it needs, such as `Model` or `PointLight`.
4. Put it in place with **G** (move), **R** (turn) and **S** (scale), or type the numbers. They are relative to its
   parent.
5. Save with **Ctrl + S**. Every map and running game with this prefab takes it over.

**Code** and **Uses** below a component's name lead to [its Java code](code.md).

| Do | What happens |
|---|---|
| Click a part, in the tree or in the scene | Selects it; its components show below the tree |
| **Shift + D**, or **Copy** | A copy beside it |
| **Delete** | Deletes it with all below it |
| Drag its line onto another line | That one becomes its parent; it stays where it is |

- **Gray lines** are inside another prefab. Their values can be changed for this prefab, but they can only be moved,
  renamed or deleted in their own.
- **The root has no place,** since whoever spawns the prefab gives it. Rotate and Scale work.
- **A part on a bone:** add the component `BoneAttachment` and choose the `bone`; the field offers those of the nearest
  `Model` above it. The part then follows the bone, a lantern in a hand with its light, say. Move and turn it with
  `offset` (metres) and `turn` (degrees): **G** and **R** have no effect, since the bone decides where it is.
- **Units for crowds:** tick `instanced` of the `Model` and add `BakedAnimator`; its `clip` offers the clips named under
  `"bake"` in the model's manifest entry, or all of the model's when none is. `tint` colours the parts whose material has `tinted` at 1.
- **Simpler models far away:** add `DetailLevels` and choose `middle` and `far`. The asset browser makes both: right
  click the model, **Make simpler models...** ([Assets](assets.md#simpler-models)). `blend` is how many seconds one takes
  to pass into the other.
- **What never moves,** such as a wall: tick `fixed` of the `Model`. The game then draws it together with its neighbours
  of the same material. Do not tick it for doors or crates that can be pushed. While a map is edited nothing is
  joined, so each object can be picked and moved. A model that you place straight in a map of a `SEMIREALISTIC` game
  is `fixed` from the start; untick it in the **Object** panel if the game moves it.
- **Names** must differ below the same parent, have no `/` or `.`, and not be the name of a component. Maps find a part
  by its names, `barrel/lamp`: after a rename, change the maps that override its values. They say so when they load.
- **Physics:** the body belongs on the root. A child may have a `RigidBody` only if it is `KINEMATIC` or a trigger.

## Make one from objects of a map
1. Select the objects. What is below them comes along.
2. Press **Make prefab...** in the **Object** panel (or **Edit > Make prefab...**), type a name and press Enter.

The file is written at once, and one object stands for the others, at the same places.

- **One object** that is no prefab becomes the root. **Several,** or one that is a prefab, become children of a new,
  empty root.
- Undo brings the objects back. The new prefab's file stays.
- Not possible: spawn points, and several objects of which one has a moving or solid physics body.
- *Properties for the game* of the parts below are lost; the log names them.

## Change one object only
Select the object in the map. If its prefab has children, the **Object** panel lists them; click one to see its
components. A value changed here belongs to this object only.

![An object whose prefab has children, in the Object panel](img/prefab-in-map.png)

| Button | Does |
|---|---|
| **Apply all** | Writes this object's changes into the prefab, for everything that uses it |
| **Take back all** | The object is as its prefab again |
| **Unpack** | Takes the prefab apart into objects of this map, with their places and values |

For **one** value, right click it: **Apply to prefab** or **Back to the prefab's value**.

- *Apply* saves the prefab's file at once. Undo writes the old one back, unless it was changed since. If the prefab is
  open in a tab with unsaved changes, save it first.
- *Unpack* goes one level: a prefab inside stays a prefab. The parts get the object as their parent, *attached*, so that
  they still move with it in the game.
- All of this is also in the **Edit** menu and the search (**F3**). They have no keys; give them some in
  [`keys.json`](workspace.md) if you use them often.

## A weapon as its holder sees it
A prefab with `ViewModel` is drawn before the player's eyes: a weapon, a lamp, a tool.

![A rifle in the prefab editor, seen through its sight](img/held-aimed.png)

1. Open the prefab, for example `prefab.held-rifle-dot`.
2. In **ViewModel**, press **Look from the hip**. The scene view shows what the player sees while walking.
3. Drag the dots: *hip* is where the weapon is held. With `ViewSight` there are more: *sight*, *post*, the *distance of
   the eye* and the *muzzle*.
4. Press **Look through the sight**. The sight has to be in the middle of the picture; drag its dot until it is.
5. Press **F5** for the feel: `weight`, `swayTurn`, `swayRoll` and `dip` say how it follows the view.

Moving the camera ends the look. A dot that was dragged is one step of undo, and the number is in the prefab's file.

## In the file
```json
{
 "version": 1,
 "components": {
  "Model": { "asset": "model.post" }
 },
 "children": [
  { "name": "lamp", "position": [0, 3, 0], "components": { "PointLight": { "range": 8 } } },
  { "name": "sign", "position": [0, 2, 0.1], "prefab": "prefab.sign", "set": { "Outline.width": 2 } }
 ]
}
```
A child has `components`, or a `prefab` with `set`. It can have `children` of its own. In a map, a path in front of
the key reaches a child: `"set": { "lamp.PointLight.range": 6 }`, or `"post/lamp.PointLight.range"` further down.

## In code
```java
int post = context.prefabs().spawn(world(), "prefab.post", 2f, 0f, 3f, Map.of("lamp.PointLight.range", 6f));
int lamp = context.prefabs().child(world(), post, "lamp");   // World.NONE when it was destroyed
```
Children are real children: `world.destroy(post)` destroys all, and `EntityPool` resets all. `EntitySpawned` comes once,
for the root. In a system, look children up in a later step, since they are added when the system has ended.
