# ADR3-006: Levels and room modules from Blender; seeded, persistent worlds

- Status: Accepted (the developer, 2026-11-30; first proposed 2026-11-29)
- Date: 2026-11-30

## Context
Ember2D used Tiled for levels. 3D needs a scene format with meshes, transforms, lights and object markers. The first
game (ADR3-009) builds its world procedurally from hand-made rooms, and each save's world persists.

## Decision
### Authored content
- **Levels and room modules** are glTF 2.0 files, authored in Blender (with the add-on of ADR3-003, amendment 1).
- **Custom node properties** (glTF `extras`) mark game objects: `prefab`, `collider` (shape and height range),
  `trigger`, `spawn`, plus component fields in Ember2D's `Component.field` style.
- **Room modules** also mark `socket` nodes: door positions with a direction, a width and a tag (for example
  `door.small`). A room's footprint snaps to a grid cell size set per game.
- **Loading:** `ember.scene3d` creates the entities of a level or a room.
- **Prefabs, tuning, input, strings and dialogue** stay JSON and Ink.

### Generated worlds
- **Generator:** a seeded generator (`kit.procgen`, ADR3-007) places room modules on the grid and joins their
  sockets into a room graph (start, main path, branches, locked doors, special rooms) from rules in JSON.
- **Determinism:** the same seed and the same generator version always give the same world. Randomness comes only
  from libGDX's `RandomXS128`, seeded per sector from the world seed and the sector's coordinates. No clock, hash
  order or floating-point drift decides the layout.
- **Sectors:** the world is split into sectors, generated when first approached, so it can grow without long loads.
- **Persistence:** a save stores the world seed, the generator version, and only what changed in each room (cleared,
  doors opened, props destroyed, loot taken), through `ember.save`'s world flags and migrations. Bullet holes and
  other decals are not saved.
- **Versioning:** a save keeps its generator version. A game update that changes generation either keeps the old
  rules for old saves or migrates them; it never reshapes an old world silently.

## Alternatives
1. **A custom scene format from the start:** needs the editor first.
2. **Tiled layouts** (its loader is kept, `TRANSFER.md`): a possible source of grid room layouts; decided in the
   procgen spec.
3. **Fully procedural geometry, no hand-made rooms:** endless variety, but weaker art and readability, and much more
   tooling.
4. **Saving the whole generated world:** simple to load, but saves grow large and the seed loses its purpose.

## Consequences
- **Blender export settings and room authoring rules** become part of the guide (`documents/guide/`).
- **Golden tests:** generation tests compare a hash of the layout for fixed seeds. A hash change fails the build
  unless the generator version changes too.
- **The editor** writes the same formats; its first part comes in Phase 4b, with JSON maps beside glTF (ADR3-013).

## Impacted specifications
Phase 1 level loading, the Phase 3 procgen and persistence specs, `ember.save`.
