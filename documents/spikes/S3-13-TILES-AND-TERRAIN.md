# S3-13 — How are tiles, terrain and trees drawn within the phone's budget?

- Time box: one session, and three phone rounds of about 5 minutes
- Phase: 7, before I3-1170
- Related spec/ADR: F3-109, F3-113, F3-116, ADR3-014

## Question
Which way of drawing 10 000 tiles, a terrain of 256 × 256 m and 150 trees holds 60 frames a second on the phone, with
sun shadows?

## Approach
`demos/spike-s3-13`, throwaway, desktop and Android, with simple shapes made by code. Each case for 30 s, with a camera
moving on a fixed way:
1. **Tiles:** (a) one mesh a chunk and material, (b) instances by model, (c) one entity a tile, as a measure of what is
   saved. Chunks of 8, 16 and 32 cells. Loading time and memory too.
2. **Terrain:** chunks of 32 and 64 cells; two or three levels of detail with skirts; 1, 2 and 4 layers, with textures of
   512 and 1 024.
3. **Trees:** instances with shadows (what `ModelInstances` would need) against one mesh a chunk.
4. **Physics:** a height field a chunk, and whether xJolt takes holes in it; boxes joined a chunk for tiles.

Measured: CPU and frame times, draw calls, loading, memory, on desktop and the phone (profile build).

**Yes**, if one way for each meets the limits of F3-109, F3-113 and F3-116; their numbers and formats are then settled.
Otherwise the limits are lowered with the developer.

## Out of scope
Editing, auto-tiling, looks.

---

# Results (2026-12-22)

**Answer: yes.** One merged mesh a chunk and material for tiles, chunks of 64 cells for terrain, and today's instanced
models for trees. A terrain with 4 layers, 150 trees with shadows, 24 000 tufts of grass and water together hold 60
frames a second on the phone (RMX3461, release build, quality MEDIUM, 0.75 of the resolution).

## How it was measured
`demos/spike-s3-13` runs every case by itself. The cases took 4 to 8 s each, not the planned 30 s, after 2 s of warming
up, always along the same half circle. The phone did two full rounds and one in reverse order (ended before its last
four cases), then two short ones; the short ones settle the CPU times.

- **GPU time** comes from timer queries. The phone also changes its GPU's clock, so the same case differs by up to a
  third between rounds; ways are compared within a round.
- **CPU time** is the render thread's own, drivers included. The phone slows its processor when frames are easy, so raw
  times mislead (tiles in chunks of 16 took 3.2 to 6.8 ms). In the short rounds a sum that is always the same was timed
  in every frame (0.43 ms at the full clock, up to 1.06 ms at the slow one), and times below are **worked out for the
  full clock** with it. The first case of a run, which really ran at the full clock, was about 40% above its worked
  out time, so take them as good to about half. An empty scene costs 0.7 ms, which the last column leaves out.
- In the reverse round the optimizer had removed that sum; its CPU numbers are not used.

## Tiles: 100 x 100 cells, 11 600 pieces with walls
| Way | Draw calls | GPU | CPU, less an empty scene | Made in | Meshes | 60 fps |
|---|---|---|---|---|---|---|
| Merged, chunks of 8 | 149 | 8.8 ms | 2.9 ms | 75 ms | 16.3 MB | yes |
| **Merged, chunks of 16** | **53** | **8.6 ms** | **0.7 ms** | **29 ms** | **16.3 MB** | **yes** |
| Merged, chunks of 32 | 25 | 8.4 ms | 0.5 ms | 30 ms | 16.3 MB | yes |
| Instanced, an entity a tile (no shadows at MEDIUM) | 5 | 8.9-12.3 ms | not worked out; raw 5.1-8.3 ms | 33 ms | 0 | yes |
| `ModelInstances`, chunks of 16 (no shadows) | 109 | 9.4 ms | not worked out; raw 4.8-10.3 ms | 14 ms | 0.2 MB | yes |
| One entity a tile | 3 861 | 38 ms | about 45 ms | 29 ms | 0 | no: 50-60 ms a frame |

The process grew by 9 to 26 MB for merged tiles (limit 40 MB). A chunk of 16 took 1.2 ms at worst to build, one of 32
4.1 ms: 16 is the better size for walls that change while playing.

