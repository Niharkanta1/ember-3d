# F3-107 — Scene view with Blender's keys, inspector, materials

- Status: Implemented 2026-12-22
- Phase: 7
- Module / package: `ember-editor`, `ember-core` (`ember.data`)
- Depends on: F3-105, F3-106
- Tasks: I3-1150
- Requirements: ED-020 to 029, 042, 043, 064

## Goal
Hands that know Blender are at home at once, and any value of any object is two clicks away.

## Scope
**Moving about and changing things**
- Blender's keys and mouse, the whole table of `EDITOR_REQUIREMENTS.md` 5.2; Phase 4b's keys go.
- **The transform tool:** G, R or S starts; the pointer moves; X, Y, Z (twice, or with Shift) limit it; digits, minus
  and point type a value; Ctrl snaps, Shift is finer; click or Enter takes it, right click or Esc drops it. A line shows
  "Move Y 1.50 m". Several objects turn and scale round their middle, or each round itself (key `.`).
- **Views without perspective** by numpad 1, 3, 7 with Ctrl for the other side; keys 1, 3, 7 of the top row as a setting
  for keyboards without a numpad.
- ImGuizmo's handles stay for the mouse, and can be hidden.

**Choosing**
- Picking by triangles (`Picking` gives the model; the editor tests its mesh), clicks again go to what lies behind; box
  selection takes what it touches.
- Hide and lock, kept in the editor's own file, not in the map.

**Placing**
- Snapping to the grid, to the surface under the pointer (with its slope if wanted), and corner to corner (hold V).
- A dropped or duplicated object can fall to the ground (key End).
- Overlays: colliders, bodies, navmesh, lights, triggers; a ruler; a figure 1.8 m tall.

**Inspector**
- Several objects: common components; fields that differ show "—"; a change sets all.
- **Help on fields:** `@FieldHelp(unit, min, max, text)` on a component's field, read by the registry and passed to the
  Blender add-on's schema too.
- Pickers for colours, assets with thumbnails, curves (F3-122) and angles.

**Materials**
- A panel for material files: shader, parameters by the shader's own list, textures, blend and culling, previewed on a
  ball, a cube or a chosen model; saved as `materials/*.material.json`.

## Non-goals
Vertex editing, UV editing, Blender's modifiers, several cursors.

## API sketch
```java
package dev.ember3d.data;
/** What the editor shows beside a component's field; no effect in the game. */
@PublicApi @Retention(RUNTIME) @Target(FIELD)
public @interface FieldHelp {
    String value() default "";
    String unit() default "";
    float min() default -Float.MAX_VALUE;
    float max() default Float.MAX_VALUE;
}
```

## API review
Optional everywhere; the range limits dragging, not what a file may hold. Read once at registration, so no reflection
while playing and no change to R8 rules (a missing annotation is no error).

## Performance
5 000 objects at 60 frames a second (EQ-01); a click answered within 50 ms; box selection of 5 000 within 100 ms.

## Acceptance criteria
1. Every row of the key table works as written (a scripted test for each).
2. G, Y, 1.5, Enter raises the selection by exactly 1.5 m, one undo step; Esc leaves no trace.
3. A click through a hollow arch picks what is behind it.
4. 50 selected crates get `Health.max` 30 in one step.
5. A barrel dragged onto a slope stands on it.
6. A material changed in the panel shows at once in the view, and the same in the game.

## Tests
`TransformToolTest` (pure maths: axes, planes, typing, snapping), `KeyTableTest`, `TrianglePickTest`, `BoxSelectTest`,
`MultiEditTest`, `FieldHelpTest`, `MaterialDocumentTest`.

## Risks and open questions
The axis for "up" is Ember's Y (`G`, `Y`), not Blender's Z. *Proposed:* as written in the requirements; one setting
could swap Y and Z in the keys later.

## Implementation notes (2026-12-22)
**Delivered:** in `ember-devtools` `TransformTool` (pure maths), `SceneTools` (the keys, the box, flying, the ruler),
`PoseChange`, `BoxSelect`, `SurfacePick` (all hits, corners), `MaterialDocument`, `MaterialEditor`, `ObjectMarks`, and
the inspector for several objects in `MapEditor` and `PrefabPanel`. In `ember-core` `@FieldHelp`,
`Renderer.setFlatView`, `Materials.preview` and `Materials.shaders`. The Blender add-on shows the help. Guide: `guide/editor/scene-view.md`,
`inspector.md`, `materials.md`; the other pages have the new keys.

**How it works**
- A tool gives one `PoseChange` a frame, computed from where the things were at first, so nothing adds up and Esc is
  exact. While it runs, no other command has the keys.
- A change to several objects is one function, applied to each with its own prefab's values as defaults.
- An unsaved material replaces the file's in the running game's library. It stays while its tab has changes.
- What is hidden and locked is in `marks.json` of the editor's own files, by project, map and name.

**Checked**
- Criterion 1: `KeyTableTest` for the keys; `runChecks` presses them in the running editor. The rows with the middle
  mouse and the wheel are tested as maths (`FlyCameraTest`), Ctrl and Shift while moving in `TransformToolTest`.
  2: `runChecks`. 3: `TrianglePickTest`. 4: `MultiEditTest`, and `runChecks` on 5 026 objects. 5: done in I3-1140.
  6: `runChecks` reads the changed value from the game's materials.
- 5 026 objects, all in view with their shapes, at 1600 x 900: 13.6 ms a frame, 14.9 ms with all of them selected. A
  click took 2.9 ms, a box 3.1 ms, a value set on all 59 ms.

**Deviations**
- `@FieldHelp` is in `dev.ember3d.core`, not `ember.data`, since components of every package carry it.
- The top-row 1, 3, 7, 5, 0 work beside the number pad at once; *Window > Keys* takes the place of a setting.
- Objects that differ show `--`: the editor's font has no long dash.
- No navmesh overlay: `ember-devtools` may not use `ember-nav`, and maps have no navmesh yet.
- Grid, shapes and axes have no key any more; they are in the toolbar and the *Scene* menu.
- Snapping is off at first and Ctrl turns it on, as in Blender. Duplicate is Shift + D only.
- Properties, name and parent are changed for one object at a time.
- New: *New material*, which the spec did not ask for, since materials could not be made in the editor otherwise.
- Angles are number fields in degrees; a round control was not made. Curves come with F3-122.

**Not checked:** by hand: the middle mouse, V for corners and snapping onto surfaces while moving; the keys in a game's
own dev build with F2.

**Fixed after delivery (2026-12-22):** opening the *Scene* menu before a map or prefab was open ended the editor: the
tick of *Ruler* asked for tools that are made with the first open file. No tick is worked out now while no file is
open, and `runChecks` asks every menu entry in every project before a file is opened.
