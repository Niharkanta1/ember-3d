# F3-105 — Prefabs with children

- Status: Implemented 2026-12-22
- Phase: 7
- Module / package: `ember-core` (`ember.data`), kits, `ember-editor`
- Depends on: F3-003, F3-056, F3-104
- Tasks: I3-1130
- Requirements: ED-044, 045, 046

## Goal
A lamp with its post and its light, a car with four wheels, a turret on its base: one prefab each.

## Scope
- **Children in the file:** each with a name, a pose relative to its parent, and either components or another prefab
  with overrides. Children may have children. Today's files are valid as they are.
- **Spawning:** `spawn` returns the root, as now. Children are real children in the world: they move with the root and
  are destroyed with it.
- **Overrides** reach a child by path: `"post/lamp.PointLight.range": 6`, in maps and in `spawn`.
- **Finding:** `PrefabLibrary.child(world, root, "post/lamp")`.
- **Pools** (`EntityPool`): a pooled entity is reset with its children. A child destroyed while playing is made again.
- **In the editor:** the prefab panel shows the tree; objects of a map become a prefab in place (*Make prefab*); an
  object's overrides are applied to the prefab or taken back, one by one or all; *Unpack* turns an object back into
  loose ones.
- **Physics:** a body belongs on the root. A child may have one only if it is `KINEMATIC` or a trigger; joints between
  parts stay as they are today.

## Non-goals
Variants of a prefab as a kind of their own (a prefab holding one prefab with overrides does it), scripts in prefabs.

## API sketch
```java
int spawn(World world, String prefab, float x, float y, float z);           // unchanged
int child(World world, int root, String path);                              // World.NONE if there is none
int prefabChildren(String prefab);                      // how many entities it makes besides the root
```
```json
{ "version": 1, "components": { "Model": { "asset": "model.post" } },
  "children": [ { "name": "lamp", "position": [0, 3, 0], "components": { "PointLight": { "range": 8 } } },
                { "name": "sign", "position": [0, 2, 0.1], "prefab": "prefab.sign" } ] }
```

## API review
- **Happy path:** nothing changes for one-entity prefabs. **Names:** child, root, path, as in Unity and Godot.
- **Per-frame calls:** spawning from a warm pool allocates nothing; `child` splits no strings (paths are looked up).
- **Misuse:** a prefab that contains itself, two children of one name, and an unknown path are errors that name the
  file and path.

## What else must follow
`EntitySpawned` once for each root, after its children; hot reload; footprints of props and `MeshObstacle`; breakable
props; saves that name placed objects (names stay the root's); the Blender add-on's list of prefabs; ragdolls and
attached models are not changed.

## Performance
Spawning a one-entity prefab: no slower than today, within 5%. A root with 5 children: at most six times one.

## Acceptance criteria
1. All present prefabs give the same entities as before (golden test).
2. A lamp prefab placed in a map, with its light's range overridden, shows and saves right.
3. A prefab three levels deep spawns, moves, pools and is destroyed as one.
4. *Make prefab* and *Unpack* are each one undo step and keep every world pose.
5. A game step that spawns and frees pooled prefabs with children makes no garbage.

## Tests
`PrefabChildrenTest`, `PrefabOverridePathTest`, `PrefabCycleTest`, `EntityPoolChildrenTest`, `PrefabGoldenTest`,
`MakePrefabEditTest`, an allocation test.

## Risks and open questions
1. The largest engine change of this phase. It lands before the builders use it, with every demo run once.
2. Physics bodies on children stay limited. *Proposed:* enough until vehicles (Phase 8).

## Implementation notes (2026-12-22)
**Delivered:** in `ember-core` `PrefabLibrary` (`child`, `prefabChildren`, paths in overrides), `PrefabParts` (on the
root; pools use it), `Transforms.attach`, `ComponentRegistry.registerChildRule`; the rule for bodies in
`ember-physics`; `EntityPool`. In `ember-devtools` `PrefabTree` (a prefab's data as a tree, and its changes),
`PrefabMaker` (make, unpack, apply), `FileEdit` (a step that also writes a file), and changes in the panels and
`Editor`. Guide: `guide/editor/prefabs.md`.

**How it works**
- A file is parsed once into a flat list of parts, parents first, with nested prefabs and their `set` worked in. All
  components are made and all overrides checked before the first entity exists, so a mistake leaves nothing half made.
- Inside a system, children and their links are queued with the other changes, so `child` finds them a step later.
- A pooled entity keeps its children alive without components while it is free. One that was destroyed is made again.
- A name is refused if it holds `/` or `.`, or is that of a component: so a path and a component are never confused.
- *Make prefab* writes the file, waits until the game has loaded it, and then changes the map in one step.
- `collider` and level words such as `body` become the components they make.

**Checked**
- Criterion 1: `PrefabGoldenTest`, and every game and demo opened in `runChecks`. 2: `PrefabOverridePathTest`,
  `PrefabTreeTest`, `MapViewTest`. 3: `PrefabChildrenTest`, `EntityPoolChildrenTest`. 4: `MakePrefabEditTest`.
  5: `EntityPoolChildrenTest`. Also `PrefabCycleTest`, `PrefabChildBodyTest`.
- `runChecks`: a table made a prefab, given children by hand, changed, applied, unpacked and undone in the real editor.
- **Spawn time** (three components each, median of 60 runs of 20 000, desktop): one entity 154 ns, 191 ns before this
  task. With five children 1 030 ns: 5.4 times what one entity took before.

**Deviations**
- Measured against today's faster single spawn, five children cost 7 times as much, not 6. The first version was
  slower for one entity too; building messages only when needed and arrays instead of maps made both quicker.
- `PrefabParts`, `Transforms.attach` and `registerChildRule` are not in the sketch.
- Footprints read the root's body only; that is where solid bodies are.
- *Properties for the game* of objects below the root are lost in *Make prefab*; the log names them.
- An override of a child's place stays with the object when changes are applied.
- The Blender add-on takes keys with a child's path without checking them; the game does.

**Not checked:** use by hand, on a phone, and dragging lines of the prefab's tree with the mouse. The add-on's own
tests need Blender.