## Terrain: 256 x 256 m, a sample a metre
| Way | Draw calls | GPU (reverse and last round) | CPU, less an empty scene | Meshes | Slowest chunk |
|---|---|---|---|---|---|
| 32 cells, one level | 42 | 4.7 ms | 0.8 ms | 4.0 MB | 0.9-1.5 ms |
| 32 cells, three levels, skirts | 42 | 4.5 ms | 0.9 ms | 5.5 MB | 1.4 ms |
| **64 cells, one level** | **13** | **4.7 ms** | **0.6 ms** | **3.7 MB** | **3.2 ms** |
| 64 cells, two levels | 13 | 4.5 ms | 0.6 ms | 4.7 MB | 3.4 ms |
| 64 cells, three levels | 13 | 4.5 ms | 0.6 ms | 5.0 MB | 3.0-4.3 ms |

- **Levels of detail hardly help:** 0.2 ms of GPU time for a third more memory, and skirts to hide the cracks. 256 m are
  131 000 triangles, of which the phone draws a part.
- **Layers are cheap:** 1, 2 and 4 layers took 4.6, 4.9 and 5.2 ms of GPU time. Weights in a texture and in the vertices
  cost the same.
- **Textures of 1 024 are no slower than 512,** but four of them take 17 to 22 MB with mipmaps against 4 to 6 MB (worked
  out from their size). With the meshes, only 512 stays within 12 MB, at about 8 to 10 MB.
- **Loading:** all chunks in 37 to 62 ms, the four 512 textures (made by code) in about 70 ms.

## Trees: 150 of 316 triangles on that terrain
| Way | Draw calls | GPU (reverse round) | CPU above the terrain | Shadows |
|---|---|---|---|---|
| An entity each | 162 | 8.1 ms | 1.0 ms | yes |
| Instanced `Model` | 43 | 7.9 ms | about 0 | no (MEDIUM) |
| **Instanced `Model`, `instancedShadows` on** | **43** | **7.9 ms** | **about 0** | **yes** |
| Merged, chunks of 32 m | 61 | 7.9 ms | about 0 | yes |

Everything together: 60 draw calls, 7.2 to 9.4 ms of GPU time, 1.2 ms of CPU above an empty scene, 60 frames a second.

## Physics (xJolt on the phone)
| | Median | Worst |
|---|---|---|
| Height field of 32 cells | 0.38 ms | 7.1 ms (the first) |
| Height field of 64 cells | 0.87 ms | 23.1 ms |
| 647 joined boxes of all tiles, a body each | 70 ms in all | |
| The same as one compound shape a chunk (the shape alone, no body) | 2 ms in all | 0.44 ms a chunk |

- **Height fields take holes.** A sample of `Float.MAX_VALUE` opens every triangle that touches it: one sample opens two
  whole cells and two halves. It already passes through `RigidBody.heightField`.
- **The diagonal matters.** Jolt cuts a cell from its corner (x, z) to (x + 1, z + 1). Against triangles cut that way
  rays agree within 2 mm; against the other diagonal they are off by 2 cm, more than F3-113 allows.

## Against the success criteria
| Limit | Measured | Met |
|---|---|---|
| F3-109: 60 draw calls, 1.5 ms CPU, 2 s, 40 MB | 53, 0.7 ms, 0.03 s, 9-26 MB | yes |
| F3-113, phone: 60 draw calls, 0.7 ms CPU, 2 s, 12 MB | 13, 0.6 ms, about 0.1 s, about 9 MB | yes with 64 cells; 32 cells took 0.8-0.9 ms |
| F3-116: 150 trees and grass at 60 fps, 2 ms CPU | 60 fps, 1.2 ms with the terrain | yes, with 24 000 tufts in the scene |
| F3-113, desktop, 512 m | not measured (256 m: 0.2 ms a frame, RTX 4070) | open, in I3-1210 |

On the desktop every case but one entity a tile (6.3 ms) took at most 1.1 ms a frame.

## Found on the way
- **A fault in the engine:** `Assets.unload(id)` followed by `createModel` with the same id leaves instanced groups with
  the old mesh, since the asset generation does not change. I3-1170 mends it, as chunks are made and dropped.
- Instanced shadows are off at MEDIUM, but cost nothing measurable here.
- Self-shadows show fine stripes on the round tree crowns, with entities and merged meshes too. Left as it is.

## Consequences
1. **F3-109:** merged meshes, 16 x 16 cells, one a material; a compound shape a chunk. Limits stay.
2. **F3-113:** 64 cells a chunk; up to 4 layers; 512 textures on the phone; holes are missing samples; the drawn
   diagonal is Jolt's. **Proposed to the developer:** no levels of detail and no skirts in the first version.
3. **F3-116:** trees are instanced `Model`s with shadows; neither `ModelInstances` nor merged meshes are needed.
   `ModelInstances` stays for grass.
4. The spike can be deleted once I3-1210 has its own scene for the budgets.

## Not covered
Real models with textures, several storeys, a chunk changed in a running frame, 512 m on the desktop, long runs with a
hot phone, other phones.
