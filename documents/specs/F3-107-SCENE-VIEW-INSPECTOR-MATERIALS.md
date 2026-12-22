# F3-107 — Scene view with Blender's keys, inspector, materials

- Status: Approved 2026-12-22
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
