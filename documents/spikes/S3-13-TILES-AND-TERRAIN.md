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
