# The hierarchy and groups

The **Hierarchy** panel, on the left beside **Map**, lists everything in the open map as a tree.

![A crate dragged onto another one, and its parent in the Object panel](img/hierarchy-drag.png)

## Find and select
| Do | What happens |
|---|---|
| Click a line | Selects that object |
| **Ctrl + click** | Adds it or takes it away |
| **Shift + click** | Selects all lines from the last one clicked |
| Double click | Moves the camera to it; a group shows with all that is in it |
| Click the arrow | Shows or hides what is below |
| Click the empty space | Selects nothing |

The selection is the same as in the scene. When you click something there, the list opens its group and goes to it.

- **Base** at the top opens to the names in the level below the map. They are changed in Blender, not here.
- **Environment** names the light, sky and fog; choose or [edit it](environment.md) in the Map panel.
- A red line is an object the game cannot make. The Map panel says why.

**The filter** looks for each word in the name, the kind, the asset and the components: `crate` or `rigidbody`. Gray
lines only show where a found one belongs. To look in one place, put it before the word:

| Filter | Finds |
|---|---|
| `name:door` | Names with *door* |
| `kind:spawn` | Kinds: `prefab`, `model`, `spawn`, `group`, `marker` |
| `prefab:barrel`, `model:table` | Objects of that asset |
| `component:light` | Objects with such a component, from the prefab or the map |

## Make a group
1. Select the objects, in the scene or in the list.
2. Press **Ctrl + G**. A new group holds them; it stands in their middle, at the height of the lowest.
3. Type a name for it in the **Object** panel.

Move, turn or scale the group, and all in it goes along. The file changes by one line.

To use the same group in many places, make a [prefab](prefabs.md) of it.

## Parents
Any object can be the parent of others, not only a group.

| Key | Does |
|---|---|
| **Ctrl + G** | New group with the selected objects |
| **Ctrl + P** | The object selected **last** becomes the parent of the others |
| **Alt + P** | Takes the selected objects out of their parent |

Or drag lines in the list: **onto** a line to put them below it, **between** lines to change the order, onto the empty
space to take them out. Or press **Change** beside *parent* in the Object panel. **Nothing moves** when a parent
changes.

- With a parent, the numbers in the Object panel are relative to it.
- **Deleting** a parent deletes what is below it. To keep the children, first select them and press Alt + P.
- **Duplicate** (Shift + D) copies what is below, too.
- **Scale parents evenly** (the same on X, Y and Z). An object turned below an uneven scale would be skewed; the Map
  panel names it, and the map cannot be played until it is repaired.

## In the game
A parent only keeps order in the editor. The game gets every object at its place, without a parent, so nothing gets
slower.

Tick **attached** in the Object panel for something that must ride along when its parent moves in the game: a flag on
a raft, a lamp on a door. Do not attach things with a physics body of their own.

In code, `level.find("tent")` finds every object as before, and `level.children(camp, out)` gives those in a group.

## Copy between maps
1. Select objects and press **Ctrl + C**, or **Ctrl + X** to take them away here.
2. Go to the other map's tab, also of another project, and press **Ctrl + V**.

They come to the same place, with their groups and changed values. A name that is taken gets the next number. A copied
object whose parent was not copied has none in the new map. The clipboard holds the map's own JSON, so you can also
paste it into a text file, or into a message to someone else. The other game needs the same prefabs and models.

## In the file
```json
{ "version": 3, "objects": [
  { "name": "camp", "position": [10, 0, 4], "rotation": [30, 0, 0] },
  { "name": "tent", "parent": "camp", "prefab": "prefab.tent", "position": [2, 0, 0] } ] }
```
`"attached": true` is the tick. A map without parents keeps version 1 or 2, and old maps load as before.
