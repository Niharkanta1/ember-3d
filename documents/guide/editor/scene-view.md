# The scene view

Moving around in a map and putting things in place, with Blender's keys. They work while the mouse is over the scene.

![A table moved along the X axis: the line at the bottom shows how far](img/scene-move.png)

## Look around
| Do | What happens |
|---|---|
| **Middle mouse** | Turns the view round what you look at |
| **Shift + middle mouse** | Moves the view sideways |
| **Wheel**, or **Ctrl + middle mouse** | Nearer, farther |
| **Numpad 1**, **3**, **7** | From the front, the right, above; with **Ctrl** from the other side |
| **Numpad 5** | Perspective on or off |
| **Numpad 0** | From where the game's camera was |
| **Numpad .** or **F**, **Home** | Shows the selection, shows everything |
| **Right mouse + W A S D**, Q, E | Flies while you hold it; Shift is faster |
| **Shift + `** | Flies without holding: a click stays there, Esc goes back |

No number pad? **1**, **3**, **7**, **5** and **0** above the letters do the same.

## Choose
| Do | What happens |
|---|---|
| **Click** | Selects what is under the mouse, by its real shape: a click through an arch takes what is behind it |
| **Click again** at the same place | The next thing behind it |
| **Shift + click** | Adds it or takes it away |
| **B**, then drag | A box takes all it touches; Shift adds them, Ctrl takes them away |
| **A**, **Alt + A** | Everything, nothing |

## Move, turn, scale
1. Select something and press **G** (move), **R** (turn) or **S** (scale). It follows the mouse; you hold no button.
2. **Click** or press **Enter** to take it. **Right click** or **Esc** puts it back as it was.

In between:

| Key | What happens |
|---|---|
| **X**, **Y**, **Z** | Only along that axis; the same key again: the object's own axis |
| **Shift + X**, **Y**, **Z** | On the plane without that axis |
| A number, such as `1.5` or `-90` | Exactly that much: metres, degrees or times |
| **Ctrl**, held | In steps; or free, when **Snap** is on |
| **Shift**, held | Finer |
| **V**, held, while moving | Puts the nearest corner exactly on the corner under the mouse |

`G`, `Y`, `1.5`, `Enter` raises by exactly 1.5 m. **Up is Y**, not Z as in Blender. Each move is one undo step.

| Key | What happens |
|---|---|
| **Alt + G**, **Alt + R**, **Alt + S** | Takes back position, rotation or scale |
| **Shift + D** | A copy that follows the mouse; Esc leaves it where the first one is |
| **X** or **Delete** | Deletes |
| **.** | Several objects turn and scale each round itself, not round their middle |
| **End** | Lets it fall until any part of it touches something |
| **G**, **X**, then **End** | On along that axis to the next thing |

The arrows and rings on the object do the same with the mouse: **Move**, **Rotate** and **Scale** in the toolbar choose
them, *Scene > Handles* hides them.

## Add something
Press **Shift + A**, choose a prefab or model by its picture, and click where it goes. Esc ends it.

![The list of Shift + A](img/scene-add.png)

## Steps and surfaces
- The bar at the top of the scene has the steps: 0.5 m, 15 degrees and 0.1 at first. **T** hides it.
- **Snap** in the toolbar uses them always; without it, hold Ctrl.
- *Scene > Snap to surfaces*: snapping puts what you move with G onto the surface under the mouse. *Lean on slopes* also
  tilts it as the ground is.

## Place things against each other
Press **C** over the scene, or tick **Collide** in the bar at its top. From then on things stop where they touch others,
however you place them: with G, the arrows, Shift + A, Shift + D or by dragging them in from the asset browser.

![A crate pulled at a wall stops there, although the mouse is behind it](img/scene-collide.png)

1. Press **G** and point somewhere. On a floor the object stands, at a wall it lies against it, below a ceiling it hangs.
2. Press **X**, **Y** or **Z** as well: it goes along that axis and waits at the first thing in its way.
3. Hold **Alt** to go through. A typed number is exact too, and stops at nothing.

| You want | Do |
|---|---|
| A row without gaps | **Shift + D**, **X**, and pull a little: the copy comes to stand beside the first |
| Sides, tops or middles in line | Go near another object: they snap at 0.1 m, and a pink line shows to what |
| Snap from farther, or not at all | **near** in the bar: 0.25 m at first, 0 for never |
| Pictures and shelves with their back to the wall | *Scene > Turn to the wall* |
| To know what stands in something else | *Scene > Show overlaps*: red boxes, and a list in the *Map* panel; click a line to select both |

**Red** means that it stands in something, or that there is no room for it. What an object is as large as: its physics
body or collider, else the box round its model. So a barrel counts as a box. Nothing stops while you turn or scale.

## Hide and lock
| Do | What happens |
|---|---|
| **H**, **Shift + H**, **Alt + H** | Hides the selection, hides all others, shows everything |
| *Edit > Lock*, *Unlock all* | Clicks go past locked objects, and nothing moves them |
| **H** and **L** at the right end of a line in the Hierarchy | The same for that object |

This is only for you: the map's file does not change, and **the game still shows hidden objects**. The editor remembers
it for each map.

## See more
All in the *Scene* menu:

| Entry | Shows |
|---|---|
| **Shapes**, **Triggers** | Colliders and physics bodies, with or without triggers |
| **Lights** | How far lights reach |
| **Figure** | A person of 1.8 m where the mouse is; choose it again to remove it |
| **Ruler** | Click two points: the distance, and how much along each axis. V finds corners |
| **Grid** | Lines of 1 m |

Two or four views at once, looks without light or as wires (**Z**), and what a camera sees: [several views](views.md).

## If something does not work
| You see | Reason and remedy |
|---|---|
| A key does nothing | The mouse is not over the scene, or a text field has the keyboard |
| Something cannot be clicked | It is locked, hidden, or belongs to the base level: that is changed in Blender |
| G moves in jumps | **Snap** is on |
| An object is gone, but the game shows it | It is hidden: Alt + H |
| G jumps to the floor or a wall | **Collide** is on: C switches it off. X, Y or Z keeps it on a line |
| An object stops in the air | Its collider is larger than its model: *Scene > Shapes* shows it |
| A click with Shift + A puts nothing there | There is no room; the log says so |
| Everything looks flat | Perspective is off: Numpad 5 |

Every key can be changed in *Window > Keys* ([the workspace](workspace.md)).
