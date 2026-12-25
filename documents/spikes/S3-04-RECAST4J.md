# S3-04 — recast4j: navmeshes on the phone

- Time box: 1 day
- Phase: start of Phase 6 (it decides the version, the modules used and the budgets of F3-095 to F3-101)
- Related spec/ADR: ADR3-008 (navigation), ADR3-004 (platforms), F3-095 to F3-101
- Status: run 2026-12-21 on desktop and the API 23 and API 24 emulators, 2026-12-25 on the phone, where tile and crowd
  times miss their limits; finding proposed, not yet accepted

## Question
Can recast4j build, query and steer on navmeshes inside Ember3D on desktop and on the phone, in a release (R8) build,
within a frame budget, under its licence? Yes or no, with numbers.

## What is known before the spike (read 2026-12-20 from the project's pages, nothing downloaded)
- **Home:** `github.com/recast4j/recast4j` (the older `ppiastucki/recast4j` address leads there). Last commit on
  `main` 2026-12-16; `main` is at `1.5.13-SNAPSHOT`; the README shows `1.5.7` for every module. The latest release on
  Maven Central is to be confirmed in the spike.
- **Licence:** zlib (copyright Mikko Mononen and Piotr Piastucki), which allows use in closed and open games with a
  notice. To be confirmed in the downloaded jars' metadata.
