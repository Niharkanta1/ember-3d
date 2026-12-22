# F3-113 — Terrain in games

- Status: Approved 2026-12-22; chunk sizes and layers were settled by spike S3-13 the same day
- Phase: 7
- Module / package: `ember-core` (new `ember.terrain`, `ember.scene3d`), bridges in `ember-physics`, `ember-nav`
- Depends on: F3-057, F3-104, S3-13; Phase 5b's generated ground (F3-078) is unchanged
- Tasks: I3-1210
- Requirements: ED-160, 169, 171

## Goal
A hand-made landscape of up to 512 × 512 m loads with a map, runs on the phone at 256 × 256 m, and can be walked on,
shot at and found ways over.

## Scope
- **Terrain files:** `terrain/<name>.terrain` (binary: version, hash, heights in 16 bits over a range chosen for the
  terrain, painted weights in 8 bits, holes) and `terrain/<name>.terrain.json` (size, spacing 0.5, 1 or 2 m, layers,
  water, plants). A map names one, with a position; it is not turned or scaled.
- **Drawing:** square chunks of 64 cells, all at full detail, culled one by one;
  sun shadows; fog; the decals of today.
- **Shader `ember.terrain`:** up to 4 layers mixed by a weight texture, each with a colour, a texture or both, and a
  texture size in metres; steep places may take a layer by themselves; the toon and PBR looks of the engine.
- **Queries:** height, slope, layer and ray, exact to the drawn triangles.
- **Collision:** a static height field a chunk for `ember-physics`; the heights for the kit's characters without physics
  (as `GroundProbe` and `Ground` do); shots by `raycast`.
- **Navmesh:** `NavLevelInput` adds heights tile by tile with holes and water left out or marked; `GridNav` from heights
  as F3-086 does.
- **Holes:** missing samples. Every triangle that touches one is not drawn, not solid and not walked on, as in Jolt's
  height field. Cells are cut from (x, z) to (x + 1, z + 1), as Jolt cuts them.

## Non-goals
Levels of detail and skirts (left out by the developer 2026-12-22: S3-13 gained 0.2 ms on the phone),
caves, streaming, terrain changed while playing (the data would allow it; no game asks), several terrains side by side.

## API sketch
```java
package dev.ember3d.terrain;
@PublicApi public final class Terrain {
    public static Terrain of(Level level);                              // null if the map has none
    public float heightAt(float x, float z);                            // NaN outside or over a hole
    public Vector3 normalAt(float x, float z, Vector3 out);
    public int layerAt(float x, float z);                               // the strongest layer, for footsteps
    public boolean raycast(Vector3 from, Vector3 direction, float maxDistance, Vector3 out);
    public float size(); public float spacing();
}
```

## API review
- **Happy path:** `LevelLoader.load` does everything. **Units:** world metres. **Per-frame calls:** all queries; none
  allocates; `heightAt` is constant time, `raycast` grows with its length (Javadoc).
- **Misuse:** a hash that does not fit the settings, a size that is no multiple of a chunk, or a newer version names the
  file and what to do.

## Performance
| | Phone, 256 m at 1 m | Desktop, 512 m at 1 m |
|---|---|---|
| Draw calls in view | 60 | 200 |
| CPU a frame | 0.7 ms | 0.5 ms |
| Memory | 12 MB | 32 MB |
| Loading | 2 s | 1 s |

## Acceptance criteria
1. Heights asked for, drawn, and hit by a physics ray agree within 1 cm at 10 000 places.
2. No cracks between chunks (pictures from a moving camera).
3. A character walks up what its slope limit allows, with and without physics; a guard's way avoids steep ground.
4. A house stands over a hole with a cellar, and the player goes down into it.
5. The budgets, in S3-13's scene and in the demo.

## Tests
`TerrainFileTest` (round trip, versions), `TerrainQueryTest`, `TerrainChunkMeshTest` (edges of neighbours meet, holes),
`PhysicsTerrainTest`,
`NavTerrainInputTest`, an allocation test, pictures.

## Risks and open questions
1. Does xJolt's height field take holes? Yes (S3-13).
2. Texture memory on the phone: 512 × 512 textures in the phone's tier (S3-13: about 9 MB with the meshes).
3. The desktop's limits at 512 m were not measured by S3-13; I3-1210 does,
   and says so if full detail is too slow there.
