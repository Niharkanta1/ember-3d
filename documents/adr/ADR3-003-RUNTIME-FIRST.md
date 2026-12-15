# ADR3-003: The runtime first, the visual editor in a later phase

- Status: Accepted (the developer's choice, 2026-11-29); amendment 1 accepted (the developer, 2026-11-30)
- Date: 2026-11-29

## Context
The developer wants a 3D editor. An editor needs a stable runtime: scene format, components, rendering and physics
APIs.

## Decision
- **Phases 0–8 build the engine, kits and demos.** In-game dev tools (ImGui, from Ember2D) give inspection and live
  tuning.
- **Phase 9 builds the visual editor:**
  - a desktop application on `ember-devtools`;
  - scene view, gizmos, hierarchy, inspector, asset browser, play mode;
  - its own SRS.
- **Until then,** levels are authored in Blender (glTF with custom properties) and data files.

## Alternatives
1. **The editor from the start:** slower to the first playable game, and its formats would change with the runtime.
2. **External tools only:** cheaper, but the developer wants an editor.

## Consequences
- **Editor-ready formats:** the scene format and component data (ADR3-006) are designed so the editor can write
  them later.

## Amendment 1: tools before the editor
- Status: Accepted (the developer, 2026-11-30). "Phase 9" in the decision above now means the last phase of the
  roadmap (Phase 11, ADR3-009).

### Context
The first game (ADR3-009) needs fast room and level authoring by Phase 3, long before a standalone editor would
exist. Blender already does modelling, placement, lighting and glTF export.

### Decision
- **A Blender add-on** (`tools/blender-addon`, Python, run inside the developer's Blender; no new library), built in
  Phase 3 with room modules (ADR3-006):
  - an "Ember" panel to pick a prefab, set a collider, mark triggers, spawn points and room sockets, and edit
    component fields;
  - field lists generated from the component registry (`ember.data`), so Blender, JSON prefabs and the game agree;
  - checks a scene and exports glTF in one click;
  - an optional live link: export on save, and the running dev build hot-reloads the level.
- **In-game editing grows in the dev tools** (`ember-devtools`, from I3-060): gizmos to move entities, live value
  changes, and saving changes back to prefab and level JSON. Each phase adds the panels it needs.
- **The editor phase** first turns the dev tools into a scene editor inside the running game. A standalone editor
  application is decided then, with its own SRS, only if the in-game editor is not enough.

### Consequences
- **Two authoring paths** write the same formats (glTF with `extras`, JSON); tests check that both load the same
  way.
- **The add-on is a tool,** never shipped with games; it is tested against sample scenes in `assets-src/`.

## Amendment 2 (2026-12-15)
The map and prefab editor, the first part of the in-game editor, is built in Phase 4b, before Phase 5. See ADR3-013.