- **Modules** (group `org.recast4j`): `recast` (building), `detour` (queries), `detour-crowd` (crowds),
  `detour-tile-cache` (tiles with obstacles; needs an LZ4 library), `detour-dynamic` (meshes with objects added and
  removed), `detour-extras` (importing other tools' meshes). `recast` and `detour` need nothing else at run time.
- **Java level:** `main` compiles with `release 21`. Android's D8 can read such classes, but Java 21 library calls
  (for example `List.getFirst`) do not exist on API 23 or 29. Which release compiles for which level is a spike
  question.

## Approach
A throwaway module `demos/spike-s3-04` (`core`, `desktop`, `android`) on `ember-core` and recast4j; no change to the
engine's modules.

**Download (needs the developer's approval):** `org.recast4j:recast`, `detour`, `detour-crowd` at the newest release
on Maven Central whose classes run on Android (tried newest first, then 1.5.7), and `detour-tile-cache` with its LZ4
dependency only for item 6. About 1 MB together; the exact files and sizes are listed before downloading.

1. **Licence and size:** the licence in each jar's POM; what R8 keeps in the release APK (bytes added).
2. **Android:** the project's `android-api-check` (minSdk 23 and 29) over the jars; the release build on the phone and
   on the API 23 emulator: a mesh built, a path found, a crowd stepped, no `NoSuchMethodError` or verify error.
3. **Building:** a hand-made level of 100 × 100 m (floors, ramps of 20 and 35 degrees, drops of 1 and 3 m, a two-floor
   building with a bridge one can walk under, 40 boxes), from its triangles, at cell sizes 0.2 and 0.3 m, agent radius
   0.4 m: one solo mesh, and the same as tiles of 32 m (build each tile alone, timed). Then one area of generated ground
   (F3-078's 65 × 65 heights) as one tile. Main thread and a worker thread.
4. **Queries:** 1,000 paths between random points (corridor plus string pulling), nearest point, a ray along the mesh;
   median and worst time and the garbage each makes (recast4j returns lists and result objects).
5. **Crowds:** 24 and 50 agents chasing a moving target on the level, 60 Hz: time a step, garbage a second, how often
   agents block each other on the ramps and the bridge.
6. **Changes:** a box moved: rebuild its tile from scratch versus the tile cache's obstacle (time on the main thread
   and on a worker).
7. **Saving a mesh:** a built mesh written and read back as bytes (recast4j's mesh set writer and reader): load time
   versus building, and the size.
8. **Same result everywhere:** a hash of the built mesh's polygons on desktop and the phone.

**Where:** desktop, the phone (RMX3461, release build), the API 23 emulator for item 2 only.

**Success**
- The licence allows the use; the jars pass the API check for minSdk 23 (or 29, which then binds `ember-nav` to the
  physics games' minSdk; written down either way).
- On the phone: a 32 m tile builds in at most 50 ms on a worker thread; the 100 × 100 m level loads from bytes in at
  most 100 ms; a path across the level takes at most 1 ms median and 3 ms worst; a crowd step of 24 agents at most
  1 ms and of 50 agents at most 2 ms.
- Garbage low enough that no collection stops a frame for more than 2 ms during a 2-minute crowd run.
- The same mesh hash on desktop and the phone.

## Out of scope
The engine API (F3-095 onwards), drawing the mesh beyond debug lines, physics, animation, the editor.

## Finding
**Yes from Android 7 (API 24), with two catches: garbage, and tile size for the tile cache.** recast4j 1.5.12 builds,
queries, steers crowds, rebuilds with obstacles and saves meshes inside Ember3D, under the zlib licence. Every mesh is
the same, bit for bit, on desktop and Android. It does not run on Android 6 (API 23): its path search makes a
`PriorityQueue` with a comparator, a constructor Android added in API 24, which desugaring does not provide. Its
crowd and queries make a lot of garbage (20 to 60 MB a second for a crowd). The emulator still holds 60 fps, but only
the phone rounds will tell whether a phone does.

**What was downloaded** (Maven Central, 2026-12-21): `org.recast4j` `recast`, `detour`, `detour-crowd`,
`detour-tile-cache` 1.5.12 (128, 118, 47 and 57 KB; zlib licence in every POM; classes for Java 17). Their only other
dependency, `lz4-java`, is left out: the tile cache runs with its built-in FastLZ when "C compatibility" is on.
Version 1.5.12 (2026-06-14) is the newest on Central; 1.5.7 is built for Java 8 and 1.5.8 to 1.5.11 for Java 11.

**What was built.** `demos/spike-s3-04` (`core`, `desktop`, `android`), with no change to the engine's modules:
- a 100 × 100 m level made in code (772 triangles): platforms 3 m high with ramps of 20, 35 and 50 degrees, steps of
  0.3 and 0.6 m, a 1 m block with a ramp and a drop link, a bridge 4 m over a road, a building with an upper floor on
  pillars and a 30 degree stair, and 40 boxes;
- one area of generated ground (65 × 65 heights at 0.5 m, terraced value noise);
- the measurements, one step a frame on Android: solo and tiled building (main thread and a worker thread), the
  ground area, what the mesh allows, paths and other queries, sliced searches, a crate moved (rebuilt tile against
  the tile cache), saving, then three crowd runs (24 and 50 agents with medium avoidance, 50 with low) chasing a
  target that moves every 20 s between the platform, the bridge's deck, the road under it, the upper floor, the block
  and the far side.

**Android API levels.** A check of every Java library call in the four jars against Android's API database: calls
from API 24 (streams, `Optional`, `Map.computeIfAbsent`, `PriorityQueue(Comparator)`) and one from API 26
(`ThreadLocal.withInitial`, in Recast's telemetry). On the API 23 emulator building works (desugaring covers the
rest), but the first path search stops with `NoSuchMethodError: PriorityQueue.<init>(Comparator)`; every release since
1.5.7 does the same. On the API 24 emulator the whole spike runs, `ThreadLocal.withInitial` included (desugaring
covers it from 24). The project's lint check (`android-api-check`) passes, as it only reads our sources. R8 adds about
120 KB of dex for recast4j and the spike's code (1.50 MB against `demo-empty`'s 1.38 MB).

**Numbers** (milliseconds; "a / b / c" is median / 95% / worst; desktop: Windows 11, Java 21; emulators: x86_64 on the
same PC, release build; the phone column from the rounds below):

| | Desktop | API 24 emulator | Phone |
|---|---|---|---|
| Solo mesh, whole level, 0.3 m (second build) | 133 | 408 | 678 to 688 |
| Solo mesh, whole level, 0.2 m | 322 | 1,119 | 1,471 to 1,515 |
| A 32 m tile at 0.3 m, main thread | 13.7 / 34.0 / 34.0 | 41.3 / 51.7 / 51.7 | 69 / 86 / 87 |
| The same on a worker thread | 11.5 / 16.9 / 16.9 | 43.0 / 57.2 / 57.2 | 67 / 93 / 98 |
| `addTile` on the main thread | 0.07 / 0.42 / 0.42 | 0.06 / 0.26 / 0.26 | 0.12 / 0.23 / 0.25 |
| One area of generated ground, 0.3 m | 17.7 / 22.9 | 47.6 / 48.9 | 96 / 101 |
| The same at 0.5 m | 7.0 / 13.3 | 24.9 / 25.2 | 37.5 / 39.0 |
| Path across the level and its corners (500 pairs, 58 m apart) | 0.02 / 0.09 / 0.18 | 0.04 / 0.19 / 0.79 | 0.05 / 0.23 / 1.24 |
| Nearest point / raycast 6.7 m / move along the surface | 0.00 / 0.00 / 0.00 (worst 0.08 / 0.62 / 0.19) | 0.01 / 0.01 / 0.01 (worst 0.17 / 0.18 / 0.29) | 0.01 / 0.00 / 0.00 (worst 0.43 / 0.14 / 0.38) |
| Sliced search, 64 nodes a slice: longest slice | 0.02 / 0.08 / 0.21 | 0.02 / 0.18 / 0.52 | 0.04 / 0.17 / 5.21 |
| A crate moved: its 32 m tile rebuilt and replaced | 8.9 / 9.9 | 51.1 / 52.7 | 76 / 83 |
| A crate moved, tile cache (14.4 m tiles) | 0.41 / 1.87 | 0.53 / 0.74 | 0.80 / 1.21 |
| The same 14.4 m tile rebuilt from scratch | 2.5 / 2.9 | 11.3 / 12.9 | 16.1 / 18.7 |
| Saving: 40 KB, written / read | 2 / 2 | 2 / 2 | 2 / 1 |
| Crowd, 24 agents, medium avoidance: a step | 0.11 / 0.27 / 8.31 | 0.83 / 1.15 / 6.38 | 4.00 / 7.04 / 19.55 |
| Crowd, 50 agents, medium: a step | 0.21 / 0.46 / 1.79 | 1.38 / 1.91 / 4.77 | 4.70 / 10.91 / 25.98 |
| Crowd, 50 agents, low: a step | 0.13 / 0.22 / 0.76 | 1.14 / 1.70 / 3.35 | 4.75 / 10.49 / 24.40 |
| Garbage: a path with its two random points | 43 KB | 38 KB | 35 KB |
| Garbage: crowd of 24 / 50 (medium) / 50 (low), a second | 21 / 44 / 34 MB | 28 / 59 / 50 MB | 24 / 52 / 42 MB |
| Collections during the crowd runs | 3 / 7 / 3 in 60, 60, 30 s | 399 / 823 / 331 (none blocking) | 250 / 553 / 226 (0 to 32 ms blocking in a run) |
| Frames during the crowd runs | — | 16.7 / 17.7 / 28.3, then 16.7 / 17.9 / 18.9 | 16.7 / 18.5 / 27.6, then 16.7 / 19.1 / 30.8 |

**What the mesh allows** (the same on desktop and both emulators): the 20 and 35 degree ramps and the 0.3 m step are
walked; the 50 degree slope and the 0.6 m step are not (partial paths that end below); the bridge's deck and the road
under it are both reached, and so are the upper floor and the space under it; from the 1 m block's top to the ground on
its west a path goes by the drop link (10 m instead of round by the ramp). A sliced search gives the same path as a
whole one in 100 of 100.

**Same result everywhere:** solo meshes `07575daadcfabaed` (0.3 m) and `f3a5b9cc7ae6976f` (0.2 m), the tiled level
`fec15d5cdc122303`, four ground areas `930cdfdbcd657ecc` (0.3 m), on desktop and both emulators. A mesh built on a
worker thread equals one built on the main thread; a saved mesh read back is the same.

**Surprises**
- **API 23:** no release runs there (above). The engine's minSdk for `ember-nav` is 24 unless recast4j is patched.
- **Garbage:** Detour returns new lists, result objects and `float[]`s from nearly every call, and its crowd makes 0.5
  to 1 MB a step. On desktop and the emulator the collector keeps up without stopping the frame. The phone decides.
- **The tile cache fails on 32 m tiles at 0.3 m** (107 cells a side: an index out of bounds while building contours);
  at 48 cells (14.4 m, recast4j's own tests) it works. Its obstacles cost 0.5 to 1.9 ms against 9 to 52 ms for
  rebuilding a 32 m tile.
- **The worker thread is no faster per tile** than the main thread (the work is the same), but it keeps those 40 to
  60 ms (emulator) out of the frame.
- **Crowds are cheap** in time: 50 agents in 1.4 ms on the emulator. The "stuck" seconds of the 50-agent runs are
  agents crowding round targets on small places (the block's top, the upper floor), not blocked on ramps or the bridge.

**The phone rounds** (2026-12-25, RMX3461, release build, 3 rounds; lines in `S3-04-runs/`; the column gives the middle
round's median and 95%, and the worst of all three):
- **Met:** the same mesh hashes as on desktop; the mesh loads from bytes in 1 to 2 ms (limit 100); a path 0.05 to 0.08 ms
  median, 1.37 ms worst (1 and 3).
- **Missed:** a 32 m tile on a worker takes 67 ms, up to 98 (limit 50); a crowd step 4.0 ms for 24 agents (1) and 4.7 ms
  for 50 (2); 1 to 2% of the frames of the 50-agent runs were over 20 ms.
- **Garbage:** collections blocked for 0 to 32 ms in a run of 60 s. Single stops were not timed, so the limit of 2 ms
  is not shown to hold.

## Consequences
Proposed, for the developer's decision once the phone rounds are in. Spike code is not merged.
1. **recast4j 1.5.12** (`recast`, `detour`, `detour-crowd`, `detour-tile-cache`, without `lz4-java`) goes into the
   dependency register; `ember-nav` has **minSdk 24**, set by the build for games whose core uses it, as
   `ember-physics` sets 29. Ember Shooter (23) is not affected unless it takes up navmeshes. The other way, a patched
   build of recast4j for API 23, would need an ADR and our own published jars.
2. **Obstacles through the tile cache** (F3-098), with FastLZ and tiles of 48 cells (14.4 m at 0.3 m); streaming and
   level changes rebuild whole tiles on the nav worker. F3-098 says so instead of "S3-04 decides".
   *(I3-1030, 2026-12-21: not taken up; obstacles rebuild their tiles on the nav worker. F3-098's notes say why.)*
3. **The nav worker** (F3-095) as approved; a 32 m tile takes about 50 ms on the emulator, too long for a frame.
4. **Garbage:** F3-096 and F3-097 keep their criterion (no collection over 2 ms in a 2-minute crowd run). If the phone
   misses it, the internal layer limits searches and crowd steps a frame first; a crowd of our own on Detour's
   queries is the fallback, to be planned then.
5. **Budgets** in F3-095 to F3-101 are set from the phone's numbers.

