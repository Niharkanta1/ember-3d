# Greybox shapes

Plain boxes, walls with doors, stairs and ramps, to try a level's measures and ways before anything is modelled. They are
solid at once: no colliders to set, and guards find their way over them.

![A level of greybox shapes in the editor](img/greybox.png)

> Drawing shapes with the mouse comes next (I3-1258). For now they are written in the map's file, and the editor shows, moves,
> copies, groups and saves them like other objects.

## Try it
1. Open the project *Editor demo* and in it `map.greybox`.
2. Click the wall in the middle. The *Object* panel names its kind and measures.
3. Press **G**, **Z**, type `2` and press **Enter**: the wall moves by 2 m, with its door and window.
4. Press **F5** and walk through the door, up the stairs and onto the green plate.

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
