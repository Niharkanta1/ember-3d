# Greybox shapes

Plain boxes, walls with doors, stairs and ramps, to try a level's measures and ways before anything is modelled. They are
solid at once: no colliders to set, and guards find their way over them.

![A level of greybox shapes in the editor](img/greybox.png)

## Try it
1. Open the project *Editor demo* and in it `map.greybox`.
2. Click the wall in the middle. The *Object* panel names its kind and measures.
3. Press **G**, **Z**, type `2` and press **Enter**: the wall moves by 2 m, with its door and window.
4. Press **F5** and walk through the door, up the stairs and onto the green plate.

## Drawing
Open the *Greybox* panel (menu *Window*), or press **Shift+A** in the scene and choose an entry with *(greybox)*.

![A room, stairs and a box drawn with the mouse](img/greybox-drawn.png)

1. Press *Room* and drag its floor from corner to corner. It gets a floor and four walls.
2. Press *Door* and click on a wall. *Window* does the same.
3. Press *Stairs*, drag their base, then type the height (`1.5`) and press **Enter**. Without typing, the mouse says the height;
   click to finish.
4. *Outline* and *Free room* go from click to click. A click on the first corner, or **Enter**, closes them; **Backspace** takes
   the last corner back.

| Key while drawing | Does |
|---|---|
| digits, **Tab** | A measure; Tab goes to the next one |
| **Ctrl** | Leaves the grid |
| **R** | Turns ramps and stairs by 90 degrees |
| **Esc** | Drops the shape, then puts the tool away |

A tool stays in the hand until Esc. The grid of the panel (0.25 m) is only for drawing.

## Changing measures
Drag the dots of a selected shape, or type numbers in the *Greybox* or *Object* panel. When a wall of a room moves, the walls and
the floor that meet it follow; *corners stay together* switches that off. Doors and windows have dots too.

The panel warns when a step is higher than the player climbs or jumps. Type what your player can do under *The player*.

## Editing corners, edges and faces
Select a shape and press **Tab**. Press Tab again when you are done.

![Insetting the top of a box](img/greybox-faces.png)

| Key | Does |
|---|---|
| **1**, **2**, **3** | Corners, edges, faces |
| click, **Shift**+click, **B**, **A** | Choose one, more, with a box, all |
| **G**, **R**, **S** | Move, turn, scale, as with objects |
| **E** | Pull faces out |
| **I** | A smaller face within each |
| **K** | Cut all round, across the edge under the mouse |
| **X** | Delete faces |
| **F** | Fill a hole whose corners or edges are chosen |
| **M** | Put corners together |

*Split off* and *Flip* are in the panel. After the first change the shape is a free mesh: its corners count, not its measures.
Undo brings the measures back.

Drag a material from the asset browser onto a face to paint it; with **Alt** the whole shape gets it.

## From greybox to the real thing
Select shapes and look at the end of the *Greybox* panel.
- **Replace with...** puts a model or prefab in their place. The name, the turn and the objects below stay. *fitted to its size*
  stretches it to the shape.
- **Write as glTF** makes `models/<name>.gltf` of the selected shapes, for working on it in Blender. The model comes into the map at
  once. *the shapes stay as the solid part* keeps them, unseen, for walking on.
- **Select n greybox shape(s)** finds those that are left.

## In the file
A shape is an object with the key `shape`. The map's version must be 6.

```json
{ "name": "step", "position": [4, 0, 6],
  "shape": { "kind": "box", "size": [2, 1, 0.6], "material": "ember.greybox.cover" } }
```

Sizes are width, height and depth in metres. A shape stands on its position, which is the middle of its base.

| Kind | What it needs |
|---|---|
| `box` | `size` |
| `ramp` | `size`; it rises to the back (-Z) |
| `stairs` | `size`, `steps`; they rise to the back too |
| `cylinder` | `radius`, `height`, `sides` |
| `arch` | `size`, `thickness`, `parts` (how round it is) |
| `prism` | `outline` (x and z of each corner), `height` |
| `wall` | `size`, `openings`: a list of `{ "at": [x, y], "size": [width, height], "prefab": "prefab.door" }` |
| `mesh` | `points`, `faces`, `materials`, `of` |

An opening's `at` is the middle of its lower edge, seen from the middle of the wall's base. `prefab` may be left out.

## Materials
Six are built in: `ember.greybox.floor`, `.wall`, `.cover`, `.climb`, `.danger` and `.goal`. The strong lines are 1 m apart, the fine
ones 0.25 m. Any material of the project works too, and its pictures keep their size on shapes of any size.

## Solid, air, unseen
| You want | Write beside `shape` |
|---|---|
| Solid ground or wall | nothing |
| Something to walk through | `"collider": "none"` |
| An unseen wall | `"seen": false` |
| Ground that guards avoid | `"nav": "block"` |
| A lift | `"set": { "RigidBody.type": "KINEMATIC", "PathMover.by": [0, 3, 0] }` |

## Good to know
- Prefabs and hand-made places cannot have shapes yet.
- An arch, ramp or cylinder that moves is solid all through, also in an arch's opening.
- In a dev build the log says how many greybox shapes a level still has.
