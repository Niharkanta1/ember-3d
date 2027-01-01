# F3-169 — Placing by collision, with snapping

- Status: Approved 2026-12-26 with the proposed answers; implemented 2026-12-26, see "Implementation notes"
- Phase: 7 (added after its gate, at the developer's request of 2026-12-26)
- Module / package: `ember-devtools` (editor package); no change to `ember-core`, games or files
- Depends on: F3-106 (dragging assets), F3-107 (scene view, transforms, corner snapping)
- Tasks: I3-1256
- Requirements: ED-030 to ED-034; they are in `EDITOR_REQUIREMENTS.md`, section 5.2

## Goal
Things that are placed or moved in a map stop at other things and lie against them exactly, instead of going into them.
A crate pushed at a wall stops at the wall; one dropped on a table stands on it; a row of shelves stands side by side
without a gap.

**Requirements**
| ID | Requirement | Priority |
|---|---|---|
| ED-030 | A thing that is placed or moved stops where it touches others, and slides along them | Must |
| ED-031 | It rests with its side, not its origin, on the floor, wall or ceiling under the pointer | Must |
| ED-032 | Near another thing it snaps flush to its sides, its edges and its middle, with lines that show to what | Must |
| ED-033 | Selected things are pushed along an axis until they touch | Should |
| ED-034 | Things that stand in each other are shown and listed | Should |

## What there is today
- **Grid steps, `V` for corner to corner, *Snap to surfaces*, *Lean on slopes*, `End`** (fall). They all look at a point:
  the *origin* goes to the surface. A model whose origin is in its middle sinks in to the half, and against a wall
  every model does.
- **Nothing knows that two things overlap.** `End` tries five rays below a thing, so a narrow post between them is missed.

## Scope
1. **Collide,** a switch in the toolbar and the *Scene* menu, key **C** over the scene. Off at first, remembered.
   It works for all four ways to place: **G** and the handles, **Shift + A**, dragging an asset in, **Shift + D**.
2. **Free movement:** the thing goes to the surface under the pointer and rests on it with the side that faces it: on a
   floor with its underside, on a wall with its side, below a ceiling with its top. If it would stand in something else
   there, it is pushed out along the shortest way that fits, at most its own size far. If nothing fits, it is drawn red
   at the last place that did, and stays there.
3. **Along an axis or a plane** (G then X, Y, Z, or a handle): it moves until it touches, and with a plane slides along
   what it touches. **It does not jump through:** if the pointer is beyond the wall, it waits at the wall. Hold **Alt**
   to go through.
4. **Snapping,** while *Collide* is on and the thing is within 0.25 m of another (the distance can be set in the bar):
   - *flush:* its side goes to the other's side, without a gap;
   - *in line:* front with front, top with top, middle with middle;
   - *on steps:* along a surface, the grid's steps still count when **Snap** is on, and touching wins over a step.

   A thin line shows what it is in line with. **V** goes on working and wins.
5. **Turn to the wall,** beside *Lean on slopes*: on a wall the thing turns so that its back (−Z) is against it: pictures,
   shelves, lamps.
6. **Push until it touches:** `G`, an axis, then **End**: on along this axis to the next thing. `End` alone falls, as
   today, but with the whole shape in place of five rays.
7. **Overlaps:** *Scene > Show overlaps* draws what stands in something else in red. *Check > Overlaps* lists the pairs
   deeper than 1 cm; a click selects them. They are notes, not problems: playing and saving go on.

**What counts as the shape of a thing,** in this order: the boxes and shapes of its physics body or collider; else the
box round its model. Several selected things, or a group, count as one shape of several boxes. **What it meets** is the
triangles that are seen: models, the base level, tiles, terrain, and the greybox of F3-170.

## Non-goals
- Exact contact of round or bent shapes: a barrel or a rock moves as its box. Its triangles are still met exactly by others.
- Stopping while turning or scaling: overlaps are only shown then.
- Letting things fall and tumble with physics (question 3).
- Snapping of joints between modular parts by named sockets: tiles do that (F3-110).
- Prefab files: children are placed as today. It can follow.

## User-facing behaviour
1. In `map.yard` the developer drags `prefab.crate` in with *Collide* on. It stands on the ground under the pointer. Over
   the table it stands on the table; against the wall it lies against the wall.
2. They press Shift + D, X and pull. The copy stops 0 cm beside the first crate and a line shows that their fronts are level.
3. They pull further with Alt held: it goes through.
4. With a shelf selected: G, Z, End. It goes back until it touches the wall.
5. They type `G`, `X`, `2`: **a typed number is exact and does not stop at anything.** If the crate then stands in the
   wall, it is drawn red.

## API sketch
Nothing is public; all of it is the editor's own.
```java
/** The boxes a thing is made of, for contacts. */
record SolidShape(List<OrientedBoundingBox> boxes) {
    static SolidShape of(World world, IntArray entities, SurfacePick models);
    float reach(Vector3 direction);          // from its origin to its side that way: how it rests on a surface
}

/** What stands round a moving thing: triangles of the scene, sorted into cells. Made once when a move begins. */
final class Contacts {
    record Touch(float share, Vector3 normal, int entity) { }

    Contacts(World world, SurfacePick models, IntPredicate counts);
    /** How far of {@code way} the shape gets, 1 for all; null when nothing is met. */
    Touch sweep(SolidShape shape, Vector3 from, Vector3 way);
    /** Out of everything by the shortest way, or false when {@code furthest} is not enough. */
    boolean free(SolidShape shape, Vector3 at, float furthest);
    float depth(SolidShape shape, Vector3 at);        // 0 when nothing overlaps
}

/** Rest, slide, snap: from where the pointer wants a thing to where it goes. Knows no keys and no world. */
final class Placer {
    record Result(Vector3 at, Quaternion turn, List<Guide> guides, boolean fits) { }
    Result rest(SolidShape shape, SurfacePick.Hit under, Options options);
    Result move(SolidShape shape, Vector3 from, Vector3 wanted, Options options);
}
```
`SceneTools.Settings` gets `collide`, `turnToWall` and `snapDistance`. `MapEditor.drag` and `movePlacing`, the G
transform, the handles and `Editor.fall` ask `Placer`.

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** switch *Collide* on; every way to place obeys it.
- **Names:** *Collide*, *flush*, *in line*; the code says sweep and touch, as `Physics` does.
- **Units and conventions:** metres; Y up; a thing's back is −Z, as models look along +Z.
- **Per-frame calls:** `move` or `rest` once a frame while something is dragged; no garbage that grows with the scene.
- **Cost:** `Contacts` reads the triangles near the thing when a move begins, and more as it travels; one sweep looks only
  at the cells on its way.
- **Internal state:** `Contacts` lives as long as one move.
- **Misuse:** see "Error handling".

## Data model
Map files stay as they are: a position is a position. The three settings are kept in the user's `workspace.json`, with
the other scene settings.

## Dependencies
None new. **The editor's own maths, not Jolt:** `ember-devtools` may not use `ember-physics`; games with planar
collision have no bodies; and models without a collider have to stop things too. A box against a triangle is a small,
exact calculation (separating axes) that is tested without a window.

## Lifecycle/resource ownership
Triangles are read through `SurfacePick`, which has them already and drops them when an asset changes.

## Error handling
- **The thing stands in something at the start** (old maps are full of this): what it already overlaps does not hold it.
  It can leave, and from then on it counts.
- **A thing without a model or collider** (a marker, a light): moves as today.
- **Too much at once** (more than 200 boxes in the selection): the box round all of them, with a word in the status line.
- **A shape scaled to nothing, or turned inside out:** by its model's box; never an exception out of a drag.
- One drag stays one undo step; Esc puts everything back.

## Performance considerations
Desktop only. On the development PC, in a map of 5,000 objects:
- The start of a move: at most 50 ms. Each frame of it: at most 2 ms.
- A selection of 50 objects: at most 6 ms a frame.
- *Check > Overlaps* of the whole map: at most 1 s.
- A long pull (100 m in one frame) must not go through a wall of 1 cm.

## Worked example
A crate of 1 m with its origin in the middle, wall at x = 5, floor at y = 0. The pointer shows the floor at (4.8, 0, 2):
- today: the crate stands at (4.8, 0, 2), half in the floor and 0.3 m in the wall;
- with *Collide*: `rest` lifts it by `reach(down)` = 0.5; `free` pushes it 0.3 m back: **(4.5, 0.5, 2)**.

## Acceptance criteria
1. The worked example, for a floor, a wall, a ceiling and a slope, with origins in the base, the middle and outside the model.
2. In all four ways of placing, nothing ends deeper than 1 mm in anything, unless Alt was held or a number typed.
3. Two crates pushed together have less than 1 mm between them, also when both are turned by 30 degrees.
4. In line: a crate beside another one snaps to its front, back, top, bottom and middle, and the line shows it.
5. `G`, axis, `End` and `End` alone reach the next thing, also a narrow post.
6. Tiles, terrain, a base level and greybox shapes are met like objects.
7. With *Collide* off, everything is as it was: the scripted checks of today pass unchanged.
8. The budgets above hold.
9. `guide/editor/scene-view.md` has a section with a picture.

## Tests
- `ContactsTest`: a box against faces, edges and corners; turned boxes; long pulls through thin walls; starting inside; a
  thousand random cases against a slow, simple calculation.
- `PlacerTest`: the worked example, sliding in a corner, flush, in line, steps together with touching.
- `EditorChecks`, part `collide`: each way to place, by scripted mouse, in `demo-physics`; pictures; the budgets.

## Risks and open questions
1. **On or off at first?** *Proposed:* off, so that nobody's keys change under them; switched on with one key.
2. **Should a barrel count as a cylinder and a rock as its hull?** *Proposed:* boxes first. It covers buildings,
   furniture and crates; round shapes can follow if the boxes disturb.
3. **A physics drop?** "Let the selected things fall and tumble until they lie", for rubble and heaps. *Proposed:* not
   now; it needs Jolt in the scene view and is a task of its own.
4. **Alt to go through** is taken by some window managers on Linux. *Proposed:* accept it; the key can be changed.

## Implementation notes (2026-12-26)
**Built:** `TriangleTree` (the triangles of a model sorted by place), `Contacts` (where boxes meet them), `SolidShape` (the boxes
of a thing), `Placer` (resting, sliding, snapping, pushing, falling), `Overlaps`, `CollideSettings`; used by `SceneTools`, the
handles and *End* in `Editor`, and by placing and dragging in `MapEditor`. The guide's section is in `guide/editor/scene-view.md`.

**Measured** on the developer's PC, among 5,000 barrels
| What | Budget | Measured |
|---|---|---|
| A move begins | 50 ms | 2.7 ms |
| The worst of 200 frames of it | 2 ms | 0.7 ms |
| The same with 50 objects | 6 ms | 4.9 ms |
| All overlaps | 1 s | 156 ms |

The first version took 13 ms with 50 objects. Now each box reads only the triangles near itself, and a direction is given
up when one box alone does not get out.

**Criteria**
- 1, 3, 4: `PlacerTest`. 2, 5: editor check `collide`, with the mouse and keys: dragged in, Shift + A, Shift + D, G along an
  axis and freely, the red arrow, End. The narrow post is in `PlacerTest`.
- 6: the check sets a barrel on tiles and on a terrain. **A base level was not tried by itself;** its models are found the same way.
- 7: the default editor checks give the same as before (see "Tests"). `End` is the one thing that changed also with *Collide* off.
- 8: the table. 9: done.
- *Turn to the wall* and *Lean on slopes* with *Collide* were not tried in the editor itself; `PlacerTest` has the first, the second has no test.

**Deviations**
- The list of overlaps is in the *Map* panel while *Show overlaps* is on; there is no *Check* menu.
- Terrain does not count as an overlap: trees and rocks are sunk into it on purpose. Two objects are listed only when each
  one's box reaches into the other's triangles, so that a barrel's box alone says nothing.
- Lines and middles snap at 0.1 m, not at 0.25 m: at 0.25 m a crate would always be in line with something.
- A planar collider gives the width, the model the height, since most colliders keep their first height of 2 m. A
  collider that is a polygon, and a body made of a model's parts, count as the box round the model.
- With Shift + D along an axis, the copy comes out of the first at once and stands beside it.
- The switch is in the bar with the steps, not among the buttons above the scene, which already fill two rows.
- With several boxes, a thing is pushed out by the length of its largest one, not of all together.
- Several objects that fall together do not stop at each other, as before.

**Tests:** `ContactsTest` (9; among them 1,000 random cases against small steps), `PlacerTest` (11), three more in `SurfacePickTest`, more
in `WorkspaceTest`; `gradlew check assembleDebug` passes; editor checks `collide`, `assets` and `tiles` pass
(`gradlew :ember-editor:runChecks -Ppart=collide`). The default run fails only what is known on this PC: "5000 objects at 60 fps" (two checks) and
the start of `map.dock` of `demo-tps` in 3.13 to 3.17 s instead of 3 s.
